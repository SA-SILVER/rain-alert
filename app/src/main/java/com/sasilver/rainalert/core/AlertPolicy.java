package com.sasilver.rainalert.core;

/**
 * Decides when to notify.
 * - A new shower: rain is expected after at least NEW_SHOWER_GAP_MS without any rain forecast.
 * - More rain coming: it is dry at the user now, rain is on its way again, and the last
 *   alert was more than REALERT_MS ago (long rainy days with breaks get new alerts).
 * - Within one shower the user gets at most one alert per level, so a silent alert at home
 *   can still be followed by a normal alert after leaving.
 */
public final class AlertPolicy {
    private AlertPolicy() {}

    public static final long NEW_SHOWER_GAP_MS = 20 * 60_000L;
    public static final long REALERT_MS = 30 * 60_000L;
    public static final int NONE = 0, SILENT = 1, LOUD = 2;

    /** Why the last decision was made (for the in-app log). */
    public static final int R_DRY = 0, R_ALERT = 1, R_ALREADY = 2, R_MUTED = 3, R_REMIND = 4;

    public static final class State {
        public long lastRainyAt, lastAlertAt;
        public int eventLevel, reason;
        public State(long lastRainyAt, int eventLevel, long lastAlertAt) {
            this.lastRainyAt = lastRainyAt; this.eventLevel = eventLevel; this.lastAlertAt = lastAlertAt;
        }
    }

    /**
     * @param rainy    rain expected at the user within the lookahead (including now)
     * @param arriving it is dry at the user now and rain is on its way
     * @param desired  level allowed right now (LOUD normally, SILENT/NONE under a roof)
     * @return level to notify with now, or NONE. Updates the state.
     */
    public static int onCheck(State s, boolean rainy, boolean arriving, long now, int desired) {
        return onCheck(s, rainy, arriving, now, desired, 0);
    }

    /**
     * @param remindMs while the rain goes on, remind every this long (0 = never). Reminders are
     *                 only sent when a normal alert is allowed (not under a roof).
     */
    public static int onCheck(State s, boolean rainy, boolean arriving, long now, int desired, long remindMs) {
        if (!rainy) { s.reason = R_DRY; return NONE; }
        if (s.lastAlertAt <= 0) s.eventLevel = NONE;   // no alert on record: nothing to hold back
        boolean newShower = now - s.lastRainyAt > NEW_SHOWER_GAP_MS;
        s.lastRainyAt = now;
        if (newShower || (arriving && now - s.lastAlertAt > REALERT_MS)) s.eventLevel = NONE;
        if (desired > s.eventLevel) {
            s.eventLevel = desired;
            s.lastAlertAt = now;
            s.reason = R_ALERT;
            return desired;
        }
        if (remindMs > 0 && desired == LOUD && s.eventLevel == LOUD
                && now - s.lastAlertAt >= remindMs - 90_000L) {      // small slack: checks are not exactly on time
            s.lastAlertAt = now;
            s.reason = R_REMIND;
            return LOUD;
        }
        s.reason = desired == NONE ? R_MUTED : R_ALREADY;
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
