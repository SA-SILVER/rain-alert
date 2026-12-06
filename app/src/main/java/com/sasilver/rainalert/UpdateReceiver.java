package com.sasilver.rainalert;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;

/** Result of a self-update. Shows Android's confirmation screen the first time. */
public class UpdateReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent intent) {
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @SuppressWarnings("deprecation") Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) {
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (MainActivity.visible) {
                    try { c.startActivity(confirm); return; } catch (Exception ignored) {}
                }
                Notifier.updateReady(c, confirm); // app is in the background: ask via a notification
            }
        } else if (status != PackageInstaller.STATUS_SUCCESS) {
            String msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            Updater.state = "העדכון לא הותקן (קוד " + status + (msg != null && msg.length() < 60 ? ", " + msg : "")
                    + "). הקש כאן כדי לנסות שוב";
        }
    }
}
