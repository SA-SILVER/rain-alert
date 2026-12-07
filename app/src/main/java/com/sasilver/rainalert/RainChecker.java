package com.sasilver.rainalert;

import android.content.Context;
import android.location.Location;

import com.sasilver.rainalert.core.AlertPolicy;
import com.sasilver.rainalert.core.Nowcast;
import com.sasilver.rainalert.core.RadarRange;
import com.sasilver.rainalert.core.RadarColors;
import com.sasilver.rainalert.core.RadarGrid;

import java.util.Locale;

/** One check: location -> radar -> nowcast -> (maybe) notification. */
final class RainChecker {
    private RainChecker() {}

    static final class Outcome {
        Nowcast.Result result;
        RadarGrid latest;
        java.util.List<RadarGrid> frames;
        double ux, uy, kmPerPx, lat, lon;
        String status, detail, roof;
        boolean ok;
    }

    static volatile Outcome last;

    static synchronized Outcome check(Context c, boolean manual) {
        Outcome o = new Outcome();
        long now = System.currentTimeMillis();
        Location loc = LocationHelper.get(c, 15000);
        if (loc == null) {
            if (!manual) {
                Prefs.setBgCheck(c, now, "no_location");
                Prefs.log(c, "בדיקה ברקע: לא התקבל מיקום");
                if (LocationHelper.hasPermission(c) && !RainService.hasBackgroundLocation(c)) Notifier.openOnce(c, "ההתראות לא מקבלות מיקום");
            }
            o.status = "אין מיקום כרגע";
            o.detail = LocationHelper.hasPermission(c)
                    ? "ודא שהמיקום בטלפון פועל. אם הטלפון הופעל מחדש – פתח את האפליקציה פעם אחת."
                    : "צריך לאשר לאפליקציה גישה למיקום.";
            Prefs.saveStatus(c, now, o.status, o.detail);
            last = o;
            return o;
        }
        try {
            RadarClient.Frames f = RadarClient.load(loc.getLatitude(), loc.getLongitude());
            double lat = loc.getLatitude(), lon = loc.getLongitude();
            Nowcast.Result r = Nowcast.analyze(f.grids, f.ux, f.uy, f.kmPerPx, now / 1000,
                    RadarRange.threshold(Prefs.threshold(c), lat, lon));
            r.farFromRadar = RadarRange.far(lat, lon);
            o.result = r;
            o.latest = f.grids.get(f.grids.size() - 1);
            o.frames = f.grids;
            o.ux = f.ux; o.uy = f.uy; o.kmPerPx = f.kmPerPx;
            o.lat = loc.getLatitude(); o.lon = loc.getLongitude();
            o.status = statusText(r);
            o.detail = detailText(r);
            o.ok = true;
        } catch (Exception e) {
            if (!manual) { Prefs.setBgCheck(c, now, "no_network"); Prefs.log(c, "בדיקה ברקע: אין חיבור לנתוני המכ״ם"); }
            o.status = "אין חיבור לנתוני המכ\"ם";
            o.detail = "אנסה שוב בבדיקה הבאה.";
            Prefs.saveStatus(c, now, o.status, o.detail);
            Prefs.setLastForecast(c, -2, -128);
            last = o;
            return o;
        }
        Prefs.saveStatus(c, now, o.status, o.detail);
        Prefs.setLastForecast(c, o.result.stale ? -2 : o.result.minutesUntilRain, o.result.peakDbz);
        try {
            org.json.JSONObject info = new org.json.JSONObject();
            boolean in = o.result.hasIncoming && o.result.minutesUntilRain > 0 && o.result.incomingKm >= 1;
            info.put("near", in ? o.result.incomingKm : o.result.nearestRainKm);
            info.put("bear", in ? o.result.incomingBearingDeg : o.result.nearestBearingDeg);
            info.put("incoming", in);
            info.put("speed", o.result.motionKnown ? o.result.speedKmh : -1);
            info.put("head", o.result.headingDeg);
            info.put("appr", in || o.result.approaching);
            info.put("radarAt", now - (long) (o.result.dataAgeMin * 60_000));
            Prefs.setInfo(c, info.toString());
        } catch (Exception ignored) {}
        String roof = Roof.reason(c, loc, now);
        o.roof = roof;
        Prefs.setLastRoof(c, roof == null ? "" : roof);
        last = o;

        if (!manual) Prefs.setBgCheck(c, now, "ok");
        if (Prefs.enabled(c)) {
            AlertPolicy.State st = new AlertPolicy.State(Prefs.lastRainyAt(c), Prefs.eventLevel(c), Prefs.lastAlertAt(c));
            boolean arriving = o.result.minutesUntilRain > 0;
            int level = AlertPolicy.onCheck(st, o.result.rainExpected(), arriving, now, Roof.desiredLevel(c, roof),
                    Prefs.remindMin(c) * 60_000L);
            Prefs.setLastRainyAt(c, st.lastRainyAt);
            Prefs.setEventLevel(c, st.eventLevel);
            Prefs.setLastAlertAt(c, st.lastAlertAt);
            String what = o.status + (manual ? " (באפליקציה)" : "");
            if (level == AlertPolicy.LOUD && st.reason == AlertPolicy.R_REMIND) {
                String title = o.result.minutesUntilRain == 0 ? "עדיין יורד גשם באזורך" : o.status;
                String err = Notifier.rainAlert(c, title, outlook(o.result) + "\n" + o.detail, false);
                Prefs.log(c, what + " – נשלחה תזכורת" + (err == null ? "" : " (" + err + ")"));
            } else if (level == AlertPolicy.LOUD) {
                String ol = outlook(o.result);
                String err = Notifier.rainAlert(c, o.status, (ol.isEmpty() ? "" : ol + "\n") + o.detail, false);
                Prefs.log(c, what + " – נשלחה התראה" + (err == null ? "" : " (" + err + ")"));
            } else if (level == AlertPolicy.SILENT) {
                String err = Notifier.rainAlert(c, o.status, o.detail + "\nהתראה שקטה: " + roof, true);
                Prefs.log(c, what + " – נשלחה התראה שקטה, " + roof + (err == null ? "" : " (" + err + ")"));
            } else if (st.reason == AlertPolicy.R_ALREADY && (arriving || manual)) {
                boolean today = now - st.lastAlertAt < 12 * 60 * 60_000L;
                Prefs.log(c, what + " – כבר נשלחה התראה על הגשם הזה ב-"
                        + new java.text.SimpleDateFormat(today ? "HH:mm" : "dd/MM HH:mm", Locale.US).format(new java.util.Date(st.lastAlertAt)));
            } else if (st.reason == AlertPolicy.R_MUTED) {
                Prefs.log(c, what + " – בלי התראה: קורת גג (" + roof + ")");
            }
        }
        return o;
    }

    /** When it is raining now: will it stop within the next 15 minutes? */
    static String outlook(Nowcast.Result r) {
        if (r.minutesUntilRain != 0) return "";
        for (int m = 1; m < r.minuteDbz.length; m++) {
            int v = r.minuteDbz[m];
            if (v == RadarColors.NONE || v < r.threshold) return "צפוי להיחלש בעוד כ-" + m + " דקות.";
        }
        return "צפוי להימשך לפחות ברבע השעה הקרובה.";
    }

    static String statusText(Nowcast.Result r) {
        if (r.stale) return "נתוני המכ\"ם לא עדכניים כרגע";
        String kind = Nowcast.intensityHe(r.peakDbz);
        // far from the radar a weak echo can be real rain: don't call it drizzle or light rain
        if (r.farFromRadar && r.peakDbz != RadarColors.NONE && r.peakDbz < 30) kind = "גשם";
        if (r.minutesUntilRain == 0) return "יורד " + (kind.isEmpty() ? "גשם" : kind) + " באזורך עכשיו";
        if (r.minutesUntilRain > 0) {
            return (kind.isEmpty() ? "גשם" : kind) + " צפוי בעוד כ-" + r.minutesUntilRain + " דקות";
        }
        return "אין גשם צפוי ב-15 הדקות הקרובות";
    }

    static String detailText(Nowcast.Result r) {
        StringBuilder sb = new StringBuilder();
        if (r.hasIncoming && r.minutesUntilRain > 0 && r.incomingKm >= 1) {
            // talk about the rain that is coming, not a nearer one that may be moving away
            sb.append(String.format(Locale.US, "הגשם שמגיע אליך נמצא כעת %.0f ק\"מ %s", r.incomingKm, from(r.incomingBearingDeg)));
            if (r.motionKnown && r.speedKmh > 3) sb.append(String.format(Locale.US, " ונע בכ-%.0f קמ\"ש", r.speedKmh));
            sb.append(".");
        } else if (r.nearestRainKm >= 0) {
            sb.append("הגשם הקרוב: ")
              .append(r.nearestRainKm < 1 ? "מעליך" :
                      String.format(Locale.US, "%.0f ק\"מ בכיוון %s", r.nearestRainKm,
                              Nowcast.directionHe(r.nearestBearingDeg)));
            if (r.motionKnown && r.speedKmh > 3) {
                sb.append(String.format(Locale.US, ", נע לכיוון %s בכ-%.0f קמ\"ש",
                        Nowcast.directionHe(r.headingDeg), r.speedKmh));
                if (r.nearestRainKm >= 1) sb.append(r.approaching ? " ומתקרב" : " ולא מתקרב");
            }
            sb.append(".");
        } else {
            sb.append("אין גשם ברדיוס של כ-100 ק\"מ.");
        }
        if (r.farFromRadar && r.minutesUntilRain >= 0)
            sb.append("\nהמכ\"ם רחוק מכאן, ולכן ייתכן שהגשם חזק יותר ממה שמוצג.");
        sb.append(String.format(Locale.US, "\nתמונת מכ\"ם מלפני %.0f דקות.", r.dataAgeMin));
        return sb.toString();
    }

    static String from(double bearing) {
        String d = Nowcast.directionHe(bearing);
        switch (d) {
            case "צפון": return "מצפון";
            case "דרום": return "מדרום";
            case "מזרח": return "ממזרח";
            case "מערב": return "ממערב";
            default: return "מ" + d;
        }
    }

    static boolean dry(Nowcast.Result r) {
        return r == null || r.peakDbz == RadarColors.NONE;
    }
}
