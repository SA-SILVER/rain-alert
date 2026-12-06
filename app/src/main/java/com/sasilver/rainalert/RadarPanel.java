package com.sasilver.rainalert;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The radar block, used in the main card and in the full-screen view:
 * title + time, the map, play/pause + timeline, legend + range.
 */
final class RadarPanel extends LinearLayout {
    final RadarView radar;
    private final TimelineView timeline;
    private final TextView time;
    private final ImageView playBtn;
    private final TextView[] zoom = new TextView[3];
    private static final double[] RANGES = {10, 20, 45};
    private static int rangeIndex = 0;   // shared between the card and full screen; 10 km shows streets

    RadarPanel(Context c, boolean fullScreen, Runnable onOpenFull) {
        super(c);
        setOrientation(VERTICAL);
        setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        // header: title + time of the frame shown
        LinearLayout head = new LinearLayout(c);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = Ui.text(c, "מכ״ם", fullScreen ? 20 : 15, Ui.medium, fullScreen ? Ui.TEXT : Ui.SOFT);
        head.addView(title, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        time = Ui.text(c, "", 13.5f, Ui.medium, Ui.TEXT);
        time.setPadding(px(12), px(5), px(12), px(5));
        time.setBackground(Ui.round(Ui.CHIP_SEL, px(14)));
        head.addView(time);
        head.setPadding(0, 0, 0, px(10));
        addView(head);

        radar = new RadarView(c);
        if (fullScreen) {
            radar.setSquare(false);
            radar.setPinchEnabled(true);
            addView(radar, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        } else {
            radar.setPinchEnabled(true);   // move and zoom on the home screen too
            addView(radar);
        }

        // play/pause + timeline
        LinearLayout ctl = new LinearLayout(c);
        ctl.setGravity(Gravity.CENTER_VERTICAL);
        ctl.setPadding(0, px(12), 0, 0);
        playBtn = new ImageView(c);
        playBtn.setImageResource(R.drawable.ic_play);
        playBtn.setImageTintList(ColorStateList.valueOf(Ui.ON_KNOB));
        playBtn.setScaleType(ImageView.ScaleType.CENTER);
        playBtn.setBackground(Ui.touch(Ui.KNOB, px(22)));
        playBtn.setContentDescription("הפעלה");
        playBtn.setOnClickListener(v -> { if (radar.isPlaying()) radar.pause(); else radar.play(); });
        ctl.addView(playBtn, new LayoutParams(px(44), px(44)));
        timeline = new TimelineView(c);
        LayoutParams tlp = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        tlp.setMarginStart(px(10));
        ctl.addView(timeline, tlp);
        addView(ctl);
        timeline.bind(radar, i -> { radar.pause(); radar.setIndex(i); });

        // legend + range
        LinearLayout bottom = new LinearLayout(c);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        bottom.setPadding(0, px(10), 0, 0);
        for (int i = 0; i < 3; i++) {
            View sw = new View(c);
            sw.setBackground(Ui.round(RainShapes.SOLID[i], px(3)));
            LayoutParams slp = new LayoutParams(px(12), px(12));
            slp.setMarginEnd(px(5));
            bottom.addView(sw, slp);
            TextView t = Ui.text(c, RainShapes.NAMES[i], 12.5f, Ui.regular, Ui.SOFT);
            t.setPaddingRelative(0, 0, px(14), 0);
            bottom.addView(t);
        }
        bottom.addView(new View(c), new LayoutParams(0, 1, 1));
        String[] zl = {"10 ק״מ", "20 ק״מ", "45 ק״מ"};
        for (int i = 0; i < 3; i++) {
            final int zi = i;
            TextView z = Ui.text(c, zl[i], 12.5f, Ui.regular, Ui.TEXT);
            z.setGravity(Gravity.CENTER);
            z.setPadding(px(8), px(6), px(8), px(6));
            z.setMinHeight(px(44));
            z.setMinWidth(px(44));
            z.setClickable(true);
            z.setFocusable(true);
            z.setContentDescription("טווח מפה " + zl[i]);
            z.setOnClickListener(v -> { rangeIndex = zi; radar.setRadiusKm(RANGES[zi]); styleZoom(); });
            zoom[i] = z;
            bottom.addView(z);
        }
        addView(bottom);
        if (!fullScreen) {
            TextView hint = Ui.text(c, "גרור כדי לזוז, צבוט כדי להגדיל או להקטין, והקש לפתיחה במסך מלא.", 12.5f, Ui.regular, Ui.FAINT);
            hint.setPadding(0, px(4), 0, 0);
            addView(hint);
        } else {
            TextView hint = Ui.text(c, "גרור כדי לזוז על המפה, וצבוט כדי להגדיל או להקטין.", 12.5f, Ui.regular, Ui.FAINT);
            hint.setPadding(0, px(4), 0, 0);
            addView(hint);
        }

        radar.setRadiusKm(RANGES[rangeIndex]);
        styleZoom();
        radar.setListener(new RadarView.Listener() {
            @Override public void onFrame(int index, int count) {
                time.setText(count == 0 ? "—" : radar.title(index));
                time.setBackground(Ui.round(radar.isForecast(index) ? 0xE6F4C542 : Ui.CHIP_SEL, px(14)));
                time.setTextColor(radar.isForecast(index) ? Ui.INK : Ui.TEXT);
                playBtn.setImageResource(radar.isPlaying() ? R.drawable.ic_pause : R.drawable.ic_play);
                playBtn.setContentDescription(radar.isPlaying() ? "עצירה" : "הפעלה");
                timeline.invalidate();
            }
            @Override public void onTap() { if (onOpenFull != null) onOpenFull.run(); }
        });
    }

    private RainChecker.Outcome lastData;

    void setData(RainChecker.Outcome o) {
        radar.setData(o);
        if (o == lastData) return;   // fit the range only when there is a new check
        lastData = o;
        // make sure the rain that is coming is on the map
        double in = radar.incomingKm();
        if (in > 0 && in > RANGES[rangeIndex] * 0.8) {
            int fit = rangeIndex;
            while (fit < RANGES.length - 1 && in > RANGES[fit] * 0.8) fit++;
            if (fit != rangeIndex) { rangeIndex = fit; radar.setRadiusKm(RANGES[fit]); styleZoom(); }
        }
    }

    private void styleZoom() {
        for (int i = 0; i < zoom.length; i++) {
            boolean on = i == rangeIndex;
            zoom[i].setBackground(on ? Ui.round(Ui.CHIP_SEL, px(16)) : null);
            zoom[i].setTypeface(on ? Ui.medium : Ui.regular);
            zoom[i].setSelected(on);
        }
    }

    private int px(float dp) { return Ui.px(getContext(), dp); }
}
