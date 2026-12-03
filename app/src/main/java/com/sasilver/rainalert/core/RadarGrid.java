package com.sasilver.rainalert.core;

/** A radar frame decoded to dBZ values (RadarColors.NONE = no precipitation). */
public final class RadarGrid {
    public final long timeSec;
    public final int w, h;
    public final byte[] dbz;

    public RadarGrid(long timeSec, int w, int h, byte[] dbz) {
        if (dbz.length != w * h) throw new IllegalArgumentException("size");
        this.timeSec = timeSec;
        this.w = w;
        this.h = h;
        this.dbz = dbz;
    }

    public static RadarGrid fromArgb(long timeSec, int w, int h, int[] argb) {
        byte[] d = new byte[w * h];
        for (int i = 0; i < d.length; i++) d[i] = RadarColors.dbzFromArgb(argb[i]);
        return new RadarGrid(timeSec, w, h, d);
    }

    /** dBZ at (x,y) or NONE when outside / no rain. */
    public int at(int x, int y) {
        if (x < 0 || y < 0 || x >= w || y >= h) return RadarColors.NONE;
        return dbz[y * w + x];
    }

    /** Value used for motion matching: 0 for no rain, otherwise dBZ clamped to 0..70. */
    int energy(int x, int y) {
        int v = at(x, y);
        if (v == RadarColors.NONE || v < 5) return 0;
        return Math.min(v, 70);
    }
}
