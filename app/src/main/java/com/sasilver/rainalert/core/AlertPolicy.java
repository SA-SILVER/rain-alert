package com.sasilver.rainalert.core;

/**
 * Decides when to notify. A "rain event" is a run of rainy forecasts with gaps
 * shorter than QUIET_GAP_MS. Within one event the user gets at most one alert
 * per level, so a silent alert at home can still be followed by a normal alert
 * after leaving, if the rain is still coming.
 */
public final class AlertPolicy {
    private AlertPolicy() {}

    public static final long QUIET_GAP_MS = 40 * 60_000L;
    public static final int NONE = 0, SILENT = 1, LOUD = 2;

    public static final class State {
        public long lastRainyAt;
        public int eventLevel;
        public State(long lastRainyAt, int eventLevel) { this.lastRainyAt = lastRainyAt; this.eventLevel = eventLevel; }
    }

    /**
     * @param desired level allowed right now (LOUD normally, SILENT/NONE under a roof)
     * @return level to notify with now, or NONE. Updates the state.
     */
    public static int onCheck(State s, boolean rainy, long now, int desired) {
        if (!rainy) return NONE;
        if (now - s.lastRainyAt > QUIET_GAP_MS) s.eventLevel = NONE;
        s.lastRainyAt = now;
        if (desired > s.eventLevel) {
            s.eventLevel = desired;
            return desired;
        }
        return NONE;
    }

    /** Minute-of-day window that may wrap midnight; from == to means no window. */
    public static boolean inWindow(int minute, int from, int to) {
        if (from == to) return false;
        return from < to ? (minute >= from && minute < to) : (minute >= from || minute < to);
    }

    public static double distanceM(double lat1, double lon1, double lat2, double lon2) {
        double r = 6371000, p1 = Math.toRadians(lat1), p2 = Math.toRadians(lat2);
        double dp = p2 - p1, dl = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dp / 2) * Math.sin(dp / 2) + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) * Math.sin(dl / 2);
        return 2 * r * Math.asin(Math.min(1, Math.sqrt(a)));
    }
}
