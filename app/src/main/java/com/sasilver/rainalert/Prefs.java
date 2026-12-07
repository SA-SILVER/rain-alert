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

    static int eventLevel(Context c) { return sp(c).getInt("eventLevel", 0); }
    static void setEventLevel(Context c, int v) { sp(c).edit().putInt("eventLevel", v).apply(); }

    // ---- "קורת גג" (under a roof) ----
    /** 0 = no alerts at all, 1 = silent alert. */
    static int roofMode(Context c) { return sp(c).getInt("roofMode", 1); }
    static void setRoofMode(Context c, int v) { sp(c).edit().putInt("roofMode", v).apply(); }

    /** Manual "I'm inside" until this time (ms), Long.MAX_VALUE = until cancelled. */
    static long roofUntil(Context c) { return sp(c).getLong("roofUntil", 0); }
    static void setRoofUntil(Context c, long v) { sp(c).edit().putLong("roofUntil", v).apply(); }

    /** Developer channel: get each new build before everyone else. */
    static boolean beta(Context c) { return sp(c).getBoolean("beta", false); }
    static void setBeta(Context c, boolean v) { sp(c).edit().putBoolean("beta", v).apply(); }
    static boolean sleepOn(Context c) { return sp(c).getBoolean("sleepOn", false); }
    static void setSleepOn(Context c, boolean v) { sp(c).edit().putBoolean("sleepOn", v).apply(); }
    static int sleepFrom(Context c) { return sp(c).getInt("sleepFrom", 23 * 60); }
    static int sleepTo(Context c) { return sp(c).getInt("sleepTo", 7 * 60); }
    static void setSleep(Context c, int from, int to) { sp(c).edit().putInt("sleepFrom", from).putInt("sleepTo", to).apply(); }

    /** Saved places as JSON: [{"n":"בית","lat":..,"lon":..}] – stored only on this phone. */
    static String places(Context c) { return sp(c).getString("places", "[]"); }
    static void setPlaces(Context c, String json) { sp(c).edit().putString("places", json).apply(); }

    static String lastRoof(Context c) { return sp(c).getString("lastRoof", ""); }
    static void setLastRoof(Context c, String v) { sp(c).edit().putString("lastRoof", v).apply(); }

    /** Minutes until rain from the last successful check: -1 dry, -2 unknown. */
    static int lastMinutes(Context c) { return sp(c).getInt("lastMinutes", -2); }
    static int lastPeak(Context c) { return sp(c).getInt("lastPeak", -128); }
    static void setLastForecast(Context c, int minutes, int peak) {
        sp(c).edit().putInt("lastMinutes", minutes).putInt("lastPeak", peak).apply();
    }

    static String info(Context c) { return sp(c).getString("info", "{}"); }
    static void setInfo(Context c, String v) { sp(c).edit().putString("info", v).apply(); }

    /** Health of the last background check: time and "ok" / "no_location" / "no_network". */
    static long bgCheckAt(Context c) { return sp(c).getLong("bgAt", 0); }
    static String bgCheckState(Context c) { return sp(c).getString("bgState", ""); }
    static void setBgCheck(Context c, long at, String state) {
        sp(c).edit().putLong("bgAt", at).putString("bgState", state).apply();
    }

    /** Reminder while the rain goes on, in minutes (0 = off). */
    static int remindMin(Context c) { return sp(c).getInt("remindMin", 15); }
    static void setRemindMin(Context c, int v) { sp(c).edit().putInt("remindMin", v).apply(); }

    static long lastAlertAt(Context c) { return sp(c).getLong("lastAlertAt", 0); }
    static void setLastAlertAt(Context c, long v) { sp(c).edit().putLong("lastAlertAt", v).apply(); }

    /** Short on-device log of alert decisions, newest first (kept to 15 lines). */
    static synchronized void log(Context c, String line) {
        try {
            org.json.JSONArray a = new org.json.JSONArray(sp(c).getString("log", "[]"));
            org.json.JSONArray b = new org.json.JSONArray();
            org.json.JSONObject e = new org.json.JSONObject();
            e.put("t", System.currentTimeMillis());
            e.put("m", line);
            b.put(e);
            for (int i = 0; i < Math.min(14, a.length()); i++) b.put(a.get(i));
            sp(c).edit().putString("log", b.toString()).apply();
        } catch (Exception ignored) {}
    }

    static String logJson(Context c) { return sp(c).getString("log", "[]"); }

    /** Colours: 0 = follow the phone, 1 = light, 2 = dark. */
    static int theme(Context c) { return sp(c).getInt("theme", 0); }
    static void setTheme(Context c, int v) { sp(c).edit().putInt("theme", v).apply(); }

    static int alertGen(Context c) { return sp(c).getInt("alertGen", 0); }

    /** Back to defaults: sensitivity, "under a roof", sleep hours, saved places and the alert sound. */
    static void resetDefaults(Context c) {
        sp(c).edit()
                .remove("threshold").remove("roofMode").remove("roofUntil")
                .remove("sleepOn").remove("sleepFrom").remove("sleepTo")
                .remove("places").remove("lastRoof").remove("remindMin")
                .putInt("alertGen", alertGen(c) + 1)
                .apply();
    }

    static long lastCheckAt(Context c) { return sp(c).getLong("lastCheckAt", 0); }
    static String lastStatus(Context c) { return sp(c).getString("lastStatus", ""); }
    static String lastDetail(Context c) { return sp(c).getString("lastDetail", ""); }

    static void saveStatus(Context c, long at, String status, String detail) {
        sp(c).edit().putLong("lastCheckAt", at).putString("lastStatus", status)
                .putString("lastDetail", detail).apply();
    }
}
