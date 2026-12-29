package com.tj.optimized.lab;

import android.app.Service;
import android.content.Intent;
import android.os.IBinder;

/** Keeps the app running, and comes back when Android ends it, as real apps do. Only a force stop ends that. */
public final class Awake extends Service {
    @Override
    public int onStartCommand(Intent i, int flags, int id) {
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }
}
