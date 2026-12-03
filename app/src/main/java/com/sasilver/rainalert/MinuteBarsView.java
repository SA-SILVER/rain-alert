package com.sasilver.rainalert;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

import com.sasilver.rainalert.core.Nowcast;
import com.sasilver.rainalert.core.RadarColors;

/** Bars for the next 15 minutes, right-to-left (now on the right), like an hourly strip. */
final class MinuteBarsView extends View {
    private int[] dbz;
    private int threshold = 20;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;

    MinuteBarsView(Context c) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
    }

    void setData(Nowcast.Result r) {
        dbz = r == null || r.stale ? null : r.minuteDbz;
        if (r != null) threshold = r.threshold;
        invalidate();
    }

    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), Math.round(128 * dp));
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), top = 18 * dp, base = 92 * dp, maxH = base - top;
        int n = Nowcast.LOOKAHEAD_MIN + 1;
        float slot = w / n, bw = slot * 0.55f;
        boolean any = false;

        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Ui.regular);
        p.setTextSize(12.5f * dp);
        for (int m = 0; m < n; m++) {
            float cx = w - slot * (m + 0.5f);              // now on the right
            int v = dbz == null ? RadarColors.NONE : dbz[m];
            boolean wet = v != RadarColors.NONE && v >= 10;
            float frac = wet ? Math.min(1f, Math.max(0.12f, (v - 8) / 47f)) : 0f;
            // track
            p.setColor(0x1FFFFFFF);
            c.drawRoundRect(new RectF(cx - bw / 2, top, cx + bw / 2, base), bw / 2, bw / 2, p);
            if (wet) {
                any |= v >= threshold;
                int col = v >= 15 ? RadarColors.argbForDbz(v) | 0xFF000000 : 0xCCFFFFFF;
                p.setColor(col);
                c.drawRoundRect(new RectF(cx - bw / 2, base - maxH * frac, cx + bw / 2, base), bw / 2, bw / 2, p);
            }
            if (m % 5 == 0) {
                p.setColor(0xE6FFFFFF);
                String label = m == 0 ? "עכשיו" : "+" + m;
                c.drawText(label, cx, base + 20 * dp, p);
                drop(c, cx, base + 34 * dp, wet && v >= threshold);
            }
        }
        if (!any) {
            p.setColor(0xCCFFFFFF);
            p.setTextSize(13 * dp);
            c.drawText(dbz == null ? "הנתונים יופיעו אחרי הבדיקה" : "יבש ברבע השעה הקרובה", w / 2, top + maxH / 2, p);
        }
    }

    private void drop(Canvas c, float x, float y, boolean full) {
        float r = 4.2f * dp;
        Path d = new Path();
        d.moveTo(x, y - r * 2.1f);
        d.cubicTo(x + r * 0.4f, y - r * 1.2f, x + r, y - r * 0.6f, x + r, y);
        d.arcTo(new RectF(x - r, y - r, x + r, y + r), 0, 180);
        d.cubicTo(x - r, y - r * 0.6f, x - r * 0.4f, y - r * 1.2f, x, y - r * 2.1f);
        d.close();
        p.setStyle(full ? Paint.Style.FILL : Paint.Style.STROKE);
        p.setStrokeWidth(1.3f * dp);
        p.setColor(full ? 0xFFBFE3FF : 0x99FFFFFF);
        c.drawPath(d, p);
        p.setStyle(Paint.Style.FILL);
    }
}
