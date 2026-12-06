package com.sasilver.rainalert;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

import com.sasilver.rainalert.core.Nowcast;
import com.sasilver.rainalert.core.RadarColors;

/**
 * Rain over the next 15 minutes as a simple area chart (now on the right, +15 on the left),
 * with labelled intensity lines and a marker where the rain starts.
 */
final class MinuteBarsView extends View {
    private int[] dbz;
    private int threshold = 20;
    private int startMin = -1;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;
    private boolean onBlue;   // drawn inside the blue hero card: white lines and text

    void setOnBlue(boolean v) { onBlue = v; invalidate(); }

    private int line() { return onBlue ? 0x40FFFFFF : Ui.LINE; }
    private int faint() { return onBlue ? 0xB3FFFFFF : Ui.FAINT; }
    private int soft() { return onBlue ? 0xE6FFFFFF : Ui.SOFT; }
    private int track() { return onBlue ? 0x73FFFFFF : Ui.TRACK; }
    private int strong() { return onBlue ? 0xFFFFFFFF : Ui.TEXT; }

    // intensity guide lines (dBZ) and their names
    private static final int[] LEVELS = {20, 30, 40};
    private static final String[] NAMES = {"קל", "בינוני", "חזק"};

    MinuteBarsView(Context c) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
    }

    void setData(Nowcast.Result r) {
        dbz = r == null || r.stale ? null : r.minuteDbz;
        if (r != null) threshold = r.threshold;
        startMin = r == null ? -1 : r.minutesUntilRain;
        setContentDescription(r == null ? "הנתונים יופיעו אחרי הבדיקה" : RainChecker.statusText(r));
        invalidate();
    }

    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), Math.round(150 * dp));
    }

    /** 0..1 height for a dBZ value. */
    private static float level(int v) {
        if (v == RadarColors.NONE || v < 10) return 0f;
        return Math.min(1f, (v - 10) / 38f);
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth();
        float labelW = 46 * dp;                 // intensity names on the left
        float left = labelW, right = w - 2 * dp;
        float top = 30 * dp, base = 112 * dp, hgt = base - top;
        int n = Nowcast.LOOKAHEAD_MIN + 1;
        float step = (right - left) / (n - 1);

        p.setTypeface(Ui.regular);

        // guide lines + names
        p.setStrokeWidth(1 * dp);
        for (int i = 0; i < LEVELS.length; i++) {
            float y = base - hgt * level(LEVELS[i]);
            p.setStyle(Paint.Style.STROKE);
            p.setColor(line());
            p.setPathEffect(new DashPathEffect(new float[]{3 * dp, 4 * dp}, 0));
            c.drawLine(left, y, right, y, p);
            p.setPathEffect(null);
            p.setStyle(Paint.Style.FILL);
            p.setColor(faint());
            p.setTextSize(11.5f * dp);
            p.setTextAlign(Paint.Align.LEFT);
            c.drawText(NAMES[i], 0, y + 4 * dp, p);
        }
        // baseline
        p.setColor(track());
        c.drawRect(left, base, right, base + 1.2f * dp, p);

        // x labels: kept inside the view (now = right edge, +15 = left edge)
        p.setTextSize(12.5f * dp);
        p.setColor(soft());
        float ly = base + 22 * dp;
        p.setTextAlign(Paint.Align.RIGHT);
        c.drawText("עכשיו", right, ly, p);
        p.setTextAlign(Paint.Align.CENTER);
        c.drawText("5 דק׳", right - 5 * step, ly, p);
        c.drawText("10 דק׳", right - 10 * step, ly, p);
        p.setTextAlign(Paint.Align.LEFT);
        c.drawText("15 דק׳", left, ly, p);

        if (dbz == null) {
            p.setTextAlign(Paint.Align.CENTER);
            p.setColor(soft());
            p.setTextSize(14 * dp);
            c.drawText("הנתונים יופיעו אחרי הבדיקה", (left + right) / 2, top + hgt / 2, p);
            return;
        }

        boolean any = false;
        float[] ys = new float[n];
        for (int m = 0; m < n; m++) {
            ys[m] = base - hgt * level(dbz[m]);
            if (dbz[m] != RadarColors.NONE && dbz[m] >= threshold) any = true;
        }

        if (!any) {
            p.setTextAlign(Paint.Align.CENTER);
            p.setColor(strong());
            p.setTextSize(15 * dp);
            c.drawText("לא צפוי גשם ברבע השעה הקרובה", (left + right) / 2, top + hgt / 2, p);
            return;
        }

        // smooth area
        Path line = new Path();
        for (int m = 0; m < n; m++) {
            float x = right - m * step;
            if (m == 0) line.moveTo(x, ys[0]);
            else {
                float px = right - (m - 1) * step;
                float mx = (px + x) / 2;
                line.cubicTo(mx, ys[m - 1], mx, ys[m], x, ys[m]);
            }
        }
        Path area = new Path(line);
        area.lineTo(left, base);
        area.lineTo(right, base);
        area.close();
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(0, top, 0, base, onBlue ? 0xA6FFFFFF : Ui.dark ? 0xB35FB8EC : 0x995BB8F0, onBlue ? 0x14FFFFFF : 0x1A2F86C8, Shader.TileMode.CLAMP));
        c.drawPath(area, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2.4f * dp);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(onBlue ? 0xFFFFFFFF : Ui.dark ? 0xFFDDF2FC : 0xFF1E7FD6);
        c.drawPath(line, p);
        p.setStyle(Paint.Style.FILL);

        // where the rain starts
        if (startMin > 0) {
            float x = right - startMin * step;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.5f * dp);
            p.setColor(Ui.YELLOW);
            p.setPathEffect(new DashPathEffect(new float[]{3 * dp, 3 * dp}, 0));
            c.drawLine(x, top - 4 * dp, x, base, p);
            p.setPathEffect(null);
            p.setStyle(Paint.Style.FILL);
            String t = "מתחיל בעוד " + startMin + " דק׳";
            p.setTypeface(Ui.medium);
            p.setTextSize(12.5f * dp);
            float tw = p.measureText(t) + 20 * dp;
            float bx = Math.max(left, Math.min(x - tw / 2, right - tw));
            p.setColor(Ui.YELLOW);
            c.drawRoundRect(new RectF(bx, 0, bx + tw, 24 * dp), 12 * dp, 12 * dp, p);
            p.setColor(Ui.INK);
            p.setTextAlign(Paint.Align.CENTER);
            c.drawText(t, bx + tw / 2, 16.5f * dp, p);
        } else if (startMin == 0) {
            p.setTypeface(Ui.medium);
            p.setTextSize(12.5f * dp);
            String t = "יורד עכשיו";
            float tw = p.measureText(t) + 20 * dp;
            p.setColor(Ui.YELLOW);
            c.drawRoundRect(new RectF(right - tw, 0, right, 24 * dp), 12 * dp, 12 * dp, p);
            p.setColor(Ui.INK);
            p.setTextAlign(Paint.Align.CENTER);
            c.drawText(t, right - tw / 2, 16.5f * dp, p);
        }
    }
}
