package com.tabdesk;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.*;
import android.provider.*;
import android.view.*;
import android.widget.*;
import java.util.*;
/** TabDesk as the tablet's home screen: the same cards, plus a short row of apps. */
public class HomeActivity extends Activity {
    static volatile Cards shown; private Cards cards; private static final Handler UI = new Handler(Looper.getMainLooper());
    static void refresh() { if (shown != null) UI.post(new Runnable() { public void run() { Cards h = shown; if (h != null) h.fill(); } }); }
    protected void onCreate(Bundle b) { super.onCreate(b); getWindow().addFlags(WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD); getWindow().setBackgroundDrawable(new Wall(this)); Pc.load(this); LinkService.start(this); FrameLayout f = new FrameLayout(this); setContentView(f); cards = new Cards(this, f, false); cards.build(); }
    public void onConfigurationChanged(Configuration c) { super.onConfigurationChanged(c); cards.build(); cards.fill(); }
    protected void onResume() { super.onResume(); shown = cards; cards.fill(); LinkService.start(this); }
    protected void onPause() { super.onPause(); if (shown == cards) shown = null; }
    public void onBackPressed() { }
/** Everything on the home screen. Shown by the activity, or by Over on top of the music page. */
static final class Cards extends ContextWrapper {
    private final FrameLayout host; private final boolean over; private Dialog list; private FrameLayout[] box; private LinearLayout extra; private String was = ""; private TextView song;
    private static final String[] KEEP = { "com.tabdesk", "com.android.chrome", "com.brave.browser", "com.android.settings", "gallery", "camera", "myfiles", "clockpackage", "deskclock", "calculator", "contacts", "dialer", ".mms", "messaging", ".memo" };
    Cards(Context c, FrameLayout f, boolean o) { super(c); host = f; over = o; }
    void dismiss() { if (list != null) list.dismiss(); }
    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + .5f); }
    private LinearLayout line(int dir) { LinearLayout l = new LinearLayout(this); l.setOrientation(dir); return l; }
    private void add(LinearLayout to, View v, float weight) { boolean h = to.getOrientation() == LinearLayout.HORIZONTAL; LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(h ? 0 : -1, h ? -1 : 0, weight); p.setMargins(dp(6), dp(6), dp(6), dp(6)); to.addView(v, p); }
    /** Only over the music page: the way back to it, and off. */
    private View bar() {
        LinearLayout r = line(LinearLayout.HORIZONTAL); r.setGravity(Gravity.CENTER_VERTICAL); r.setBackgroundResource(R.drawable.card); r.setPadding(dp(16), dp(6), dp(6), dp(6)); r.addView(song = label("", 16, 0xFFFFFFFF, 1), new LinearLayout.LayoutParams(0, -2, 1));
        final Button back = new Button(this), dim = new Button(this), stop = new Button(this); View.OnClickListener l = new View.OnClickListener() { public void onClick(View v) { if (v == back) Over.close(); else if (v == dim) Dim.start(getBaseContext()); else Over.stop(getBaseContext()); } };
        for (Button b : new Button[] { back, dim, stop }) { b.setText(b == back ? "Back to music" : b == dim ? "Dim" : "Stop music"); b.setTextSize(16); b.setTextColor(0xFFFFFFFF); b.setBackgroundResource(b == back ? R.drawable.go : b == dim ? R.drawable.btn : R.drawable.no); b.setOnClickListener(l); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, dp(48)); p.leftMargin = dp(8); r.addView(b, p); b.setPadding(dp(14), 0, dp(14), 0); }
        return r;
    }
    void build() {
        box = new FrameLayout[5]; for (int i = 0; i < 5; i++) box[i] = new FrameLayout(this);
        boolean wide = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE; LinearLayout root = line(LinearLayout.VERTICAL), small = line(LinearLayout.HORIZONTAL); root.setPadding(dp(6), dp(6), dp(6), dp(6)); add(small, box[3], 1); add(small, box[4], 1); ((LinearLayout.LayoutParams) box[3].getLayoutParams()).setMargins(0, 0, dp(6), 0); ((LinearLayout.LayoutParams) box[4].getLayoutParams()).setMargins(dp(6), 0, 0, 0);
        if (wide) { LinearLayout top = line(LinearLayout.HORIZONTAL), left = line(LinearLayout.VERTICAL); add(left, box[0], 1); add(left, box[2], 1.2f); add(left, small, 1); add(top, left, 1); add(top, box[1], 1); add(root, top, 4); }
        else { add(root, box[0], 1); add(root, box[1], 2.7f); add(root, box[2], 1.15f); add(root, small, 1); }
        extra = line(LinearLayout.VERTICAL); was = ""; root.addView(extra, wide ? 1 : 3, new LinearLayout.LayoutParams(-1, -2));
        add(root, dock(), wide ? .8f : .75f); if (over) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.setMargins(dp(6), dp(6), dp(6), dp(6)); root.addView(bar(), 0, p); } host.removeAllViews(); host.addView(root);
    }
    /** What is playing, the weather and next events, and the shortcut buttons. Takes no room when there is nothing to show. */
    private void extras() {
        StringBuilder key = new StringBuilder(); for (Pc p : Pc.all) if (p.online) key.append(p.uid).append(p.state.opt("now")).append(p.state.opt("weather")).append(p.state.opt("agenda")).append(p.state.opt("shortcuts")).append(p.state.opt("running"));
        if (key.toString().equals(was)) return; was = key.toString(); extra.removeAllViews(); boolean day = false, music = false;
        for (final Pc p : Pc.all) { if (!p.online) continue; org.json.JSONObject n = p.state.optJSONObject("now");
            String s = day ? "" : today(this, p, 2);
            if (!day && s.length() > 0) { day = true; panel().addView(label(s, 16, 0xFFFFFFFF, 3), new LinearLayout.LayoutParams(0, -2, 1)); }
            if (!music && n != null) { music = true; LinearLayout r = panel(), t = line(LinearLayout.VERTICAL); t.addView(label(n.optString("title"), 18, 0xFFFFFFFF, 1)); t.addView(label((n.optString("artist").isEmpty() ? "" : n.optString("artist") + ", ") + "on " + p.name, 14, 0xFFD6DCE8, 1)); r.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
                key(r, p, R.drawable.ic_prev, "prev", "Previous"); key(r, p, n.optBoolean("playing") ? R.drawable.ic_pause : R.drawable.ic_play, "play", "Play or pause"); key(r, p, R.drawable.ic_next, "next", "Next"); }
            MainActivity.shortcuts(this, extra, p); }
    }
    /** The weather, then up to max events. */
    static String today(Context c, Pc p, int max) {
        org.json.JSONArray e = p.state.optJSONArray("agenda"); StringBuilder s = new StringBuilder(p.state.isNull("weather") ? "" : p.state.optString("weather")); for (int i = 0; e != null && i < Math.min(max, e.length()); i++) { org.json.JSONArray v = e.optJSONArray(i); Date t = new Date(v.optLong(0) * 1000); boolean today = android.text.format.DateUtils.isToday(t.getTime()); s.append(s.length() > 0 ? "\n" : "").append(today || v.optBoolean(1) && t.before(new Date()) ? "" : "Tomorrow ").append(v.optBoolean(1) ? "All day" : android.text.format.DateFormat.getTimeFormat(c).format(t)).append("  ").append(v.optString(2)); }
        return s.toString();
    }
    private LinearLayout panel() { LinearLayout r = line(LinearLayout.HORIZONTAL); r.setGravity(Gravity.CENTER_VERTICAL); r.setBackgroundResource(R.drawable.card); r.setPadding(dp(16), dp(8), dp(8), dp(8)); r.setMinimumHeight(dp(60)); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.setMargins(dp(6), dp(6), dp(6), dp(6)); extra.addView(r, p); return r; }
    private TextView label(String t, int sp, int color, int lines) { TextView v = new TextView(this); v.setText(t); v.setTextSize(sp); v.setTextColor(color); v.setMaxLines(lines); v.setEllipsize(android.text.TextUtils.TruncateAt.END); return v; }
    private void key(LinearLayout r, final Pc p, int pic, final String name, String say) { ImageView v = icon(getResources().getDrawable(pic), say); v.setOnClickListener(new View.OnClickListener() { public void onClick(View x) { MainActivity.send(Cards.this, p, "/dev/key/" + name, "That button does not work there"); } }); r.addView(v, new LinearLayout.LayoutParams(dp(52), dp(48))); }
    void fill() { if (box == null) return; extras(); if (song != null) song.setText((Song.live && !Song.playing ? "Paused: " : "") + (Song.title.length() > 0 ? Song.title : "Music is playing")); RemoteViews[] v = { Widgets.clock(this), Widgets.agents(this), Widgets.system(this), Widgets.files(this), Widgets.music(this) }; for (int i = 0; i < 5; i++) { if (i == 0 && box[0].getChildCount() > 0) continue; View n = v[i].apply(this, box[i]); box[i].removeAllViews(); box[i].addView(n); if (i == 0 && over) ((TextView) n.findViewById(R.id.time)).setTextSize(60); if (i == 0) lockButton(); else if (over) leave(n, i); } }
    /** Over the music page the cards must first take this window away, or their screen would open behind it. */
    private void leave(View n, final int card) { n.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { if (card == 4) Over.close(); else open(card == 3 ? new Intent(Cards.this, OpenActivity.class).putExtra("to", "/files") : new Intent(Cards.this, MainActivity.class)); } }); }
    private void lockButton() {
        ImageView v = icon(getResources().getDrawable(R.drawable.ic_lock), "Lock tablet"); v.setOnClickListener(new View.OnClickListener() { public void onClick(View x) { Lock.now(getBaseContext()); } });
        box[0].addView(v, new FrameLayout.LayoutParams(dp(72), dp(72), Gravity.RIGHT | Gravity.CENTER_VERTICAL));
    }
    private View dock() {
        LinearLayout d = line(LinearLayout.HORIZONTAL); d.setBackgroundResource(R.drawable.dock); d.setPadding(dp(8), 0, dp(8), 0); PackageManager m = getPackageManager(); Intent web = m.getLaunchIntentForPackage(Over.browser(this));
        Intent[] go = { web != null ? web : Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER), Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY), new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA), new Intent(AlarmClock.ACTION_SHOW_ALARMS), new Intent(Settings.ACTION_SETTINGS) };
        int[] pic = { R.drawable.ic_web, R.drawable.ic_photos, R.drawable.ic_camera, R.drawable.ic_clock, R.drawable.ic_settings };
        for (int k = 0; k < go.length; k++) { final Intent i = go[k]; ResolveInfo r = m.resolveActivity(i, 0); if (r == null) continue; ImageView v = icon(getResources().getDrawable(pic[k]), r.loadLabel(m)); v.setOnClickListener(new View.OnClickListener() { public void onClick(View x) { open(i); } }); add(d, v, 1); }
        ImageView all = icon(getResources().getDrawable(R.drawable.ic_app), "All apps"); all.setOnClickListener(new View.OnClickListener() { public void onClick(View x) { apps(false); } }); add(d, all, 1); return d;
    }
    private ImageView icon(android.graphics.drawable.Drawable i, CharSequence name) { ImageView v = new ImageView(this); v.setImageDrawable(i); v.setContentDescription(name); v.setScaleType(ImageView.ScaleType.FIT_CENTER); v.setPadding(dp(8), dp(8), dp(8), dp(8)); v.setBackgroundResource(R.drawable.tap); return v; }
    private void open(Intent i) { if (over) Over.close(); try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (RuntimeException e) { Toast.makeText(this, "Could not open it", Toast.LENGTH_SHORT).show(); } }
    /** One matching icon set for the everyday apps (art/ICONS.txt); every other app keeps its own. */
    private static int own(ActivityInfo a) {
        String p = a.packageName; if (p.equals("com.tabdesk")) return R.drawable.ic_app; if (Over.web(p)) return R.drawable.ic_web; if (p.equals("com.android.settings")) return R.drawable.ic_settings;
        if ((a.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) == 0) return 0; return p.contains("gallery") ? R.drawable.ic_photos : p.contains("camera") ? R.drawable.ic_camera : p.contains("clockpackage") || p.contains("deskclock") ? R.drawable.ic_clock
            : p.contains("myfiles") ? R.drawable.ic_files : p.contains("calculator") ? R.drawable.ic_calculator : p.contains(".memo") ? R.drawable.ic_notes : p.contains(".mms") || p.contains("messaging") ? R.drawable.ic_messages : p.equals("com.sec.android.app.music") ? R.drawable.ic_music
            : p.contains("dialer") || a.name.contains("Dialtacts") ? R.drawable.ic_phone : p.contains("contacts") ? R.drawable.ic_contacts : 0; // Samsung's Phone is a screen of the Contacts app
    }
    /** Short grid: the useful apps and anything you installed. Everything else is one tap further. */
    private void apps(final boolean every) {
        final PackageManager m = getPackageManager(); final List<ResolveInfo> l = new ArrayList<ResolveInfo>();
        for (ResolveInfo r : m.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) { boolean ok = every || (r.activityInfo.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) == 0; for (String k : KEEP) ok |= r.activityInfo.packageName.contains(k); if (ok) l.add(r); }
        Collections.sort(l, new ResolveInfo.DisplayNameComparator(m)); final Map<ResolveInfo, Object[]> kept = new HashMap<ResolveInfo, Object[]>(); // name and icon, read once
        ArrayAdapter<ResolveInfo> a = new ArrayAdapter<ResolveInfo>(this, 0, l) { public View getView(int i, View o, ViewGroup g) {
            LinearLayout t = (LinearLayout) o; if (t == null) { t = line(LinearLayout.VERTICAL); t.setGravity(Gravity.CENTER_HORIZONTAL); t.setPadding(dp(4), dp(10), dp(4), dp(10)); t.addView(new ImageView(Cards.this), new LinearLayout.LayoutParams(dp(58), dp(58))); TextView n = label("", 14, 0xFFFFFFFF, 2); n.setGravity(Gravity.CENTER_HORIZONTAL); n.setLines(2); n.setPadding(0, dp(6), 0, 0); t.addView(n, new LinearLayout.LayoutParams(-1, -2)); }
            ResolveInfo r = getItem(i); Object[] v = kept.get(r); if (v == null) { int mine = own(r.activityInfo); kept.put(r, v = new Object[] { r.loadLabel(m), mine != 0 ? getResources().getDrawable(mine) : r.loadIcon(m) }); }
            ((ImageView) t.getChildAt(0)).setImageDrawable((android.graphics.drawable.Drawable) v[1]); ((TextView) t.getChildAt(1)).setText((CharSequence) v[0]); return t; } };
        final Dialog d = new Dialog(this, R.style.Clear); LinearLayout s = line(LinearLayout.VERTICAL), top = line(LinearLayout.HORIZONTAL); s.setBackgroundResource(R.drawable.sheet); s.setPadding(dp(18), dp(16), dp(18), dp(16)); top.setGravity(Gravity.CENTER_VERTICAL); top.setMinimumHeight(dp(48)); top.addView(label("Apps", 22, 0xFFFFFFFF, 1), new LinearLayout.LayoutParams(0, -2, 1));
        Button b = new Button(this); b.setText(every ? "Close" : "Show everything"); b.setTextSize(16); b.setTextColor(0xFFFFFFFF); b.setBackgroundResource(R.drawable.btn); b.setPadding(dp(16), 0, dp(16), 0); b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { d.dismiss(); if (!every) apps(true); } }); top.addView(b, new LinearLayout.LayoutParams(-2, dp(48))); s.addView(top, new LinearLayout.LayoutParams(-1, -2));
        GridView g = new GridView(this); g.setAdapter(a); g.setNumColumns(GridView.AUTO_FIT); g.setColumnWidth(dp(100)); g.setStretchMode(GridView.STRETCH_COLUMN_WIDTH); g.setVerticalSpacing(dp(4)); g.setSelector(R.drawable.tap); g.setCacheColorHint(0); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2, 1); p.topMargin = dp(10); s.addView(g, p);
        g.setOnItemClickListener(new AdapterView.OnItemClickListener() { public void onItemClick(AdapterView<?> x, View v, int i, long id) { ActivityInfo z = l.get(i).activityInfo; d.dismiss(); open(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClassName(z.packageName, z.name)); } });
        g.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() { public boolean onItemLongClick(AdapterView<?> x, View v, int i, long id) { d.dismiss(); open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + l.get(i).activityInfo.packageName))); return true; } });
        d.setContentView(s); d.setCanceledOnTouchOutside(true); if (over) d.getWindow().setType(WindowManager.LayoutParams.TYPE_PHONE);
        android.util.DisplayMetrics z = getResources().getDisplayMetrics(); d.getWindow().setLayout(Math.min(z.widthPixels - dp(24), dp(720)), every ? (int) (z.heightPixels * .85f) : WindowManager.LayoutParams.WRAP_CONTENT); list = d; d.show();
    }
}
}
