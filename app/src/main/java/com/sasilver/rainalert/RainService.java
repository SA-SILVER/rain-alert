package com.sasilver.rainalert;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Foreground service that keeps the app allowed to read the location in the
 * background. The actual checks are triggered every few minutes by an alarm.
 */
public class RainService extends Service {
    static final long INTERVAL_MS = 5 * 60_000L;
    static volatile RainService instance;
    private ExecutorService worker;

    static void start(Context c) {
        c.startForegroundService(new Intent(c, RainService.class));
    }

    /** Stop and start again, from the app's own screen, so the service may read the location. */
    static void restart(Context c) {
        c.stopService(new Intent(c, RainService.class));
        c.startForegroundService(new Intent(c, RainService.class));
    }

    static boolean hasBackgroundLocation(Context c) {
        return Build.VERSION.SDK_INT < 29 || c.checkSelfPermission(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    static void stop(Context c) {
        cancelAlarm(c);
        c.stopService(new Intent(c, RainService.class));
    }

    @Override public void onCreate() {
        super.onCreate();
        Notifier.channels(this);
        worker = Executors.newSingleThreadExecutor();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(Notifier.ID_SERVICE, Notifier.ongoing(this),
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
            } else {
                startForeground(Notifier.ID_SERVICE, Notifier.ongoing(this));
            }
        } catch (Exception e) {
            // e.g. after a reboot Android may not allow background location until the app is opened
            Notifier.needsRestart(this);
            stopSelf();
            return START_NOT_STICKY;
        }
        if (!Prefs.enabled(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        instance = this;
        Notifier.clearRestart(this);
        LocationHelper.startUpdates(this);
        long since = System.currentTimeMillis() - Prefs.bgCheckAt(this);
        if (since > 90_000L || !"ok".equals(Prefs.bgCheckState(this))) runCheck();
        else scheduleAlarm(this, nextInterval());
        return START_STICKY;
    }

    void runCheck() {
        PowerManager pm = getSystemService(PowerManager.class);
        PowerManager.WakeLock wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "rainalert:check");
        wl.acquire(90_000L);
        worker.execute(() -> {
            try {
                RainChecker.check(this, false);
            } catch (Throwable ignored) {
            } finally {
                if (Prefs.enabled(this)) scheduleAlarm(this, nextInterval());
                maybeUpdateInBackground();
                if (wl.isHeld()) wl.release();
            }
        });
    }

    /**
     * Every 5 minutes when rain is within 60 km, otherwise every 10 minutes
     * (showers can also form nearby, so the dry interval stays short).
     */
    private long nextInterval() {
        try {
            org.json.JSONObject i = new org.json.JSONObject(Prefs.info(this));
            double near = i.optDouble("near", -1);
            if (near >= 0 && near <= 60) return INTERVAL_MS;
            if (Prefs.lastMinutes(this) == -2) return INTERVAL_MS; // no data last time: retry soon
            return 10 * 60_000L;
        } catch (Exception e) {
            return INTERVAL_MS;
        }
    }

    private static long lastUpdateCheck;

    /** Every few hours, update quietly while the app isn't on screen. */
    private void maybeUpdateInBackground() {
        long now = System.currentTimeMillis();
        if (now - lastUpdateCheck < 6 * 60 * 60_000L || MainActivity.visible) return;
        if (Build.VERSION.SDK_INT >= 29 && checkSelfPermission(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) return; // could not restart itself afterwards
        lastUpdateCheck = now;
        Updater.check(this, true, null);
    }

    @Override public void onDestroy() {
        instance = null;
        LocationHelper.stopUpdates(this);
        worker.shutdownNow();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    // ---- alarm -------------------------------------------------------------

    private static PendingIntent alarmIntent(Context c) {
        return PendingIntent.getBroadcast(c, 1, new Intent(c, AlarmReceiver.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static void scheduleAlarm(Context c, long delayMs) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        long at = System.currentTimeMillis() + delayMs;
        PendingIntent pi = alarmIntent(c);
        try {
            if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            }
        } catch (SecurityException e) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        }
    }

    static void cancelAlarm(Context c) {
        c.getSystemService(AlarmManager.class).cancel(alarmIntent(c));
    }
}
