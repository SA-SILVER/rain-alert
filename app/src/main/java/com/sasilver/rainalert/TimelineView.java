package com.sasilver.rainalert;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

/**
 * Timeline under the radar: oldest frame on the right, forecast on the left (dashed, yellow).
 * Drag or tap to choose a moment.
 */
final class TimelineView extends View {
    interface OnPick { void onPick(int index); }

    private RadarView radar;
    private OnPick onPick;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;

    TimelineView(Context c) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
        setFocusable(true);
        setContentDescription("ציר זמן של המכ״ם");
    }

    void bind(RadarView r, OnPick pick) { radar = r; onPick = pick; invalidate(); }

    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), Math.round(48 * dp));
    }

    private float xFor(int i, int n) {
        float pad = 14 * dp, w = getWidth() - 2 * pad;
        return n <= 1 ? getWidth() / 2f : getWidth() - pad - w * i / (n - 1f);   // RTL: index 0 on the right
    }

    @Override protected void onDraw(Canvas c) {
        int n = radar == null ? 0 : radar.frameCount();
        float ty = 16 * dp;
        p.setStrokeCap(Paint.Cap.ROUND);
        if (n < 2) {
            p.setColor(Ui.TRACK);
            p.setStrokeWidth(5 * dp);
            c.drawLine(14 * dp, ty, getWidth() - 14 * dp, ty, p);
            return;
        }
        int idx = radar.index(), now = radar.nowIndex();
        // past + now: solid track
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(5 * dp);
        p.setColor(Ui.TRACK);
        c.drawLine(xFor(0, n), ty, xFor(now, n), ty, p);
        // forecast: dashed yellow
        if (now < n - 1) {
            p.setColor(Ui.ACCENT_LINE & 0xB3FFFFFF);
            p.setPathEffect(new DashPathEffect(new float[]{6 * dp, 5 * dp}, 0));
            c.drawLine(xFor(now, n), ty, xFor(n - 1, n), ty, p);
            p.setPathEffect(null);
        }
        // progress up to the chosen frame
        p.setColor(radar.isForecast(idx) ? Ui.ACCENT_LINE : Ui.KNOB);
        c.drawLine(xFor(0, n), ty, xFor(Math.min(idx, now), n), ty, p);
        // ticks, labels
        p.setStyle(Paint.Style.FILL);
        p.setTypeface(Ui.regular);
        p.setTextSize(11.5f * dp);
        for (int i = 0; i < n; i++) {
            float x = xFor(i, n);
            boolean fc = radar.isForecast(i);
            p.setColor(fc ? Ui.ACCENT_LINE : Ui.SOFT);
            c.drawCircle(x, ty, 2.6f * dp, p);
            p.setColor(i == idx ? Ui.TEXT : (fc ? Ui.ACCENT_TEXT : Ui.FAINT));
            p.setTypeface(i == idx ? Ui.medium : Ui.regular);
            p.setTextAlign(i == 0 ? Paint.Align.RIGHT : i == n - 1 ? Paint.Align.LEFT : Paint.Align.CENTER);
            float lx = i == 0 ? getWidth() - 2 * dp : i == n - 1 ? 2 * dp : x;
            c.drawText(radar.shortLabel(i), lx, ty + 24 * dp, p);
        }
        // knob
        float kx = xFor(idx, n);
        p.setColor(Ui.TRACK);
        c.drawCircle(kx, ty, 13 * dp, p);
        p.setColor(radar.isForecast(idx) ? Ui.ACCENT_LINE : Ui.KNOB);
        c.drawCircle(kx, ty, 8 * dp, p);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int n = radar == null ? 0 : radar.frameCount();
        if (n < 2) return false;
        if (e.getAction() == MotionEvent.ACTION_DOWN) getParent().requestDisallowInterceptTouchEvent(true);
        int best = 0;
        float bd = Float.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            float d = Math.abs(xFor(i, n) - e.getX());
            if (d < bd) { bd = d; best = i; }
        }
        if (onPick != null) onPick.onPick(best);
        invalidate();
        if (e.getAction() == MotionEvent.ACTION_UP) performClick();
        return true;
    }

    @Override public boolean performClick() { return super.performClick(); }
}
