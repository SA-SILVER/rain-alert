package com.sasilver.rainalert;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Restarts the background check after a reboot or an app update. */
public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent intent) {
        String a = intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(a) && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) return;
        if (!Prefs.enabled(c)) return;
        try {
            RainService.start(c);
        } catch (Exception e) {
            Notifier.needsRestart(c);
            return;
        }
        // Without "allow all the time", Android blocks the location for a service started
        // from the background, so ask the user to open the app once.
        if (!RainService.hasBackgroundLocation(c)) Notifier.openOnce(c,
                Intent.ACTION_MY_PACKAGE_REPLACED.equals(a) ? "איפה הגשם עודכנה" : "הטלפון הופעל מחדש");
    }
}
