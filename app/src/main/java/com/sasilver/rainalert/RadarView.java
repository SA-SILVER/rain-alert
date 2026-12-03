package com.sasilver.rainalert;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.View;

import com.sasilver.rainalert.core.Geo;
import com.sasilver.rainalert.core.Nowcast;
import com.sasilver.rainalert.core.RadarColors;
import com.sasilver.rainalert.core.RadarGrid;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Radar map around the user: coast, towns, smoothed rain, "15 minutes" reach ring. */
final class RadarView extends View {
    static final double RADIUS_KM = 45;
    private Bitmap rain;
    private double kmPerPx, lat, lon;
    private Nowcast.Result result;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bp = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final float dp;

    RadarView(Context c) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
        setContentDescription("מפת מכ״ם סביבך");
    }

    void setData(RainChecker.Outcome o) {
        if (o == null || !o.ok || o.latest == null) { rain = null; result = null; invalidate(); return; }
        RadarGrid g = o.latest;
        kmPerPx = o.kmPerPx; result = o.result; lat = o.lat; lon = o.lon;
        int r = (int) Math.ceil(RADIUS_KM / kmPerPx) + 2;
        int size = 2 * r + 1;
        int[] px = new int[size * size];
        int cx = (int) Math.round(o.ux), cy = (int) Math.round(o.uy);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int v = g.at(cx - r + x, cy - r + y);
                px[y * size + x] = (v == RadarColors.NONE || v < 12) ? 0
                        : (RadarColors.argbForDbz(Math.max(v, 15)) & 0x00FFFFFF) | 0xD9000000;
            }
        }
        Bitmap small = Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888);
        rain = Bitmap.createScaledBitmap(small, size * 4, size * 4, true); // smooth edges
        small.recycle();
        setContentDescription(result != null ? "מפת מכ״ם: " + RainChecker.statusText(result) : "מפת מכ״ם");
        invalidate();
    }

    @Override protected void onMeasure(int w, int h) {
        int width = MeasureSpec.getSize(w);
        setMeasuredDimension(width, width);
    }

    /** km offset -> view px. */
    private float vx(double km, float c, float k) { return c + (float) (km * k); }

    @Override protected void onDraw(Canvas cv) {
        float w = getWidth(), c = w / 2f, rad = 22 * dp;
        Path clip = new Path();
        clip.addRoundRect(new RectF(0, 0, w, w), rad, rad, Path.Direction.CW);
        cv.save();
        cv.clipPath(clip);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF17303A);
        cv.drawRect(0, 0, w, w, p);

        if (rain == null) {
            cv.restore();
            p.setColor(Ui.SOFT);
            p.setTextSize(15 * dp);
            p.setTypeface(Ui.regular);
            p.setTextAlign(Paint.Align.CENTER);
            cv.drawText("המפה תופיע אחרי הבדיקה הראשונה", c, c, p);
            return;
        }
        float k = (float) (c / RADIUS_KM);                 // view px per km
        double uwx = Geo.pixelX(lon, 7), uwy = Geo.pixelY(lat, 7);

        // sea + coast
        Path coast = new Path();
        float minX = Float.MAX_VALUE;
        float fy = 0, ly = 0;
        for (int i = 0; i < Places.COAST.length; i++) {
            double[] pt = Places.COAST[i];
            float x = c + (float) ((Geo.pixelX(pt[1], 7) - uwx) * kmPerPx * k);
            float y = c + (float) ((Geo.pixelY(pt[0], 7) - uwy) * kmPerPx * k);
            if (i == 0) { coast.moveTo(x, y); fy = y; } else coast.lineTo(x, y);
            minX = Math.min(minX, x);
            ly = y;
        }
        Path sea = new Path(coast);
        sea.lineTo(minX - 4000, ly);
        sea.lineTo(minX - 4000, fy);
        sea.close();
        p.setColor(0x8C2B5566);
        cv.drawPath(sea, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.3f * dp);
        p.setColor(0x8C9CC9D8);
        cv.drawPath(coast, p);
        p.setStyle(Paint.Style.FILL);

        // rain
        float half = (float) ((rain.getWidth() / 4f) / 2f * kmPerPx * k);
        cv.drawBitmap(rain, new Rect(0, 0, rain.getWidth(), rain.getHeight()),
                new RectF(c - half, c - half, c + half, c + half), bp);

        // towns: the nearest few inside the map
        List<Object[]> towns = new ArrayList<>();
        for (Object[] t : Places.TOWNS) {
            double tx = (Geo.pixelX((double) t[2], 7) - uwx) * kmPerPx;
            double ty = (Geo.pixelY((double) t[1], 7) - uwy) * kmPerPx;
            double d = Math.hypot(tx, ty);
            if (d < 3.5 || d > RADIUS_KM * 0.9) continue;
            towns.add(new Object[]{t[0], tx, ty, d});
        }
        Collections.sort(towns, (a, b) -> Double.compare((double) a[3], (double) b[3]));
        p.setTypeface(Ui.regular);
        p.setTextSize(11.5f * dp);
        p.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < Math.min(6, towns.size()); i++) {
            Object[] t = towns.get(i);
            float x = vx((double) t[1], c, k), y = vx((double) t[2], c, k);
            p.setColor(0xCCCFE2DF);
            cv.drawCircle(x, y, 2.4f * dp, p);
            p.setColor(0xD9FFFFFF);
            cv.drawText((String) t[0], x, y - 6 * dp, p);
        }

        // reach of the next 15 minutes + where the rain comes from
        if (result != null && result.motionKnown && result.speedKmh > 3) {
            float reach = (float) (result.speedKmh / 4.0 * k);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x14F4C542);
            cv.drawCircle(c, c, reach, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.4f * dp);
            p.setColor(0xCCF4C542);
            p.setPathEffect(new DashPathEffect(new float[]{5 * dp, 4 * dp}, 0));
            cv.drawCircle(c, c, reach, p);
            p.setPathEffect(null);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Ui.YELLOW);
            p.setTypeface(Ui.medium);
            p.setTextSize(11.5f * dp);
            cv.drawText("15 דק׳", c, c - reach - 5 * dp, p);

            double from = Math.toRadians(result.headingDeg + 180);
            float dist = Math.max(reach + 22 * dp, 48 * dp);
            float sx = c + (float) Math.sin(from) * dist;
            float sy = c - (float) Math.cos(from) * dist;
            float ex = c + (float) Math.sin(from) * 16 * dp, ey = c - (float) Math.cos(from) * 16 * dp;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(2.2f * dp);
            p.setColor(0xF2FFFFFF);
            cv.drawLine(sx, sy, ex, ey, p);
            double ang = Math.atan2(ey - sy, ex - sx);
            float hs = 8 * dp;
            Path head = new Path();
            head.moveTo(ex, ey);
            head.lineTo(ex - (float) Math.cos(ang - 0.5) * hs, ey - (float) Math.sin(ang - 0.5) * hs);
            head.moveTo(ex, ey);
            head.lineTo(ex - (float) Math.cos(ang + 0.5) * hs, ey - (float) Math.sin(ang + 0.5) * hs);
            cv.drawPath(head, p);
            p.setStyle(Paint.Style.FILL);
        }

        // you
        p.setColor(0x33F4C542);
        cv.drawCircle(c, c, 13 * dp, p);
        p.setColor(Ui.INK);
        cv.drawCircle(c, c, 8 * dp, p);
        p.setColor(Ui.YELLOW);
        cv.drawCircle(c, c, 6 * dp, p);

        // north + scale
        float nx = w - 22 * dp, ny = 18 * dp;
        Path n = new Path();
        n.moveTo(nx, ny);
        n.lineTo(nx + 6 * dp, ny + 13 * dp);
        n.lineTo(nx - 6 * dp, ny + 13 * dp);
        n.close();
        p.setColor(0xE6FFFFFF);
        cv.drawPath(n, p);
        p.setTypeface(Ui.regular);
        p.setTextSize(11 * dp);
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(Ui.SOFT);
        cv.drawText("צפון", nx, ny + 27 * dp, p);
        float sl = 10 * k, sx0 = w - 16 * dp - sl, sy0 = w - 16 * dp;
        p.setStrokeWidth(2 * dp);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(0xCCFFFFFF);
        cv.drawLine(sx0, sy0, sx0 + sl, sy0, p);
        cv.drawText("10 ק״מ", sx0 + sl / 2, sy0 - 7 * dp, p);
        cv.restore();
    }
}
