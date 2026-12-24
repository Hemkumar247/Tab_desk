package com.tabdesk;
import android.app.*;
import android.content.*;
import android.net.wifi.WifiManager;
import android.os.*;
import java.io.IOException;
import java.util.*;
import org.json.*;
/** Keeps one quiet open request per computer; does nothing until a computer answers it. */
public class LinkService extends Service {
    static volatile Runnable screen; private static final Handler UI = new Handler(Looper.getMainLooper());
    private final Map<Pc, Thread> links = new HashMap<Pc, Thread>(); private final Set<String> known = Collections.synchronizedSet(new HashSet<String>()); private volatile boolean alive = true; private WifiManager.WifiLock wifi; private Wake move; private Float dot; private String alert = ""; private static LinkService me;
    static void start(Context c) { Pc.load(c); if (!Pc.all.isEmpty()) c.startService(new Intent(c, LinkService.class)); }
    public IBinder onBind(Intent i) { return null; }
    public void onCreate() {
        Pc.load(this); wifi = ((WifiManager) getSystemService(WIFI_SERVICE)).createWifiLock(WifiManager.WIFI_MODE_FULL, "tabdesk"); wifi.acquire();
        startForeground(1, new Notification.Builder(this).setSmallIcon(R.drawable.ic_note).setContentTitle("TabDesk").setContentText("Tap here to lock the tablet").setPriority(Notification.PRIORITY_LOW).setContentIntent(PendingIntent.getBroadcast(this, 7, new Intent(this, Lock.Now.class), PendingIntent.FLAG_UPDATE_CURRENT)).build());
        me = this; move = new Wake(this); dot = new Float(this); IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_ON); f.addAction(Intent.ACTION_SCREEN_OFF); f.addAction(Intent.ACTION_POWER_CONNECTED); f.addAction(Intent.ACTION_POWER_DISCONNECTED);
        registerReceiver(lit, f); UI.postDelayed(tick, 4000); settings();
    }
    private final BroadcastReceiver lit = new BroadcastReceiver() { public void onReceive(Context c, Intent i) {
        if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) { Dim.end(); Over.stop(c); move.start(); return; }
        if (!Intent.ACTION_SCREEN_ON.equals(i.getAction())) { Wake.screen(c, 3000); return; } // the charger was plugged in or out
        move.stop(); Dim.look(c); UI.removeCallbacks(tick); UI.postDelayed(tick, 1500);
    } };
    /** Applies the choices from the app's screen, and starts watching for music after it was opened. */
    static void settings() { final LinkService s = me; if (s != null) UI.post(new Runnable() { public void run() { if (!s.alive) return; s.dot.show(Float.wanted(s) && !Dim.on()); Dim.look(s); } }); }
    private final Runnable tick = new Runnable() { public void run() {
        UI.removeCallbacks(this); if (!alive || !((PowerManager) getSystemService(POWER_SERVICE)).isScreenOn()) return; UI.postDelayed(this, HomeActivity.shown == null ? 60000 : 10000);
        if (HomeActivity.shown != null || Widgets.hasSys(LinkService.this)) new Thread(new Runnable() { public void run() { for (Pc p : Pc.all) if (p.online) fetch(p); Widgets.updateSys(LinkService.this); HomeActivity.refresh(); } }).start();
    } };
    static void fetch(Pc p) { try { p.sys = Net.call(p, "GET", "/dev/sys", 8000); } catch (IOException e) { } }
    private PendingIntent open() { return PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_UPDATE_CURRENT); }
    public int onStartCommand(Intent i, int f, int id) {
        for (final Pc p : Pc.all) { Thread t = links.get(p); if (t == null || !t.isAlive()) { t = new Thread(new Runnable() { public void run() { follow(p); } }, "pc"); links.put(p, t); t.start(); } }
        if (Pc.all.isEmpty()) stopSelf(); return START_STICKY;
    }
    public void onDestroy() { alive = false; me = null; move.stop(); dot.show(false); Dim.end(); Over.close(); unregisterReceiver(lit); UI.removeCallbacks(tick); if (wifi.isHeld()) wifi.release(); for (Thread t : links.values()) t.interrupt(); }
    private void follow(Pc p) {
        int fails = 0;
        while (alive && Pc.all.contains(p)) {
            try { JSONObject s = Net.call(p, "GET", "/dev/state?since=" + p.since, 70000); fails = 0; p.online = true; p.unpaired = false; p.since = s.getString("tag"); p.state = s; int w = s.optInt("wake", -1); if (p.wake >= 0 && w != p.wake) Wake.screen(this, 10000); p.wake = w; p.pending = s.getJSONArray("pending"); p.events = s.getJSONArray("events"); p.files = s.getJSONArray("files"); changed(); }
            catch (Exception e) {
                boolean was = p.online; p.online = false; p.since = ""; p.pending = new JSONArray(); p.unpaired = e instanceof Net.Status && ((Net.Status) e).code == 401; if (was || fails == 0) changed(); fails++;
                if (fails % 2 == 0) { JSONObject o = Net.discover(this).get(p.uid); if (o != null && !o.optString("host").equals(p.host)) { p.host = o.optString("host"); p.port = o.optInt("port", 8765); Pc.save(this); continue; } }
                try { Thread.sleep(Math.min(60, 4 * fails) * 1000L); } catch (InterruptedException x) { return; }
            }
        }
    }
    private synchronized void changed() {
        Set<String> now = new HashSet<String>(); String line = ""; boolean fresh = false;
        for (Pc p : Pc.all) for (int i = 0; i < p.pending.length(); i++) { JSONObject q = p.pending.optJSONObject(i); String id = p.uid + q.optString("id"); now.add(id); if (!known.contains(id)) { fresh = true; line = q.optString("app") + " on " + p.name + ": " + q.optString("tool"); } }
        known.clear(); known.addAll(now); NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (now.isEmpty()) nm.cancel(2); else if (fresh) {
            nm.notify(2, new Notification.Builder(this).setSmallIcon(R.drawable.ic_note).setContentTitle(now.size() + " waiting for your answer").setContentText(line).setTicker(line).setAutoCancel(true).setContentIntent(open()).setPriority(Notification.PRIORITY_HIGH).setDefaults(Notification.DEFAULT_SOUND | Notification.DEFAULT_VIBRATE).build());
            Wake.screen(this, 10000); Dim.notice(now.size() + " waiting for your answer", line, true);
        }
        for (Pc p : Pc.all) for (int i = 0; i < p.events.length(); i++) { JSONObject e = p.events.optJSONObject(i); if (!e.optString("app").equals("Alert") || e.optLong("at") * 1000 - p.skew < System.currentTimeMillis() - 60000 || alert.contains(e.optString("id"))) continue;
            alert = (alert + e.optString("id") + " "); if (alert.length() > 400) alert = alert.substring(200);
            nm.notify(3, new Notification.Builder(this).setSmallIcon(R.drawable.ic_note).setContentTitle(e.optString("project") + " on " + p.name).setContentText(e.optString("text")).setTicker(e.optString("text")).setAutoCancel(true).setContentIntent(open()).setPriority(Notification.PRIORITY_HIGH).setDefaults(Notification.DEFAULT_SOUND | Notification.DEFAULT_VIBRATE).build()); Dim.notice(e.optString("project") + " on " + p.name, e.optString("text"), false); }
        Widgets.update(this); HomeActivity.refresh(); Dim.refresh(); Runnable r = screen; if (r != null) UI.post(r);
    }
}
