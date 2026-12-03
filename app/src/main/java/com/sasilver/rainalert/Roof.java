package com.sasilver.rainalert;

import android.content.Context;
import android.location.Location;

import com.sasilver.rainalert.core.AlertPolicy;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Calendar;

/** "קורת גג": decides whether the user is under a roof right now, and why. */
final class Roof {
    private Roof() {}

    static final double PLACE_RADIUS_M = 200;

    /** @return a short Hebrew reason ("בבית", "שעות שינה"...) or null if outside. */
    static String reason(Context c, Location loc, long now) {
        long until = Prefs.roofUntil(c);
        if (until > now) return "סימנת שאתה בפנים";
        if (loc != null) {
            try {
                JSONArray a = new JSONArray(Prefs.places(c));
                double slack = Math.min(loc.hasAccuracy() ? loc.getAccuracy() : 0, 300);
                for (int i = 0; i < a.length(); i++) {
                    JSONObject p = a.getJSONObject(i);
                    double d = AlertPolicy.distanceM(loc.getLatitude(), loc.getLongitude(),
                            p.getDouble("lat"), p.getDouble("lon"));
                    if (d <= PLACE_RADIUS_M + slack) return "ב" + p.getString("n");
                }
            } catch (Exception ignored) {}
        }
        if (Prefs.sleepOn(c)) {
            Calendar cal = Calendar.getInstance();
            cal.setTimeInMillis(now);
            int m = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
            if (AlertPolicy.inWindow(m, Prefs.sleepFrom(c), Prefs.sleepTo(c))) return "שעות שינה";
        }
        return null;
    }

    static int desiredLevel(Context c, String reason) {
        if (reason == null) return AlertPolicy.LOUD;
        return Prefs.roofMode(c) == 1 ? AlertPolicy.SILENT : AlertPolicy.NONE;
    }

    static String hhmm(int minuteOfDay) {
        return String.format(java.util.Locale.US, "%02d:%02d", minuteOfDay / 60, minuteOfDay % 60);
    }
}
