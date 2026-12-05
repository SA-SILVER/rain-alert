import com.sasilver.rainalert.core.*;
import java.util.*;

/** Plain-Java tests for the nowcast core (run with javac/java, no Android needed). */
public class NowcastTest {
    static int fails = 0;
    static final int W = 512, H = 512;
    static final double UX = 256, UY = 256;
    static final double KM = Geo.kmPerPixel(32.08, 7);

    static void check(boolean ok, String msg) {
        System.out.println((ok ? "PASS " : "FAIL ") + msg);
        if (!ok) fails++;
    }

    /** Field of cells: each {cx, cy, radius, dbz}; shifted by (sx, sy) pixels. */
    static RadarGrid frame(long t, double[][] cells, double sx, double sy) {
        int[] argb = new int[W * H];
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
            int best = Integer.MIN_VALUE;
            for (double[] c : cells) {
                double d = Math.hypot(x - (c[0] + sx), y - (c[1] + sy));
                if (d <= c[2]) {
                    int v = (int) Math.round(c[3] - 10 * d / c[2]); // stronger in the core
                    best = Math.max(best, v);
                }
            }
            argb[y * W + x] = best == Integer.MIN_VALUE ? 0 : RadarColors.argbForDbz(best);
        }
        return RadarGrid.fromArgb(t, W, H, argb);
    }

    static List<RadarGrid> moving(double[][] cells, double kmh, double headingDeg, long tLast) {
        double pxPerMin = kmh / 60.0 / KM;
        double vx = Math.sin(Math.toRadians(headingDeg)) * pxPerMin;
        double vy = -Math.cos(Math.toRadians(headingDeg)) * pxPerMin;
        List<RadarGrid> f = new ArrayList<>();
        for (int k = 2; k >= 0; k--) {
            double mins = -10 * k;
            f.add(frame(tLast - 600L * k, cells, vx * mins, vy * mins));
        }
        return f;
    }

    public static void main(String[] a) {
        // colour round trip
        boolean rt = true;
        for (int d = -10; d <= 64; d++) if (RadarColors.dbzFromArgb(RadarColors.argbForDbz(d)) != d) rt = false;
        check(rt, "colour table round trip");
        check(RadarColors.dbzFromArgb(0) == RadarColors.NONE, "transparent = no rain");

        long tLast = 1_800_000_000L;
        long now = tLast + 8 * 60; // radar data 8 minutes old

        // 1. cell west of user, moving east 30 km/h
        double[][] cell = {{UX - 25 / KM, UY, 15 / KM, 35}};
        Nowcast.Result r = Nowcast.analyze(moving(cell, 30, 90, tLast), UX, UY, KM, now, 20);
        System.out.printf("   eta=%d speed=%.1f heading=%.0f nearest=%.1fkm %s approaching=%b%n",
                r.minutesUntilRain, r.speedKmh, r.headingDeg, r.nearestRainKm,
                Nowcast.directionHe(r.nearestBearingDeg), r.approaching);
        check(r.motionKnown && Math.abs(r.speedKmh - 30) < 7, "speed ≈ 30 km/h");
        check(Math.abs(r.headingDeg - 90) < 20, "moving east");
        check(r.minutesUntilRain >= 3 && r.minutesUntilRain <= 12, "rain expected within ~3-12 min");
        check(r.approaching, "approaching");
        check(Nowcast.directionHe(r.nearestBearingDeg).equals("מערב"), "rain is to the west");

        // 1b. two cells: a near one east of the user moving away, a far one west coming in
        double[][] two = {{UX + 6 / KM, UY, 4 / KM, 30}, {UX - 22 / KM, UY, 14 / KM, 35}};
        r = Nowcast.analyze(moving(two, 30, 90, tLast), UX, UY, KM, now, 20);
        System.out.printf("   two cells: eta=%d nearest=%.1fkm %s incoming=%.1fkm %s%n", r.minutesUntilRain,
                r.nearestRainKm, Nowcast.directionHe(r.nearestBearingDeg), r.incomingKm, Nowcast.directionHe(r.incomingBearingDeg));
        check(r.hasIncoming && Nowcast.directionHe(r.incomingBearingDeg).equals("מערב"), "incoming rain is the western cell");
        check(Nowcast.directionHe(r.nearestBearingDeg).equals("מזרח"), "nearest rain is the eastern cell (moving away)");

        // 2. same cell, moving west (away)
        r = Nowcast.analyze(moving(cell, 30, 270, tLast), UX, UY, KM, now, 20);
        check(r.minutesUntilRain == -1, "moving away -> no alert (eta=" + r.minutesUntilRain + ")");
        check(!r.approaching, "not approaching");

        // 3. raining on the user now
        double[][] over = {{UX, UY, 20 / KM, 40}};
        r = Nowcast.analyze(moving(over, 20, 45, tLast), UX, UY, KM, now, 20);
        check(r.minutesUntilRain == 0, "raining now -> 0 (got " + r.minutesUntilRain + ")");

        // 4. no rain at all
        r = Nowcast.analyze(moving(new double[0][], 20, 45, tLast), UX, UY, KM, now, 20);
        check(r.minutesUntilRain == -1 && r.nearestRainKm < 0, "dry -> nothing");

        // 5. stale data
        r = Nowcast.analyze(moving(cell, 30, 90, tLast), UX, UY, KM, tLast + 70 * 60, 20);
        check(r.stale && !r.rainExpected(), "stale data -> no alert");

        // 6. textured field moving north-east 50 km/h, user far from rain
        Random rnd = new Random(7);
        double[][] many = new double[40][];
        for (int i = 0; i < many.length; i++) {
            double cx, cy;
            do { cx = 60 + rnd.nextDouble() * 392; cy = 60 + rnd.nextDouble() * 392; }
            while (Math.hypot(cx - UX, cy - UY) < 45);
            many[i] = new double[]{cx, cy, 4 + rnd.nextDouble() * 8, 25 + rnd.nextDouble() * 20};
        }
        r = Nowcast.analyze(moving(many, 50, 45, tLast), UX, UY, KM, now, 20);
        System.out.printf("   field speed=%.1f heading=%.0f eta=%d%n", r.speedKmh, r.headingDeg, r.minutesUntilRain);
        check(Math.abs(r.speedKmh - 50) < 8 && Math.abs(r.headingDeg - 45) < 15, "field motion ≈ 50 km/h NE");

        // 7. light drizzle below threshold should not alert at 20, but should at 10
        double[][] drizzle = {{UX, UY, 10 / KM, 16}};
        r = Nowcast.analyze(moving(drizzle, 10, 0, tLast), UX, UY, KM, now, 20);
        check(r.minutesUntilRain == -1, "drizzle ignored at threshold 20");
        r = Nowcast.analyze(moving(drizzle, 10, 0, tLast), UX, UY, KM, now, 10);
        check(r.minutesUntilRain == 0, "drizzle counted at threshold 10");

        // ---- alert policy ("קורת גג") ----
        long T = 1_000_000_000L, MIN = 60_000L;
        AlertPolicy.State st = new AlertPolicy.State(0, 0, 0);
        check(AlertPolicy.onCheck(st, true, true, T, AlertPolicy.LOUD) == AlertPolicy.LOUD, "first rain -> loud alert");
        check(AlertPolicy.onCheck(st, true, true, T + 5 * MIN, AlertPolicy.LOUD) == AlertPolicy.NONE, "same shower -> no repeat");
        check(AlertPolicy.onCheck(st, true, false, T + 10 * MIN, AlertPolicy.LOUD) == AlertPolicy.NONE, "raining -> no repeat");
        check(AlertPolicy.onCheck(st, false, false, T + 15 * MIN, AlertPolicy.LOUD) == AlertPolicy.NONE, "dry -> nothing");
        check(AlertPolicy.onCheck(st, true, true, T + 25 * MIN, AlertPolicy.LOUD) == AlertPolicy.NONE, "15 min gap, 25 since alert -> same shower");
        check(AlertPolicy.onCheck(st, true, true, T + 50 * MIN, AlertPolicy.LOUD) == AlertPolicy.LOUD, "25 min dry -> new shower alert");
        // long rainy day: forecasts never dry for 20 min, but a break with rain arriving again
        st = new AlertPolicy.State(0, 0, 0);
        AlertPolicy.onCheck(st, true, true, T, AlertPolicy.LOUD);
        for (int m = 5; m <= 30; m += 5) AlertPolicy.onCheck(st, true, false, T + m * MIN, AlertPolicy.LOUD);
        check(AlertPolicy.onCheck(st, true, true, T + 35 * MIN, AlertPolicy.LOUD) == AlertPolicy.LOUD, "rainy day, rain arriving again 35 min later -> alert");
        // reminders while the rain goes on (every 15 minutes)
        st = new AlertPolicy.State(0, 0, 0);
        long R = 15 * MIN;
        check(AlertPolicy.onCheck(st, true, false, T, AlertPolicy.LOUD, R) == AlertPolicy.LOUD, "rain starts -> alert");
        check(AlertPolicy.onCheck(st, true, false, T + 5 * MIN, AlertPolicy.LOUD, R) == AlertPolicy.NONE, "5 min later -> nothing");
        check(AlertPolicy.onCheck(st, true, false, T + 10 * MIN, AlertPolicy.LOUD, R) == AlertPolicy.NONE, "10 min later -> nothing");
        check(AlertPolicy.onCheck(st, true, false, T + 15 * MIN, AlertPolicy.LOUD, R) == AlertPolicy.LOUD && st.reason == AlertPolicy.R_REMIND, "15 min later -> reminder");
        check(AlertPolicy.onCheck(st, true, false, T + 29 * MIN, AlertPolicy.LOUD, R) == AlertPolicy.LOUD, "14 min after (slack) -> reminder");
        check(AlertPolicy.onCheck(st, true, false, T + 35 * MIN, AlertPolicy.SILENT, R) == AlertPolicy.NONE, "under a roof -> no reminder");
        st = new AlertPolicy.State(0, 0, 0);
        AlertPolicy.onCheck(st, true, false, T, AlertPolicy.LOUD, 0);
        check(AlertPolicy.onCheck(st, true, false, T + 20 * MIN, AlertPolicy.LOUD, 0) == AlertPolicy.NONE, "reminders off -> nothing");
        // state left by an older version: level set, but no alert time on record
        st = new AlertPolicy.State(T - 5 * MIN, AlertPolicy.LOUD, 0);
        check(AlertPolicy.onCheck(st, true, false, T, AlertPolicy.LOUD) == AlertPolicy.LOUD, "old state without alert time -> alert now");
        st = new AlertPolicy.State(0, 0, 0);
        check(AlertPolicy.onCheck(st, true, true, T, AlertPolicy.NONE) == AlertPolicy.NONE && st.reason == AlertPolicy.R_MUTED, "under roof, mode none -> no alert");
        check(AlertPolicy.onCheck(st, true, true, T + 5 * MIN, AlertPolicy.LOUD) == AlertPolicy.LOUD, "left the roof, rain still coming -> loud");
        st = new AlertPolicy.State(0, 0, 0);
        check(AlertPolicy.onCheck(st, true, true, T, AlertPolicy.SILENT) == AlertPolicy.SILENT, "under roof, silent mode -> silent alert");
        check(AlertPolicy.onCheck(st, true, true, T + 5 * MIN, AlertPolicy.SILENT) == AlertPolicy.NONE && st.reason == AlertPolicy.R_ALREADY, "silent not repeated");
        check(AlertPolicy.onCheck(st, true, true, T + 10 * MIN, AlertPolicy.LOUD) == AlertPolicy.LOUD, "silent then outside -> loud");
        check(AlertPolicy.inWindow(23 * 60 + 30, 23 * 60, 7 * 60) && AlertPolicy.inWindow(3 * 60, 23 * 60, 7 * 60)
                && !AlertPolicy.inWindow(12 * 60, 23 * 60, 7 * 60) && !AlertPolicy.inWindow(7 * 60, 23 * 60, 7 * 60),
                "sleep window across midnight");
        check(AlertPolicy.inWindow(14 * 60, 13 * 60, 15 * 60) && !AlertPolicy.inWindow(15 * 60, 13 * 60, 15 * 60), "daytime window");
        double dm = AlertPolicy.distanceM(32.0800, 34.7800, 32.0809, 34.7800);
        check(Math.abs(dm - 100) < 3, "distance ≈ 100 m (" + Math.round(dm) + ")");

        // timing
        List<RadarGrid> fr = moving(many, 50, 45, tLast);
        long t0 = System.nanoTime();
        for (int i = 0; i < 10; i++) Nowcast.analyze(fr, UX, UY, KM, now, 20);
        System.out.printf("   avg analyze time: %.1f ms%n", (System.nanoTime() - t0) / 1e7);

        System.out.println(fails == 0 ? "ALL PASSED" : fails + " FAILED");
        System.exit(fails == 0 ? 0 : 1);
    }
}
