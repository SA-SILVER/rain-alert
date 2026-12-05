package com.sasilver.rainalert;

import android.graphics.Bitmap;

import com.sasilver.rainalert.core.RadarColors;
import com.sasilver.rainalert.core.RadarGrid;

/**
 * Turns a radar frame into clear rain areas: three levels (light, moderate, heavy),
 * each a smooth filled shape with a brighter outline, see-through so the map shows.
 */
final class RainShapes {
    private RainShapes() {}

    private static final int[] FILL_DARK = {0x735BB8F0, 0xBF1E7FD6, 0xE6FFB020};
    private static final int[] EDGE_DARK = {0xFF8FD0F7, 0xFF64B3F2, 0xFFFFD27A};
    private static final int[] FILL_LIGHT = {0x665BB8F0, 0xB31E7FD6, 0xD9FFA000};
    private static final int[] EDGE_LIGHT = {0xFF2E8FE6, 0xFF1565C0, 0xFFC77700};
    static final int[] SOLID = {0xFF5BB8F0, 0xFF1E7FD6, 0xFFFFB020};   // for the legend
    static final String[] NAMES = {"קל", "בינוני", "חזק"};

    /**
     * @param cropKm half-size of the square, around the user
     * @param factor upscaling (smoother edges)
     */
    static Bitmap render(RadarGrid g, double ux, double uy, double kmPerPx, double cropKm, int factor, boolean drizzle) {
        int r = (int) Math.ceil(cropKm / kmPerPx) + 1;
        int size = 2 * r + 1;
        int cx = (int) Math.round(ux), cy = (int) Math.round(uy);
        float[] v = new float[size * size];
        for (int y = 0; y < size; y++)
            for (int x = 0; x < size; x++) {
                int d = g.at(cx - r + x, cy - r + y);
                v[y * size + x] = d == RadarColors.NONE ? -5 : d;
            }
        v = blur(v, size);

        float light = drizzle ? 10 : 15;
        float[] lv = {light, 30, 40};
        int n = size * factor;
        byte[] level = new byte[n * n];
        for (int oy = 0; oy < n; oy++) {
            float fy = (oy + 0.5f) / factor - 0.5f;
            int y0 = Math.max(0, Math.min(size - 2, (int) Math.floor(fy)));
            float ty = Math.max(0, Math.min(1, fy - y0));
            for (int ox = 0; ox < n; ox++) {
                float fx = (ox + 0.5f) / factor - 0.5f;
                int x0 = Math.max(0, Math.min(size - 2, (int) Math.floor(fx)));
                float tx = Math.max(0, Math.min(1, fx - x0));
                float a = v[y0 * size + x0], b = v[y0 * size + x0 + 1];
                float c = v[(y0 + 1) * size + x0], d = v[(y0 + 1) * size + x0 + 1];
                float val = (a * (1 - tx) + b * tx) * (1 - ty) + (c * (1 - tx) + d * tx) * ty;
                level[oy * n + ox] = (byte) (val >= lv[2] ? 3 : val >= lv[1] ? 2 : val >= lv[0] ? 1 : 0);
            }
        }
        int[] FILL = Ui.dark ? FILL_DARK : FILL_LIGHT, EDGE = Ui.dark ? EDGE_DARK : EDGE_LIGHT;
        int[] px = new int[n * n];
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                int L = level[y * n + x];
                if (L == 0) continue;
                boolean edge = (x > 0 && level[y * n + x - 1] < L) || (x < n - 1 && level[y * n + x + 1] < L)
                        || (y > 0 && level[(y - 1) * n + x] < L) || (y < n - 1 && level[(y + 1) * n + x] < L);
                px[y * n + x] = edge ? EDGE[L - 1] : FILL[L - 1];
            }
        }
        return Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888);
    }

    private static float[] blur(float[] v, int n) {
        float[] o = new float[v.length];
        for (int y = 0; y < n; y++)
            for (int x = 0; x < n; x++) {
                float s = 0; int c = 0;
                for (int dy = -1; dy <= 1; dy++)
                    for (int dx = -1; dx <= 1; dx++) {
                        int xx = x + dx, yy = y + dy;
                        if (xx < 0 || yy < 0 || xx >= n || yy >= n) continue;
                        float w = (dx == 0 && dy == 0) ? 2 : 1;
                        s += v[yy * n + xx] * w; c += w;
                    }
                o[y * n + x] = s / c;
            }
        return o;
    }
}
