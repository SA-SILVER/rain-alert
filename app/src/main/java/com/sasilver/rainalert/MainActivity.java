package com.sasilver.rainalert;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.AbsoluteSizeSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.sasilver.rainalert.core.Nowcast;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** The main screen: a calm, weather-app style summary of the next 15 minutes. */
public class MainActivity extends Activity {
    static volatile boolean visible;
    private static int started;

    static void appStart() { started++; visible = true; }

    static void appStop(Context c) {
        started = Math.max(0, started - 1);
        if (started == 0) {
            visible = false;
            Updater.installPending(c); // a downloaded update installs once the app is left
        }
    }

    private SkyView sky;
    private LinearLayout col, roofCard, offCard, warnCard;
    private TextView warnTitle, warnText;
    private android.widget.Button warnBtn;
    private TextView place, hero, status, detail, meta, roofText, verT;
    private TextView roofAction, insideChip;
    private ImageView refresh;
    private MinuteBarsView bars;
    private LinearLayout heroCard;
    private WeekView week;
    private TextView weekSummary, weekCredit, weekEmpty;
    private RadarPanel radarPanel;
    private TextView[] tileValue = new TextView[4], tileSub = new TextView[4];
    private boolean checking, builtDark, demo;
    private final Handler ui = new Handler(Looper.getMainLooper());

    private final Runnable refresher = new Runnable() {
        @Override public void run() { render(); ui.postDelayed(this, 20_000); }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        Ui.apply(this);
        builtDark = Ui.dark;
        Notifier.channels(this);
        new Thread(() -> MapTiles.cleanupOld(getApplicationContext())).start();
        Ui.bars(this, Color.TRANSPARENT, true);

        FrameLayout root = new FrameLayout(this);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        sky = new SkyView(this);
        root.addView(sky, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        sv.addView(col);
        root.addView(sv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.setOnApplyWindowInsetsListener((v, ins) -> {
            col.setPadding(px(18), ins.getSystemWindowInsetTop() + px(8), px(18), ins.getSystemWindowInsetBottom() + px(28));
            return ins;
        });
        col.setPadding(px(18), px(36), px(18), px(28));

        buildTop();
        buildCards();
        setContentView(root);
        demo = DemoData.apply(this, getIntent());
        if (DemoData.openRadar(this, getIntent()) || DemoData.homeRadar(this, getIntent())) {
            android.location.Location l = new android.location.Location("debug");
            l.setLatitude(32.08); l.setLongitude(34.78); l.setTime(System.currentTimeMillis());
            LocationHelper.debugLocation = l;
        }
        if (DemoData.openRadar(this, getIntent())) ui.postDelayed(() -> startActivity(new Intent(this, RadarActivity.class)), 25_000);
    }

    private int px(float dp) { return Ui.px(this, dp); }

    // ---- layout ----------------------------------------------------------------------------

    private void buildTop() {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.addView(Ui.icon(this, R.drawable.ic_pin, 20, Ui.TEXT));
        place = Ui.text(this, "המיקום שלך", 19, Ui.regular, Ui.TEXT);
        place.setPadding(px(6), 0, 0, 0);
        bar.addView(place, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        refresh = Ui.iconButton(this, R.drawable.ic_refresh, "רענון");
        refresh.setOnClickListener(v -> refreshAll());
        bar.addView(refresh, new LinearLayout.LayoutParams(px(48), px(48)));
        ImageView gear = Ui.iconButton(this, R.drawable.ic_gear, "הגדרות");
        gear.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(px(48), px(48));
        glp.setMarginStart(px(4));
        bar.addView(gear, glp);
        col.addView(bar);

        // the illustrated sky shows through here, then the blue hero card
        heroCard = new LinearLayout(this);
        heroCard.setOrientation(LinearLayout.VERTICAL);
        heroCard.setPadding(px(22), px(20), px(22), px(16));
        heroCard.setElevation(px(6));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = px(118);
        col.addView(heroCard, hlp);

        hero = Ui.text(this, "", 84, Ui.light, Color.WHITE);
        hero.setIncludeFontPadding(false);
        heroCard.addView(hero);
        status = Ui.text(this, "", 21, Ui.regular, Color.WHITE);
        status.setPadding(0, px(6), 0, 0);
        heroCard.addView(status);
        detail = Ui.text(this, "", 15, Ui.regular, 0xEBFFFFFF);
        detail.setPadding(0, px(2), 0, 0);
        heroCard.addView(detail);

        bars = new MinuteBarsView(this);
        bars.setOnBlue(true);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = px(16);
        heroCard.addView(bars, blp);

        LinearLayout foot = new LinearLayout(this);
        foot.setGravity(Gravity.CENTER_VERTICAL);
        meta = Ui.text(this, "", 13, Ui.regular, 0xD9FFFFFF);
        foot.addView(meta, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        insideChip = Ui.chip(this, "אני בפנים", R.drawable.ic_house);
        insideChip.setTextColor(Color.WHITE);
        android.graphics.drawable.Drawable[] cd = insideChip.getCompoundDrawablesRelative();
        if (cd[0] != null) cd[0].setTint(Color.WHITE);
        insideChip.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x33FFFFFF), Ui.round(0x2EFFFFFF, px(20)), Ui.round(Color.WHITE, px(20))));
        insideChip.setOnClickListener(v -> chooseInside());
        foot.addView(insideChip);
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        flp.topMargin = px(4);
        heroCard.addView(foot, flp);
    }

    /** Hero card colours: deeper blue as the rain gets closer. */
    private static int[] heroColors(SkyView.Mood m) {
        switch (m) {
            case RAIN_NOW:  return new int[]{0xFF1E4FA8, 0xFF143980};
            case RAIN_SOON: return new int[]{0xFF1F6AC6, 0xFF164C9E};
            case DRY_DAY:   return new int[]{0xFF2878CF, 0xFF1A58B0};
            case DRY_NIGHT: return new int[]{0xFF34509A, 0xFF22376F};
            default:        return new int[]{0xFF3C6188, 0xFF2A4868};
        }
    }

    private void buildCards() {
        // alerts are off
        offCard = Ui.card(this);
        offCard.addView(Ui.text(this, "ההתראות כבויות", 17, Ui.medium, Ui.TEXT));
        offCard.addView(Ui.text(this, "הפעל אותן כדי לקבל התראה לפני שהגשם מגיע אליך.", 14, Ui.regular, Ui.SOFT));
        android.widget.Button on = Ui.button(this, "הפעלת התראות", true);
        on.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class).putExtra(SettingsActivity.EXTRA_ENABLE, true)));
        offCard.addView(on);
        col.addView(offCard);

        // background check is not working
        warnCard = Ui.card(this);
        warnCard.setBackground(Ui.round(0x33F4C542, px(24)));
        warnTitle = Ui.text(this, "", 17, Ui.medium, Ui.TEXT);
        warnCard.addView(warnTitle);
        warnText = Ui.text(this, "", 14, Ui.regular, Ui.SOFT);
        warnCard.addView(warnText);
        warnBtn = Ui.button(this, "", true);
        warnCard.addView(warnBtn);
        col.addView(warnCard);

        // under a roof
        roofCard = Ui.card(this);
        LinearLayout rr = new LinearLayout(this);
        rr.setGravity(Gravity.CENTER_VERTICAL);
        rr.addView(Ui.icon(this, R.drawable.ic_house, 22, Ui.ACCENT_LINE));
        roofText = Ui.text(this, "", 15, Ui.regular, Ui.TEXT);
        roofText.setPadding(px(10), 0, px(8), 0);
        rr.addView(roofText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        roofAction = Ui.chip(this, "ביטול");
        roofAction.setOnClickListener(v -> { Prefs.setRoofUntil(this, 0); Prefs.setLastRoof(this, ""); render(); });
        rr.addView(roofAction);
        roofCard.addView(rr);
        col.addView(roofCard);

        // radar
        LinearLayout rc = Ui.card(this);
        radarPanel = new RadarPanel(this, false, () -> startActivity(new Intent(this, RadarActivity.class)));
        rc.addView(radarPanel);
        col.addView(rc);

        // detail tiles
        String[] titles = {"הגשם הקרוב", "תנועה", "תמונת מכ״ם", "בדיקה אחרונה"};
        int[] icons = {R.drawable.ic_ruler, R.drawable.ic_wind, R.drawable.ic_radar, R.drawable.ic_clock};
        for (int r = 0; r < 2; r++) {
            LinearLayout row = new LinearLayout(this);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            row.setLayoutParams(rlp);
            for (int cI = 0; cI < 2; cI++) {
                int i = r * 2 + cI;
                LinearLayout t = Ui.card(this);
                LinearLayout head = new LinearLayout(this);
                head.setGravity(Gravity.CENTER_VERTICAL);
                head.addView(Ui.icon(this, icons[i], 16, Ui.SOFT));
                TextView tt = Ui.text(this, titles[i], 13, Ui.regular, Ui.SOFT);
                tt.setPadding(px(6), 0, 0, 0);
                head.addView(tt);
                t.addView(head);
                tileValue[i] = Ui.text(this, "—", 22, Ui.regular, Ui.TEXT);
                tileValue[i].setPadding(0, px(8), 0, 0);
                t.addView(tileValue[i]);
                tileSub[i] = Ui.text(this, "", 13, Ui.regular, Ui.FAINT);
                t.addView(tileSub[i]);
                LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
                tlp.topMargin = px(12);
                if (cI == 1) tlp.setMarginStart(px(12));
                row.addView(t, tlp);
            }
            col.addView(row);
        }

        // the coming week
        LinearLayout wc = Ui.card(this);
        wc.addView(Ui.cardTitle(this, "תחזית גשם לשבוע"));
        week = new WeekView(this);
        wc.addView(week);
        weekEmpty = Ui.text(this, "התחזית תופיע אחרי הבדיקה הראשונה, כשיש חיבור לאינטרנט.", 14, Ui.regular, Ui.SOFT);
        wc.addView(weekEmpty);
        weekSummary = Ui.text(this, "", 15, Ui.regular, Ui.TEXT);
        weekSummary.setPadding(0, px(10), 0, 0);
        wc.addView(weekSummary);
        weekCredit = Ui.text(this, "", 12.5f, Ui.regular, Ui.FAINT);
        weekCredit.setPadding(0, px(6), 0, 0);
        weekCredit.setOnClickListener(v -> {
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://open-meteo.com/"))); } catch (Exception ignored) {}
        });
        wc.addView(weekCredit);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wlp.topMargin = px(12);
        col.addView(wc, wlp);

        verT = Ui.text(this, "", 12.5f, Ui.regular, Ui.FAINT);
        verT.setGravity(Gravity.CENTER);
        verT.setPadding(0, px(22), 0, 0);
        verT.setOnClickListener(v -> checkUpdate(true));
        col.addView(verT);
    }

    // ---- lifecycle -------------------------------------------------------------------------

    @Override protected void onStart() { super.onStart(); appStart(); }
    @Override protected void onStop() { super.onStop(); appStop(this); }

    @Override protected void onResume() {
        super.onResume();
        Ui.apply(this);
        if (Ui.dark != builtDark) { recreate(); return; }   // colours changed in settings or on the phone
        // (Re)start the background check from here, while the app is on screen: a service that
        // Android started in the background (after an update or a reboot) may not get the location.
        if (Prefs.enabled(this) && LocationHelper.hasPermission(this)) {
            try {
                if (RainService.instance != null && "no_location".equals(Prefs.bgCheckState(this))) RainService.restart(this);
                else RainService.start(this);
            } catch (Exception ignored) {}
        }
        ui.post(refresher);
        if (demo) return;
        if (LocationHelper.hasPermission(this) && System.currentTimeMillis() - Prefs.lastCheckAt(this) > 2 * 60_000L) {
            manualCheck();   // opening the app = a refresh
        }
        checkUpdate(false);
        fetchWeek();
    }

    /** Weekly forecast: only while the app is open, at most once every 3 hours, area only. */
    private void fetchWeek() {
        RainChecker.Outcome o = RainChecker.last;
        if (o == null || o.result == null) return;
        WeeklyForecast.maybeFetch(this, o.lat, o.lon, () -> ui.post(this::render));
    }

    @Override protected void onPause() {
        super.onPause();
        ui.removeCallbacks(refresher);
    }

    private void refreshAll() {
        refresh.animate().rotationBy(-360).setDuration(700).start();
        manualCheck();
        checkUpdate(true);
    }

    private void manualCheck() {
        if (checking || !LocationHelper.hasPermission(this)) { render(); return; }
        checking = true;
        render();
        new Thread(() -> {
            try { RainChecker.check(getApplicationContext(), true); } catch (Throwable ignored) {}
            ui.post(() -> { checking = false; render(); fetchWeek(); });
        }).start();
    }

    // ---- rendering -------------------------------------------------------------------------

    private void render() {
        boolean on = Prefs.enabled(this);
        int minutes = Prefs.lastMinutes(this);
        int peak = Prefs.lastPeak(this);
        String roofNow = Prefs.lastRoof(this);
        long now = System.currentTimeMillis();
        boolean manualRoof = Prefs.roofUntil(this) > now;

        // sky
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        boolean day = h >= 6 && h < 18;
        Boolean demoDay = demo ? DemoData.day(getIntent()) : null;
        if (demoDay != null) day = demoDay;
        SkyView.Mood mood = minutes == 0 ? SkyView.Mood.RAIN_NOW : minutes > 0 ? SkyView.Mood.RAIN_SOON
                : minutes == -1 ? (day ? SkyView.Mood.DRY_DAY : SkyView.Mood.DRY_NIGHT) : SkyView.Mood.NEUTRAL;
        double bear = Double.NaN;
        try {
            JSONObject inf = new JSONObject(Prefs.info(this));
            if (inf.optBoolean("incoming") && inf.has("bear")) bear = inf.optDouble("bear");
        } catch (Exception ignored) {}
        sky.setMood(mood, day, bear);
        android.graphics.drawable.GradientDrawable hg = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR, heroColors(mood));
        hg.setCornerRadius(px(28));
        heroCard.setBackground(hg);

        // place
        String pl = "המיקום שלך";
        if (roofNow.startsWith("ב") && Prefs.places(this).contains("\"" + roofNow.substring(1) + "\"")) pl = roofNow.substring(1);
        place.setText(pl);

        // hero
        if (minutes > 0) {
            String n = String.valueOf(minutes), unit = " דק׳";
            SpannableString ss = new SpannableString(n + unit);
            ss.setSpan(new AbsoluteSizeSpan(34, true), n.length(), ss.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            hero.setText(ss);
        } else if (minutes == 0) hero.setText("גשם");
        else if (minutes == -1) hero.setText("יבש");
        else hero.setText("—");

        String s = Prefs.lastStatus(this);
        status.setText(checking && s.isEmpty() ? "בודק..." : (s.isEmpty() ? (on ? "ממתין לבדיקה ראשונה" : "ההתראות כבויות") : s));
        detail.setText(summaryLine(minutes, peak));
        detail.setVisibility(detail.getText().length() == 0 ? View.GONE : View.VISIBLE);
        long at = Prefs.lastCheckAt(this);
        meta.setText(checking ? "בודק עכשיו..." : at == 0 ? "" : updatedText(at, now));

        // cards
        offCard.setVisibility(on ? View.GONE : View.VISIBLE);
        renderWarning(on, now);
        if (!manualRoof && roofNow.startsWith("סימנת")) roofNow = "";
        boolean roofOn = on && (manualRoof || !roofNow.isEmpty());
        roofCard.setVisibility(roofOn ? View.VISIBLE : View.GONE);
        insideChip.setVisibility(on && !roofOn ? View.VISIBLE : View.GONE);
        if (roofOn) {
            String why = manualRoof ? (Prefs.roofUntil(this) == Long.MAX_VALUE ? "סימנת שאתה בפנים"
                    : "סימנת שאתה בפנים עד " + new SimpleDateFormat("HH:mm", Locale.US).format(new Date(Prefs.roofUntil(this))))
                    : (roofNow.startsWith("ב") ? "אתה " + roofNow : roofNow);
            roofText.setText(why + (Prefs.roofMode(this) == 1 ? ". ההתראות שקטות." : ". בלי התראות."));
            roofAction.setVisibility(manualRoof ? View.VISIBLE : View.GONE);
        }

        RainChecker.Outcome o = RainChecker.last;
        bars.setData(o != null ? o.result : null);
        radarPanel.setData(o);
        renderTiles(at, now);
        renderWeek();
        verT.setText("גרסה " + versionName() + (Updater.state.isEmpty() ? "" : "  ·  " + Updater.state));
    }

    static String updatedText(long at, long now) {
        long m = Math.max(0, (now - at) / 60_000);
        if (m < 1) return "עודכן עכשיו";
        if (m == 1) return "עודכן לפני דקה";
        if (m < 60) return "עודכן לפני " + m + " דק׳";
        return "עודכן ב-" + new SimpleDateFormat("HH:mm", Locale.US).format(new Date(at));
    }

    private void renderWarning(boolean on, long now) {
        String title = null, text = null, btn = null;
        Runnable act = null;
        long bgAt = Prefs.bgCheckAt(this);
        String bg = Prefs.bgCheckState(this);
        if (on && !Notifier.alertsAllowed(this)) {
            title = "ההתראות חסומות בטלפון";
            text = "האפליקציה מזהה גשם, אבל הטלפון לא מאפשר לה להציג התראות.";
            btn = "פתיחת הגדרות ההתראות";
            act = () -> {
                try {
                    startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
                } catch (Exception ignored) {}
            };
        } else if (on && "no_location".equals(bg) && !RainService.hasBackgroundLocation(this)) {
            title = "הבדיקה ברקע לא קיבלה מיקום";
            text = "אנדרואיד חסם את המיקום כשהאפליקציה הייתה סגורה, ולכן לא נשלחו התראות. הפעלתי אותה מחדש. "
                    + "כדי שזה לא יקרה שוב, אפשר מיקום \"כל הזמן\". המיקום עדיין לא יוצא מהטלפון.";
            btn = "אישור מיקום \"כל הזמן\"";
            act = () -> startActivity(new Intent(this, SettingsActivity.class).putExtra(SettingsActivity.EXTRA_BG_LOCATION, true));
        } else if (on && bgAt > 0 && now - bgAt > 40 * 60_000L) {
            title = "הבדיקה ברקע לא רצה";
            text = "הבדיקה האחרונה ברקע הייתה ב-" + new SimpleDateFormat("HH:mm", Locale.US).format(new Date(bgAt))
                    + ". כנראה הטלפון עצר אותה כדי לחסוך בסוללה.";
            btn = "אפשר פעולה ברקע";
            act = () -> startActivity(new Intent(this, SettingsActivity.class));
        }
        warnCard.setVisibility(title == null ? View.GONE : View.VISIBLE);
        if (title != null) {
            warnTitle.setText(title);
            warnText.setText(text);
            warnBtn.setText(btn);
            final Runnable a = act;
            warnBtn.setOnClickListener(v -> a.run());
        }
    }

    /** One plain sentence under the status. */
    private String summaryLine(int minutes, int peak) {
        try {
            JSONObject i = new JSONObject(Prefs.info(this));
            double near = i.optDouble("near", -1), speed = i.optDouble("speed", -1);
            if (near < 0) return minutes == -2 ? "" : "אין גשם ברדיוס של כ-100 ק״מ.";
            if (near < 1) return "הגשם מעליך" + (speed > 3 ? ", נע לכיוון " + Nowcast.directionHe(i.optDouble("head")) + "." : ".");
            String where = String.format(Locale.US, i.optBoolean("incoming") ? "הגשם שמגיע אליך %.0f ק״מ %s" : "הגשם הקרוב %.0f ק״מ %s",
                    near, from(i.optDouble("bear")));
            if (speed > 3) where += i.optBoolean("appr") ? ", ומתקרב." : ", ולא מתקרב.";
            else where += ".";
            return where;
        } catch (Exception e) { return ""; }
    }

    private static String from(double bearing) {
        String d = Nowcast.directionHe(bearing);
        switch (d) {
            case "צפון": return "מצפון";
            case "דרום": return "מדרום";
            case "מזרח": return "ממזרח";
            case "מערב": return "ממערב";
            default: return "מ" + d;
        }
    }

    private void renderTiles(long at, long now) {
        try {
            JSONObject i = new JSONObject(Prefs.info(this));
            double near = i.optDouble("near", -1), speed = i.optDouble("speed", -1);
            if (near >= 0) {
                tileValue[0].setText(near < 1 ? "מעליך" : String.format(Locale.US, "%.0f ק״מ", near));
                tileSub[0].setText(near < 1 ? "" : from(i.optDouble("bear")));
            } else { tileValue[0].setText("רחוק"); tileSub[0].setText("מעל 100 ק״מ"); }
            if (speed > 3) {
                tileValue[1].setText(String.format(Locale.US, "%.0f קמ״ש", speed));
                tileSub[1].setText("לכיוון " + Nowcast.directionHe(i.optDouble("head")));
            } else { tileValue[1].setText(near >= 0 ? "כמעט עומד" : "—"); tileSub[1].setText(""); }
            long radarAt = i.optLong("radarAt", 0);
            if (radarAt > 0) {
                tileValue[2].setText(String.format(Locale.US, "לפני %d דק׳", Math.max(0, (now - radarAt) / 60_000)));
                tileSub[2].setText("מתעדכן כל 10 דקות");
            }
        } catch (Exception ignored) {}
        if (at > 0) {
            tileValue[3].setText(new SimpleDateFormat("HH:mm", Locale.US).format(new Date(at)));
            tileSub[3].setText(Prefs.enabled(this) ? "ברקע כל 5–10 דקות" : "התראות כבויות");
        }
    }

    private void renderWeek() {
        WeeklyForecast.Day[] all = WeeklyForecast.cached(this);
        java.util.ArrayList<WeeklyForecast.Day> list = new java.util.ArrayList<>();
        String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        if (all != null) for (WeeklyForecast.Day d : all) if (d.date.compareTo(today) >= 0) list.add(d);
        WeeklyForecast.Day[] days = list.toArray(new WeeklyForecast.Day[0]);
        boolean has = days.length > 0;
        week.setVisibility(has ? View.VISIBLE : View.GONE);
        weekSummary.setVisibility(has ? View.VISIBLE : View.GONE);
        weekEmpty.setVisibility(has ? View.GONE : View.VISIBLE);
        week.setDays(has ? days : null);
        long at = WeeklyForecast.fetchedAt(this);
        weekCredit.setText((at > 0 ? "התחזית עודכנה ב-" + new SimpleDateFormat("HH:mm", Locale.US).format(new Date(at)) + ". " : "") + "מקור: Open-Meteo.com");
        if (!has) return;
        java.util.ArrayList<String> wet = new java.util.ArrayList<>();
        for (int i = 0; i < days.length; i++) if (WeeklyForecast.rainy(days[i])) wet.add(WeekView.dayName(days[i].date, i, true));
        if (wet.isEmpty()) { weekSummary.setText("לא צפוי גשם בימים הקרובים."); return; }
        StringBuilder sb = new StringBuilder("צפוי גשם ");
        for (int i = 0; i < wet.size(); i++) {
            String n = wet.get(i);
            if (n.startsWith("יום ")) n = "ב" + n;
            if (i > 0) sb.append(i == wet.size() - 1 ? " ו" : ", ");
            sb.append(n);
        }
        weekSummary.setText(sb.append(".").toString());
    }

    // ---- "I'm inside" --------------------------------------------------------------------

    private void chooseInside() {
        long now = System.currentTimeMillis();
        String[] items = {"לשעה", "לשלוש שעות", "עד הבוקר (07:00)", "עד שאבטל"};
        new AlertDialog.Builder(this)
                .setTitle("אני בפנים")
                .setItems(items, (d, which) -> {
                    long until;
                    if (which == 0) until = now + 60 * 60_000L;
                    else if (which == 1) until = now + 3 * 60 * 60_000L;
                    else if (which == 2) {
                        Calendar c = Calendar.getInstance();
                        c.set(Calendar.HOUR_OF_DAY, 7);
                        c.set(Calendar.MINUTE, 0);
                        c.set(Calendar.SECOND, 0);
                        if (c.getTimeInMillis() <= now) c.add(Calendar.DAY_OF_MONTH, 1);
                        until = c.getTimeInMillis();
                    } else until = Long.MAX_VALUE;
                    Prefs.setRoofUntil(this, until);
                    render();
                })
                .setNegativeButton("ביטול", null)
                .show();
    }

    // ---- automatic update --------------------------------------------------------------------

    private String versionName() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
        catch (Exception e) { return "?"; }
    }

    private void checkUpdate(boolean force) {
        Updater.check(this, force, (st, needsPermission) -> ui.post(() -> {
            render();
            if (needsPermission && !isFinishing()) {
                new AlertDialog.Builder(this)
                        .setTitle("יש גרסה חדשה")
                        .setMessage("כדי שהאפליקציה תתעדכן לבד, צריך לאשר לה פעם אחת \"התקנת אפליקציות לא ידועות\".\n\nהיא תתקין רק גרסאות חדשות של עצמה, חתומות במפתח שלך.")
                        .setPositiveButton("לאישור", (d, w) -> {
                            try {
                                startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                        Uri.parse("package:" + getPackageName())));
                            } catch (Exception ignored) {}
                        })
                        .setNegativeButton("לא עכשיו", null)
                        .show();
            }
        }));
    }
}
