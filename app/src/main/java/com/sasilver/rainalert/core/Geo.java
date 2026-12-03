package com.sasilver.rainalert.core;

/** Web-Mercator helpers for 256px tiles. */
public final class Geo {
    private Geo() {}

    public static double worldPx(int zoom) { return 256.0 * (1L << zoom); }

    public static double pixelX(double lon, int zoom) {
        return (lon + 180.0) / 360.0 * worldPx(zoom);
    }

    public static double pixelY(double lat, int zoom) {
        double r = Math.toRadians(lat);
        return (1.0 - Math.log(Math.tan(r) + 1.0 / Math.cos(r)) / Math.PI) / 2.0 * worldPx(zoom);
    }

    public static double kmPerPixel(double lat, int zoom) {
        return 40075.016686 * Math.cos(Math.toRadians(lat)) / worldPx(zoom);
    }
}
