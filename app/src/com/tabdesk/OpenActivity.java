package com.tabdesk;
import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
/** Opens YouTube Music, or a computer's files, in the browser. */
public class OpenActivity extends Activity {
    protected void onCreate(Bundle b) {
        super.onCreate(b); Pc.load(this); LinkService.start(this); String to = getIntent().getStringExtra("to");
        Over.music = "music".equals(to); LinkService.settings(); if (Over.music) { show("https://music.youtube.com/"); return; }
        final List<Pc> on = new ArrayList<Pc>(); for (Pc p : Pc.all) if (p.online) on.add(p);
        if (on.isEmpty()) on.addAll(Pc.all);
        if (on.isEmpty()) { startActivity(new Intent(this, MainActivity.class)); finish(); }
        else if (on.size() == 1) open(on.get(0));
        else { String[] n = new String[on.size()]; for (int i = 0; i < n.length; i++) n[i] = on.get(i).name;
            new AlertDialog.Builder(this).setTitle("Files on which computer?").setItems(n, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int i) { open(on.get(i)); } }).setOnCancelListener(new DialogInterface.OnCancelListener() { public void onCancel(DialogInterface d) { finish(); } }).show(); }
    }
    private void open(final Pc p) {
        new Thread(new Runnable() { public void run() {
            String u = null; try { u = "http://" + p.host + ":" + p.port + Net.call(p, "GET", "/dev/open?to=/files", 8000).optString("path"); } catch (IOException e) { }
            final String url = u; runOnUiThread(new Runnable() { public void run() { if (url != null) show(url); else { Toast.makeText(OpenActivity.this, p.name + " is not reachable", Toast.LENGTH_LONG).show(); finish(); } } });
        } }).start();
    }
    private void show(String url) {
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("com.android.browser.application_id", getPackageName());
        try { startActivity(new Intent(i).setPackage(Over.browser(this))); } catch (ActivityNotFoundException e) { try { startActivity(i); } catch (ActivityNotFoundException x) { Toast.makeText(this, "No browser found", Toast.LENGTH_LONG).show(); } } finish();
    }
}
