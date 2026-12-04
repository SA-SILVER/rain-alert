package com.sasilver.rainalert;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

final class Notifier {
    private Notifier() {}

    private static final String CH_ALERT_BASE = "rain_alerts_soft";

    /**
     * The alert channel id. Android remembers a channel's sound even after it is deleted,
     * so "reset to defaults" moves to a new id (generation) to bring back the original sound.
     */
    static String alertChannel(Context c) {
        int g = Prefs.alertGen(c);
        return g == 0 ? CH_ALERT_BASE : CH_ALERT_BASE + "_" + g;
    }
    static final String CH_SERVICE = "rain_service_min";
    static final String CH_QUIET = "rain_alerts_quiet";
    static final int ID_SERVICE = 1;
    static final int ID_ALERT = 2;
    static final int ID_RESTART = 3;

    static void channels(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        try { nm.deleteNotificationChannel("rain_alerts"); } catch (Exception ignored) {} // old channel, default sound
        for (String old : new String[]{"rain_alerts_drops", "rain_alerts_rain"}) {   // channels of earlier sounds
            for (int g = 0; g <= 9; g++) {
                try { nm.deleteNotificationChannel(g == 0 ? old : old + "_" + g); } catch (Exception ignored) {}
            }
        }
        int gen = Prefs.alertGen(c);
        for (int g = 0; g < gen; g++) {
            try { nm.deleteNotificationChannel(g == 0 ? CH_ALERT_BASE : CH_ALERT_BASE + "_" + g); } catch (Exception ignored) {}
        }
        NotificationChannel a = new NotificationChannel(alertChannel(c), "התראות גשם", NotificationManager.IMPORTANCE_HIGH);
        a.setDescription("התראה כשגשם עומד להתחיל במקום שבו אתה נמצא");
        a.setSound(android.net.Uri.parse("android.resource://" + c.getPackageName() + "/" + R.raw.rain_soft),
                new android.media.AudioAttributes.Builder()
                        .setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build());
        a.enableVibration(true);
        a.setVibrationPattern(new long[]{0, 60, 120, 60}); // two light taps
        nm.createNotificationChannel(a);
        NotificationChannel q = new NotificationChannel(CH_QUIET, "התראות גשם שקטות (קורת גג)", NotificationManager.IMPORTANCE_LOW);
        q.setDescription("התראה בלי צליל ורטט כשאתה בבית, ישן או תחת קורת גג");
        nm.createNotificationChannel(q);
        try { nm.deleteNotificationChannel("rain_service"); } catch (Exception ignored) {} // old, louder channel
        NotificationChannel s = new NotificationChannel(CH_SERVICE, "בדיקה ברקע", NotificationManager.IMPORTANCE_MIN);
        s.setDescription("אנדרואיד דורש הודעה כדי שהבדיקה תפעל ברקע. אפשר לכבות את הקטגוריה הזו, והבדיקה תמשיך.");
        s.setShowBadge(false);
        nm.createNotificationChannel(s);
    }

    private static PendingIntent openApp(Context c) {
        Intent i = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(c, 0, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /** The quiet notification Android requires for background work. It never shows rain status. */
    static Notification ongoing(Context c) {
        return new Notification.Builder(c, CH_SERVICE)
                .setSmallIcon(R.drawable.ic_stat_rain)
                .setContentTitle("איפה הגשם פועלת ברקע")
                .setContentText("תקבל התראה רק כשגשם מתקרב")
                .setContentIntent(openApp(c))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setVisibility(Notification.VISIBILITY_SECRET)
                .build();
    }

    /** Posts a rain alert. Returns null when shown, or a short reason when it could not be. */
    static String rainAlert(Context c, String title, String detail, boolean quiet) {
        try {
            channels(c);
            Notification.Builder b = new Notification.Builder(c, quiet ? CH_QUIET : alertChannel(c))
                    .setSmallIcon(R.drawable.ic_stat_rain)
                    .setContentTitle("☔ " + title)
                    .setContentText(detail)
                    .setStyle(new Notification.BigTextStyle().bigText(detail))
                    .setContentIntent(openApp(c))
                    .setCategory(Notification.CATEGORY_MESSAGE)
                    .setShowWhen(true)
                    .setWhen(System.currentTimeMillis())
                    .setAutoCancel(true);   // stays until you swipe it away or tap it, like a message
            if (!quiet) {
                PendingIntent inside = PendingIntent.getBroadcast(c, 5, new Intent(c, RoofActionReceiver.class),
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
                b.addAction(new Notification.Action.Builder(
                        android.graphics.drawable.Icon.createWithResource(c, R.drawable.ic_house),
                        "אני בפנים, שקט לשעה", inside).build());
            }
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            nm.notify(ID_ALERT, b.build());
            if (!nm.areNotificationsEnabled()) return "ההתראות חסומות בטלפון";
            android.app.NotificationChannel ch = nm.getNotificationChannel(quiet ? CH_QUIET : alertChannel(c));
            if (ch != null && ch.getImportance() == NotificationManager.IMPORTANCE_NONE) return "קטגוריית ההתראות כבויה";
            return null;
        } catch (Throwable t) {
            return "שגיאה: " + t.getClass().getSimpleName();
        }
    }

    static void needsRestart(Context c) {
        channels(c);
        Notification n = new Notification.Builder(c, alertChannel(c))
                .setSmallIcon(R.drawable.ic_stat_rain)
                .setContentTitle("התראות הגשם הופסקו")
                .setContentText("הקש כדי להפעיל אותן מחדש")
                .setContentIntent(openApp(c))
                .setAutoCancel(true)
                .build();
        try { c.getSystemService(NotificationManager.class).notify(ID_RESTART, n); }
        catch (Exception ignored) {}
    }

    static void updateReady(Context c, Intent confirm) {
        channels(c);
        PendingIntent pi = PendingIntent.getActivity(c, 9, confirm,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new Notification.Builder(c, CH_QUIET)
                .setSmallIcon(R.drawable.ic_stat_rain)
                .setContentTitle("גרסה חדשה של איפה הגשם מוכנה")
                .setContentText("הקש כדי לאשר את העדכון (פעם אחת בלבד)")
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build();
        try { c.getSystemService(NotificationManager.class).notify(4, n); }
        catch (Exception ignored) {}
    }

    /** Quiet reminder to open the app once (at most every 6 hours). */
    static void openOnce(Context c, String title) {
        android.content.SharedPreferences sp = c.getSharedPreferences("rain_alert", Context.MODE_PRIVATE);
        long now = System.currentTimeMillis();
        if (now - sp.getLong("openOnceAt", 0) < 6 * 60 * 60_000L) return;
        sp.edit().putLong("openOnceAt", now).apply();
        channels(c);
        Notification n = new Notification.Builder(c, alertChannel(c))
                .setSmallIcon(R.drawable.ic_stat_rain)
                .setContentTitle(title)
                .setContentText("הקש כדי שהתראות הגשם ימשיכו לעבוד ברקע")
                .setStyle(new Notification.BigTextStyle().bigText("הקש כדי שהתראות הגשם ימשיכו לעבוד ברקע. כדי שזה לא יקרה שוב, אפשר בהגדרות מיקום \"כל הזמן\"."))
                .setContentIntent(openApp(c))
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .build();
        try { c.getSystemService(NotificationManager.class).notify(ID_RESTART, n); }
        catch (Exception ignored) {}
    }

    static void testAlert(Context c) {
        channels(c);
        String err = rainAlert(c, "התראת בדיקה", "כך תיראה ותישמע התראה כשגשם מתקרב.", false);
        Prefs.log(c, "התראת בדיקה" + (err == null ? " – נשלחה" : " – לא הוצגה: " + err));
    }

    static boolean alertsAllowed(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (!nm.areNotificationsEnabled()) return false;
        android.app.NotificationChannel ch = nm.getNotificationChannel(alertChannel(c));
        return ch == null || ch.getImportance() != NotificationManager.IMPORTANCE_NONE;
    }

    static void clearRestart(Context c) {
        c.getSystemService(NotificationManager.class).cancel(ID_RESTART);
    }
}
