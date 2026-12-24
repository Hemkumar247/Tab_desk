package com.tabdesk;
import android.app.*;
import android.content.*;
import android.graphics.Typeface;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.io.IOException;
import java.util.*;
import org.json.*;
public class MainActivity extends Activity {
    private final Map<Pc, LinearLayout> boxes = new HashMap<Pc, LinearLayout>(); private Button focus; private TextView self; private final Handler ui = new Handler(); private int beat; private volatile boolean asking;
    private final Runnable tick = new Runnable() { public void run() {
        ui.postDelayed(this, 1000); long left = FocusDone.end(MainActivity.this) - System.currentTimeMillis(); if (focus != null) focus.setText(left > 0 ? String.format("Stop  %d:%02d", left / 60000, left / 1000 % 60) : "Focus " + FocusDone.MINUTES + " min");
        if (beat++ % 3 != 0 || asking) return; asking = true; tablet();
        new Thread(new Runnable() { public void run() { for (Pc p : Pc.all) if (p.online) LinkService.fetch(p); asking = false; runOnUiThread(new Runnable() { public void run() { for (Map.Entry<Pc, LinearLayout> e : boxes.entrySet()) bars(e.getKey(), e.getValue()); } }); } }).start();
    } };
    private void tablet() {
        ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo(); ((ActivityManager) getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(m); Intent b = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED)); boolean plugged = b != null && b.getIntExtra("plugged", 0) != 0;
        if (self != null && b != null) self.setText("This tablet: battery " + b.getIntExtra("level", 0) + "%" + (plugged ? " (plugged in)" : "") + ", memory " + (100 - 100 * m.availMem / Math.max(1, m.totalMem)) + "% used");
        if (plugged && stay()) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    private boolean stay() { return getSharedPreferences("focus", 0).getBoolean("stay", false); }
    private void bars(Pc p, LinearLayout box) {
        JSONArray a = p.sys == null ? null : p.sys.optJSONArray("bars"); if (!p.online || a == null) { box.setVisibility(View.GONE); return; } box.setVisibility(View.VISIBLE);
        while (box.getChildCount() < a.length() + 1) { LinearLayout r = new LinearLayout(this); r.setGravity(Gravity.CENTER_VERTICAL); if (box.getChildCount() == 0) { text(r, "", 15, 0xFFD6DCE8, false); box.addView(r); continue; }
            text(r, "", 16, 0xFFFFFFFF, false).setWidth(dp(140)); ProgressBar b = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal); b.setProgressDrawable(getResources().getDrawable(R.drawable.meter)); r.addView(b, new LinearLayout.LayoutParams(0, dp(10), 1)); r.setPadding(0, dp(4), 0, dp(4)); box.addView(r, box.getChildCount() - 1); }
        for (int i = 0; i < a.length(); i++) { JSONArray v = a.optJSONArray(i); LinearLayout r = (LinearLayout) box.getChildAt(i); ((TextView) r.getChildAt(0)).setText(v.optString(0) + " " + v.optInt(1) + "%"); ((ProgressBar) r.getChildAt(1)).setProgress(v.optInt(1)); }
        ((TextView) ((LinearLayout) box.getChildAt(a.length())).getChildAt(0)).setText(p.sys.optString("net") + "\n" + p.sys.optString("top"));
    }
    private void key(LinearLayout r, final Pc p, String label, final String name) { button(r, label, R.drawable.btn, new View.OnClickListener() { public void onClick(View v) { new Thread(new Runnable() { public void run() { try { if (!Net.call(p, "POST", "/dev/key/" + name, 8000).optBoolean("ok")) toast("That button does not work on " + p.name); } catch (IOException e) { toast(p.name + " is not reachable"); } } }).start(); } }).setTextSize(14); }
    private LinearLayout list; private final Set<String> sent = new HashSet<String>();
    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + .5f); }
    protected void onCreate(Bundle b) {
        super.onCreate(b); getWindow().setBackgroundDrawable(new Wall(this)); Pc.load(this); LinkService.start(this);
        ScrollView s = new ScrollView(this); list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL); list.setPadding(dp(14), dp(14), dp(14), dp(14)); s.addView(list); setContentView(s);
    }
    protected void onResume() { super.onResume(); LinkService.screen = new Runnable() { public void run() { draw(); } }; beat = 0; draw(); ui.removeCallbacks(tick); ui.post(tick); }
    protected void onPause() { super.onPause(); LinkService.screen = null; ui.removeCallbacks(tick); }
    private TextView text(ViewGroup to, String t, int sp, int color, boolean bold) { TextView v = new TextView(this); v.setText(t); v.setTextSize(sp); v.setTextColor(color); if (bold) v.setTypeface(Typeface.DEFAULT_BOLD); to.addView(v); return v; }
    private LinearLayout card() { LinearLayout c = new LinearLayout(this); c.setOrientation(LinearLayout.VERTICAL); c.setBackgroundResource(R.drawable.card); c.setPadding(dp(18), dp(16), dp(18), dp(16)); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.bottomMargin = dp(12); list.addView(c, p); return c; }
    private Button button(ViewGroup to, String t, int bg, View.OnClickListener l) { Button b = new Button(this); b.setText(t); b.setTextSize(18); b.setTextColor(0xFFFFFFFF); b.setBackgroundResource(bg); b.setOnClickListener(l); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(60), 1); p.setMargins(dp(4), dp(10), dp(4), 0); to.addView(b, p); return b; }
    private LinearLayout row(ViewGroup to) { LinearLayout r = new LinearLayout(this); to.addView(r, new LinearLayout.LayoutParams(-1, -2)); return r; }
    private void draw() {
        list.removeAllViews(); boxes.clear(); final int white = 0xFFFFFFFF, soft = 0xFFD6DCE8; int shown = 0;
        for (final Pc p : Pc.all) for (int i = 0; i < p.pending.length(); i++) {
            final JSONObject q = p.pending.optJSONObject(i); final String id = q.optString("id"); if (sent.contains(id)) continue; shown++;
            LinearLayout c = card(); text(c, q.optString("app") + " asks: " + q.optString("tool"), 22, white, true); text(c, p.name + "   " + q.optString("cwd"), 16, soft, false);
            if (q.optJSONArray("ask") != null) { quiz(c, p, id, q.optJSONArray("ask")); continue; }
            TextView d = text(c, q.optString("detail"), 18, white, false); d.setTypeface(Typeface.MONOSPACE); d.setBackgroundResource(R.drawable.row); d.setPadding(dp(14), dp(12), dp(14), dp(12)); ((LinearLayout.LayoutParams) d.getLayoutParams()).topMargin = dp(10);
            LinearLayout r = row(c); button(r, "Deny", R.drawable.no, new View.OnClickListener() { public void onClick(View v) { decide(p, id, "deny"); } }); button(r, "Allow", R.drawable.go, new View.OnClickListener() { public void onClick(View v) { decide(p, id, "allow"); } });
        }
        for (final Pc p : Pc.all) if (p.online && p.state.optInt("app") > version()) { LinearLayout c = card(); text(c, "New version of TabDesk", 18, white, true); button(row(c), "Update", R.drawable.go, new View.OnClickListener() { public void onClick(View v) { update(p); } }); break; }
        if (shown == 0) { LinearLayout c = card(); text(c, Pc.all.isEmpty() ? "Add your first computer" : "All clear", 22, white, true); text(c, Pc.all.isEmpty() ? "Start TabDesk on it, then tap Add computer." : "Requests from Claude Code and OpenCode appear here.", 16, soft, false); }
        for (final Pc p : Pc.all) {
            LinearLayout c = card(); text(c, p.name, 18, white, true); text(c, p.unpaired ? "Needs pairing again" : p.online ? "Connected" : "Not reachable", 16, soft, false);
            for (int i = p.events.length() - 1; i >= 0 && i >= p.events.length() - 3; i--) { JSONObject e = p.events.optJSONObject(i); text(c, Widgets.head(e) + ". " + Widgets.plain(e.optString("text")), 16, white, false).setMaxLines(3); }
            LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(0, dp(8), 0, 0); c.addView(box, new LinearLayout.LayoutParams(-1, -2)); boxes.put(p, box); bars(p, box);
            if (p.online) { LinearLayout k = row(c); key(k, p, "Prev", "prev"); key(k, p, "Play", "play"); key(k, p, "Next", "next"); key(k, p, "Vol -", "down"); key(k, p, "Vol +", "up"); key(k, p, "Lock", "lock"); JSONObject n = p.state.optJSONObject("now"); if (n != null) text(c, (n.optBoolean("playing") ? "Playing: " : "Paused: ") + n.optString("title") + (n.optString("artist").isEmpty() ? "" : ", " + n.optString("artist")), 16, soft, false); shortcuts(this, c, p); }
            LinearLayout r = row(c); button(r, "Files", R.drawable.btn, new View.OnClickListener() { public void onClick(View v) { files(p); } });
            button(r, "Remove", R.drawable.btn, new View.OnClickListener() { public void onClick(View v) { new AlertDialog.Builder(MainActivity.this).setMessage("Remove " + p.name + " from this tablet?").setNegativeButton("Cancel", null).setPositiveButton("Remove", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { Pc.all.remove(p); Pc.save(MainActivity.this); Widgets.update(MainActivity.this); draw(); } }).show(); } });
        }
        LinearLayout r = row(list); button(r, "Music", R.drawable.btn, new View.OnClickListener() { public void onClick(View v) { startActivity(new Intent(MainActivity.this, OpenActivity.class).putExtra("to", "music")); } });
        focus = button(r, "Focus", R.drawable.btn, new View.OnClickListener() { public void onClick(View v) { FocusDone.set(MainActivity.this, FocusDone.end(MainActivity.this) <= System.currentTimeMillis()); } });
        r = row(list); button(r, "Add computer", R.drawable.go, new View.OnClickListener() { public void onClick(View v) { add(); } });
        button(r, "Stay on: " + (stay() ? "yes" : "no"), R.drawable.btn, new View.OnClickListener() { public void onClick(View v) { getSharedPreferences("focus", 0).edit().putBoolean("stay", !stay()).commit(); ((Button) v).setText("Stay on: " + (stay() ? "yes" : "no")); tablet(); if (stay()) toast("The screen stays on here while the tablet is plugged in"); } });
        r = row(list); toggle(r, "Wake when moved", "move", null); toggle(r, "Floating button", "float", new Runnable() { public void run() { LinkService.settings(); } });
        self = text(list, "", 14, soft, false); self.setPadding(dp(6), dp(14), 0, 0); tablet();
    }
    private void toggle(LinearLayout r, final String t, final String k, final Runnable then) {
        final SharedPreferences s = getSharedPreferences("focus", 0); button(r, t + ": " + (s.getBoolean(k, true) ? "yes" : "no"), R.drawable.btn, new View.OnClickListener() { public void onClick(View v) { boolean y = !s.getBoolean(k, true); s.edit().putBoolean(k, y).commit(); ((Button) v).setText(t + ": " + (y ? "yes" : "no")); if (then != null) then.run(); } }).setTextSize(16);
    }
    private int version() { try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionCode; } catch (android.content.pm.PackageManager.NameNotFoundException e) { return 0; } }
    private void update(final Pc p) { toast("Getting it..."); new Thread(new Runnable() { public void run() { try { startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(android.net.Uri.fromFile(Net.update(MainActivity.this, p)), "application/vnd.android.package-archive")); } catch (IOException e) { toast("Could not update: " + e.getMessage()); } } }).start(); }
    /** Three buttons to a row; each runs a command that was set up on that computer. */
    static void shortcuts(final Context x, LinearLayout to, final Pc p) {
        JSONArray a = p.state.optJSONArray("shortcuts"); if (a == null) return; LinearLayout r = null; float d = x.getResources().getDisplayMetrics().density; String busy = p.state.optString("running");
        for (int i = 0; i < a.length(); i++) {
            if (i % 3 == 0) { r = new LinearLayout(x); to.addView(r, new LinearLayout.LayoutParams(-1, -2)); } final JSONObject s = a.optJSONObject(i); final boolean on = busy.contains(s.optString("id"));
            Button b = new Button(x); b.setText(s.optString("name") + (on ? "..." : "")); b.setSingleLine(); b.setEllipsize(android.text.TextUtils.TruncateAt.END); b.setTextSize(16); b.setTextColor(0xFFFFFFFF); b.setEnabled(!on); b.setBackgroundResource(R.drawable.btn); b.setPadding((int) (10 * d), 0, (int) (10 * d), 0); LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, (int) (54 * d), 1); int m = (int) (4 * d); l.setMargins(m, m, m, m); r.addView(b, l);
            b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { send(x, p, "/dev/run/" + s.optString("id"), "It is already running"); } });
        }
        if (r != null) while (r.getChildCount() < 3 && a.length() > 3) r.addView(new View(x), new LinearLayout.LayoutParams(0, 1, 1));
    }
    static void send(final Context x, final Pc p, final String path, final String no) { new Thread(new Runnable() { public void run() { String t = null; try { if (!Net.call(p, "POST", path, 8000).optBoolean("ok")) t = no; } catch (IOException e) { t = p.name + " is not reachable"; } final String m = t; if (m != null) new Handler(Looper.getMainLooper()).post(new Runnable() { public void run() { Toast.makeText(x, m, Toast.LENGTH_LONG).show(); } }); } }).start(); }
    private final Map<String, List<Set<Integer>>> picks = new HashMap<String, List<Set<Integer>>>();
    /** Claude's questions. One question with one answer is sent on the first tap. */
    private void quiz(LinearLayout c, final Pc p, final String id, final JSONArray a) {
        final boolean one = a.length() == 1 && !a.optJSONObject(0).optBoolean("many"); if (!picks.containsKey(id)) { List<Set<Integer>> n = new ArrayList<Set<Integer>>(); for (int i = 0; i < a.length(); i++) n.add(new TreeSet<Integer>()); picks.put(id, n); } final List<Set<Integer>> mine = picks.get(id);
        for (int i = 0; i < a.length(); i++) {
            JSONObject q = a.optJSONObject(i); final boolean many = q.optBoolean("many"); text(c, q.optString("q") + (many ? "  (choose any)" : ""), 19, 0xFFFFFFFF, false).setPadding(0, dp(10), 0, dp(4)); final Set<Integer> set = mine.get(i); final JSONArray o = q.optJSONArray("options"); final List<Button> all = new ArrayList<Button>();
            for (int k = 0; k < o.length(); k++) {
                final int n = k; JSONArray v = o.optJSONArray(k); final Button b = new Button(this); b.setText(v.optString(1).isEmpty() ? v.optString(0) : android.text.Html.fromHtml("<b>" + android.text.TextUtils.htmlEncode(v.optString(0)) + "</b><br><small>" + android.text.TextUtils.htmlEncode(v.optString(1)) + "</small>")); b.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL); b.setPadding(dp(16), dp(10), dp(16), dp(10)); b.setTextSize(18); b.setTextColor(0xFFFFFFFF); b.setMinHeight(dp(56)); b.setBackgroundResource(set.contains(k) ? R.drawable.go : R.drawable.btn); all.add(b);
                LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2); l.setMargins(0, dp(4), 0, dp(4)); c.addView(b, l);
                b.setOnClickListener(new View.OnClickListener() { public void onClick(View x) { if (one) { reply(p, id, "" + n); return; } if (!many) { set.clear(); set.add(n); } else if (!set.remove(n)) set.add(n); for (int z = 0; z < all.size(); z++) { all.get(z).setBackgroundResource(set.contains(z) ? R.drawable.go : R.drawable.btn); all.get(z).setPadding(dp(16), dp(10), dp(16), dp(10)); } } });
            }
        }
        LinearLayout r = row(c); button(r, "Answer on the computer", R.drawable.btn, new View.OnClickListener() { public void onClick(View v) { reply(p, id, "skip"); } }).setTextSize(16);
        if (!one) button(r, "Send", R.drawable.go, new View.OnClickListener() { public void onClick(View v) { StringBuilder s = new StringBuilder(); for (Set<Integer> g : mine) { if (g.isEmpty()) { toast("Choose an answer for each question"); return; } if (s.length() > 0) s.append('-'); s.append(android.text.TextUtils.join(".", g)); } reply(p, id, s.toString()); } });
    }
    private void reply(Pc p, String id, String v) { sent.add(id); draw(); send(this, p, "/dev/answer/" + id + "/" + v, "Already answered on the computer"); }
    private void toast(final String t) { runOnUiThread(new Runnable() { public void run() { Toast.makeText(MainActivity.this, t, Toast.LENGTH_LONG).show(); } }); }
    private void files(final Pc p) { new Thread(new Runnable() { public void run() { try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("http://" + p.host + ":" + p.port + Net.call(p, "GET", "/dev/open?to=/files", 8000).optString("path"))).setPackage(Over.browser(MainActivity.this)).putExtra("com.android.browser.application_id", getPackageName())); } catch (IOException e) { toast(p.name + " is not reachable"); } catch (ActivityNotFoundException e) { toast("No browser found"); } } }).start(); }
    private void decide(final Pc p, final String id, final String a) {
        sent.add(id); draw(); new Thread(new Runnable() { public void run() {
            try { if (!Net.call(p, "POST", "/dev/decide/" + id + "/" + a, 8000).optBoolean("ok")) toast("Already answered on the computer"); }
            catch (IOException e) { toast("Not sent: " + p.name + " is not reachable"); runOnUiThread(new Runnable() { public void run() { sent.remove(id); draw(); } }); } } }).start();
    }
    private void add() {
        toast("Looking for computers..."); new Thread(new Runnable() { public void run() {
            final List<JSONObject> f = new ArrayList<JSONObject>(Net.discover(MainActivity.this).values());
            runOnUiThread(new Runnable() { public void run() { if (isFinishing()) return; String[] n = new String[f.size() + 1]; for (int i = 0; i < f.size(); i++) n[i] = f.get(i).optString("pc") + "  (" + f.get(i).optString("host") + ")"; n[f.size()] = "Type an address";
                new AlertDialog.Builder(MainActivity.this).setTitle(f.isEmpty() ? "No computer found" : "Choose a computer").setItems(n, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int i) {
                    if (i < f.size()) join(f.get(i).optString("host"), f.get(i).optInt("port", 8765)); else ask("Address, such as 192.168.1.20", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI, new Got() { public void got(String t) { join(t.trim(), 8765); } }); } }).show(); } });
        } }).start();
    }
    private void added(final Pc p) { runOnUiThread(new Runnable() { public void run() { for (Pc o : Pc.all) if (o.uid.equals(p.uid)) Pc.all.remove(o); Pc.all.add(p); Pc.save(MainActivity.this); LinkService.start(MainActivity.this); draw(); } }); toast("Added " + p.name); }
    /** Shows a number and waits for the click on Allow at the computer. */
    private void join(final String host, final int port) {
        final boolean[] stop = { false }; final AlertDialog d = new AlertDialog.Builder(this).setTitle("Now click Allow on the computer").setMessage("Asking...").setNegativeButton("Cancel", null).setNeutralButton("Use the PIN", new DialogInterface.OnClickListener() { public void onClick(DialogInterface x, int w) { pin(host, port); } }).create();
        d.setOnDismissListener(new DialogInterface.OnDismissListener() { public void onDismiss(DialogInterface x) { stop[0] = true; } }); d.show();
        new Thread(new Runnable() { public void run() {
            String secret = Net.secret(), say = null; long end = System.currentTimeMillis() + 115000;
            try { while (!stop[0] && say == null) { Object r = Net.ask(host, port, secret); if (r instanceof Pc) { added((Pc) r); break; } final String n = (String) r; runOnUiThread(new Runnable() { public void run() { d.setMessage("A page opened there. It must show this number:\n\n" + n); ((TextView) d.findViewById(android.R.id.message)).setTextSize(24); } }); if (System.currentTimeMillis() > end) say = "Nobody clicked Allow"; Thread.sleep(1200); } }
            catch (Net.Status e) { say = e.code == 403 ? "Refused on the computer" : e.code == 429 ? "That computer is busy with another device" : "That computer needs a newer TabDesk. Use the PIN."; } catch (IOException e) { say = "Could not reach that computer"; } catch (InterruptedException e) { }
            if (say != null) toast(say); runOnUiThread(new Runnable() { public void run() { if (d.isShowing()) d.dismiss(); } });
        } }).start();
    }
    private interface Got { void got(String t); }
    private void ask(String title, int type, final Got g) { final EditText e = new EditText(this); e.setInputType(type); e.setTextSize(24); new AlertDialog.Builder(this).setTitle(title).setView(e).setNegativeButton("Cancel", null).setPositiveButton("OK", new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int w) { g.got(e.getText().toString()); } }).show(); }
    private void pin(final String host, final int port) { ask("PIN of that computer", InputType.TYPE_CLASS_NUMBER, new Got() { public void got(final String t) { new Thread(new Runnable() { public void run() {
        try { added(Net.pair(host, port, t)); }
        catch (Net.Status e) { toast(e.code == 403 ? "Wrong PIN" : e.code == 429 ? "Too many tries. Wait a minute." : "Could not pair (" + e.code + ")"); } catch (IOException e) { toast("Could not reach that computer"); } } }).start(); } }); }
}
