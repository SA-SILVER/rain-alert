package com.sasilver.rainalert.core;

import java.util.List;

/**
 * Very small radar nowcast: estimates how the rain field moves between two
 * past radar frames (block matching) and extrapolates it forward to see
 * whether rain reaches the user's position in the next few minutes.
 */
public final class Nowcast {
    private Nowcast() {}

    public static final int LOOKAHEAD_MIN = 15;
    public static final double MAX_SPEED_KMH = 130;
    public static final int STALE_AFTER_MIN = 45;

    public static final class Result {
        /** Minutes from now until rain >= threshold (0 = raining now), or -1 if none expected. */
        public int minutesUntilRain = -1;
        /** Strongest dBZ expected at the user in the lookahead window (NONE if dry). */
        public int peakDbz = RadarColors.NONE;
        /** Far from the radar: rain probably stronger than it looks (set by the caller). */
        public boolean farFromRadar;
        /** dBZ at the user's position in the latest frame. */
        public int dbzAtUserLatest = RadarColors.NONE;
        /** Age of the latest radar frame in minutes. */
        public double dataAgeMin;
        public boolean stale;
        public boolean motionKnown;
        /** Motion in pixels per minute (x to east, y to south). */
        public double vx, vy;
        public double speedKmh;
        /** Direction the rain is moving TO, degrees clockwise from north. */
        public double headingDeg;
        /** Nearest rain >= threshold in the latest frame (km), or -1 if none in range. */
        public double nearestRainKm = -1;
        /** Bearing from user to nearest rain, degrees clockwise from north. */
        public double nearestBearingDeg;
        /** The rain that is expected to reach the user, where it is in the latest radar frame. */
        public boolean hasIncoming;
        public double incomingKm, incomingBearingDeg;
        /** True if the nearest rain is moving toward the user. */
        public boolean approaching;
        public int threshold;
        /** Strongest dBZ expected at the user for each minute 0..LOOKAHEAD (NONE = dry). */
        public int[] minuteDbz = new int[LOOKAHEAD_MIN + 1];
        { java.util.Arrays.fill(minuteDbz, RadarColors.NONE); }

        public boolean rainExpected() { return !stale && minutesUntilRain >= 0; }
    }

    /**
     * @param frames past radar frames, oldest first, all the same size and geometry
     * @param ux user pixel x in the frames
     * @param uy user pixel y in the frames
     * @param kmPerPx kilometres per pixel at the user's latitude
     * @param nowSec current time (unix seconds)
     * @param thresholdDbz minimum dBZ counted as rain
     */
    public static Result analyze(List<RadarGrid> frames, double ux, double uy, double kmPerPx,
                                 long nowSec, int thresholdDbz) {
        Result res = new Result();
        res.threshold = thresholdDbz;
        if (frames == null || frames.isEmpty()) { res.stale = true; return res; }
        RadarGrid last = frames.get(frames.size() - 1);
        res.dataAgeMin = Math.max(0, (nowSec - last.timeSec) / 60.0);
        res.stale = res.dataAgeMin > STALE_AFTER_MIN;

        // ---- motion -------------------------------------------------------
        RadarGrid ref = null;
        for (RadarGrid f : frames) {
            double dt = (last.timeSec - f.timeSec) / 60.0;
            if (dt >= 9 && dt <= 31) { ref = f; break; } // oldest frame in range (≈20 min preferred)
        }
        int windowR = (int) Math.round(110 / kmPerPx); // ~110 km
        windowR = Math.min(windowR, Math.min(last.w, last.h) / 2);
        if (ref != null) estimateMotion(ref, last, ux, uy, kmPerPx, windowR, res);
        res.speedKmh = Math.hypot(res.vx, res.vy) * kmPerPx * 60.0;
        res.headingDeg = norm(Math.toDegrees(Math.atan2(res.vx, -res.vy)));

        // ---- current state at the user -------------------------------------
        res.dbzAtUserLatest = maxInDisc(last, ux, uy, 1.5);

        // ---- extrapolate ---------------------------------------------------
        for (int m = 0; m <= LOOKAHEAD_MIN; m++) {
            double horizon = res.dataAgeMin + m;
            double sx = ux - res.vx * horizon;
            double sy = uy - res.vy * horizon;
            double r = res.motionKnown ? 1.5 + 0.12 * horizon : 2.0 + 0.15 * horizon;
            int v = maxInDisc(last, sx, sy, r / kmPerPx); // r is in km
            res.minuteDbz[m] = res.stale ? RadarColors.NONE : v;
            if (v != RadarColors.NONE && v >= thresholdDbz) {
                if (res.minutesUntilRain < 0) {
                    res.minutesUntilRain = m;
                    double[] at = nearestRainInDisc(last, sx, sy, r / kmPerPx, thresholdDbz);
                    double ix = at != null ? at[0] : sx, iy = at != null ? at[1] : sy;
                    res.hasIncoming = true;
                    res.incomingKm = Math.hypot(ix - ux, iy - uy) * kmPerPx;
                    res.incomingBearingDeg = norm(Math.toDegrees(Math.atan2(ix - ux, -(iy - uy))));
                }
                if (res.peakDbz == RadarColors.NONE || v > res.peakDbz) res.peakDbz = v;
            }
        }

        // ---- nearest rain ---------------------------------------------------
        double best = Double.MAX_VALUE;
        int bx = 0, by = 0;
        int x0 = Math.max(0, (int) (ux - windowR)), x1 = Math.min(last.w - 1, (int) (ux + windowR));
        int y0 = Math.max(0, (int) (uy - windowR)), y1 = Math.min(last.h - 1, (int) (uy + windowR));
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                int v = last.dbz[y * last.w + x];
                if (v == RadarColors.NONE || v < thresholdDbz) continue;
                double d = (x - ux) * (x - ux) + (y - uy) * (y - uy);
                if (d < best) { best = d; bx = x; by = y; }
            }
        }
        if (best != Double.MAX_VALUE) {
            res.nearestRainKm = Math.sqrt(best) * kmPerPx;
            res.nearestBearingDeg = norm(Math.toDegrees(Math.atan2(bx - ux, -(by - uy))));
            res.approaching = res.motionKnown && res.speedKmh > 3
                    && ((ux - bx) * res.vx + (uy - by) * res.vy) > 0;
        }
        return res;
    }

    private static void estimateMotion(RadarGrid ref, RadarGrid last, double ux, double uy,
                                       double kmPerPx, int windowR, Result res) {
        double dtMin = (last.timeSec - ref.timeSec) / 60.0;
        int maxShift = (int) Math.ceil(MAX_SPEED_KMH * dtMin / 60.0 / kmPerPx);
        int step = 2;
        int cx = (int) Math.round(ux), cy = (int) Math.round(uy);

        // collect sample points where there is rain in either frame
        int n = 0;
        int[] px = new int[(2 * windowR / step + 2) * (2 * windowR / step + 2)];
        int[] py = new int[px.length];
        int rainy = 0;
        for (int y = cy - windowR; y <= cy + windowR; y += step) {
            for (int x = cx - windowR; x <= cx + windowR; x += step) {
                if ((x - cx) * (x - cx) + (y - cy) * (y - cy) > windowR * windowR) continue;
                if (x < 0 || y < 0 || x >= last.w || y >= last.h) continue;
                px[n] = x; py[n] = y; n++;
                if (last.energy(x, y) >= 15) rainy++;
            }
        }
        if (rainy < 25) return; // not enough rain to track

        long bestScore = Long.MAX_VALUE;
        int bdx = 0, bdy = 0;
        for (int dy = -maxShift; dy <= maxShift; dy++) {
            for (int dx = -maxShift; dx <= maxShift; dx++) {
                if (dx * dx + dy * dy > maxShift * maxShift) continue;
                long s = 0;
                boolean complete = true;
                for (int i = 0; i < n; i++) {
                    int a = last.energy(px[i], py[i]);
                    int b = ref.energy(px[i] - dx, py[i] - dy);
                    s += Math.abs(a - b);
                    if (s > bestScore) { complete = false; break; }
                }
                if (!complete) continue;
                if (s < bestScore || (s == bestScore && dx * dx + dy * dy < bdx * bdx + bdy * bdy)) {
                    bestScore = s; bdx = dx; bdy = dy;
                }
            }
        }
        if (bdx == 0 && bdy == 0) {
            res.motionKnown = true;
            return;
        }
        // reject matches on the edge of the search area (likely unreliable)
        if (bdx * bdx + bdy * bdy >= (maxShift - 1) * (maxShift - 1)) return;
        res.motionKnown = true;
        res.vx = bdx / dtMin;
        res.vy = bdy / dtMin;
    }

    /** Rain pixel (>= threshold) in the disc that is closest to the disc centre, or null. */
    static double[] nearestRainInDisc(RadarGrid g, double cx, double cy, double rPx, int threshold) {
        int r = (int) Math.ceil(rPx);
        int ix = (int) Math.round(cx), iy = (int) Math.round(cy);
        double best = Double.MAX_VALUE;
        double[] out = null;
        for (int y = iy - r; y <= iy + r; y++) {
            for (int x = ix - r; x <= ix + r; x++) {
                double d = (x - cx) * (x - cx) + (y - cy) * (y - cy);
                if (d > rPx * rPx + 0.5 || d >= best) continue;
                int v = g.at(x, y);
                if (v != RadarColors.NONE && v >= threshold) { best = d; out = new double[]{x, y}; }
            }
        }
        return out;
    }

    /** Max dBZ in a disc (radius in pixels), NONE if no rain. */
    static int maxInDisc(RadarGrid g, double cx, double cy, double rPx) {
        int best = RadarColors.NONE;
        int r = (int) Math.ceil(rPx);
        int ix = (int) Math.round(cx), iy = (int) Math.round(cy);
        double r2 = rPx * rPx;
        for (int y = iy - r; y <= iy + r; y++) {
            for (int x = ix - r; x <= ix + r; x++) {
                double ddx = x - cx, ddy = y - cy;
                if (ddx * ddx + ddy * ddy > r2 + 0.5) continue;
                int v = g.at(x, y);
                if (v != RadarColors.NONE && (best == RadarColors.NONE || v > best)) best = v;
            }
        }
        return best;
    }

    private static double norm(double deg) {
        deg %= 360;
        return deg < 0 ? deg + 360 : deg;
    }

    // ---- Hebrew text helpers (shared by service and UI) ----------------------

    public static String intensityHe(int dbz) {
        if (dbz == RadarColors.NONE) return "";
        if (dbz < 20) return "טפטוף";
        if (dbz < 30) return "גשם קל";
        if (dbz < 40) return "גשם בינוני";
        if (dbz < 50) return "גשם חזק";
        return "גשם עז מאוד (ייתכן ברד)";
    }

    public static String directionHe(double deg) {
        String[] d = {"צפון", "צפון-מזרח", "מזרח", "דרום-מזרח", "דרום", "דרום-מערב", "מערב", "צפון-מערב"};
        return d[(int) Math.round(norm(deg) / 45.0) % 8];
    }
}
