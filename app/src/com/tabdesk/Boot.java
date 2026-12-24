package com.tabdesk;
import android.content.*;
public class Boot extends BroadcastReceiver { public void onReceive(Context c, Intent i) { LinkService.start(c); } }
