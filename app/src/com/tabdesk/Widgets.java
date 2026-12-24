package com.tabdesk;
import android.app.PendingIntent;
import android.appwidget.*;
import android.content.*;
import android.graphics.*;
import android.view.View;
import android.widget.RemoteViews;
import java.util.*;
import org.json.*;
/** The cards: used as home-screen widgets and by TabDesk's own home screen. */
public class Widgets {
    static class Base extends AppWidgetProvider { public void onUpdate(Context c, AppWidgetManager m, int[] ids) { LinkService.start(c); update(c); } }
    public static class Agents extends Base { }
    public static class Files extends Base { }
    public static class Music extends Base { }
    public static class Sys extends Base { }
    public static class Clock extends Base { }
    static boolean hasSys(Context c) { return AppWidgetManager.getInstance(c).getAppWidgetIds(new ComponentName(c, Sys.class)).length > 0; }
    private static RemoteViews view(Context c, int layout, Intent go, int code) { RemoteViews v = new RemoteViews(c.getPackageName(), layout); v.setOnClickPendingIntent(R.id.root, PendingIntent.getActivity(c, code, go, PendingIntent.FLAG_UPDATE_CURRENT)); return v; }
    private static Intent main(Context c) { return new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); }
    /** A picture background resets the view's padding, so it is set again. */
    private static void pad(Context c, RemoteViews v) { int p = (int) (16 * c.getResources().getDisplayMetrics().density + .5f); v.setViewPadding(R.id.root, p, p, p, p); }
    /** On another home screen the wallpaper may be bright, so the card is nearly solid there. */
    private static RemoteViews solid(Context c, RemoteViews v) { v.setInt(R.id.root, "setBackgroundResource", R.drawable.sheet); pad(c, v); return v; }
    static String plain(String s) { return s.replaceAll("[*`#|]+", "").replaceAll("\\s+", " ").trim(); }
    static String ask(JSONObject q) { JSONArray a = q.optJSONArray("ask"); return a == null ? q.optString("detail") : a.optJSONObject(0).optString("q") + (a.length() > 1 ? "  (+" + (a.length() - 1) + " more)" : ""); }
    static String head(JSONObject e) { return (e.optString("app").equals("Alert") ? "" : "Finished: ") + e.optString("project"); }
    static RemoteViews agents(Context c) {
        RemoteViews v = view(c, R.layout.w_agents, main(c), 1); int n = Pc.waiting(); List<String[]> rows = new ArrayList<String[]>();
        for (Pc p : Pc.all) for (int i = 0; i < p.pending.length(); i++) { JSONObject q = p.pending.optJSONObject(i); rows.add(new String[] { q.optString("app") + " on " + p.name + ": " + q.optString("tool"), ask(q) }); }
        if (n == 0) { final List<Object[]> ev = new ArrayList<Object[]>(); for (Pc p : Pc.all) for (int i = 0; i < p.events.length(); i++) ev.add(new Object[] { p.events.optJSONObject(i), p.name });
            Collections.sort(ev, new Comparator<Object[]>() { public int compare(Object[] a, Object[] b) { return Long.valueOf(((JSONObject) b[0]).optLong("at")).compareTo(((JSONObject) a[0]).optLong("at")); } });
            for (Object[] e : ev) rows.add(new String[] { head((JSONObject) e[0]) + " on " + e[1], plain(((JSONObject) e[0]).optString("text")) }); }
        if (rows.isEmpty()) rows.add(Pc.all.isEmpty() ? new String[] { "Add your computer", "Tap here, then Add computer." } : new String[] { "Nothing waiting", "Requests and finished work appear here." });
        v.setInt(R.id.root, "setBackgroundResource", n > 0 ? R.drawable.card_hot : R.drawable.card); pad(c, v);
        v.setTextViewText(R.id.title, n > 0 ? "Your answer is needed" : "Agents"); v.setTextViewText(R.id.sub, n > 0 ? "Tap to read it and answer" : usage());
        v.setTextViewText(R.id.chip, n > 0 ? n + " waiting" : Pc.onlineCount() + " of " + Pc.all.size() + " online");
        int[] r = { R.id.r1, R.id.r2 }, t = { R.id.t1, R.id.t2 }, s = { R.id.s1, R.id.s2 };
        for (int i = 0; i < 2; i++) { boolean on = i < rows.size(); v.setViewVisibility(r[i], on ? View.VISIBLE : View.GONE); if (on) { v.setTextViewText(t[i], rows.get(i)[0]); v.setTextViewText(s[i], rows.get(i)[1]); v.setInt(s[i], "setMaxLines", rows.size() == 1 ? 6 : 2); } }
        return v;
    }
    private static String usage() { for (Pc p : Pc.all) if (p.online && p.state.optString("usage").length() > 0) return p.state.optString("usage"); return "Claude Code and OpenCode"; }
    static RemoteViews system(Context c) {
        RemoteViews v = view(c, R.layout.w_system, main(c), 1); Pc main = null; StringBuilder more = new StringBuilder();
        for (Pc p : Pc.all) { JSONArray a = p.online && p.sys != null ? p.sys.optJSONArray("bars") : null; if (main == null && a != null) { main = p; continue; }
            more.append(more.length() > 0 ? "\n" : "").append(p.name).append(": ").append(!p.online ? "not reachable" : a == null ? "waiting" : "CPU " + a.optJSONArray(0).optInt(1) + "%, memory " + a.optJSONArray(1).optInt(1) + "%"); }
        v.setTextViewText(R.id.title, main == null ? "System" : main.name); String net = main == null ? "" : main.sys.optString("net").replace(", ", "\n");
        v.setTextViewText(R.id.sub, main == null ? (more.length() > 0 ? more : "No computer yet") : more.length() > 0 ? more : net);
        v.setViewVisibility(R.id.rings, main == null ? View.INVISIBLE : View.VISIBLE); if (main != null) v.setImageViewBitmap(R.id.rings, rings(main.sys.optJSONArray("bars"))); return v;
    }
    /** Up to four rings in one small picture (about 250 KB, far below Android's widget limit). */
    private static Bitmap rings(JSONArray a) {
        int n = Math.min(4, a.length()), s = 116; Bitmap b = Bitmap.createBitmap(Math.max(1, n) * s, 146, Bitmap.Config.ARGB_8888); Canvas g = new Canvas(b); Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); p.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < n; i++) { int x = i * s, val = Math.max(0, Math.min(100, a.optJSONArray(i).optInt(1))); String name = a.optJSONArray(i).optString(0); RectF o = new RectF(x + 13, 9, x + s - 13, s - 17);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(9); p.setStrokeCap(Paint.Cap.ROUND); p.setColor(0x30FFFFFF); g.drawArc(o, 0, 360, false, p);
            boolean low = name.equals("Battery"); p.setColor((low ? val < 15 : val >= 90) ? 0xFFFF8A75 : (low ? val < 30 : val >= 75) ? 0xFFFFC56B : 0xFF7FD8B0); if (val > 0) g.drawArc(o, -90, 3.6f * val, false, p);
            p.setStyle(Paint.Style.FILL); p.setColor(0xFFFFFFFF); p.setTextSize(28); p.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL)); g.drawText(val + "%", o.centerX(), o.centerY() + 10, p);
            p.setColor(0xFFD6DCE8); p.setTextSize(20); p.setTypeface(Typeface.DEFAULT); g.drawText(name, o.centerX(), 134, p); }
        return b;
    }
    static RemoteViews files(Context c) {
        RemoteViews v = view(c, R.layout.w_files, new Intent(c, OpenActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("to", "/files"), 2); StringBuilder f = new StringBuilder(); int n = 0;
        for (Pc p : Pc.all) for (int i = 0; i < p.files.length() && n < 2; i++, n++) f.append(n > 0 ? "\n" : "").append(p.files.optString(i));
        v.setTextViewText(R.id.sub, n > 0 ? f.toString() : "No files yet"); return v;
    }
    static RemoteViews music(Context c) { return view(c, R.layout.w_music, new Intent(c, OpenActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("to", "music"), 3); }
    static RemoteViews clock(Context c) { return new RemoteViews(c.getPackageName(), R.layout.w_clock); }
    private static void put(Context c, Class<?> k, RemoteViews v) { AppWidgetManager.getInstance(c).updateAppWidget(new ComponentName(c, k), v); }
    static void updateSys(Context c) { put(c, Sys.class, solid(c, system(c))); }
    static void update(Context c) { Pc.load(c); put(c, Agents.class, Pc.waiting() > 0 ? agents(c) : solid(c, agents(c))); updateSys(c); put(c, Files.class, solid(c, files(c))); put(c, Music.class, solid(c, music(c))); put(c, Clock.class, clock(c)); }
}
