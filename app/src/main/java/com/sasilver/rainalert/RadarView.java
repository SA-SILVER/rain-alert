package com.sasilver.rainalert;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.MotionEvent;
import android.view.View;

import com.sasilver.rainalert.core.Geo;
import com.sasilver.rainalert.core.Nowcast;
import com.sasilver.rainalert.core.RadarColors;
import com.sasilver.rainalert.core.RadarGrid;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Animated radar map: muted dark basemap (sea, coast, towns), rain in a single-hue
 * ramp (brighter = heavier), a loop from 20 minutes ago to a 15-minute forecast,
 * and a dashed "15 minutes" reach circle around the user. Tap to pause / play.
 */
final class RadarView extends View {
    private double radiusKm = 45;
    private RainChecker.Outcome data;
    private final List<Frame> frames = new ArrayList<>();
    private int index, nowIndex;
    private boolean playing;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bp = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final float dp;
    private final boolean reduceMotion;

    /** One step of the loop: a bitmap centred on the user, plus an offset (forecast frames). */
    private static final class Frame {
        Bitmap bmp; double cropKm; double shiftEastKm, shiftSouthKm; int minutes; boolean forecast;
    }

    RadarView(Context c) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
        float scale = 1f;
        try { scale = Settings.Global.getFloat(c.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f); }
        catch (Exception ignored) {}
        reduceMotion = scale == 0f;
        setClickable(true);
        setFocusable(true);
        setContentDescription("מפת מכ״ם סביבך");
    }

    void setRadiusKm(double km) {
        radiusKm = km;
        build();
    }

    double radiusKm() { return radiusKm; }

    void setData(RainChecker.Outcome o) {
        if (o == data) return;
        data = (o != null && o.ok && o.latest != null) ? o : null;
        build();
    }

    // ---- frames ------------------------------------------------------------------------

    private void build() {
        for (Frame f : frames) if (f.bmp != null) f.bmp.recycle();
        frames.clear();
        stop();
        if (data == null) { invalidate(); return; }
        Nowcast.Result r = data.result;
        boolean drizzle = r != null && r.threshold <= 10;
        long now = System.currentTimeMillis() / 1000;

        // past frames (up to 3), each cropped around the user
        double margin = 8;
        List<RadarGrid> g = data.frames != null ? data.frames : Collections.singletonList(data.latest);
        for (RadarGrid grid : g) {
            Frame f = new Frame();
            f.cropKm = radiusKm + margin;
            f.bmp = crop(grid, f.cropKm, drizzle);
            f.minutes = (int) Math.round((grid.timeSec - now) / 60.0);
            frames.add(f);
        }
        nowIndex = frames.size() - 1;
        // forecast: the latest frame moved along the estimated motion
        if (r != null && r.motionKnown && r.speedKmh > 3 && !r.stale) {
            RadarGrid last = data.latest;
            double age = r.dataAgeMin;
            double travel = r.speedKmh / 60.0 * (age + 15);
            Bitmap big = crop(last, radiusKm + travel + margin, drizzle);
            for (int m : new int[]{5, 10, 15}) {
                Frame f = new Frame();
                f.bmp = big;
                f.cropKm = radiusKm + travel + margin;
                double mins = age + m;
                f.shiftEastKm = r.vx * data.kmPerPx * mins;
                f.shiftSouthKm = r.vy * data.kmPerPx * mins;
                f.minutes = m;
                f.forecast = true;
                frames.add(f);
            }
        }
        index = nowIndex;
        setContentDescription("מפת מכ״ם. " + (r != null ? RainChecker.statusText(r) : "") + ". הקש כדי להפעיל או לעצור את ההנפשה.");
        invalidate();
        if (!reduceMotion && frames.size() > 1 && isAttachedToWindow()) play();
    }

    /** Crops a square of +-km around the user, maps dBZ to the ramp and softens edges. */
    private Bitmap crop(RadarGrid g, double km, boolean drizzle) {
        int r = (int) Math.ceil(km / data.kmPerPx) + 1;
        int size = 2 * r + 1;
        int[] px = new int[size * size];
        int cx = (int) Math.round(data.ux), cy = (int) Math.round(data.uy);
        for (int y = 0; y < size; y++)
            for (int x = 0; x < size; x++)
                px[y * size + x] = RadarColors.rampArgb(g.at(cx - r + x, cy - r + y), drizzle);
        blur(px, size);
        blur(px, size);
        return Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888);
    }

    /** 3x3 box blur on premultiplied colours, so rain cells get soft edges. */
    private static void blur(int[] px, int n) {
        int[] out = new int[px.length];
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                int a = 0, rr = 0, gg = 0, bb = 0, cnt = 0;
                for (int dy = -1; dy <= 1; dy++) {
                    int yy = y + dy;
                    if (yy < 0 || yy >= n) continue;
                    for (int dx = -1; dx <= 1; dx++) {
                        int xx = x + dx;
                        if (xx < 0 || xx >= n) continue;
                        int c = px[yy * n + xx];
                        int ca = c >>> 24;
                        a += ca;
                        rr += ((c >> 16) & 0xff) * ca;
                        gg += ((c >> 8) & 0xff) * ca;
                        bb += (c & 0xff) * ca;
                        cnt++;
                    }
                }
                if (a == 0) { out[y * n + x] = 0; continue; }
                out[y * n + x] = ((a / cnt) << 24) | ((rr / a) << 16) | ((gg / a) << 8) | (bb / a);
            }
        }
        System.arraycopy(out, 0, px, 0, px.length);
    }

    // ---- animation --------------------------------------------------------------------------

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!playing || frames.size() < 2) return;
            index = (index + 1) % frames.size();
            invalidate();
            long hold = (index == nowIndex || index == frames.size() - 1) ? 1500 : 650;
            h.postDelayed(this, hold);
        }
    };

    private void play() {
        if (playing) return;
        playing = true;
        h.postDelayed(tick, 1200);
    }

    private void stop() {
        playing = false;
        h.removeCallbacks(tick);
    }

    @Override public boolean performClick() {
        super.performClick();
        if (frames.size() < 2) return true;
        if (playing) { stop(); index = nowIndex; }
        else if (reduceMotion) { index = (index + 1) % frames.size(); }
        else play();
        invalidate();
        return true;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_UP) performClick();
        return true;
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!reduceMotion && frames.size() > 1) play();
    }

    @Override protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    @Override protected void onWindowVisibilityChanged(int v) {
        super.onWindowVisibilityChanged(v);
        if (v != VISIBLE) stop();
        else if (!reduceMotion && frames.size() > 1) play();
    }

    // ---- drawing -----------------------------------------------------------------------------

    @Override protected void onMeasure(int w, int hh) {
        int width = MeasureSpec.getSize(w);
        setMeasuredDimension(width, width);
    }

    @Override protected void onDraw(Canvas cv) {
        float w = getWidth(), c = w / 2f, rad = 22 * dp;
        Path clip = new Path();
        clip.addRoundRect(new RectF(0, 0, w, w), rad, rad, Path.Direction.CW);
        cv.save();
        cv.clipPath(clip);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF1B2730);                                  // land, muted
        cv.drawRect(0, 0, w, w, p);

        if (data == null) {
            cv.restore();
            p.setColor(Ui.SOFT);
            p.setTextSize(15 * dp);
            p.setTypeface(Ui.regular);
            p.setTextAlign(Paint.Align.CENTER);
            cv.drawText("המפה תופיע אחרי הבדיקה הראשונה", c, c, p);
            return;
        }
        float k = (float) (c / radiusKm);                        // view px per km
        double lat = data.lat, lon = data.lon, kpp = data.kmPerPx;
        double uwx = Geo.pixelX(lon, 7), uwy = Geo.pixelY(lat, 7);

        // sea (darker) + coast
        Path coast = new Path();
        float minX = Float.MAX_VALUE, fy = 0, ly = 0;
        for (int i = 0; i < Places.COAST.length; i++) {
            double[] pt = Places.COAST[i];
            float x = c + (float) ((Geo.pixelX(pt[1], 7) - uwx) * kpp * k);
            float y = c + (float) ((Geo.pixelY(pt[0], 7) - uwy) * kpp * k);
            if (i == 0) { coast.moveTo(x, y); fy = y; } else coast.lineTo(x, y);
            minX = Math.min(minX, x);
            ly = y;
        }
        Path sea = new Path(coast);
        sea.lineTo(minX - 5000, ly);
        sea.lineTo(minX - 5000, fy);
        sea.close();
        p.setColor(0xFF121C24);
        cv.drawPath(sea, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.2f * dp);
        p.setColor(0x4DFFFFFF);
        cv.drawPath(coast, p);
        p.setStyle(Paint.Style.FILL);

        // distance rings, very faint
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1 * dp);
        p.setColor(0x1AFFFFFF);
        double ringKm = radiusKm <= 25 ? 10 : radiusKm <= 50 ? 25 : 50;
        cv.drawCircle(c, c, (float) (ringKm * k), p);
        p.setStyle(Paint.Style.FILL);

        // rain
        Frame f = frames.isEmpty() ? null : frames.get(Math.min(index, frames.size() - 1));
        if (f != null) {
            float half = (float) (f.cropKm * k);
            float ox = (float) (f.shiftEastKm * k), oy = (float) (f.shiftSouthKm * k);
            bp.setAlpha(f.forecast ? 200 : 255);
            cv.drawBitmap(f.bmp, null, new RectF(c - half + ox, c - half + oy, c + half + ox, c + half + oy), bp);
        }

        // towns: the nearest few on the map
        List<Object[]> towns = new ArrayList<>();
        for (Object[] t : Places.TOWNS) {
            double tx = (Geo.pixelX((double) t[2], 7) - uwx) * kpp;
            double ty = (Geo.pixelY((double) t[1], 7) - uwy) * kpp;
            double d = Math.hypot(tx, ty);
            if (d < radiusKm * 0.08 || Math.abs(tx) > radiusKm * 0.88 || Math.abs(ty) > radiusKm * 0.88) continue;
            towns.add(new Object[]{t[0], tx, ty, d});
        }
        Collections.sort(towns, (a, b) -> Double.compare((double) a[3], (double) b[3]));
        p.setTypeface(Ui.regular);
        p.setTextSize(11.5f * dp);
        p.setTextAlign(Paint.Align.CENTER);
        p.setShadowLayer(3 * dp, 0, 0, 0xCC000000);
        for (int i = 0; i < Math.min(radiusKm > 60 ? 7 : 5, towns.size()); i++) {
            Object[] t = towns.get(i);
            float x = c + (float) ((double) t[1] * k), y = c + (float) ((double) t[2] * k);
            p.setColor(0x99FFFFFF);
            cv.drawCircle(x, y, 2.2f * dp, p);
            p.setColor(0xCCFFFFFF);
            cv.drawText((String) t[0], x, y - 6 * dp, p);
        }
        p.clearShadowLayer();

        // reach of the next 15 minutes
        Nowcast.Result r = data.result;
        if (r != null && r.motionKnown && r.speedKmh > 3) {
            float reach = (float) (r.speedKmh / 4.0 * k);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.5f * dp);
            p.setColor(0xB3FFFFFF);
            p.setPathEffect(new DashPathEffect(new float[]{5 * dp, 5 * dp}, 0));
            cv.drawCircle(c, c, reach, p);
            p.setPathEffect(null);
            p.setStyle(Paint.Style.FILL);
            p.setTypeface(Ui.medium);
            p.setTextSize(11 * dp);
            p.setColor(0xE6FFFFFF);
            p.setShadowLayer(3 * dp, 0, 0, 0xCC000000);
            cv.drawText("15 דק׳", c, c - reach - 5 * dp, p);
            p.clearShadowLayer();
        }

        // you
        p.setColor(0x40F4C542);
        cv.drawCircle(c, c, 14 * dp, p);
        p.setColor(0xFFFFFFFF);
        cv.drawCircle(c, c, 7.5f * dp, p);
        p.setColor(Ui.YELLOW);
        cv.drawCircle(c, c, 5.5f * dp, p);

        // north
        float nx = w - 22 * dp, ny = 16 * dp;
        Path n = new Path();
        n.moveTo(nx, ny);
        n.lineTo(nx + 5.5f * dp, ny + 12 * dp);
        n.lineTo(nx - 5.5f * dp, ny + 12 * dp);
        n.close();
        p.setColor(0xCCFFFFFF);
        cv.drawPath(n, p);
        p.setTypeface(Ui.regular);
        p.setTextSize(10.5f * dp);
        p.setTextAlign(Paint.Align.CENTER);
        cv.drawText("צפון", nx, ny + 25 * dp, p);

        // time pill + progress dots
        if (f != null) {
            String label = f.forecast ? "בעוד " + f.minutes + " דק׳ · חיזוי"
                    : (index == nowIndex ? "עכשיו" : String.format(Locale.US, "לפני %d דק׳", Math.abs(f.minutes)));
            if (index == nowIndex && Math.abs(f.minutes) >= 3) label = String.format(Locale.US, "עכשיו (מכ״ם מלפני %d דק׳)", Math.abs(f.minutes));
            p.setTypeface(Ui.medium);
            p.setTextSize(12.5f * dp);
            float tw = p.measureText(label);
            float px0 = 12 * dp, py0 = w - 40 * dp;
            p.setColor(f.forecast ? 0xE6F4C542 : 0xB3000000);
            cv.drawRoundRect(new RectF(px0, py0, px0 + tw + 22 * dp, py0 + 28 * dp), 14 * dp, 14 * dp, p);
            p.setColor(f.forecast ? Ui.INK : 0xFFFFFFFF);
            p.setTextAlign(Paint.Align.LEFT);
            cv.drawText(label, px0 + 11 * dp, py0 + 19 * dp, p);

            int cnt = frames.size();
            if (cnt > 1) {
                float gap = 9 * dp, dy0 = w - 26 * dp;
                for (int i = 0; i < cnt; i++) {
                    // RTL: time runs right-to-left, so the oldest frame is on the right
                    float x = w - 16 * dp - i * gap;
                    p.setColor(i == index ? 0xFFFFFFFF : (frames.get(i).forecast ? 0x80F4C542 : 0x66FFFFFF));
                    cv.drawCircle(x, dy0, (i == index ? 3.6f : 2.6f) * dp, p);
                }
            }
        }
        cv.restore();
    }
}
