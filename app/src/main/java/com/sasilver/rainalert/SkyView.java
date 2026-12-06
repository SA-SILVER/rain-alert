package com.sasilver.rainalert;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

import java.util.Random;

/**
 * Illustrated sky at the top of the home screen, fading into the page colour:
 * sun and small clouds on a dry day, moon and stars at night, a big cloud coming from the side
 * the rain comes from, or dark clouds with falling rain.
 */
final class SkyView extends View {
    enum Mood { RAIN_NOW, RAIN_SOON, DRY_DAY, DRY_NIGHT, NEUTRAL }

    private Mood mood = Mood.NEUTRAL;
    private boolean day = true;
    private double bearing = Double.NaN;   // where the incoming rain is, degrees from north
    private final Paint bg = new Paint(), p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;
    private final Random rnd = new Random(3);
    private float[] dx, dy, dl, ds;        // rain streaks
    private final float[] sx, sy, sp;      // stars
    private final Path cloud = new Path(), tmp = new Path(), moon = new Path();
    private Shader glow;
    private long lastFrame;
    private float time;
    private boolean running;
    private final boolean still;

    SkyView(Context c) {
        super(c);
        float scale = 1f;
        try { scale = android.provider.Settings.Global.getFloat(c.getContentResolver(),
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f); } catch (Exception ignored) {}
        still = scale == 0f; // respect "remove animations"
        dp = c.getResources().getDisplayMetrics().density;
        sx = new float[40]; sy = new float[40]; sp = new float[40];
        for (int i = 0; i < sx.length; i++) {
            sx[i] = rnd.nextFloat(); sy[i] = 40 + rnd.nextFloat() * 180; sp[i] = rnd.nextFloat() * 6.28f;
        }
    }

    /** Height of the illustrated part; below it the page colour continues. */
    private float sceneH() { return 330 * dp; }

    void setMood(Mood m, boolean isDay, double incomingBearing) {
        boolean bearChanged = !(Double.isNaN(bearing) && Double.isNaN(incomingBearing)) && bearing != incomingBearing;
        if (m == mood && isDay == day && !bearChanged) return;
        boolean moodChanged = m != mood;
        mood = m;
        day = isDay;
        bearing = incomingBearing;
        if (moodChanged) {
            int n = m == Mood.RAIN_NOW ? 90 : 0;
            dx = new float[n]; dy = new float[n]; dl = new float[n]; ds = new float[n];
            for (int i = 0; i < n; i++) resetDrop(i, true);
        }
        updateShaders();
        invalidate();
    }

    Mood mood() { return mood; }

    /** Top / middle colours for each mood; the bottom is the page colour. */
    private int[] colors() {
        if (!Ui.dark) {
            switch (mood) {
                case RAIN_NOW:  return new int[]{0xFF7890A6, 0xFFAABCCB};
                case RAIN_SOON: return new int[]{0xFF8FA9BF, 0xFFBDCDDA};
                case DRY_DAY:   return new int[]{0xFF6DB3EC, 0xFFA9D4F5};
                case DRY_NIGHT: return new int[]{0xFF7489BE, 0xFFA8B8DC};
                default:        return new int[]{0xFFAFC3D3, 0xFFD3DEE7};
            }
        }
        switch (mood) {
            case RAIN_NOW:  return new int[]{0xFF132630, 0xFF1D3940};
            case RAIN_SOON: return new int[]{0xFF1B3340, 0xFF27454E};
            case DRY_DAY:   return new int[]{0xFF164F93, 0xFF2563A6};
            case DRY_NIGHT: return new int[]{0xFF0B1630, 0xFF1A2C50};
            default:        return new int[]{0xFF1E3340, 0xFF2D4B57};
        }
    }

    private void resetDrop(int i, boolean anywhere) {
        float w = Math.max(getWidth(), 1);
        float top = 170 * dp, h = sceneH();
        dx[i] = rnd.nextFloat() * (w + 60 * dp) - 30 * dp;
        dy[i] = anywhere ? top + rnd.nextFloat() * (h - top) : top + rnd.nextFloat() * 30 * dp;
        dl[i] = (12 + rnd.nextFloat() * 16) * dp;
        ds[i] = (420 + rnd.nextFloat() * 300) * dp; // px per second
    }

    private void updateShaders() {
        int[] c = colors();
        bg.setShader(new LinearGradient(0, 0, 0, sceneH(), new int[]{c[0], c[1], Ui.BG},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        float w = Math.max(getWidth(), 1);
        glow = new RadialGradient(w * 0.22f, 140 * dp, 110 * dp,
                new int[]{Ui.dark ? 0x55FFE9A0 : 0x88FFF6CF, 0x00FFF6CF}, null, Shader.TileMode.CLAMP);
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        updateShaders();
        if (dx != null) for (int i = 0; i < dx.length; i++) resetDrop(i, true);
    }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); running = true; invalidate(); }
    @Override protected void onDetachedFromWindow() { running = false; super.onDetachedFromWindow(); }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        c.drawColor(Ui.BG);
        c.drawRect(0, 0, w, sceneH(), bg);
        long now = System.nanoTime();
        float dt = lastFrame == 0 ? 0 : Math.min(0.05f, (now - lastFrame) / 1e9f);
        lastFrame = now;
        time += dt;
        frameDt = dt;
        boolean dk = Ui.dark;

        switch (mood) {
            case DRY_DAY:
                drawSun(c, w * 0.22f, 140 * dp, 28 * dp);
                drift(c, w, 0.62f, 112, 92, 0.95f, 7);
                drift(c, w, 0.05f, 186, 70, 0.85f, 5);
                break;
            case DRY_NIGHT:
                drawStars(c, w);
                drawMoon(c, w * 0.22f, 138 * dp, 24 * dp);
                drift(c, w, 0.6f, 176, 84, dk ? 0.18f : 0.55f, 4);
                break;
            case RAIN_SOON: {
                if (day) drawSun(c, w * 0.24f, 124 * dp, 22 * dp);
                else drawMoon(c, w * 0.24f, 124 * dp, 18 * dp);
                drift(c, w, 0.3f, 186, 64, dk ? 0.25f : 0.8f, 5);
                // the big cloud sits on the side the rain comes from (east = right, west = left)
                float side = Double.isNaN(bearing) ? 0.6f : (float) Math.sin(Math.toRadians(bearing));
                float cx = w * 0.5f + side * w * 0.26f + (float) Math.sin(time * 0.5) * 6 * dp;
                int top = dk ? 0xFF4A6573 : 0xFFF4F7FA, under = dk ? 0xFF3A525F : 0xFFD3DEE7;
                shadedCloud(c, cx, 126 * dp, 150 * dp, top, under);
                p.setColor(dk ? 0x998FC3E8 : 0xCC4C86B5);
                p.setStrokeWidth(2 * dp);
                p.setStrokeCap(Paint.Cap.ROUND);
                for (int k = 0; k < 4; k++) {
                    float x = cx - 40 * dp + k * 26 * dp;
                    float ph = (time * 0.9f + k * 0.37f) % 1f;
                    float y = 172 * dp + ph * 34 * dp;
                    p.setAlpha((int) (210 * (1 - ph)));
                    c.drawLine(x, y, x - 4 * dp, y + 12 * dp, p);
                }
                p.setAlpha(255);
                break;
            }
            case RAIN_NOW: {
                drawRain(c);
                int a = dk ? 0xFF2F4752 : 0xFF95A9BB, b = dk ? 0xFF3C5866 : 0xFFB3C3D1, d = dk ? 0xFF273D47 : 0xFF8296AA;
                float o = (float) Math.sin(time * 0.35) * 8 * dp;
                shadedCloud(c, w * 0.16f + o, 112 * dp, 190 * dp, b, a);
                shadedCloud(c, w * 0.84f - o, 104 * dp, 210 * dp, b, a);
                shadedCloud(c, w * 0.5f + o * 0.5f, 136 * dp, 220 * dp, a, d);
                break;
            }
            default:
                drift(c, w, 0.25f, 90, 90, dk ? 0.2f : 0.7f, 4);
                drift(c, w, 0.75f, 150, 70, dk ? 0.15f : 0.55f, 3);
        }

        boolean animate = !still && running && mood != Mood.NEUTRAL;
        if (animate) postInvalidateOnAnimation();
        else lastFrame = 0;
    }

    // ---- pieces ----

    private void drawSun(Canvas c, float cx, float cy, float r) {
        if (mood == Mood.DRY_DAY) {
            p.setShader(glow);
            c.drawCircle(w() * 0.22f, 140 * dp, 110 * dp, p);
            p.setShader(null);
        }
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(3 * dp);
        p.setColor(Ui.dark ? 0xCCFFD66B : 0xFFFFC93C);
        double rot = time * 0.12;
        for (int k = 0; k < 10; k++) {
            double a = rot + k * Math.PI / 5;
            float r0 = r * 1.35f, r1 = r * 1.7f;
            c.drawLine(cx + (float) Math.cos(a) * r0, cy + (float) Math.sin(a) * r0,
                    cx + (float) Math.cos(a) * r1, cy + (float) Math.sin(a) * r1, p);
        }
        p.setStyle(Paint.Style.FILL);
        p.setColor(Ui.dark ? 0xFFFFD66B : 0xFFFFC93C);
        c.drawCircle(cx, cy, r, p);
        p.setColor(Ui.dark ? 0x33FFFFFF : 0x55FFFFFF);
        c.drawCircle(cx - r * 0.3f, cy - r * 0.3f, r * 0.45f, p);
    }

    private float w() { return Math.max(getWidth(), 1); }

    private void drawMoon(Canvas c, float cx, float cy, float r) {
        moon.reset();
        moon.addCircle(cx, cy, r, Path.Direction.CW);
        tmp.reset();
        tmp.addCircle(cx + r * 0.45f, cy - r * 0.3f, r * 0.85f, Path.Direction.CW);
        moon.op(tmp, Path.Op.DIFFERENCE);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Ui.dark ? 0x22FFF4D6 : 0x44FFFFFF);
        c.drawCircle(cx, cy, r * 1.9f, p);
        p.setColor(Ui.dark ? 0xFFF6EBC8 : 0xFFFFF8E1);
        c.drawPath(moon, p);
    }

    private void drawStars(Canvas c, float w) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.WHITE);
        for (int i = 0; i < sx.length; i++) {
            p.setAlpha((int) ((Ui.dark ? 130 : 150) + 90 * Math.sin(time * 1.3 + sp[i])));
            c.drawCircle(sx[i] * w, sy[i] * dp, (0.9f + (i % 3) * 0.5f) * dp, p);
        }
        p.setAlpha(255);
    }

    /** A small cloud drifting slowly to the left, wrapping around. */
    private void drift(Canvas c, float w, float start, float yDp, float sizeDp, float alpha, float speedDp) {
        float s = sizeDp * dp, span = w + s * 1.4f;
        float x = ((start * span - time * speedDp * dp) % span + span) % span - s * 0.7f;
        WeekView.cloudPath(cloud, tmp, x, yDp * dp, s);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Ui.dark ? 0xFFB9CCD8 : Color.WHITE);
        p.setAlpha((int) (255 * alpha));
        c.drawPath(cloud, p);
        p.setAlpha(255);
    }

    /** A big flat cloud with a darker underside. */
    private void shadedCloud(Canvas c, float cx, float cy, float s, int topColor, int underColor) {
        WeekView.cloudPath(cloud, tmp, cx, cy, s);
        p.setStyle(Paint.Style.FILL);
        p.setColor(topColor);
        c.drawPath(cloud, p);
        c.save();
        c.clipPath(cloud);
        p.setColor(underColor);
        c.drawRect(cx - s, cy + s * 0.1f, cx + s, cy + s, p);
        c.restore();
    }

    private void drawRain(Canvas c) {
        if (dx == null || dx.length == 0) return;
        float h = sceneH();
        p.setStrokeWidth(1.6f * dp);
        p.setStrokeCap(Paint.Cap.ROUND);
        float slant = 0.16f, dt = frameDt;
        for (int i = 0; i < dx.length; i++) {
            dy[i] += ds[i] * dt;
            dx[i] -= ds[i] * dt * slant;
            if (dy[i] - dl[i] > h) resetDrop(i, false);
            float fade = Math.max(0f, 1f - (dy[i] - 170 * dp) / (h - 170 * dp));
            p.setColor(Ui.dark ? 0xDDDDEEFF : 0xDD3F6F93);
            p.setAlpha((int) (200 * fade));
            c.drawLine(dx[i], dy[i], dx[i] + dl[i] * slant, dy[i] - dl[i], p);
        }
        p.setAlpha(255);
    }

    private float frameDt;
}
