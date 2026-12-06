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
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import com.sasilver.rainalert.core.Geo;
import com.sasilver.rainalert.core.Nowcast;
import com.sasilver.rainalert.core.RadarGrid;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Radar on a real street map: rain as clear areas (light / moderate / heavy) with outlines,
 * the user's position as a blue dot, an arrow showing where the rain moves, a dashed
 * "15 minutes" circle, and frames from 20 minutes ago to a 15-minute forecast.
 */
final class RadarView extends View {
    interface Listener {
        void onFrame(int index, int count);
        void onTap();
    }

    private double radiusKm = 20;
    private boolean square = true, pinch = false;
    private RainChecker.Outcome data;
    private final List<Frame> frames = new ArrayList<>();
    private int index, nowIndex;
    private boolean playing;
    private float zoom = 1f;                       // live pinch scale, applied until rebuild
    private double panE, panS;                     // full screen: view centre is this far east / south of you (km)
    private double builtPan;                       // pan distance the rain pictures were made for
    private boolean dragged;
    private final RectF locateBtn = new RectF();
    static final double MAX_PAN_KM = 150;
    private long fadeStart;
    private Listener listener;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bp = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint mapPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final float dp;
    private final boolean reduceMotion;
    private final GestureDetector taps;
    private final ScaleGestureDetector scaler;

    private static final class Frame {
        Bitmap bmp; double cropKm, shiftEastKm, shiftSouthKm; long timeMs; int minutes; boolean forecast;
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
        setDarkMap(Ui.dark);
        taps = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onSingleTapUp(MotionEvent e) {
                if (panned() && locateBtn.contains(e.getX(), e.getY())) { recenter(); return true; }
                if (listener != null) listener.onTap();
                return true;
            }
            @Override public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy) {
                if (!pinch || data == null) return false;
                double k = Math.min(getWidth(), getHeight()) / 2.0 / radiusKm * zoom;   // px per km on screen
                panE += dx / k;
                panS += dy / k;
                double d = Math.hypot(panE, panS);
                if (d > MAX_PAN_KM) { panE *= MAX_PAN_KM / d; panS *= MAX_PAN_KM / d; }
                dragged = true;
                getParent().requestDisallowInterceptTouchEvent(true);
                invalidate();
                return true;
            }
        });
        scaler = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) {
                zoom = Math.max(0.3f, Math.min(4f, zoom * d.getScaleFactor()));
                invalidate();
                return true;
            }
            @Override public void onScaleEnd(ScaleGestureDetector d) {
                double r = Math.max(6, Math.min(120, radiusKm / zoom));
                zoom = 1f;
                setRadiusKm(r);
            }
        });
    }

    /**
     * Dark theme: turn the light street map into a dark one while keeping the streets visible.
     * Brightness is stretched so roads (white) stay lighter than land and their grey outlines
     * turn dark, with a slight blue tint.
     */
    void setDarkMap(boolean dark) {
        if (!dark) { mapPaint.setColorFilter(null); invalidate(); return; }
        float[] g = {1.45f, 1.55f, 1.75f};      // contrast per channel (R, G, B)
        float[] base = {16, 22, 30};            // darkest colour
        float[] m = new float[20];
        for (int ch = 0; ch < 3; ch++) {
            m[ch * 5] = g[ch] * 0.299f;
            m[ch * 5 + 1] = g[ch] * 0.587f;
            m[ch * 5 + 2] = g[ch] * 0.114f;
            m[ch * 5 + 4] = -g[ch] * 204f + base[ch];   // 204 = 80% brightness becomes the dark base
        }
        m[18] = 1;
        mapPaint.setColorFilter(new android.graphics.ColorMatrixColorFilter(new android.graphics.ColorMatrix(m)));
        invalidate();
    }

    void setListener(Listener l) { listener = l; }

    boolean panned() { return Math.abs(panE) > 0.05 || Math.abs(panS) > 0.05; }

    /** Back to your location. */
    void recenter() {
        panE = panS = 0;
        if (builtPan > radiusKm * 0.5) build(); else invalidate();
    }
    void setSquare(boolean s) { square = s; requestLayout(); }
    void setPinchEnabled(boolean on) { pinch = on; }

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

    /** km to the rain that is coming, or -1. */
    double incomingKm() {
        if (data == null || data.result == null) return -1;
        Nowcast.Result r = data.result;
        return r.hasIncoming && r.minutesUntilRain > 0 ? r.incomingKm : -1;
    }

    int frameCount() { return frames.size(); }
    int index() { return index; }
    int nowIndex() { return nowIndex; }
    boolean isForecast(int i) { return i >= 0 && i < frames.size() && frames.get(i).forecast; }

    /** Short label for the timeline: "-20", "עכשיו", "+5" ... */
    String shortLabel(int i) {
        if (i < 0 || i >= frames.size()) return "";
        if (i == nowIndex) return "עכשיו";
        int m = frames.get(i).forecast ? frames.get(i).minutes
                : (int) Math.round((frames.get(i).timeMs - frames.get(nowIndex).timeMs) / 60_000.0);
        return (m > 0 ? "+" : "‎-") + Math.abs(m);
    }

    /** Title above the map: "עכשיו, 12:40" / "לפני 10 דק׳, 12:30" / "חיזוי, 12:55". */
    String title(int i) {
        if (i < 0 || i >= frames.size()) return "";
        Frame f = frames.get(i);
        String hm = new SimpleDateFormat("HH:mm", Locale.US).format(new Date(f.timeMs));
        if (f.forecast) return "חיזוי, " + hm;
        if (i == nowIndex) return "עכשיו, " + hm;
        int ago = (int) Math.round((frames.get(nowIndex).timeMs - f.timeMs) / 60_000.0);
        return "לפני " + ago + " דק׳, " + hm;
    }

    void setIndex(int i) {
        if (frames.isEmpty()) return;
        index = Math.max(0, Math.min(frames.size() - 1, i));
        invalidate();
        if (listener != null) listener.onFrame(index, frames.size());
    }

    // ---- frames -----------------------------------------------------------------------

    private void build() {
        for (Frame f : frames) if (f.bmp != null && !f.bmp.isRecycled()) f.bmp.recycle();
        frames.clear();
        boolean wasPlaying = playing;
        playing = false;
        h.removeCallbacks(tick);
        if (data == null) { invalidate(); if (listener != null) listener.onFrame(0, 0); return; }
        Nowcast.Result r = data.result;
        boolean drizzle = r != null && r.threshold <= 10;
        long nowMs = System.currentTimeMillis();
        int viewPx = Math.max(getWidth(), Math.round(360 * dp));
        double margin = 6 + Math.hypot(panE, panS);
        builtPan = Math.hypot(panE, panS);

        List<RadarGrid> g = data.frames != null ? data.frames : Collections.singletonList(data.latest);
        for (RadarGrid grid : g) {
            Frame f = new Frame();
            f.cropKm = radiusKm * 1.5 + margin;
            f.bmp = RainShapes.render(grid, data.ux, data.uy, data.kmPerPx, f.cropKm, factor(f.cropKm, viewPx), drizzle);
            f.timeMs = grid.timeSec * 1000L;
            f.minutes = (int) Math.round((f.timeMs - nowMs) / 60_000.0);
            frames.add(f);
        }
        nowIndex = frames.size() - 1;
        if (r != null && r.motionKnown && r.speedKmh > 3 && !r.stale) {
            double age = r.dataAgeMin;
            double travel = r.speedKmh / 60.0 * (age + 15);
            double crop = radiusKm * 1.5 + travel + margin;
            Bitmap big = RainShapes.render(data.latest, data.ux, data.uy, data.kmPerPx, crop, factor(crop, viewPx), drizzle);
            for (int m : new int[]{5, 10, 15}) {
                Frame f = new Frame();
                f.bmp = big;
                f.cropKm = crop;
                double mins = age + m;
                f.shiftEastKm = r.vx * data.kmPerPx * mins;
                f.shiftSouthKm = r.vy * data.kmPerPx * mins;
                f.minutes = m;
                f.timeMs = nowMs + m * 60_000L;
                f.forecast = true;
                frames.add(f);
            }
        }
        index = nowIndex;
        setContentDescription("מפת מכ״ם. " + (r != null ? RainChecker.statusText(r) : ""));
        invalidate();
        if (listener != null) listener.onFrame(index, frames.size());
        if (wasPlaying) play();
    }

    private int factor(double cropKm, int viewPx) {
        double gridPx = 2 * cropKm / data.kmPerPx;
        double shownPx = viewPx * (cropKm / radiusKm);
        int f = (int) Math.max(2, Math.min(8, Math.round(shownPx / gridPx / 1.6)));
        return (int) Math.max(1, Math.min(f, 1200 / Math.max(1, gridPx)));   // keep bitmaps reasonable
    }

    // ---- playback -----------------------------------------------------------------------

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!playing || frames.size() < 2) return;
            int next = (index + 1) % frames.size();
            if (next == 0) fadeStart = System.currentTimeMillis();   // restart: fade in, so it doesn't look like a jump back
            setIndex(next);
            long hold = index == 0 ? 1100 : (index == nowIndex || index == frames.size() - 1) ? 1700 : 750;
            h.postDelayed(this, hold);
        }
    };

    void play() {
        if (playing || frames.size() < 2) return;
        playing = true;
        h.postDelayed(tick, 500);
        if (listener != null) listener.onFrame(index, frames.size());
    }

    void pause() {
        playing = false;
        h.removeCallbacks(tick);
        if (listener != null) listener.onFrame(index, frames.size());
    }

    boolean isPlaying() { return playing; }
    boolean autoPlayAllowed() { return !reduceMotion; }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (pinch && e.getActionMasked() == MotionEvent.ACTION_DOWN && getParent() != null)
            getParent().requestDisallowInterceptTouchEvent(true);   // the page doesn't scroll while you move the map
        if (pinch) scaler.onTouchEvent(e);
        if (!scaler.isInProgress()) taps.onTouchEvent(e);
        int a = e.getActionMasked();
        if ((a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) && dragged) {
            dragged = false;
            if (data != null && Math.hypot(panE, panS) > builtPan + radiusKm * 0.3) build();
        }
        return true;
    }

    @Override public boolean performClick() {
        super.performClick();
        if (listener != null) listener.onTap();
        return true;
    }

    @Override protected void onDetachedFromWindow() {
        playing = false;
        h.removeCallbacks(tick);
        super.onDetachedFromWindow();
    }

    @Override protected void onWindowVisibilityChanged(int v) {
        super.onWindowVisibilityChanged(v);
        if (v != VISIBLE && playing) pause();
    }

    @Override protected void onSizeChanged(int w, int hh, int ow, int oh) {
        if (w > 0 && ow == 0 && data != null) build();   // better edge quality once the size is known
    }

    // ---- drawing ------------------------------------------------------------------------------

    @Override protected void onMeasure(int w, int hh) {
        int width = MeasureSpec.getSize(w);
        if (square) setMeasuredDimension(width, width);
        else setMeasuredDimension(width, MeasureSpec.getSize(hh));
    }

    @Override protected void onDraw(Canvas cv) {
        float w = getWidth(), hgt = getHeight(), cx = w / 2f, cy = hgt / 2f, rad = 22 * dp;
        Path clip = new Path();
        clip.addRoundRect(new RectF(0, 0, w, hgt), rad, rad, Path.Direction.CW);
        cv.save();
        cv.clipPath(clip);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Ui.dark ? 0xFF1A242B : 0xFFF2EFE9);
        cv.drawRect(0, 0, w, hgt, p);

        if (data == null) {
            cv.restore();
            p.setColor(Ui.SOFT);
            p.setTextSize(15 * dp);
            p.setTypeface(Ui.regular);
            p.setTextAlign(Paint.Align.CENTER);
            cv.drawText("המפה תופיע אחרי הבדיקה הראשונה", cx, cy, p);
            return;
        }
        cv.save();
        cv.scale(zoom, zoom, w / 2f, hgt / 2f);
        float k = (float) (Math.min(w, hgt) / 2f / radiusKm);   // view px per km
        float vcx = cx, vcy = cy;                                 // view centre (zoom pivot)
        cx = (float) (vcx - panE * k);                            // from here on: you, on the map
        cy = (float) (vcy - panS * k);
        drawMap(cv, w, hgt, cx, cy, k);

        // rain
        Frame f = frames.isEmpty() ? null : frames.get(Math.min(index, frames.size() - 1));
        if (f != null && f.bmp != null && !f.bmp.isRecycled()) {
            float half = (float) (f.cropKm * k);
            float ox = (float) (f.shiftEastKm * k), oy = (float) (f.shiftSouthKm * k);
            int alpha = f.forecast ? 215 : 255;
            long since = System.currentTimeMillis() - fadeStart;
            if (index == 0 && since < 450) { alpha = (int) (alpha * since / 450f); postInvalidateOnAnimation(); }
            bp.setAlpha(alpha);
            cv.drawBitmap(f.bmp, null, new RectF(cx - half + ox, cy - half + oy, cx + half + ox, cy + half + oy), bp);
            bp.setAlpha(255);
        }

        Nowcast.Result r = data.result;
        if (r != null && r.motionKnown && r.speedKmh > 3) {
            // 15 minutes circle
            float reach = (float) (r.speedKmh / 4.0 * k);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.6f * dp);
            p.setColor(Ui.dark ? 0xD9FFFFFF : 0xB314262F);
            p.setPathEffect(new DashPathEffect(new float[]{6 * dp, 5 * dp}, 0));
            cv.drawCircle(cx, cy, reach, p);
            p.setPathEffect(null);
            pill(cv, "15 דק׳", cx, cy - reach);

            // arrow from the rain that is coming (or else the nearest rain), in the direction it moves
            boolean in = r.hasIncoming && r.minutesUntilRain > 0 && r.incomingKm >= 1;
            double fromKm = in ? r.incomingKm : r.nearestRainKm, fromDeg = in ? r.incomingBearingDeg : r.nearestBearingDeg;
            Frame shown = frames.isEmpty() ? null : frames.get(Math.min(index, frames.size() - 1));
            if (fromKm >= 1 && (shown == null || !shown.forecast)) {
                double b = Math.toRadians(fromDeg);
                float sx = cx + (float) (Math.sin(b) * fromKm * k);
                float sy = cy - (float) (Math.cos(b) * fromKm * k);
                double len = Math.min(r.speedKmh / 4.0, radiusKm * 0.35) * k;
                double hd = Math.toRadians(r.headingDeg);
                float ex = sx + (float) (Math.sin(hd) * len), ey = sy - (float) (Math.cos(hd) * len);
                if (inside(vcx + (sx - vcx) * zoom, vcy + (sy - vcy) * zoom, w, hgt)) {
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeCap(Paint.Cap.ROUND);
                    p.setStrokeJoin(Paint.Join.ROUND);
                    p.setStrokeWidth(3.2f * dp);
                    p.setColor(Ui.dark ? 0xFFFFFFFF : Ui.INK);
                    cv.drawLine(sx, sy, ex, ey, p);
                    double ang = Math.atan2(ey - sy, ex - sx);
                    float hs = 10 * dp;
                    Path head = new Path();
                    head.moveTo(ex - (float) Math.cos(ang - 0.55) * hs, ey - (float) Math.sin(ang - 0.55) * hs);
                    head.lineTo(ex, ey);
                    head.lineTo(ex - (float) Math.cos(ang + 0.55) * hs, ey - (float) Math.sin(ang + 0.55) * hs);
                    cv.drawPath(head, p);
                    p.setStyle(Paint.Style.FILL);
                    String lbl = in ? String.format(Locale.US, "מגיע אליך, %.0f קמ״ש", r.speedKmh)
                            : String.format(Locale.US, "נע %s, %.0f קמ״ש", towards(r.headingDeg), r.speedKmh);
                    float ly = sy + (ey > sy ? -18 * dp : 22 * dp);
                    pill(cv, lbl, sx, ly);
                }
            }
        }

        // you: blue dot, white ring
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x403D8BFD);
        cv.drawCircle(cx, cy, 16 * dp, p);
        p.setColor(0xFFFFFFFF);
        cv.drawCircle(cx, cy, 9.5f * dp, p);
        p.setColor(0xFF3D8BFD);
        cv.drawCircle(cx, cy, 7 * dp, p);
        cv.restore();

        // fixed overlays: north, attribution
        float nx = w - 20 * dp, ny = 14 * dp;
        Path n = new Path();
        n.moveTo(nx, ny);
        n.lineTo(nx + 5.5f * dp, ny + 12 * dp);
        n.lineTo(nx - 5.5f * dp, ny + 12 * dp);
        n.close();
        p.setColor(Ui.dark ? 0xD9FFFFFF : 0xCC14262F);
        cv.drawPath(n, p);
        p.setTypeface(Ui.regular);
        p.setTextSize(10.5f * dp);
        p.setTextAlign(Paint.Align.CENTER);
        cv.drawText("צפון", nx, ny + 25 * dp, p);
        p.setTextSize(9.5f * dp);
        p.setColor(Ui.dark ? 0x99FFFFFF : 0x9914262F);
        p.setTextAlign(Paint.Align.LEFT);
        cv.drawText(MapTiles.ATTRIBUTION, 10 * dp, hgt - 8 * dp, p);
        if (panned()) drawLocate(cv, w, hgt);
        else locateBtn.setEmpty();
        cv.restore();
    }

    /** Round "back to my location" button, bottom right. */
    private void drawLocate(Canvas cv, float w, float hgt) {
        float r = 22 * dp, bx = w - 16 * dp - r, by = hgt - 28 * dp - r;
        locateBtn.set(bx - r - 6 * dp, by - r - 6 * dp, bx + r + 6 * dp, by + r + 6 * dp);   // 56dp touch area
        p.setStyle(Paint.Style.FILL);
        p.setColor(Ui.dark ? 0xF2223038 : 0xF7FFFFFF);
        cv.drawCircle(bx, by, r, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1 * dp);
        p.setColor(Ui.dark ? 0x33FFFFFF : 0x2614262F);
        cv.drawCircle(bx, by, r, p);
        p.setStrokeWidth(2 * dp);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(0xFF3D8BFD);
        cv.drawCircle(bx, by, 7 * dp, p);
        float a = 9 * dp, b = 12.5f * dp;
        cv.drawLine(bx, by - b, bx, by - a, p);
        cv.drawLine(bx, by + a, bx, by + b, p);
        cv.drawLine(bx - b, by, bx - a, by, p);
        cv.drawLine(bx + a, by, bx + b, by, p);
        p.setStyle(Paint.Style.FILL);
        cv.drawCircle(bx, by, 3 * dp, p);
    }

    private boolean inside(float x, float y, float w, float h) {
        return x > 12 * dp && y > 12 * dp && x < w - 12 * dp && y < h - 12 * dp;
    }

    private static String towards(double deg) {
        String d = Nowcast.directionHe(deg);
        switch (d) {
            case "צפון": return "צפונה";
            case "דרום": return "דרומה";
            case "מזרח": return "מזרחה";
            case "מערב": return "מערבה";
            default: return "ל" + d;
        }
    }

    /** A small dark label with white text, centred at (x, y). */
    private void pill(Canvas cv, String t, float x, float y) {
        p.setTypeface(Ui.medium);
        p.setTextSize(11.5f * dp);
        float tw = p.measureText(t), ph = 20 * dp;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xE6121C22);
        cv.drawRoundRect(new RectF(x - tw / 2 - 9 * dp, y - ph / 2, x + tw / 2 + 9 * dp, y + ph / 2), ph / 2, ph / 2, p);
        p.setColor(0xFFFFFFFF);
        p.setTextAlign(Paint.Align.CENTER);
        cv.drawText(t, x, y + 4 * dp, p);
    }

    /** Street map tiles under everything; zoom chosen so labels stay readable and sharp. */
    private void drawMap(Canvas cv, float w, float hgt, float cx, float cy, float k) {
        double lat = data.lat, lon = data.lon;
        double s0 = k * Geo.kmPerPixel(lat, 0);                 // view px per world px at zoom 0
        int z = (int) Math.round(Math.log(s0 / (dp * 0.8)) / Math.log(2));
        z = Math.max(5, Math.min(16, z));
        double s = k * Geo.kmPerPixel(lat, z);                  // view px per world px at zoom z
        double ux = Geo.pixelX(lon, z), uy = Geo.pixelY(lat, z);
        double halfW = (w / 2f) / zoom / s + 256, halfH = (hgt / 2f) / zoom / s + 256;
        double vx = ux + (w / 2f - cx) / s, vy = uy + (hgt / 2f - cy) / s;   // world px at the view centre
        int tx0 = (int) Math.floor((vx - halfW) / 256), tx1 = (int) Math.floor((vx + halfW) / 256);
        int ty0 = (int) Math.floor((vy - halfH) / 256), ty1 = (int) Math.floor((vy + halfH) / 256);
        boolean missing = false;
        for (int ty = ty0; ty <= ty1; ty++) {
            for (int tx = tx0; tx <= tx1; tx++) {
                Bitmap t = MapTiles.get(getContext(), z, tx, ty, this::postInvalidate);
                float left = (float) (cx + (tx * 256 - ux) * s), top = (float) (cy + (ty * 256 - uy) * s);
                float size = (float) (256 * s);
                if (t != null) cv.drawBitmap(t, null, new RectF(left, top, left + size + 0.5f, top + size + 0.5f), mapPaint);
                else missing = true;
            }
        }
        if (missing) drawFallbackCoast(cv, cx, cy, k);
    }

    /** While tiles load (or offline): the built-in coastline. */
    private void drawFallbackCoast(Canvas cv, float cx, float cy, float k) {
        double uwx = Geo.pixelX(data.lon, 7), uwy = Geo.pixelY(data.lat, 7), kpp = data.kmPerPx;
        Path coast = new Path();
        for (int i = 0; i < Places.COAST.length; i++) {
            double[] pt = Places.COAST[i];
            float x = cx + (float) ((Geo.pixelX(pt[1], 7) - uwx) * kpp * k);
            float y = cy + (float) ((Geo.pixelY(pt[0], 7) - uwy) * kpp * k);
            if (i == 0) coast.moveTo(x, y); else coast.lineTo(x, y);
        }
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.2f * dp);
        p.setColor(Ui.dark ? 0x66FFFFFF : 0x6614262F);
        cv.drawPath(coast, p);
        p.setStyle(Paint.Style.FILL);
    }
}
