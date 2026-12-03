package com.sasilver.rainalert;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.View;

import com.sasilver.rainalert.core.Nowcast;
import com.sasilver.rainalert.core.RadarColors;
import com.sasilver.rainalert.core.RadarGrid;

/** Simple radar picture around the user: 50 km radius, rings at 10 and 25 km. */
final class RadarView extends View {
    static final double RADIUS_KM = 50;
    private Bitmap crop;
    private double kmPerPx;
    private Nowcast.Result result;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;

    RadarView(Context c) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
    }

    void setData(RainChecker.Outcome o) {
        if (o == null || !o.ok || o.latest == null) { crop = null; result = null; invalidate(); return; }
        RadarGrid g = o.latest;
        kmPerPx = o.kmPerPx;
        result = o.result;
        int r = (int) Math.ceil(RADIUS_KM / kmPerPx);
        int size = 2 * r + 1;
        int[] px = new int[size * size];
        int cx = (int) Math.round(o.ux), cy = (int) Math.round(o.uy);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int v = g.at(cx - r + x, cy - r + y);
                px[y * size + x] = v == RadarColors.NONE ? 0 : RadarColors.argbForDbz(v);
            }
        }
        crop = Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888);
        invalidate();
    }

    @Override protected void onMeasure(int w, int h) {
        int width = MeasureSpec.getSize(w);
        setMeasuredDimension(width, width);
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), cx = w / 2f, cy = w / 2f, rad = w / 2f - 2 * dp;
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.rgb(236, 242, 248));
        c.drawCircle(cx, cy, rad, p);
        if (crop == null) {
            p.setColor(Color.GRAY);
            p.setTextSize(15 * dp);
            p.setTextAlign(Paint.Align.CENTER);
            c.drawText("תמונת המכ\"ם תופיע אחרי בדיקה", cx, cy, p);
            return;
        }
        c.save();
        Path clip = new Path();
        clip.addCircle(cx, cy, rad, Path.Direction.CW);
        c.clipPath(clip);
        Paint bp = new Paint();
        bp.setFilterBitmap(true);
        c.drawBitmap(crop, new Rect(0, 0, crop.getWidth(), crop.getHeight()),
                new RectF(cx - rad, cy - rad, cx + rad, cy + rad), bp);
        c.restore();

        // rings
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.2f * dp);
        p.setColor(Color.argb(140, 60, 70, 90));
        float k = rad / (float) RADIUS_KM;
        c.drawCircle(cx, cy, 10 * k, p);
        c.drawCircle(cx, cy, 25 * k, p);
        c.drawCircle(cx, cy, rad, p);
        p.setStyle(Paint.Style.FILL);
        p.setTextSize(11 * dp);
        p.setTextAlign(Paint.Align.LEFT);
        c.drawText("10 ק\"מ", cx + 3 * dp, cy - 10 * k - 3 * dp, p);
        c.drawText("25 ק\"מ", cx + 3 * dp, cy - 25 * k - 3 * dp, p);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(13 * dp);
        p.setFakeBoldText(true);
        c.drawText("צפון", cx, cy - rad + 16 * dp, p);
        p.setFakeBoldText(false);

        // motion arrow (where the rain is heading)
        if (result != null && result.motionKnown && result.speedKmh > 3) {
            double ang = Math.toRadians(result.headingDeg);
            float len = (float) Math.min(rad * 0.45, result.speedKmh / 60.0 * 15 * k + 18 * dp);
            float ex = cx + (float) Math.sin(ang) * len, ey = cy - (float) Math.cos(ang) * len;
            float sx = cx - (float) Math.sin(ang) * len, sy = cy + (float) Math.cos(ang) * len;
            p.setColor(Color.rgb(30, 60, 120));
            p.setStrokeWidth(3 * dp);
            p.setStyle(Paint.Style.STROKE);
            c.drawLine(sx, sy, ex, ey, p);
            Path head = new Path();
            float hs = 10 * dp;
            head.moveTo(ex, ey);
            head.lineTo(ex - (float) Math.sin(ang - 0.45) * hs, ey + (float) Math.cos(ang - 0.45) * hs);
            head.lineTo(ex - (float) Math.sin(ang + 0.45) * hs, ey + (float) Math.cos(ang + 0.45) * hs);
            head.close();
            p.setStyle(Paint.Style.FILL);
            c.drawPath(head, p);
        }

        // user
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.WHITE);
        c.drawCircle(cx, cy, 8 * dp, p);
        p.setColor(Color.rgb(220, 40, 40));
        c.drawCircle(cx, cy, 5.5f * dp, p);
    }
}
