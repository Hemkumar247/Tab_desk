package com.tabdesk;
import android.content.Context;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.json.*;
/** One paired computer and the last thing it said. */
final class Pc {
    static final CopyOnWriteArrayList<Pc> all = new CopyOnWriteArrayList<Pc>();
    private static boolean loaded;
    String uid, name, host, dev, key; int port = 8765;
    volatile long skew; volatile boolean online, unpaired; volatile String since = "";
    volatile JSONArray pending = new JSONArray(), events = new JSONArray(), files = new JSONArray(); volatile JSONObject sys, state = new JSONObject(); volatile int wake = -1;
    static synchronized void load(Context c) {
        if (loaded) return; loaded = true;
        try { JSONArray a = new JSONArray(c.getSharedPreferences("pcs", 0).getString("list", "[]"));
            for (int i = 0; i < a.length(); i++) { JSONObject o = a.getJSONObject(i); Pc p = new Pc();
                p.uid = o.getString("uid"); p.name = o.getString("name"); p.host = o.getString("host"); p.port = o.getInt("port"); p.dev = o.getString("dev"); p.key = o.getString("key"); all.add(p); }
        } catch (JSONException e) { }
    }
    static synchronized void save(Context c) {
        JSONArray a = new JSONArray();
        try { for (Pc p : all) a.put(new JSONObject().put("uid", p.uid).put("name", p.name).put("host", p.host).put("port", p.port).put("dev", p.dev).put("key", p.key)); } catch (JSONException e) { }
        c.getSharedPreferences("pcs", 0).edit().putString("list", a.toString()).commit();
    }
    static int waiting() { int n = 0; for (Pc p : all) n += p.pending.length(); return n; }
    static int onlineCount() { int n = 0; for (Pc p : all) if (p.online) n++; return n; }
}
