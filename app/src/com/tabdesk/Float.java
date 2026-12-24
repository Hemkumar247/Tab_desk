package com.tabdesk;
import android.content.*;
import android.graphics.PixelFormat;
import android.media.AudioManager;
import android.view.*;
import android.widget.*;
/** A small button that floats over every app and stands in for broken Home, power and volume buttons. */
final class Float {
    private final Context c; private final WindowManager w; private final ImageView dot; private final WindowManager.LayoutParams at; private View panel; private boolean on;
    static boolean wanted(Context x) { return x.getSharedPreferences("focus", 0).getBoolean("float", true); }
    private int dp(int v) { return (int) (v * c.getResources().getDisplayMetrics().density + .5f); }
    Float(Context x) {
        c = x; w = (WindowManager) x.getSystemService(Context.WINDOW_SERVICE); dot = new ImageView(x); dot.setImageResource(R.drawable.ic_dot); dot.setAlpha(.8f); dot.setContentDescription("TabDesk buttons");
        at = new WindowManager.LayoutParams(dp(46), dp(46), WindowManager.LayoutParams.TYPE_PHONE, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        at.gravity = Gravity.RIGHT | Gravity.TOP; at.y = x.getSharedPreferences("focus", 0).getInt("floatY", dp(300));
        dot.setOnTouchListener(new View.OnTouchListener() {
            float from; int y; boolean moved;
            public boolean onTouch(View v, MotionEvent e) {
                if (e.getAction() == MotionEvent.ACTION_DOWN) { from = e.getRawY(); y = at.y; moved = false; dot.setAlpha(1f); }
                else if (e.getAction() == MotionEvent.ACTION_MOVE) { if (moved || Math.abs(e.getRawY() - from) > dp(10)) { moved = true; at.y = Math.max(0, y + (int) (e.getRawY() - from)); w.updateViewLayout(dot, at); } }
                else { dot.setAlpha(.8f); if (moved) c.getSharedPreferences("focus", 0).edit().putInt("floatY", at.y).apply(); else if (e.getAction() == MotionEvent.ACTION_UP) open(); }
                return true;
            }
        });
    }
    void show(boolean yes) { if (yes == on) return; on = yes; if (yes) w.addView(dot, at); else { close(); w.removeView(dot); } }
    private void close() { if (panel != null) { w.removeView(panel); panel = null; } }
    private void open() {
        if (panel != null) { close(); return; }
        LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.VERTICAL); l.setBackgroundResource(R.drawable.sheet); l.setPadding(dp(8), dp(8), dp(8), dp(8));
        item(l, "Home", new Runnable() { public void run() { close(); if (Over.show(c)) { w.removeView(dot); w.addView(dot, at); } else c.startActivity(new Intent(c, HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } });
        item(l, "Volume +", new Runnable() { public void run() { volume(AudioManager.ADJUST_RAISE); } }); item(l, "Volume -", new Runnable() { public void run() { volume(AudioManager.ADJUST_LOWER); } });
        if (Over.ready(c)) item(l, "Dim, keep music", new Runnable() { public void run() { close(); Dim.start(c); } });
        item(l, "Screen off", new Runnable() { public void run() { close(); Lock.now(c); } }); panel = l;
        l.setOnTouchListener(new View.OnTouchListener() { public boolean onTouch(View v, MotionEvent e) { if (e.getAction() == MotionEvent.ACTION_OUTSIDE) close(); return false; } });
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(dp(170), -2, WindowManager.LayoutParams.TYPE_PHONE, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH, PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.RIGHT | Gravity.TOP; p.x = dp(52); p.y = Math.max(0, at.y - dp(90)); w.addView(l, p);
    }
    private void volume(int d) { ((AudioManager) c.getSystemService(Context.AUDIO_SERVICE)).adjustStreamVolume(AudioManager.STREAM_MUSIC, d, AudioManager.FLAG_SHOW_UI); }
    private void item(LinearLayout l, String t, final Runnable r) { Button b = new Button(c); b.setText(t); b.setTextSize(18); b.setTextColor(0xFFFFFFFF); b.setBackgroundResource(R.drawable.btn); b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { r.run(); } }); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(56)); p.setMargins(0, dp(3), 0, dp(3)); l.addView(b, p); }
}
