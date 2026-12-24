package com.tabdesk;
import android.app.*;
import android.content.*;
import android.graphics.Bitmap;
import android.media.AudioManager;
import android.os.*;
import android.service.notification.*;
import android.util.Log;
import android.view.KeyEvent;
/** The song Chrome is playing: cover, title and buttons, taken from Chrome's own notification. Every other app's notification is ignored. */
public class Song extends NotificationListenerService {
    static volatile String title = "", artist = ""; static volatile Bitmap cover; static volatile boolean playing, live; private static volatile PendingIntent prev, play, next;
    public void onCreate() { super.onCreate(); new Handler().postDelayed(new Runnable() { public void run() { try { StatusBarNotification[] a = getActiveNotifications(); if (a != null) for (StatusBarNotification n : a) onNotificationPosted(n); } catch (RuntimeException e) { } } }, 1500); }
    private static boolean ours(StatusBarNotification s) {
        if (s == null || !Over.web(s.getPackageName())) return false; Notification.Action[] a = s.getNotification().actions; if (a == null) return false;
        for (Notification.Action x : a) if (name(x).contains("play") || name(x).contains("pause")) return true; return false;
    }
    private static String name(Notification.Action a) { return a.title == null ? "" : a.title.toString().toLowerCase(java.util.Locale.US); }
    private static String text(Bundle b, String k) { CharSequence c = b == null ? null : b.getCharSequence(k); return c == null ? "" : c.toString(); }
    public void onNotificationPosted(StatusBarNotification s) {
        if (!ours(s)) return; Notification n = s.getNotification(); title = text(n.extras, Notification.EXTRA_TITLE); artist = text(n.extras, Notification.EXTRA_TEXT); cover = n.largeIcon; prev = play = next = null;
        for (Notification.Action a : n.actions) { String t = name(a); if (t.contains("prev")) prev = a.actionIntent; else if (t.contains("next")) next = a.actionIntent; else if (t.contains("pause")) { play = a.actionIntent; playing = true; } else if (t.contains("play")) { play = a.actionIntent; playing = false; } }
        live = true;
        if (!Over.music && (n.extras.toString() + n.tickerText).contains("music.youtube.com")) { Over.music = true; LinkService.settings(); }
        Log.i("TabDesk", "song: cover " + (cover == null ? "none" : cover.getWidth() + "x" + cover.getHeight()) + ", buttons " + n.actions.length + ", playing " + playing); changed();
    }
    public void onNotificationRemoved(StatusBarNotification s) { if (!ours(s)) return; title = artist = ""; cover = null; prev = play = next = null; playing = live = false; changed(); }
    private void changed() { Dim.refresh(); Dim.sync(getApplicationContext()); HomeActivity.refresh(); }
    /** which: -1 previous, 0 play or pause, 1 next. Without Chrome's own button it sends the headset key. */
    static void press(Context c, int which) {
        PendingIntent p = which < 0 ? prev : which > 0 ? next : play; try { if (p != null) { p.send(); return; } } catch (PendingIntent.CanceledException e) { }
        int k = which < 0 ? KeyEvent.KEYCODE_MEDIA_PREVIOUS : which > 0 ? KeyEvent.KEYCODE_MEDIA_NEXT : KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE; AudioManager a = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE); a.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, k)); a.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, k));
    }
}
