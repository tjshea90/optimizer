package com.tj.optimized.probe;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.os.Handler;
import android.os.IBinder;
import android.util.Log;
import java.nio.ByteBuffer;
import java.util.Random;

/** An app that stays: a foreground service that holds some memory (half of it hard to compress) and does a little work every few seconds. */
public final class Hog extends Service {
    private ByteBuffer held;
    private final Handler h = new Handler();
    private int n;

    @Override
    public int onStartCommand(Intent i, int f, int id) {
        int mb = i == null ? 40 : i.getIntExtra("mb", 40);
        if (i == null || i.getBooleanExtra("front", true)) {
            getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel("a", "a", NotificationManager.IMPORTANCE_LOW));
            startForeground(1, new Notification.Builder(this, "a").setSmallIcon(android.R.drawable.ic_popup_sync).setContentTitle("Lab").build());
        }
        if (held == null) {
            held = ByteBuffer.allocateDirect(mb << 20);
            byte[] b = new byte[4096];
            Random r = new Random(7);
            for (int k = 0; k + 4096 <= held.capacity(); k += 4096) {
                r.nextBytes(b);
                for (int z = 2048; z < 4096; z++) b[z] = (byte) (k >> 12);
                held.position(k);
                held.put(b);
            }
            h.postDelayed(this::work, 5000);
        }
        Log.i("SPROBE", getPackageName() + " hog holds " + mb + " restarted=" + (i == null));
        return START_STICKY;
    }

    private void work() {
        long s = 0;
        int from = (n++ * (4 << 20)) % Math.max(1, held.capacity() - (4 << 20));     // looks at 4 MB of what it holds
        for (int k = 0; k < (4 << 20); k += 64) s += held.get(from + k);
        if (s == 42) Log.i("SPROBE", "42");
        h.postDelayed(this::work, 5000);
    }

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }
}
