package com.sasilver.rainalert;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;

/**
 * Rain forecast for the next 7 days from Open-Meteo (free, no key).
 * Privacy: only an area (location rounded to 0.1°, about 10 km) is sent; asked only while the app
 * is open and at most once every 3 hours; the answer is kept on the phone.
 */
final class WeeklyForecast {
    private WeeklyForecast() {}

    static final long MIN_INTERVAL_MS = 3 * 60 * 60_000L;

    static final class Day {
        String date;        // yyyy-MM-dd
        int code;           // WMO weather code
        int prob;           // max precipitation probability %, -1 unknown
        double mm;          // precipitation sum
    }

    private static volatile boolean busy;

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("rain_week", Context.MODE_PRIVATE);
    }

    static long fetchedAt(Context c) { return sp(c).getLong("at", 0); }

    /** Fetch in the background if the cached forecast is older than 3 hours. */
    static void maybeFetch(Context c, double lat, double lon, Runnable done) {
        if (busy || System.currentTimeMillis() - fetchedAt(c) < MIN_INTERVAL_MS) return;
        if (Double.isNaN(lat) || Double.isNaN(lon) || (lat == 0 && lon == 0)) return;
        busy = true;
        final Context app = c.getApplicationContext();
        new Thread(() -> {
            try {
                String json = download(Math.round(lat * 10) / 10.0, Math.round(lon * 10) / 10.0);
                if (parse(json) != null) {
                    sp(app).edit().putString("json", json).putLong("at", System.currentTimeMillis()).apply();
                    if (done != null) done.run();
                }
            } catch (Throwable ignored) {
            } finally { busy = false; }
        }).start();
    }

    private static String download(double lat, double lon) throws Exception {
        URL u = new URL(String.format(Locale.US,
                "https://api.open-meteo.com/v1/forecast?latitude=%.1f&longitude=%.1f"
                        + "&daily=weather_code,precipitation_sum,precipitation_probability_max"
                        + "&timezone=auto&forecast_days=7", lat, lon));
        HttpURLConnection h = (HttpURLConnection) u.openConnection();
        h.setConnectTimeout(10_000);
        h.setReadTimeout(15_000);
        h.setRequestProperty("User-Agent", "RainAlert-Android (personal app)");
        try {
            if (h.getResponseCode() != 200) throw new Exception("http " + h.getResponseCode());
            try (InputStream in = h.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] b = new byte[8192];
                int n;
                while ((n = in.read(b)) > 0 && out.size() < 200_000) out.write(b, 0, n);
                return out.toString("UTF-8");
            }
        } finally { h.disconnect(); }
    }

    /** Cached days, or null when nothing was fetched yet. */
    static Day[] cached(Context c) {
        try { return parse(sp(c).getString("json", null)); } catch (Exception e) { return null; }
    }

    static Day[] parse(String json) {
        if (json == null) return null;
        try {
            JSONObject d = new JSONObject(json).getJSONObject("daily");
            JSONArray t = d.getJSONArray("time");
            JSONArray code = d.optJSONArray("weather_code");
            JSONArray sum = d.optJSONArray("precipitation_sum");
            JSONArray prob = d.optJSONArray("precipitation_probability_max");
            int n = Math.min(7, t.length());
            if (n == 0) return null;
            Day[] out = new Day[n];
            for (int i = 0; i < n; i++) {
                Day x = new Day();
                x.date = t.getString(i);
                x.code = code == null || code.isNull(i) ? 0 : code.getInt(i);
                x.mm = sum == null || sum.isNull(i) ? 0 : sum.getDouble(i);
                x.prob = prob == null || prob.isNull(i) ? -1 : prob.getInt(i);
                out[i] = x;
            }
            return out;
        } catch (Exception e) { return null; }
    }

    // ---- presentation helpers ----

    static final int SUN = 0, PARTLY = 1, CLOUD = 2, DRIZZLE = 3, RAIN = 4, STORM = 5, SNOW = 6;

    static int icon(Day d) {
        int c = d.code;
        if (c >= 95) return STORM;
        if ((c >= 71 && c <= 77) || c == 85 || c == 86) return SNOW;
        if (c == 65 || c == 67 || c == 82) return RAIN;
        if ((c >= 61 && c <= 66) || (c >= 80 && c <= 81)) return d.mm >= 3 ? RAIN : DRIZZLE;
        if (c >= 51 && c <= 57) return DRIZZLE;
        if (c == 3 || c == 45 || c == 48) return CLOUD;
        if (c == 2) return PARTLY;
        return SUN;
    }

    static boolean rainy(Day d) {
        int i = icon(d);
        return i == DRIZZLE || i == RAIN || i == STORM || d.mm >= 1 || d.prob >= 50;
    }

    static String describe(Day d) {
        switch (icon(d)) {
            case STORM: return "סופות רעמים";
            case SNOW: return "שלג";
            case RAIN: return "גשם";
            case DRIZZLE: return "גשם קל";
            case CLOUD: return "מעונן";
            case PARTLY: return "מעונן חלקית";
            default: return "בהיר";
        }
    }
}
