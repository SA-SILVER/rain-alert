package com.sasilver.rainalert.core;

/**
 * Far from the weather radar (Beit Dagan) the beam passes high above low rain clouds and hills
 * block part of it, so rain looks weaker than it is (Golan, Upper Galilee, Arava).
 * There the app lowers the rain threshold and doesn't call the rain "drizzle".
 */
public final class RadarRange {
    private RadarRange() {}

    static final double RADAR_LAT = 32.007, RADAR_LON = 34.814;   // IMS rain radar, Beit Dagan
    public static final double FAR_KM = 90;
    static final double REGION_KM = 400;                           // outside this, other radars apply
    public static final int THRESHOLD_DROP = 8;                    // dBZ

    public static double distanceKm(double lat, double lon) {
        double p1 = Math.toRadians(RADAR_LAT), p2 = Math.toRadians(lat);
        double dp = p2 - p1, dl = Math.toRadians(lon - RADAR_LON);
        double a = Math.sin(dp / 2) * Math.sin(dp / 2) + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) * Math.sin(dl / 2);
        return 6371 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    public static boolean far(double lat, double lon) {
        double d = distanceKm(lat, lon);
        return d > FAR_KM && d < REGION_KM;
    }

    /** The rain threshold to use at this place (never below 10 dBZ). */
    public static int threshold(int chosen, double lat, double lon) {
        return far(lat, lon) ? Math.max(10, chosen - THRESHOLD_DROP) : chosen;
    }
}
