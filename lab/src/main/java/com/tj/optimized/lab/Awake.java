package com.tj.optimized.lab;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.os.IBinder;
import android.util.Log;
import java.io.InputStream;
import java.net.URL;

/** Keeps the app running, and comes back when Android ends it, as real apps do. Only a force stop ends that. On request it shows itself, or loads something. */
public final class Awake extends Service {
    @Override
    public int onStartCommand(Intent i, int flags, int id) {
        int show = i == null ? -1 : i.getIntExtra("show", -1);
        if (show == 1) {
            getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel("lab", "Lab", NotificationManager.IMPORTANCE_LOW));
            startForeground(1, new Notification.Builder(this, "lab").setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("Lab").build());
        } else if (show == 0) stopForeground(true);
        String copy = i == null ? null : i.getStringExtra("copy");       // from the background, as an app does that shares a phone's clipboard
        if (copy != null) getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("lab", copy));
        String load = i == null ? null : i.getStringExtra("load");
        if (load != null) new Thread(() -> {
            long n = 0;
            try (InputStream in = new URL(load).openStream()) {
                byte[] b = new byte[65_536];
                for (int k; (k = in.read(b)) > 0; ) n += k;
            } catch (Exception e) {
                Log.e("lab", "load failed", e);
            }
            Log.i("lab", getPackageName() + " loaded " + n);
        }).start();
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }
}
