package com.tabdesk;
import android.app.ActivityManager;
import android.content.*;
import android.graphics.PixelFormat;
import android.media.AudioManager;
import android.os.*;
import android.util.Log;
import android.view.*;
import android.widget.FrameLayout;
/** The home screen drawn on top of Chrome, so its music page stays visible and keeps playing. Used only while music plays there. */
final class Over {
    static volatile boolean music; // YouTube Music was opened from TabDesk
    private static final Handler UI = new Handler(Looper.getMainLooper()); private static final AudioManager.OnAudioFocusChangeListener NONE = new AudioManager.OnAudioFocusChangeListener() { public void onAudioFocusChange(int f) { } };
    private static HomeActivity.Cards on; private static FrameLayout view; private static WindowManager.LayoutParams at; private static Context c; private static int quiet, turned;
    private static AudioManager audio(Context x) { return (AudioManager) x.getSystemService(Context.AUDIO_SERVICE); }
    static boolean sound(Context x) { return audio(x).isMusicActive(); }
    private static final String[] WEB = { "com.brave.browser", "com.android.chrome" }; // the first one installed is used
    static boolean web(String p) { return WEB[0].equals(p) || WEB[1].equals(p); }
    static String browser(Context x) { for (String p : WEB) if (x.getPackageManager().getLaunchIntentForPackage(p) != null) return p; return WEB[1]; }
    /** A song is open in the browser in front, playing or paused: it can be paused and started again from anywhere, so nothing here goes away on a pause. */
    static boolean ready(Context x) { return music && (Song.live || sound(x)) && chrome(x); }
    static boolean chrome(Context x) { java.util.List<ActivityManager.RunningTaskInfo> t = ((ActivityManager) x.getSystemService(Context.ACTIVITY_SERVICE)).getRunningTasks(1); return !t.isEmpty() && web(t.get(0).topActivity.getPackageName()); }
    /** True when home is now shown over the playing music; false means: open the normal home screen. */
    static boolean show(Context x) {
        if (on != null) return true; if (!ready(x)) return false;
        c = x; view = new FrameLayout(x); view.setBackground(new Wall(x)); on = new HomeActivity.Cards(x, view, true); on.build(); on.fill(); quiet = 0; turned = x.getResources().getConfiguration().orientation;
        at = new WindowManager.LayoutParams(-1, -1, WindowManager.LayoutParams.TYPE_PHONE, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON, PixelFormat.OPAQUE);
        ((WindowManager) x.getSystemService(Context.WINDOW_SERVICE)).addView(view, at); HomeActivity.shown = on; UI.postDelayed(watch, 700); Log.i("TabDesk", "home over music"); return true;
    }
    static void close() {
        if (on == null) return; UI.removeCallbacks(watch); on.dismiss(); if (HomeActivity.shown == on) HomeActivity.shown = null; on = null; ((WindowManager) c.getSystemService(Context.WINDOW_SERVICE)).removeView(view); view = null; Log.i("TabDesk", "left home over music");
    }
    /** Another screen came up (an alarm, a tapped notification): get out of its way. A minute after the music ends the screen may turn off again. */
    private static final Runnable watch = new Runnable() { public void run() {
        if (on == null) return; if (!chrome(c)) { close(); return; } UI.postDelayed(this, 700);
        int o = c.getResources().getConfiguration().orientation; if (o != turned) { turned = o; on.build(); on.fill(); }
        boolean was = quiet < 85; quiet = audio(c).isMusicActive() ? 0 : quiet + 1; if (was != quiet < 85) { at.flags ^= WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON; ((WindowManager) c.getSystemService(Context.WINDOW_SERVICE)).updateViewLayout(view, at); }
    } };
    /** Taking the sound for good makes Chrome pause; it does not start again by itself. */
    private static void hush(Context x) { AudioManager a = audio(x); if (music && a.isMusicActive()) { a.requestAudioFocus(NONE, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN); a.abandonAudioFocus(NONE); Log.i("TabDesk", "music stopped"); } }
    /** "Stop music", and also what happens when the screen turns off. */
    static void stop(Context x) { hush(x); if (on != null) { x.startActivity(new Intent(x, HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); close(); } }
}
