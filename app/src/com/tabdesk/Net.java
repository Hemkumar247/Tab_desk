package com.tabdesk;
import android.content.Context;
import android.net.wifi.WifiManager;
import android.net.DhcpInfo;
import java.io.*;
import java.net.*;
import java.security.*;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.json.*;
final class Net {
    static final class Status extends IOException { final int code; Status(int c) { super("HTTP " + c); code = c; } }
    private static final SecureRandom RND = new SecureRandom();
    static String hex(byte[] b) { StringBuilder s = new StringBuilder(); for (byte x : b) s.append(String.format("%02x", x & 255)); return s.toString(); }
    static byte[] unhex(String s) { byte[] b = new byte[s.length() / 2]; for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16); return b; }
    static String sha(byte[] b) throws GeneralSecurityException { return hex(MessageDigest.getInstance("SHA-256").digest(b)); }
    static String sign(String key, String msg) throws GeneralSecurityException, UnsupportedEncodingException { Mac m = Mac.getInstance("HmacSHA256"); m.init(new SecretKeySpec(unhex(key), "HmacSHA256")); return hex(m.doFinal(msg.getBytes("UTF-8"))); }
    private static byte[] all(InputStream in) throws IOException { if (in == null) return new byte[0]; ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[8192]; int n; while ((n = in.read(b)) > 0) { o.write(b, 0, n); if (o.size() > 2000000) throw new IOException("too big"); } return o.toByteArray(); }
    static JSONObject call(Pc p, String method, String path, int timeout) throws IOException {
        try {
            for (int go = 0; ; go++) {
                HttpURLConnection c = (HttpURLConnection) new URL("http", p.host, p.port, path).openConnection(Proxy.NO_PROXY);
                try {
                    String t = Long.toString(System.currentTimeMillis() + p.skew); byte[] r = new byte[16]; RND.nextBytes(r); String n = hex(r);
                    c.setConnectTimeout(6000); c.setReadTimeout(timeout); c.setUseCaches(false); c.setInstanceFollowRedirects(false); c.setRequestMethod(method);
                    c.setRequestProperty("Connection", "close"); c.setRequestProperty("X-Dev", p.dev); c.setRequestProperty("X-Time", t); c.setRequestProperty("X-Nonce", n);
                    c.setRequestProperty("X-Sign", sign(p.key, method + "\n" + path + "\n" + t + "\n" + n + "\n" + sha(new byte[0])));
                    if (method.equals("POST")) { c.setDoOutput(true); c.setFixedLengthStreamingMode(0); c.getOutputStream().close(); }
                    int code = c.getResponseCode();
                    if (code == 409 && go == 0) { p.skew = Long.parseLong(new JSONObject(new String(all(c.getErrorStream()), "UTF-8")).getString("detail")) - System.currentTimeMillis(); continue; }
                    if (code != 200) throw new Status(code);
                    byte[] b = all(c.getInputStream()); String s = c.getHeaderField("X-Sign");
                    if (s == null || !MessageDigest.isEqual(s.getBytes("UTF-8"), sign(p.key, "res\n" + n + "\n" + sha(b)).getBytes("UTF-8"))) throw new IOException("Reply was not from the paired computer");
                    return new JSONObject(new String(b, "UTF-8"));
                } finally { c.disconnect(); }
            }
        } catch (GeneralSecurityException e) { throw new IOException(e.toString()); } catch (JSONException e) { throw new IOException(e.toString()); } catch (NumberFormatException e) { throw new IOException(e.toString()); }
    }
    private static JSONObject post(String host, int port, String path, JSONObject d) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL("http", host, port, path).openConnection(Proxy.NO_PROXY);
        try {
            byte[] b = d.toString().getBytes("UTF-8");
            c.setConnectTimeout(6000); c.setReadTimeout(10000); c.setRequestMethod("POST"); c.setDoOutput(true); c.setRequestProperty("Connection", "close"); c.setRequestProperty("Content-Type", "application/json"); c.setFixedLengthStreamingMode(b.length);
            OutputStream o = c.getOutputStream(); o.write(b); o.close();
            if (c.getResponseCode() != 200) throw new Status(c.getResponseCode());
            return new JSONObject(new String(all(c.getInputStream()), "UTF-8"));
        } catch (JSONException e) { throw new IOException(e.toString()); } finally { c.disconnect(); }
    }
    private static Pc paired(JSONObject r, String host, int port) throws JSONException { Pc p = new Pc(); p.uid = r.getString("uid"); p.name = r.getString("pc"); p.dev = r.getString("dev"); p.key = r.getString("key"); p.host = host; p.port = port; p.skew = r.getLong("time") - System.currentTimeMillis(); return p; }
    static Pc pair(String host, int port, String pin) throws IOException { try { return paired(post(host, port, "/dev/pair", new JSONObject().put("pin", pin).put("name", android.os.Build.MODEL)), host, port); } catch (JSONException e) { throw new IOException(e.toString()); } }
    static String secret() { byte[] r = new byte[24]; RND.nextBytes(r); return hex(r); }
    /** Asks the person at the computer. Returns the number to compare while they decide, or the paired Pc. */
    static Object ask(String host, int port, String secret) throws IOException { try { JSONObject r = post(host, port, "/dev/ask", new JSONObject().put("secret", secret).put("name", android.os.Build.MODEL)); return r.has("key") ? paired(r, host, port) : r.getString("code"); } catch (JSONException e) { throw new IOException(e.toString()); } }
    /** The newer app from a paired computer; refused unless it matches the fingerprint that computer signed. */
    static File update(Context x, Pc p) throws IOException {
        String want = call(p, "GET", "/dev/app", 15000).optString("sha"); HttpURLConnection c = (HttpURLConnection) new URL("http", p.host, p.port, "/get/TabDesk.apk").openConnection(Proxy.NO_PROXY);
        try { c.setConnectTimeout(6000); c.setReadTimeout(20000); byte[] b = all(c.getInputStream()); if (!sha(b).equals(want)) throw new IOException("The file did not match"); FileOutputStream o = x.openFileOutput("TabDesk.apk", Context.MODE_WORLD_READABLE); o.write(b); o.close(); return x.getFileStreamPath("TabDesk.apk"); }
        catch (GeneralSecurityException e) { throw new IOException(e.toString()); } finally { c.disconnect(); }
    }
    /** Asks the Wi-Fi which computers run TabDesk: uid -> {pc, host, port}. */
    static Map<String, JSONObject> discover(Context x) {
        Map<String, JSONObject> found = new LinkedHashMap<String, JSONObject>(); DatagramSocket s = null;
        try {
            DhcpInfo d = ((WifiManager) x.getSystemService(Context.WIFI_SERVICE)).getDhcpInfo(); int m = d.netmask == 0 ? 0x00FFFFFF : d.netmask, bc = (d.ipAddress & m) | ~m; byte[] a = new byte[4]; for (int i = 0; i < 4; i++) a[i] = (byte) (bc >> (8 * i));
            s = new DatagramSocket(); s.setBroadcast(true); byte[] q = "TABDESK?".getBytes("UTF-8");
            for (int k = 0; k < 2; k++) {
                s.send(new DatagramPacket(q, q.length, InetAddress.getByAddress(a), 8765)); long end = System.currentTimeMillis() + 1200, left;
                while ((left = end - System.currentTimeMillis()) > 0) { s.setSoTimeout((int) left); DatagramPacket r = new DatagramPacket(new byte[600], 600);
                    try { s.receive(r); } catch (SocketTimeoutException e) { break; }
                    try { JSONObject o = new JSONObject(new String(r.getData(), 0, r.getLength(), "UTF-8")); if (o.optInt("tabdesk") == 1) found.put(o.getString("uid"), o.put("host", r.getAddress().getHostAddress())); } catch (JSONException e) { } }
            }
        } catch (IOException e) { } finally { if (s != null) s.close(); }
        return found;
    }
}
