package com.tabdesk;
import android.content.*;
import android.hardware.*;
import android.os.*;
import android.util.Log;
/** Turns the screen on without any button: when the tablet is moved or tapped, or a hand passes the sensor above the screen. */
final class Wake implements SensorEventListener {
    private final Context c; private final SensorManager m; private final PowerManager.WakeLock awake; private boolean on; private long since, hit, seen; private final float[] calm = new float[3]; private boolean far;
    Wake(Context x) { c = x; m = (SensorManager) x.getSystemService(Context.SENSOR_SERVICE); awake = ((PowerManager) x.getSystemService(Context.POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tabdesk-move"); awake.setReferenceCounted(false); }
    static boolean wanted(Context x) { return x.getSharedPreferences("focus", 0).getBoolean("move", true); }
    @SuppressWarnings("deprecation") static void screen(Context x, long ms) { ((PowerManager) x.getSystemService(Context.POWER_SERVICE)).newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP | PowerManager.ON_AFTER_RELEASE, "tabdesk").acquire(ms); }
    void start() {
        if (on || !wanted(c)) return; on = true; since = SystemClock.elapsedRealtime(); hit = 0; seen = 0; far = false; awake.acquire();
        Sensor a = m.getDefaultSensor(Sensor.TYPE_ACCELEROMETER), p = m.getDefaultSensor(Sensor.TYPE_PROXIMITY);
        if (a != null) m.registerListener(this, a, SensorManager.SENSOR_DELAY_GAME); if (p != null) m.registerListener(this, p, SensorManager.SENSOR_DELAY_NORMAL);
        Log.i("TabDesk", "waiting for a move; accelerometer " + (a != null) + ", proximity " + (p != null));
    }
    void stop() { if (!on) return; on = false; m.unregisterListener(this); awake.release(); Log.i("TabDesk", "stopped waiting after " + seen + " samples"); }
    public void onAccuracyChanged(Sensor s, int a) { }
    public void onSensorChanged(SensorEvent e) {
        if (!on) return; long now = SystemClock.elapsedRealtime(); boolean settling = now - since < 2500; // time to put it down after locking
        if (e.sensor.getType() == Sensor.TYPE_PROXIMITY) { boolean near = e.values[0] < e.sensor.getMaximumRange(); if (near && far && !settling) go("hand"); if (!near) far = true; return; }
        float d = 0; for (int i = 0; i < 3; i++) { float x = e.values[i] - calm[i]; d += x * x; calm[i] = seen == 0 ? e.values[i] : calm[i] + x * .1f; }
        if (seen++ == 0 || settling || d < 1.3f * 1.3f) return;
        if (hit > 0 && now - hit < 700) go("move " + Math.sqrt(d)); else hit = now;
    }
    private void go(String why) { Log.i("TabDesk", "waking: " + why); stop(); screen(c, 3000); }
}
