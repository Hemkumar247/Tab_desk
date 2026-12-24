package com.tabdesk;
import android.app.*;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.text.format.DateFormat;
import android.util.Log;
import android.view.*;
import android.widget.*;
import java.util.*;
/** A dim clock over everything. Chrome's page stays visible underneath, so its music plays on; really locking would stop it. */
public class Dim {
    /** The notification's tap. */
    public static class Now extends BroadcastReceiver { public void onReceive(Context x, Intent i) { x.sendBroadcast(new Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS)); start(x.getApplicationContext()); } }
    private static final Handler UI = new Handler(Looper.getMainLooper()); private static final int GREY = 0xFF9AA5A1, FAINT = 0xFF66706C, WHITE = 0xFFECF2EF;
    private static Context c; private static FrameLayout view; private static LinearLayout body, box; private static TextView clock, info, title, text, hint; private static WindowManager.LayoutParams at;
    private static int quiet, minute; private static long asked; private static boolean leaving, request; private static final float DARK = .03f; private static ImageView cover, toggle; private static TextView song, singer; private static LinearLayout player; // asked: when the notice came, 0 = no notice
    static boolean on() { return view != null; }
    private static int dp(int v) { return (int) (v * c.getResources().getDisplayMetrics().density + .5f); }
    private static WindowManager wm() { return (WindowManager) c.getSystemService(Context.WINDOW_SERVICE); }

    // ---- the notification: offered only while music plays ----
    private static Context looker; private static String noted; private static int silent; // what the notice says now; null at first, so one left by an earlier run is cleared
    /** Looks every 3 seconds, and only while the screen is on and music was opened from TabDesk. */
    static void look(Context x) { looker = x; UI.removeCallbacks(look); UI.post(look); }
    private static final Runnable look = new Runnable() { public void run() {
        if (looker == null) return; if (!Over.music || !((PowerManager) looker.getSystemService(Context.POWER_SERVICE)).isScreenOn()) { note(false); return; }
        UI.postDelayed(this, 3000); boolean p = Over.ready(looker); silent = p ? 0 : silent + 1; if (p) note(true); else if (silent > 1) note(false); // one miss can be the gap between two songs
    } };
    /** The song changed, paused, went on or ended, wherever that was done: say so at once. */
    static void sync(final Context x) { UI.post(new Runnable() { public void run() { if (looker == null) looker = x; if (Over.ready(looker)) { silent = 0; note(true); } else if (!Song.live) note(false); } }); }
    private static void note(boolean yes) {
        boolean paused = Song.live && !Song.playing; String head = Song.title.length() > 0 ? Song.title : "Music is playing", say = !yes ? "" : head + paused; if (say.equals(noted)) return; noted = say; NotificationManager m = (NotificationManager) looker.getSystemService(Context.NOTIFICATION_SERVICE); if (!yes) { m.cancel(4); return; }
        m.notify(4, new Notification.Builder(looker).setSmallIcon(R.drawable.ic_note).setContentTitle(head).setContentText(paused ? "Paused. Tap to dim the screen" : "Playing. Tap to dim the screen and keep it playing").setOngoing(true).setWhen(0).setShowWhen(false).setContentIntent(PendingIntent.getBroadcast(looker, 8, new Intent(looker, Now.class), PendingIntent.FLAG_UPDATE_CURRENT)).build()); Log.i("TabDesk", "music notice: " + (paused ? "paused" : "playing"));
    }
    /** The screen went off, or the service stops. */
    static void end() { close(); UI.removeCallbacks(look); if (looker != null) note(false); }

    // ---- the dim screen ----
    private static TextView line(ViewGroup to, int sp, int color, String font) { TextView v = new TextView(c); v.setTextSize(sp); v.setTextColor(color); v.setGravity(Gravity.CENTER); v.setTypeface(Typeface.create(font, Typeface.NORMAL)); to.addView(v, new LinearLayout.LayoutParams(-1, -2)); return v; }
    static void start(Context x) {
        if (view != null) return; if (!Over.ready(x)) { Toast.makeText(x, "Play something in YouTube Music first", Toast.LENGTH_LONG).show(); return; }
        c = x; quiet = 0; minute = -1; asked = 0; leaving = false; view = new FrameLayout(x); view.setBackgroundColor(0xFF000000);
        body = new LinearLayout(x); body.setOrientation(LinearLayout.VERTICAL); body.setPadding(dp(32), 0, dp(32), 0); view.addView(body, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        clock = line(body, 104, GREY, "sans-serif-thin"); info = line(body, 19, GREY, "sans-serif-light"); info.setLineSpacing(0, 1.35f);
        player = new LinearLayout(x); player.setOrientation(LinearLayout.VERTICAL); player.setGravity(Gravity.CENTER_HORIZONTAL); LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(-1, -2); pl.topMargin = dp(26); body.addView(player, pl);
        boolean wide = x.getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE; int side = dp(wide ? 120 : 230); cover = new ImageView(x); cover.setScaleType(ImageView.ScaleType.CENTER_CROP); cover.setAlpha(.8f); player.addView(cover, new LinearLayout.LayoutParams(side, side));
        song = line(player, 21, 0xFFC4CCC9, "sans-serif"); song.setSingleLine(); song.setEllipsize(android.text.TextUtils.TruncateAt.END); song.setPadding(0, dp(14), 0, 0); singer = line(player, 16, GREY, "sans-serif"); singer.setSingleLine(); singer.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout keys = new LinearLayout(x); keys.setGravity(Gravity.CENTER); player.addView(keys, new LinearLayout.LayoutParams(-1, -2)); key(keys, R.drawable.ic_prev, -1, "Previous"); toggle = key(keys, R.drawable.ic_pause, 0, "Play or pause"); key(keys, R.drawable.ic_next, 1, "Next");
        box = new LinearLayout(x); box.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { if (leaving || SystemClock.elapsedRealtime() < asked + 600) return; c.startActivity(new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); Over.close(); leave(); } }); // a finger that was already coming down did not mean the notice
         box.setOrientation(LinearLayout.VERTICAL); box.setBackgroundResource(R.drawable.card_hot); box.setPadding(dp(20), dp(16), dp(20), dp(16)); box.setVisibility(View.GONE); LinearLayout.LayoutParams b = new LinearLayout.LayoutParams(-1, -2); b.topMargin = dp(24); body.addView(box, b);
        title = line(box, 23, WHITE, "sans-serif"); text = line(box, 18, WHITE, "sans-serif"); text.setMaxLines(4); text.setEllipsize(android.text.TextUtils.TruncateAt.END);
        Button later = new Button(x); later.setText("Not now"); later.setTextSize(17); later.setTextColor(0xFFFFFFFF); later.setBackgroundResource(R.drawable.btn); later.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { if (!leaving) calm(); } }); LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, dp(54)); l.topMargin = dp(14); box.addView(later, l);
        hint = line(body, 16, FAINT, "sans-serif"); hint.setPadding(0, dp(28), 0, 0); hint.setText("Double tap to go back"); view.setOnTouchListener(touch);
        at = new WindowManager.LayoutParams(-1, -1, WindowManager.LayoutParams.TYPE_SYSTEM_ERROR, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON, PixelFormat.OPAQUE); // the one window kind that covers the status bar and still takes touches
        at.gravity = Gravity.TOP | Gravity.LEFT; at.screenBrightness = DARK; at.buttonBrightness = 0f; draw(); wm().addView(view, at); LinkService.settings(); UI.postDelayed(watch, 1000); Log.i("TabDesk", "dim screen");
    }
    static void close() {
        if (view == null) return; UI.removeCallbacks(watch); UI.removeCallbacks(gone); UI.removeCallbacks(faint); UI.removeCallbacks(dark); wm().removeView(view); view = null; LinkService.settings(); Log.i("TabDesk", "left dim screen");
    }
    private static final Runnable gone = new Runnable() { public void run() { close(); } };
    private static void light(float v) { at.screenBrightness = v; at.buttonBrightness = v < 0 ? -1f : 0f; wm().updateViewLayout(view, at); }
    /** Lights up at once but stays a moment, so a double tap cannot reach what is underneath. */
    private static void leave() { if (leaving) return; leaving = true; light(-1f); UI.postDelayed(gone, 350); }
    /** Any touch lifts the light a little, so the song buttons can be seen; two quick taps leave. */
    private static final View.OnTouchListener touch = new View.OnTouchListener() {
        float x, y, lx, ly; long last;
        public boolean onTouch(View v, MotionEvent e) {
            int a = e.getActionMasked(); if (a == MotionEvent.ACTION_DOWN) { x = e.getRawX(); y = e.getRawY(); glow(); }
            else if (a == MotionEvent.ACTION_UP && !leaving && Math.hypot(e.getRawX() - x, e.getRawY() - y) < dp(28)) {
                if (e.getEventTime() - last < 450 && Math.hypot(x - lx, y - ly) < dp(90)) leave(); else { last = e.getEventTime(); lx = x; ly = y; }
            }
            return true;
        }
    };
    private static void glow() { if (leaving || asked != 0) return; if (at.screenBrightness != .2f) light(.2f); UI.removeCallbacks(dark); UI.postDelayed(dark, 6000); }
    private static final Runnable dark = new Runnable() { public void run() { if (view != null && !leaving && asked == 0) light(DARK); } };
    private static ImageView key(LinearLayout r, int pic, final int which, String say) {
        ImageView v = new ImageView(c); v.setImageResource(pic); v.setAlpha(.7f); v.setContentDescription(say); v.setPadding(dp(20), dp(18), dp(20), dp(18)); v.setOnClickListener(new View.OnClickListener() { public void onClick(View b) { if (leaving) return; glow(); Song.press(c, which); } }); r.addView(v, new LinearLayout.LayoutParams(dp(84), dp(72))); return v;
    }
    private static void song() {
        boolean on = Song.title.length() > 0; song.setText(on ? Song.title : "Music"); singer.setText(Song.artist); singer.setVisibility(Song.artist.length() > 0 ? View.VISIBLE : View.GONE); cover.setVisibility(Song.cover != null ? View.VISIBLE : View.GONE); cover.setImageBitmap(Song.cover); toggle.setImageResource(!on || Song.playing ? R.drawable.ic_pause : R.drawable.ic_play);
    }
    /** Once a minute, and when a computer says something new. The whole picture moves a little each minute. */
    private static void draw() {
        song(); Date now = new Date(); minute = now.getMinutes(); clock.setText(DateFormat.format(DateFormat.is24HourFormat(c) ? "HH:mm" : "h:mm", now)); body.setTranslationX((minute % 5 - 2) * dp(5)); body.setTranslationY((minute / 5 % 5 - 2) * dp(7));
        StringBuilder s = new StringBuilder(DateFormat.format("EEEE, d MMMM", now)); Intent b = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED)); if (b != null) s.append("\nBattery ").append(b.getIntExtra("level", 0)).append('%').append(power(b));
        for (Pc p : Pc.all) { String d = p.online ? HomeActivity.Cards.today(c, p, 1) : ""; if (d.length() > 0) { s.append('\n').append(d); break; } }
        int n = Pc.waiting(); if (n > 0) s.append('\n').append(n).append(n == 1 ? " request waiting" : " requests waiting"); info.setText(s);
    }
    private static final Runnable watch = new Runnable() { public void run() {
        if (view == null) return; if (!Over.chrome(c)) { close(); return; } UI.postDelayed(this, 1000); if (new Date().getMinutes() != minute) draw();
        boolean was = quiet < 60; quiet = Over.sound(c) ? 0 : quiet + 1; if (was != quiet < 60) { at.flags ^= WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON; wm().updateViewLayout(view, at); }
    } };

    // ---- something needs you ----
    /** Any thread. */
    static void refresh() { UI.post(new Runnable() { public void run() { if (view == null) return; draw(); if (asked != 0 && request && Pc.waiting() == 0) calm(); } }); }
    static void notice(final String head, final String line, final boolean ask) { UI.post(new Runnable() { public void run() {
        if (view == null || leaving) return; request = ask; asked = SystemClock.elapsedRealtime(); title.setText(head); text.setText(line); box.setVisibility(View.VISIBLE); hint.setText("Tap the message to open it. The music will pause."); hint.setTextColor(WHITE); light(.7f); UI.removeCallbacks(faint); UI.postDelayed(faint, 30000);
    } }); }
    /** Dims again after half a minute. A request stays on the screen; a finished alert does not. */
    private static final Runnable faint = new Runnable() { public void run() { if (view == null || leaving) return; if (request) light(DARK); else calm(); } };
    private static void calm() { asked = 0; UI.removeCallbacks(faint); box.setVisibility(View.GONE); hint.setText("Double tap to go back"); hint.setTextColor(FAINT); light(DARK); }
    /** Being plugged in is not the same as charging: a computer's USB port may give less than the tablet uses. */
    static String power(Intent b) { int s = b.getIntExtra("status", 0); return b.getIntExtra("plugged", 0) == 0 ? "" : s == BatteryManager.BATTERY_STATUS_FULL ? ", full" : s == BatteryManager.BATTERY_STATUS_CHARGING ? ", charging" : ", plugged in but not charging"; }
}
