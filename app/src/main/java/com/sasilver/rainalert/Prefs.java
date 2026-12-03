package com.sasilver.rainalert;

import android.content.Context;
import android.content.SharedPreferences;

/** Small settings/state store. Everything stays on the phone. */
final class Prefs {
    private Prefs() {}

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("rain_alert", Context.MODE_PRIVATE);
    }

    static boolean enabled(Context c) { return sp(c).getBoolean("enabled", false); }
    static void setEnabled(Context c, boolean v) { sp(c).edit().putBoolean("enabled", v).apply(); }

    /** Minimum dBZ that counts as rain: 10 = any drizzle, 20 = light rain, 30 = real rain. */
    static int threshold(Context c) { return sp(c).getInt("threshold", 20); }
    static void setThreshold(Context c, int v) { sp(c).edit().putInt("threshold", v).apply(); }

    static long lastRainyAt(Context c) { return sp(c).getLong("lastRainyAt", 0); }
    static void setLastRainyAt(Context c, long v) { sp(c).edit().putLong("lastRainyAt", v).apply(); }

    static long lastCheckAt(Context c) { return sp(c).getLong("lastCheckAt", 0); }
    static String lastStatus(Context c) { return sp(c).getString("lastStatus", ""); }
    static String lastDetail(Context c) { return sp(c).getString("lastDetail", ""); }

    static void saveStatus(Context c, long at, String status, String detail) {
        sp(c).edit().putLong("lastCheckAt", at).putString("lastStatus", status)
                .putString("lastDetail", detail).apply();
    }
}
