package com.tj.optimized.probe;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/** An alarm that comes back every minute, as apps that sync have. */
public final class Tick extends BroadcastReceiver {
    static void next(Context c) {
        PendingIntent p = PendingIntent.getBroadcast(c, 1, new Intent(c, Tick.class), PendingIntent.FLAG_UPDATE_CURRENT);
        c.getSystemService(AlarmManager.class).setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 60_000, p);
    }

    @Override
    public void onReceive(Context c, Intent i) {
        Log.i("SPROBE", c.getPackageName() + " alarm");
        next(c);
    }
}
