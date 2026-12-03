package com.sasilver.rainalert.core;

import java.util.HashMap;
import java.util.Map;

/**
 * Converts RainViewer "Universal Blue" (scheme 2, options 0_0) pixels back to dBZ.
 * Table source: https://www.rainviewer.com/files/rainviewer_api_colors_table.csv
 */
public final class RadarColors {
    private RadarColors() {}

    /** Marker for "no precipitation" (transparent pixel). */
    public static final byte NONE = Byte.MIN_VALUE;

    private static final int MIN_DBZ = -10;
    // RGBA hex for dBZ -10 .. 64 (65+ is white).
    private static final String[] TABLE = {
        "63615914","66635a19","69665c1e","6c685d24","6f6b5f29","726e612e","75706234","78736439",
        "7c75653e","7f786744","827b6949","857d6a4e","88806c54","8b826d59","8e856f5e","92887164",
        "9e93756e","aa9e7978","b6a97e82","c2b4828c","cec08796","d2c48ba0","d6c88faa","dacc93b4",
        "ded097be","88ddeeff","6cd1ebff","51c5e8ff","36bae5ff","1baee2ff","00a3e0ff","009ad5ff",
        "0091caff","0088bfff","007fb4ff","0077aaff","0070a3ff","00699cff","006295ff","005b8eff",
        "005588ff","005180ff","004e78ff","004a70ff","004768ff","ffee00ff","ffe000ff","ffd200ff",
        "ffc500ff","ffb700ff","ffaa00ff","ff9f00ff","ff9500ff","ff8b00ff","ff8100ff","ff4400ff",
        "f23600ff","e62800ff","d91b00ff","cd0d00ff","c10000ff","a80000ff","8f0000ff","760000ff",
        "5d0000ff","ffaaffff","ff9fffff","ff95ffff","ff8bffff","ff81ffff","ff77ffff","ff6cffff",
        "ff62ffff","ff58ffff","ff4effff","ffffffff"
    };
    private static final int[] R = new int[TABLE.length];
    private static final int[] G = new int[TABLE.length];
    private static final int[] B = new int[TABLE.length];
    private static final int[] A = new int[TABLE.length];

    static {
        for (int i = 0; i < TABLE.length; i++) {
            long v = Long.parseLong(TABLE[i], 16);
            R[i] = (int) ((v >> 24) & 0xff);
            G[i] = (int) ((v >> 16) & 0xff);
            B[i] = (int) ((v >> 8) & 0xff);
            A[i] = (int) (v & 0xff);
        }
    }

    private static final Map<Integer, Byte> CACHE = new HashMap<>();

    /** @param argb Android-style ARGB int. */
    public static synchronized byte dbzFromArgb(int argb) {
        int a = (argb >>> 24) & 0xff;
        if (a < 16) return NONE;
        Byte cached = CACHE.get(argb);
        if (cached != null) return cached;
        int r = (argb >> 16) & 0xff, g = (argb >> 8) & 0xff, b = argb & 0xff;
        int best = 0;
        long bestD = Long.MAX_VALUE;
        for (int i = 0; i < TABLE.length; i++) {
            long dr = r - R[i], dg = g - G[i], db = b - B[i], da = a - A[i];
            long d = dr * dr + dg * dg + db * db + 2 * da * da;
            if (d < bestD) { bestD = d; best = i; }
        }
        byte out = (byte) (MIN_DBZ + best);
        if (CACHE.size() < 20000) CACHE.put(argb, out);
        return out;
    }

    // Single-hue sequential ramp for a dark map: brighter = heavier (no rainbow).
    private static final int[] RAMP_DBZ = {15, 25, 35, 45, 55};
    private static final int[] RAMP_ARGB = {0x8C1A4E8A, 0xBF2F86C8, 0xD95FB8EC, 0xF2B5E3FA, 0xFFFFFFFF};

    /** Map colour for a dBZ value, transparent below 15 dBZ (or 10 when includeDrizzle). */
    public static int rampArgb(int dbz, boolean includeDrizzle) {
        if (dbz == NONE || dbz < (includeDrizzle ? 10 : 15)) return 0;
        if (dbz <= RAMP_DBZ[0]) return dbz < 15 ? 0x591A4E8A : RAMP_ARGB[0];
        for (int i = 1; i < RAMP_DBZ.length; i++) {
            if (dbz <= RAMP_DBZ[i]) {
                float t = (dbz - RAMP_DBZ[i - 1]) / (float) (RAMP_DBZ[i] - RAMP_DBZ[i - 1]);
                return lerp(RAMP_ARGB[i - 1], RAMP_ARGB[i], t);
            }
        }
        return RAMP_ARGB[RAMP_ARGB.length - 1];
    }

    public static int[] rampStops() { return RAMP_ARGB.clone(); }

    private static int lerp(int a, int b, float t) {
        int r = 0;
        for (int sh = 0; sh <= 24; sh += 8) {
            int ca = (a >>> sh) & 0xff, cb = (b >>> sh) & 0xff;
            r |= (Math.round(ca + (cb - ca) * t) & 0xff) << sh;
        }
        return r;
    }

    /** ARGB for a dBZ value (used for drawing the preview). */
    public static int argbForDbz(int dbz) {
        int i = Math.max(0, Math.min(TABLE.length - 1, dbz - MIN_DBZ));
        return (A[i] << 24) | (R[i] << 16) | (G[i] << 8) | B[i];
    }
}
