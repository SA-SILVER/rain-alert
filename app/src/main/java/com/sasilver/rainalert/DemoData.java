package com.sasilver.rainalert;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;

import com.sasilver.rainalert.core.Nowcast;
import com.sasilver.rainalert.core.RadarColors;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;

/**
 * Screenshot states for design checks. Works only in a debug build (never in the installed
 * release app): adb shell am start -n .../.MainActivity --es demo soon|now|dry|night
 */
final class DemoData {
    private DemoData() {}

    static boolean apply(Context c, Intent i) {
        if ((c.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) == 0) return false;
        String m = i == null ? null : i.getStringExtra("demo");
        if (m == null) return false;
        Prefs.setEnabled(c, true);
        Nowcast.Result r = new Nowcast.Result();
        r.threshold = 20;
        r.minuteDbz = new int[Nowcast.LOOKAHEAD_MIN + 1];
        int minutes;
        if ("soon".equals(m)) minutes = 6;
        else if ("now".equals(m)) minutes = 0;
        else minutes = -1;
        for (int k = 0; k < r.minuteDbz.length; k++) {
            if (minutes < 0) r.minuteDbz[k] = RadarColors.NONE;
            else if (minutes == 0) r.minuteDbz[k] = 34 - Math.abs(k - 5) * 2;
            else r.minuteDbz[k] = k < minutes - 2 ? RadarColors.NONE : Math.min(38, 14 + (k - minutes + 2) * 5);
        }
        r.minutesUntilRain = minutes;
        r.peakDbz = minutes < 0 ? RadarColors.NONE : 36;
        r.hasIncoming = minutes > 0;
        r.incomingKm = 4;
        r.incomingBearingDeg = 260;
        RainChecker.Outcome o = new RainChecker.Outcome();
        o.result = r;
        o.ok = true;
        RainChecker.last = o;
        Prefs.setLastForecast(c, minutes, r.peakDbz);
        Prefs.saveStatus(c, System.currentTimeMillis(), RainChecker.statusText(r), "");
        try {
            JSONObject info = new JSONObject();
            if (minutes >= 0) {
                info.put("near", minutes == 0 ? 0.4 : 4).put("bear", 260).put("incoming", minutes > 0)
                        .put("speed", 28).put("head", 80).put("appr", true);
            }
            info.put("radarAt", System.currentTimeMillis() - 6 * 60_000L);
            Prefs.setInfo(c, info.toString());

            // a week with two rainy days
            Calendar cal = Calendar.getInstance();
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            int[] code = {minutes >= 0 ? 63 : 1, 61, 3, 2, 0, 80, 95};
            double[] mm = {minutes >= 0 ? 7.2 : 0, 2.4, 0, 0, 0, 0.6, 12};
            int[] prob = {minutes >= 0 ? 90 : 5, 70, 20, 10, 0, 45, 85};
            org.json.JSONArray t = new org.json.JSONArray(), wc = new org.json.JSONArray(),
                    ps = new org.json.JSONArray(), pp = new org.json.JSONArray();
            for (int k = 0; k < 7; k++) {
                t.put(f.format(cal.getTime()));
                cal.add(Calendar.DAY_OF_MONTH, 1);
                wc.put(code[k]); ps.put(mm[k]); pp.put(prob[k]);
            }
            JSONObject daily = new JSONObject().put("time", t).put("weather_code", wc)
                    .put("precipitation_sum", ps).put("precipitation_probability_max", pp);
            c.getSharedPreferences("rain_week", Context.MODE_PRIVATE).edit()
                    .putString("json", new JSONObject().put("daily", daily).toString())
                    .putLong("at", System.currentTimeMillis()).apply();
        } catch (Exception ignored) {}
        return true;
    }

    /** Debug only: open the full-screen radar a little after start (real data), for screenshots. */
    static boolean openRadar(Context c, Intent i) {
        if ((c.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) == 0) return false;
        return i != null && i.getBooleanExtra("openRadar", false);
    }

    static boolean homeRadar(Context c, Intent i) {
        if ((c.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) == 0) return false;
        return i != null && i.getBooleanExtra("homeRadar", false);
    }

    /** Hour override for the night screenshot. */
    static Boolean day(Intent i) {
        String m = i == null ? null : i.getStringExtra("demo");
        if ("night".equals(m)) return false;
        if (m != null) return true;
        return null;
    }
}
