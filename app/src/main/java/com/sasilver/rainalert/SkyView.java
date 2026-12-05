package com.sasilver.rainalert;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

import java.util.Random;

/** Full-screen animated sky behind the content: gradient, clouds, rain / sun / stars. */
final class SkyView extends View {
    enum Mood { RAIN_NOW, RAIN_SOON, DRY_DAY, DRY_NIGHT, NEUTRAL }

    private Mood mood = Mood.NEUTRAL;
    private final Paint bg = new Paint(), p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;
    private final Random rnd = new Random(3);
    private float[] dx, dy, dl, ds;      // rain drops
    private float[] sx, sy, sp;          // stars
    private long lastFrame;
    private boolean running;

    private final boolean still;

    SkyView(Context c) {
        super(c);
        float scale = 1f;
        try { scale = android.provider.Settings.Global.getFloat(c.getContentResolver(),
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f); } catch (Exception ignored) {}
        still = scale == 0f; // respect "remove animations"
        dp = c.getResources().getDisplayMetrics().density;
        sx = new float[70]; sy = new float[70]; sp = new float[70];
        for (int i = 0; i < sx.length; i++) {
            sx[i] = rnd.nextFloat(); sy[i] = rnd.nextFloat() * 0.6f; sp[i] = rnd.nextFloat() * 6.28f;
        }
    }

    void setMood(Mood m) {
        if (m == mood) return;
        mood = m;
        int n = m == Mood.RAIN_NOW ? 160 : (m == Mood.RAIN_SOON ? 55 : 0);
        dx = new float[n]; dy = new float[n]; dl = new float[n]; ds = new float[n];
        for (int i = 0; i < n; i++) resetDrop(i, true);
        updateGradient();
        invalidate();
    }

    Mood mood() { return mood; }

    /** Top / middle / bottom colours for each mood. */
    static int[] colors(Mood m) {
        if (!Ui.dark) {
            switch (m) {
                case RAIN_NOW:  return new int[]{0xFFA7B9C6, 0xFFC2D1DC, 0xFFDDE6ED};
                case RAIN_SOON: return new int[]{0xFFB9CCDA, 0xFFD0DEE8, 0xFFE6EEF4};
                case DRY_DAY:   return new int[]{0xFF9CCBEF, 0xFFC6E2F6, 0xFFEEF6FC};
                case DRY_NIGHT: return new int[]{0xFFB8C6E2, 0xFFD3DDEE, 0xFFEDF1F8};
                default:        return new int[]{0xFFCBD7E1, 0xFFDDE6ED, 0xFFF0F4F8};
            }
        }
        switch (m) {
            case RAIN_NOW:  return new int[]{0xFF0F1F27, 0xFF1D3940, 0xFF2F5B58};
            case RAIN_SOON: return new int[]{0xFF14262F, 0xFF24434B, 0xFF3B6F6E};
            case DRY_DAY:   return new int[]{0xFF164F93, 0xFF2C74BE, 0xFF5DA1D8};
            case DRY_NIGHT: return new int[]{0xFF0E1830, 0xFF1B2D52, 0xFF2C4A72};
            default:        return new int[]{0xFF1E3340, 0xFF2D4B57, 0xFF3F6669};
        }
    }

    private void resetDrop(int i, boolean anywhere) {
        float w = Math.max(getWidth(), 1), h = Math.max(getHeight(), 1);
        dx[i] = rnd.nextFloat() * (w + 100 * dp) - 50 * dp;
        dy[i] = anywhere ? rnd.nextFloat() * h : -rnd.nextFloat() * 80 * dp;
        dl[i] = (14 + rnd.nextFloat() * 22) * dp;
        ds[i] = (550 + rnd.nextFloat() * 450) * dp; // px per second
    }

    private void updateGradient() {
        int[] c = colors(mood);
        bg.setShader(new LinearGradient(0, 0, 0, Math.max(getHeight(), 1), c,
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        updateGradient();
        if (dx != null) for (int i = 0; i < dx.length; i++) resetDrop(i, true);
    }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); running = true; invalidate(); }
    @Override protected void onDetachedFromWindow() { running = false; super.onDetachedFromWindow(); }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        c.drawRect(0, 0, w, h, bg);
        long now = System.nanoTime();
        float dt = lastFrame == 0 ? 0 : Math.min(0.05f, (now - lastFrame) / 1e9f);
        lastFrame = now;
        boolean animate = false;

        // sun glow / stars
        if (mood == Mood.DRY_DAY) {
            p.setShader(new RadialGradient(w * 0.18f, h * 0.12f, w * 0.55f,
                    new int[]{0x88FFF4C2, 0x33FFE9A0, 0x00FFE9A0}, new float[]{0f, 0.35f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(w * 0.18f, h * 0.12f, w * 0.55f, p);
            p.setShader(null);
        } else if (mood == Mood.DRY_NIGHT && Ui.dark) {
            float t = now / 1e9f;
            p.setColor(Color.WHITE);
            for (int i = 0; i < sx.length; i++) {
                p.setAlpha((int) (90 + 80 * Math.sin(t * 1.3 + sp[i])));
                c.drawCircle(sx[i] * w, sy[i] * h, (0.8f + (i % 3) * 0.5f) * dp, p);
            }
            p.setAlpha(255);
            animate = true;
        }

        // soft clouds
        int cloudAlpha = mood == Mood.RAIN_NOW ? 0x40 : mood == Mood.RAIN_SOON ? 0x33 : mood == Mood.DRY_DAY ? 0x10 : 0x12;
        int cloudRgb = !Ui.dark ? 0xFFFFFF : (mood == Mood.RAIN_NOW || mood == Mood.RAIN_SOON) ? 0x9AB0BC : 0xFFFFFF;
        float[][] blobs = {{0.15f, 0.06f, 0.45f}, {0.55f, 0.02f, 0.5f}, {0.9f, 0.09f, 0.42f}, {0.35f, 0.16f, 0.38f}, {0.75f, 0.2f, 0.33f}};
        for (float[] b : blobs) {
            float r = b[2] * w;
            p.setShader(new RadialGradient(b[0] * w, b[1] * h, r,
                    new int[]{(cloudAlpha << 24) | cloudRgb, cloudRgb & 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
            c.drawCircle(b[0] * w, b[1] * h, r, p);
        }
        p.setShader(null);

        // rain
        if (dx != null && dx.length > 0) {
            p.setColor(Ui.dark ? 0x66DDEEFF : 0x664F7A96);
            p.setStrokeWidth(1.3f * dp);
            p.setStrokeCap(Paint.Cap.ROUND);
            float slant = 0.18f;
            for (int i = 0; i < dx.length; i++) {
                dy[i] += ds[i] * dt;
                dx[i] -= ds[i] * dt * slant;
                if (dy[i] - dl[i] > h) resetDrop(i, false);
                c.drawLine(dx[i], dy[i], dx[i] + dl[i] * slant, dy[i] - dl[i], p);
            }
            animate = true;
        }
        if (animate && running && !still) postInvalidateOnAnimation();
        else lastFrame = 0;
    }
}
