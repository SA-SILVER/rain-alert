package com.sasilver.rainalert;

import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Notification button "אני בפנים – לשעה". */
public class RoofActionReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent intent) {
        Prefs.setRoofUntil(c, System.currentTimeMillis() + 60 * 60_000L);
        c.getSystemService(NotificationManager.class).cancel(Notifier.ID_ALERT);
    }
}
