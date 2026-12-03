package com.sasilver.rainalert;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Fired every few minutes; asks the running service to check again. */
public class AlarmReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent intent) {
        if (!Prefs.enabled(c)) return;
        RainService s = RainService.instance;
        if (s != null) {
            s.runCheck();
        } else {
            try {
                RainService.start(c);
            } catch (Exception e) {
                Notifier.needsRestart(c);
            }
        }
    }
}
