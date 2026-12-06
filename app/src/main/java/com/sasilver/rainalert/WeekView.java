package com.sasilver.rainalert;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

import java.util.Calendar;
import java.util.Locale;

/** Seven day columns (today on the right): day, weather icon, rain chance and amount. */
final class WeekView extends View {
    private WeeklyForecast.Day[] days;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;
    private final Path path = new Path(), tmp = new Path();

    static final String[] SHORT = {"א׳", "ב׳", "ג׳", "ד׳", "ה׳", "ו׳", "ש׳"};
    static final String[] FULL = {"ראשון", "שני", "שלישי", "רביעי", "חמישי", "שישי", "שבת"};

    WeekView(Context c) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
    }

    void setDays(WeeklyForecast.Day[] d) {
        days = d;
        StringBuilder sb = new StringBuilder();
        if (d != null) for (int i = 0; i < d.length; i++) {
            sb.append(dayName(d[i].date, i, true)).append(": ").append(WeeklyForecast.describe(d[i]));
            if (d[i].prob >= 0) sb.append(", ").append(d[i].prob).append(" אחוז סיכוי לגשם");
            if (d[i].mm >= 0.1) sb.append(String.format(Locale.US, ", %s מילימטר", mm(d[i].mm)));
            sb.append(". ");
        }
        setContentDescription(sb.toString());
        invalidate();
    }

    /** "היום", "מחר", or the weekday ("ג׳" short / "יום שלישי" full). */
    static String dayName(String date, int index, boolean full) {
        if (index == 0) return "היום";
        if (index == 1) return "מחר";
        int dow = dow(date);
        if (dow < 0) return "";
        return full ? "יום " + FULL[dow] : SHORT[dow];
    }

    static int dow(String date) {
        try {
            String[] s = date.split("-");
            Calendar c = Calendar.getInstance();
            c.clear();
            c.set(Integer.parseInt(s[0]), Integer.parseInt(s[1]) - 1, Integer.parseInt(s[2]));
            return c.get(Calendar.DAY_OF_WEEK) - 1;
        } catch (Exception e) { return -1; }
    }

    static String mm(double v) {
        return v >= 10 ? String.format(Locale.US, "%.0f", v) : String.format(Locale.US, "%.1f", v).replace(".0", "");
    }

    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), Math.round(128 * dp));
    }

    @Override protected void onDraw(Canvas c) {
        if (days == null || days.length == 0) return;
        float w = getWidth();
        int n = days.length;
        float cw = w / n;
        boolean dk = Ui.dark;
        int rainText = dk ? 0xFF9FD3FF : 0xFF1663BE;
        for (int i = 0; i < n; i++) {
            WeeklyForecast.Day d = days[i];
            float right = w - i * cw, left = right - cw, cx = (left + right) / 2;
            boolean wet = WeeklyForecast.rainy(d);

            if (wet) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(dk ? 0x3355A9F0 : 0xFFE3F0FD);
                c.drawRoundRect(new RectF(left + 2 * dp, 0, right - 2 * dp, 128 * dp), 16 * dp, 16 * dp, p);
            }

            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(i == 0 ? Ui.medium : Ui.regular);
            p.setTextSize(13 * dp);
            p.setColor(i == 0 ? Ui.TEXT : Ui.SOFT);
            c.drawText(dayName(d.date, i, false), cx, 22 * dp, p);

            drawIcon(c, WeeklyForecast.icon(d), cx, 52 * dp, Math.min(cw * 0.78f, 34 * dp));

            p.setTypeface(Ui.medium);
            p.setTextSize(15 * dp);
            p.setColor(wet ? rainText : Ui.SOFT);
            c.drawText(d.prob >= 0 ? d.prob + "%" : "—", cx, 94 * dp, p);

            p.setTypeface(Ui.regular);
            p.setTextSize(11.5f * dp);
            p.setColor(Ui.FAINT);
            c.drawText(d.mm >= 0.1 ? mm(d.mm) + " מ״מ" : "", cx, 113 * dp, p);
        }
    }

    // ---- small flat weather icons ----

    private void drawIcon(Canvas c, int kind, float cx, float cy, float s) {
        boolean dk = Ui.dark;
        int sun = dk ? 0xFFFFD05A : 0xFFF2B227;
        int cloud = dk ? 0xFFD5E0E8 : 0xFFB3C3D1;
        int wetCloud = dk ? 0xFFAFC2D1 : 0xFF7E97AD;
        int drop = dk ? 0xFF7CC4FF : 0xFF2A82D6;
        p.setStyle(Paint.Style.FILL);
        switch (kind) {
            case WeeklyForecast.SUN:
                drawSun(c, cx, cy, s * 0.24f, sun);
                break;
            case WeeklyForecast.PARTLY:
                drawSun(c, cx - s * 0.16f, cy - s * 0.14f, s * 0.19f, sun);
                cloud(c, cx + s * 0.08f, cy + s * 0.08f, s * 0.78f, cloud);
                break;
            case WeeklyForecast.CLOUD:
                cloud(c, cx, cy, s, cloud);
                break;
            case WeeklyForecast.SNOW:
                cloud(c, cx, cy - s * 0.12f, s, cloud);
                p.setColor(drop);
                for (int k = -1; k <= 1; k++) c.drawCircle(cx + k * s * 0.26f, cy + s * 0.34f + (k == 0 ? s * 0.08f : 0), s * 0.06f, p);
                break;
            default: { // drizzle, rain, storm
                cloud(c, cx, cy - s * 0.14f, s, kind == WeeklyForecast.DRIZZLE ? cloud : wetCloud);
                p.setColor(drop);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeWidth(Math.max(1.6f * dp, s * 0.07f));
                int drops = kind == WeeklyForecast.DRIZZLE ? 2 : 3;
                for (int k = 0; k < drops; k++) {
                    float x = cx + (k - (drops - 1) / 2f) * s * 0.26f;
                    float y0 = cy + s * 0.22f, y1 = y0 + s * (kind == WeeklyForecast.DRIZZLE ? 0.14f : 0.22f);
                    c.drawLine(x, y0, x - s * 0.06f, y1, p);
                }
                p.setStyle(Paint.Style.FILL);
                if (kind == WeeklyForecast.STORM) {
                    Path b = new Path();
                    b.moveTo(cx + s * 0.04f, cy + s * 0.12f);
                    b.lineTo(cx - s * 0.12f, cy + s * 0.36f);
                    b.lineTo(cx, cy + s * 0.36f);
                    b.lineTo(cx - s * 0.06f, cy + s * 0.56f);
                    b.lineTo(cx + s * 0.14f, cy + s * 0.28f);
                    b.lineTo(cx + s * 0.02f, cy + s * 0.28f);
                    b.close();
                    p.setColor(sun);
                    c.drawPath(b, p);
                }
            }
        }
    }

    private void drawSun(Canvas c, float cx, float cy, float r, int color) {
        p.setColor(color);
        p.setStyle(Paint.Style.FILL);
        c.drawCircle(cx, cy, r, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(Math.max(1.5f * dp, r * 0.22f));
        for (int k = 0; k < 8; k++) {
            double a = k * Math.PI / 4;
            float r0 = r * 1.4f, r1 = r * 1.85f;
            c.drawLine(cx + (float) Math.cos(a) * r0, cy + (float) Math.sin(a) * r0,
                    cx + (float) Math.cos(a) * r1, cy + (float) Math.sin(a) * r1, p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    /** A flat cloud about s wide, centred on (cx, cy). */
    void cloud(Canvas c, float cx, float cy, float s, int color) {
        cloudPath(path, tmp, cx, cy, s);
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        c.drawPath(path, p);
    }

    static void cloudPath(Path out, Path tmp, float cx, float cy, float s) {
        out.reset();
        out.addRoundRect(new RectF(cx - s * 0.46f, cy, cx + s * 0.46f, cy + s * 0.24f), s * 0.12f, s * 0.12f, Path.Direction.CW);
        float[][] bumps = {{-0.25f, 0.05f, 0.18f}, {0.0f, -0.03f, 0.26f}, {0.26f, 0.06f, 0.17f}};
        for (float[] k : bumps) {
            tmp.reset();
            tmp.addCircle(cx + k[0] * s, cy + k[1] * s, k[2] * s, Path.Direction.CW);
            out.op(tmp, Path.Op.UNION);
        }
    }
}
