package com.tabdesk;
import android.app.*;
import android.content.*;
/** The focus timer: one alarm, nothing running in between. */
public class FocusDone extends BroadcastReceiver {
    static final int MINUTES = 25;
    static long end(Context c) { return c.getSharedPreferences("focus", 0).getLong("end", 0); }
    static void set(Context c, boolean on) {
        long at = on ? System.currentTimeMillis() + MINUTES * 60000L : 0; c.getSharedPreferences("focus", 0).edit().putLong("end", at).commit();
        AlarmManager m = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE); PendingIntent p = PendingIntent.getBroadcast(c, 9, new Intent(c, FocusDone.class), PendingIntent.FLAG_UPDATE_CURRENT);
        if (on) m.setExact(AlarmManager.RTC_WAKEUP, at, p); else m.cancel(p);
    }
    public void onReceive(Context c, Intent i) {
        c.getSharedPreferences("focus", 0).edit().putLong("end", 0).commit();
        ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).notify(3, new Notification.Builder(c).setSmallIcon(R.drawable.ic_note).setContentTitle("Focus time is over").setContentText("Take a five minute break.").setTicker("Focus time is over").setAutoCancel(true).setDefaults(Notification.DEFAULT_ALL).setContentIntent(PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class), PendingIntent.FLAG_UPDATE_CURRENT)).build());
    }
}
