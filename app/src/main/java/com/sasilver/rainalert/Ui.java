package com.sasilver.rainalert;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Shared look: Rubik font, white text on sky, soft translucent cards. */
final class Ui {
    private Ui() {}

    static final int YELLOW = 0xFFF4C542;
    static final int INK = 0xFF14262F;

    // Theme colours (set by apply): dark sky with white text, or light sky with navy text.
    static boolean dark = true;
    static int TEXT, SOFT, FAINT, CARD, CARD_LINE, CHIP, CHIP_SEL, LINE, TRACK, BG, RIPPLE,
            ACCENT_TEXT, ACCENT_LINE, DANGER_TEXT, KNOB, ON_KNOB;
    static { colours(true); }

    /** 0 = follow the phone, 1 = light, 2 = dark. */
    static void apply(Context c) {
        int m = Prefs.theme(c);
        boolean night = (c.getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        colours(m == 2 || (m == 0 && night));
    }

    private static void colours(boolean d) {
        dark = d;
        if (d) {
            TEXT = 0xFFFFFFFF; SOFT = 0xD9FFFFFF; FAINT = 0xA6FFFFFF;
            CARD = 0x24FFFFFF; CARD_LINE = 0; CHIP = 0x2EFFFFFF; CHIP_SEL = 0x40FFFFFF;
            LINE = 0x26FFFFFF; TRACK = 0x40FFFFFF; BG = 0xFF12232B; RIPPLE = 0x33FFFFFF;
            ACCENT_TEXT = YELLOW; ACCENT_LINE = YELLOW; DANGER_TEXT = 0xFFFFC9C2;
            KNOB = 0xFFF5FAF9; ON_KNOB = INK;
        } else {
            TEXT = 0xFF14262F; SOFT = 0xFF3B5263; FAINT = 0xFF56697A;
            CARD = 0xFFFFFFFF; CARD_LINE = 0xFFD7E4EE; CHIP = 0x1414262F; CHIP_SEL = 0x2414262F;
            LINE = 0x1F14262F; TRACK = 0x3314262F; BG = 0xFFF2F6FA; RIPPLE = 0x1F14262F;
            ACCENT_TEXT = 0xFF8A6500; ACCENT_LINE = 0xFFC99200; DANGER_TEXT = 0xFFB3261E;
            KNOB = INK; ON_KNOB = 0xFFFFFFFF;
        }
    }

    /** Status and navigation bar icons that suit the theme. */
    static void bars(android.app.Activity a, int barColor, boolean edgeToEdge) {
        android.view.Window w = a.getWindow();
        w.setStatusBarColor(barColor);
        w.setNavigationBarColor(edgeToEdge ? (dark ? 0x33000000 : 0x33FFFFFF) : barColor);
        int f = edgeToEdge ? (View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN) : 0;
        if (!dark) f |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        w.getDecorView().setSystemUiVisibility(f);
    }

    static Typeface light, regular, medium;

    static void init(Context c) {
        if (regular != null) return;
        try {
            light = Typeface.createFromAsset(c.getAssets(), "fonts/Rubik-Light.ttf");
            regular = Typeface.createFromAsset(c.getAssets(), "fonts/Rubik-Regular.ttf");
            medium = Typeface.createFromAsset(c.getAssets(), "fonts/Rubik-Medium.ttf");
        } catch (Exception e) {
            light = Typeface.create("sans-serif-light", Typeface.NORMAL);
            regular = Typeface.DEFAULT;
            medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        }
    }

    static int px(Context c, float dp) { return Math.round(dp * c.getResources().getDisplayMetrics().density); }

    static TextView text(Context c, String s, float sp, Typeface tf, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTypeface(tf);
        t.setTextColor(color);
        t.setTextDirection(View.TEXT_DIRECTION_RTL);
        t.setGravity(Gravity.START);
        t.setLineSpacing(0, 1.12f);
        t.setIncludeFontPadding(true);
        return t;
    }

    static GradientDrawable round(int color, float radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusPx);
        return g;
    }

    static RippleDrawable touch(int color, float radiusPx) {
        return new RippleDrawable(ColorStateList.valueOf(RIPPLE), round(color, radiusPx), round(Color.WHITE, radiusPx));
    }

    static LinearLayout card(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(px(c, 18), px(c, 16), px(c, 18), px(c, 16));
        GradientDrawable bg = round(CARD, px(c, 24));
        if (CARD_LINE != 0) bg.setStroke(Math.max(1, px(c, 1)), CARD_LINE);
        l.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(c, 12);
        l.setLayoutParams(lp);
        return l;
    }

    static TextView cardTitle(Context c, String s) {
        TextView t = text(c, s, 14, medium, SOFT);
        t.setPadding(0, 0, 0, px(c, 8));
        return t;
    }

    static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(LINE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, px(c, 1)));
        lp.topMargin = px(c, 10);
        lp.bottomMargin = px(c, 10);
        v.setLayoutParams(lp);
        return v;
    }

    static ImageView iconButton(Context c, int res, String desc) {
        ImageView b = new ImageView(c);
        b.setImageResource(res);
        b.setContentDescription(desc);
        b.setScaleType(ImageView.ScaleType.CENTER);
        b.setBackground(touch(CHIP, px(c, 22)));
        b.setImageTintList(ColorStateList.valueOf(TEXT));
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    static ImageView icon(Context c, int res, int sizeDp, int tint) {
        ImageView i = new ImageView(c);
        i.setImageResource(res);
        i.setImageTintList(ColorStateList.valueOf(tint));
        i.setLayoutParams(new LinearLayout.LayoutParams(px(c, sizeDp), px(c, sizeDp)));
        i.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return i;
    }

    static Button button(Context c, String s, boolean primary) {
        Button b = new Button(c);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(15.5f);
        b.setTypeface(medium);
        b.setStateListAnimator(null);
        style(b, primary);
        b.setPadding(px(c, 18), 0, px(c, 18), 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, px(c, 50));
        lp.topMargin = px(c, 10);
        b.setLayoutParams(lp);
        return b;
    }

    static void style(Button b, boolean primary) {
        int r = px(b.getContext(), 25);
        b.setBackground(touch(primary ? YELLOW : CHIP, r));
        b.setTextColor(primary ? INK : TEXT);
    }

    /** A small rounded "chip" text button with an optional line icon. */
    static TextView chip(Context c, String s) { return chip(c, s, 0); }

    static TextView chip(Context c, String s, int iconRes) {
        TextView t = text(c, s, 14, medium, TEXT);
        t.setGravity(Gravity.CENTER);
        t.setPadding(px(c, 16), px(c, 8), px(c, 16), px(c, 8));
        t.setMinHeight(px(c, 48));
        if (iconRes != 0) {
            android.graphics.drawable.Drawable d = c.getDrawable(iconRes).mutate();
            int sz = px(c, 18);
            d.setBounds(0, 0, sz, sz);
            d.setTint(TEXT);
            t.setCompoundDrawablesRelative(d, null, null, null);
            t.setCompoundDrawablePadding(px(c, 8));
        }
        t.setBackground(touch(CHIP, px(c, 20)));
        t.setClickable(true);
        t.setFocusable(true);
        return t;
    }
}
