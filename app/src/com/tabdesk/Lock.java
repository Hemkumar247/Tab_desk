package com.tabdesk;
import android.app.admin.*;
import android.content.*;
/** Turns the screen off without the power button. Its only permission is "lock the screen". */
public class Lock extends DeviceAdminReceiver {
    /** The button in the notification. */
    public static class Now extends BroadcastReceiver { public void onReceive(Context c, Intent i) { c.sendBroadcast(new Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS)); now(c); } }
    static void now(Context c) {
        DevicePolicyManager m = (DevicePolicyManager) c.getSystemService(Context.DEVICE_POLICY_SERVICE); ComponentName me = new ComponentName(c, Lock.class);
        if (m.isAdminActive(me)) m.lockNow();
        else if (!(c instanceof android.app.Activity)) c.startActivity(new Intent(c, HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); // Android only accepts the request from a screen
        else c.startActivity(new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, me).putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "Lets TabDesk turn the screen off, so you do not need the power button."));
    }
}
