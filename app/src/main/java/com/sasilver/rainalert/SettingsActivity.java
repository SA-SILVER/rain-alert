package com.sasilver.rainalert;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.location.Location;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public class SettingsActivity extends Activity {
    static final String EXTRA_ENABLE = "enable";
    static final String EXTRA_BG_LOCATION = "bg_location";
    private static final int REQ_PERMS = 10, REQ_BG = 11;

    private LinearLayout col, placesList, logList;
    private Switch alertsSwitch, sleepSwitch, betaSwitch;
    private TextView[] sens = new TextView[3], modes = new TextView[2], reminds = new TextView[4], themes = new TextView[3];
    private TextView sleepTimes, batteryState, bgState, verT, bgStatus;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private boolean binding;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        Ui.apply(this);
        final int BG = Ui.BG;
        Ui.bars(this, BG, false);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        sv.setFillViewport(true);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        col.setPadding(px(20), px(12), px(20), px(32));
        sv.addView(col);
        setContentView(sv);

        // header
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView back = Ui.iconButton(this, R.drawable.ic_back, "חזרה");
        back.setOnClickListener(v -> finish());
        head.addView(back, new LinearLayout.LayoutParams(px(48), px(48)));
        TextView title = Ui.text(this, "הגדרות", 30, Ui.light, Ui.TEXT);
        title.setPadding(px(8), 0, 0, 0);
        head.addView(title);
        col.addView(head);

        // colours
        section("תצוגה");
        col.addView(label("צבעים"));
        col.addView(segmented(new String[]{"לפי הטלפון", "בהיר", "כהה"}, themes, i -> {
            if (Prefs.theme(this) == i) return;
            Prefs.setTheme(this, i);
            recreate();
        }));

        // alerts
        section("התראות");
        alertsSwitch = sw();
        col.addView(row("התראות גשם", "בודק כל 5 דקות כשיש גשם באזור וכל 10 כשיבש, גם כשהמסך כבוי", alertsSwitch));
        bgStatus = Ui.text(this, "", 13.5f, Ui.regular, Ui.FAINT);
        col.addView(bgStatus);
        TextView test = Ui.chip(this, "שליחת התראת בדיקה", R.drawable.ic_bell);
        test.setOnClickListener(v -> {
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_PERMS + 5);
                return;
            }
            Notifier.testAlert(this);
            render();
            if (!Notifier.alertsAllowed(this)) Toast.makeText(this, "ההתראות חסומות בהגדרות הטלפון", Toast.LENGTH_LONG).show();
        });
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = px(4);
        col.addView(test, tlp);
        alertsSwitch.setOnCheckedChangeListener((v, on) -> { if (!binding) { if (on) enable(); else disable(); } });
        TextView sound = Ui.chip(this, "שינוי");
        sound.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())
                        .putExtra(Settings.EXTRA_CHANNEL_ID, Notifier.alertChannel(this)));
            } catch (Exception e) {
                open("package:" + getPackageName(), Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            }
        });
        col.addView(row("צליל ההתראה", "צליל של גשם, שונה מצליל ההודעות הרגיל. אפשר לבחור צליל אחר.", sound));
        col.addView(label("מתי להתריע"));
        String[] sl = {"כל טפטוף", "גשם קל", "גשם ממשי"};
        int[] sv2 = {10, 20, 30};
        col.addView(segmented(sl, sens, i -> { Prefs.setThreshold(this, sv2[i]); render(); }));

        col.addView(note("ברמת הגולן, בגליל העליון ובערבה המכ״ם רחוק ורואה את הגשם חלש מהמציאות, ולכן שם הרגישות עולה לבד."));
        col.addView(label("תזכורת כשהגשם ממשיך"));
        int[] rv = {0, 15, 30, 60};
        col.addView(segmented(new String[]{"כבוי", "15 דק׳", "30 דק׳", "שעה"}, reminds,
                i -> { Prefs.setRemindMin(this, rv[i]); render(); }));
        col.addView(note("התראה \"עדיין יורד גשם באזורך\" כל עוד יורד גשם. לא נשלחת כשאתה תחת קורת גג."));

        // roof
        section("קורת גג");
        col.addView(note("בבית, בעבודה או בשעות השינה ההתראה שקטה. אם תצא והגשם עדיין בדרך, תקבל התראה רגילה."));
        col.addView(label("כשאני בפנים"));
        col.addView(segmented(new String[]{"התראה שקטה", "בלי התראות"}, modes,
                i -> { Prefs.setRoofMode(this, i == 0 ? 1 : 0); render(); }));
        col.addView(label("מקומות קבועים"));
        placesList = new LinearLayout(this);
        placesList.setOrientation(LinearLayout.VERTICAL);
        col.addView(placesList);
        TextView add = Ui.chip(this, "שמירת המיקום הנוכחי", R.drawable.ic_plus);
        add.setOnClickListener(v -> addPlace());
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = px(6);
        col.addView(add, alp);
        sleepSwitch = sw();
        sleepSwitch.setOnCheckedChangeListener((v, on) -> { if (!binding) { Prefs.setSleepOn(this, on); render(); } });
        sleepTimes = Ui.chip(this, "", R.drawable.ic_moon);
        sleepTimes.setOnClickListener(v -> pickSleep());
        col.addView(row("שעות שינה", null, sleepSwitch));
        col.addView(sleepTimes, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // background
        section("פעולה ברקע");
        batteryState = Ui.chip(this, "");
        batteryState.setOnClickListener(v -> onBatteryChip());
        col.addView(row("בלי הגבלת סוללה", "כדי שההתראה תגיע גם כשהטלפון במנוחה", batteryState));
        bgState = Ui.chip(this, "");
        bgState.setOnClickListener(v -> onBgChip());
        col.addView(row("מיקום \"כל הזמן\"", "חוזר לפעול לבד אחרי הפעלה מחדש ואחרי עדכון", bgState));
        TextView hide = Ui.chip(this, "הסתרה");
        hide.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())
                        .putExtra(Settings.EXTRA_CHANNEL_ID, Notifier.CH_SERVICE));
            } catch (Exception e) {
                open("package:" + getPackageName(), Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            }
        });
        col.addView(row("הודעת רקע", "אנדרואיד מציג הודעה שקטה כל עוד הבדיקה פועלת. אפשר לכבות אותה, וההתראות על גשם ימשיכו להגיע.", hide));

        // share and updates
        section("שיתוף ועדכונים");
        col.addView(note("שלח לבני משפחה קישור להתקנה. מי שמתקין מקבל את כל העדכונים לבד, ואין לך גישה למיקום או להגדרות שלו."));
        android.widget.Button share = Ui.button(this, "שליחת קישור להתקנה", true);
        share.setOnClickListener(v -> shareApp());
        col.addView(share);
        betaSwitch = sw();
        betaSwitch.setOnCheckedChangeListener((v, on) -> {
            if (binding) return;
            Prefs.setBeta(this, on);
            Updater.check(this, true, null);
        });
        col.addView(row("גרסאות בדיקה", "מקבל כל גרסה חדשה מיד, לפני כולם. מיועד למי שבונה את האפליקציה.", betaSwitch));

        // log of recent alert decisions
        section("יומן התראות");
        col.addView(note("מה האפליקציה החליטה בבדיקות האחרונות שבהן היה גשם בדרך. נשמר רק בטלפון."));
        logList = new LinearLayout(this);
        logList.setOrientation(LinearLayout.VERTICAL);
        col.addView(logList);

        // reset
        section("שחזור");
        col.addView(note("החזרת כל ההגדרות למצב ההתחלתי: רגישות, קורת גג, שעות שינה, מקומות שמורים וצליל ההתראה."));
        android.widget.Button reset = Ui.button(this, "שחזור הגדרות ברירת מחדל", false);
        reset.setOnClickListener(v -> confirmReset());
        col.addView(reset);

        // privacy
        section("פרטיות");
        col.addView(note("המיקום שלך לא יוצא מהטלפון. האפליקציה מורידה תמונות מכ״ם של אזור רחב ומחשבת הכול בטלפון. "
                + "מקומות קבועים ושעות שינה נשמרים רק בטלפון. אין חשבון, פרסומות או איסוף נתונים. "
                + "החיבורים לאינטרנט: שירות המכ״ם RainViewer, מפת הרחובות של OpenStreetMap (נשמרת בטלפון אחרי ההורדה הראשונה), תחזית השבוע מ-Open-Meteo ובדיקת עדכונים בגיטהאב. אף אחד מהם לא מקבל את המיקום המדויק. "
                + "לתחזית השבוע נשלח רק אזור (מיקום מעוגל לכ-10 ק״מ), רק כשהאפליקציה פתוחה ולכל היותר פעם בשלוש שעות."));
        TextView credit = Ui.text(this, "נתוני מכ״ם: RainViewer", 14, Ui.medium, Ui.ACCENT_TEXT);
        credit.setPadding(0, px(6), 0, px(6));
        credit.setOnClickListener(v -> open("https://www.rainviewer.com/"));
        col.addView(credit);
        TextView credit2 = Ui.text(this, "תחזית שבועית: Open-Meteo.com (CC BY 4.0)", 14, Ui.medium, Ui.ACCENT_TEXT);
        credit2.setPadding(0, px(6), 0, px(6));
        credit2.setOnClickListener(v -> open("https://open-meteo.com/"));
        col.addView(credit2);

        String verName = "?";
        try { verName = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception ignored) {}
        verT = Ui.text(this, "גרסה " + verName + " · מתעדכנת לבד", 13, Ui.regular, Ui.FAINT);
        verT.setGravity(Gravity.CENTER);
        verT.setPadding(0, px(24), 0, 0);
        col.addView(verT);

        if (getIntent().getBooleanExtra(EXTRA_ENABLE, false) && !Prefs.enabled(this)) ui.post(this::enable);
        if (getIntent().getBooleanExtra(EXTRA_BG_LOCATION, false)) ui.post(this::askBackgroundLocation);
    }

    @Override protected void onStart() { super.onStart(); MainActivity.appStart(); }
    @Override protected void onStop() { super.onStop(); MainActivity.appStop(this); }

    @Override protected void onResume() {
        super.onResume();
        render();
    }

    // ---- rendering -------------------------------------------------------------------

    private void render() {
        binding = true;
        alertsSwitch.setChecked(Prefs.enabled(this));
        sleepSwitch.setChecked(Prefs.sleepOn(this));
        betaSwitch.setChecked(Prefs.beta(this));
        binding = false;
        int th = Prefs.threshold(this);
        selectSeg(sens, th == 10 ? 0 : th == 30 ? 2 : 1);
        selectSeg(modes, Prefs.roofMode(this) == 1 ? 0 : 1);
        selectSeg(themes, Prefs.theme(this));
        int rm = Prefs.remindMin(this);
        selectSeg(reminds, rm == 0 ? 0 : rm == 15 ? 1 : rm == 30 ? 2 : 3);
        sleepTimes.setText(Roof.hhmm(Prefs.sleepFrom(this)) + " – " + Roof.hhmm(Prefs.sleepTo(this)));
        sleepTimes.setVisibility(Prefs.sleepOn(this) ? View.VISIBLE : View.GONE);

        long bgAt = Prefs.bgCheckAt(this);
        String bgSt = Prefs.bgCheckState(this);
        String when = bgAt == 0 ? "עוד לא הייתה" : new java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(new java.util.Date(bgAt));
        String how = "ok".equals(bgSt) ? "תקינה" : "no_location".equals(bgSt) ? "לא קיבלה מיקום" : "no_network".equals(bgSt) ? "בלי אינטרנט" : "";
        bgStatus.setText("בדיקה אחרונה ברקע: " + when + (how.isEmpty() ? "" : " – " + how));
        bgStatus.setVisibility(Prefs.enabled(this) ? View.VISIBLE : View.GONE);

        boolean ignoring = getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName());
        batteryState.setText(ignoring ? "פעיל ✓ · שינוי" : "אישור");
        boolean bg = Build.VERSION.SDK_INT < 29
                || checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED;
        bgState.setText(bg ? "פעיל ✓ · שינוי" : "אישור");

        placesList.removeAllViews();
        try {
            JSONArray a = new JSONArray(Prefs.places(this));
            if (a.length() == 0) placesList.addView(note("עוד לא נשמרו מקומות. כשאתה בבית, לחץ על \"שמירת המיקום הנוכחי\"."));
            for (int i = 0; i < a.length(); i++) {
                final int idx = i;
                TextView del = Ui.text(this, "הסרה", 14, Ui.medium, Ui.DANGER_TEXT);
                del.setPadding(px(12), px(10), px(12), px(10));
                del.setOnClickListener(v -> deletePlace(idx));
                placesList.addView(row(a.getJSONObject(i).getString("n"), null, del));
            }
        } catch (Exception ignored) {}
        logList.removeAllViews();
        try {
            org.json.JSONArray lg = new org.json.JSONArray(Prefs.logJson(this));
            if (lg.length() == 0) logList.addView(note("עוד אין רישומים."));
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.US);
            for (int i = 0; i < lg.length(); i++) {
                JSONObject e = lg.getJSONObject(i);
                TextView t = Ui.text(this, f.format(new java.util.Date(e.getLong("t"))) + "   " + e.getString("m"), 13, Ui.regular, Ui.SOFT);
                t.setPadding(0, px(3), 0, px(3));
                logList.addView(t);
            }
        } catch (Exception ignored) {}
        verT.setText(verT.getText().toString().split(" · ")[0] + (Updater.state.isEmpty() ? " · מתעדכנת לבד" : " · " + Updater.state));
    }

    // ---- building blocks ---------------------------------------------------------------

    private int px(float dp) { return Ui.px(this, dp); }

    private void shareApp() {
        String text = "איפה הגשם – התראה בטלפון כשגשם עומד להתחיל במקום שבו אתה נמצא.\n"
                + "להתקנה (אנדרואיד): " + Updater.INSTALL_LINK + "\n"
                + "בהתקנה הראשונה צריך לאשר התקנה מהדפדפן, ואם Play Protect שואל לבחור \"התקן בכל זאת\". "
                + "אחר כך האפליקציה מתעדכנת לבד.";
        Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
        try { startActivity(Intent.createChooser(i, "שליחת קישור להתקנה")); } catch (Exception ignored) {}
    }

    private void section(String s) {
        TextView t = Ui.text(this, s, 15, Ui.medium, Ui.ACCENT_TEXT);
        t.setPadding(0, px(26), 0, px(4));
        col.addView(t);
    }

    private TextView label(String s) {
        TextView t = Ui.text(this, s, 16, Ui.regular, Ui.TEXT);
        t.setPadding(0, px(12), 0, px(2));
        return t;
    }

    private TextView note(String s) {
        TextView t = Ui.text(this, s, 14, Ui.regular, Ui.FAINT);
        t.setPadding(0, px(4), 0, px(4));
        return t;
    }

    private LinearLayout row(String title, String sub, View right) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, px(10), 0, px(10));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(Ui.text(this, title, 16.5f, Ui.regular, Ui.TEXT));
        if (sub != null) texts.addView(Ui.text(this, sub, 13.5f, Ui.regular, Ui.FAINT));
        r.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (right != null) r.addView(right);
        return r;
    }

    private Switch sw() {
        Switch s = new Switch(this);
        int[][] st = {{android.R.attr.state_checked}, {}};
        s.setThumbTintList(new ColorStateList(st, new int[]{Ui.YELLOW, 0xFFE0E6E8}));
        s.setTrackTintList(new ColorStateList(st, new int[]{0x99F4C542, Ui.TRACK}));
        return s;
    }

    interface Pick { void on(int i); }

    private LinearLayout segmented(String[] labels, TextView[] out, Pick pick) {
        LinearLayout l = new LinearLayout(this);
        l.setPadding(px(4), px(4), px(4), px(4));
        l.setBackground(Ui.round(Ui.CHIP, px(24)));
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView t = Ui.text(this, labels[i], 14.5f, Ui.regular, Ui.TEXT);
            t.setGravity(Gravity.CENTER);
            t.setClickable(true);
            t.setFocusable(true);
            t.setOnClickListener(v -> pick.on(idx));
            out[i] = t;
            l.addView(t, new LinearLayout.LayoutParams(0, px(42), 1));
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(6);
        l.setLayoutParams(lp);
        return l;
    }

    private void selectSeg(TextView[] ts, int sel) {
        for (int i = 0; i < ts.length; i++) {
            boolean on = i == sel;
            ts[i].setBackground(on ? Ui.round(Ui.YELLOW, px(21)) : null);
            ts[i].setTextColor(on ? Ui.INK : Ui.TEXT);
            ts[i].setTypeface(on ? Ui.medium : Ui.regular);
            ts[i].setSelected(on);
        }
    }

    // ---- alerts on / off ------------------------------------------------------------------

    private void disable() {
        Prefs.setEnabled(this, false);
        RainService.stop(this);
        render();
    }

    private void enable() {
        List<String> need = new ArrayList<>();
        if (!LocationHelper.hasPermission(this)) {
            need.add(Manifest.permission.ACCESS_FINE_LOCATION);
            need.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            need.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (need.isEmpty()) enableNow();
        else requestPermissions(need.toArray(new String[0]), REQ_PERMS);
    }

    @Override public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req == REQ_BG) { render(); return; }
        if (req != REQ_PERMS) return;
        if (!LocationHelper.hasPermission(this)) {
            render();
            new AlertDialog.Builder(this)
                    .setTitle("צריך גישה למיקום")
                    .setMessage("בלי המיקום אי אפשר לדעת אם גשם מתקרב אליך. המיקום נשאר בטלפון.\n\nאפשר לאשר בהגדרות: הרשאות ← מיקום.")
                    .setPositiveButton("להגדרות", (d, w) -> open("package:" + getPackageName(), Settings.ACTION_APPLICATION_DETAILS_SETTINGS))
                    .setNegativeButton("סגירה", null)
                    .show();
            return;
        }
        enableNow();
    }

    private void enableNow() {
        Prefs.setEnabled(this, true);
        Prefs.setLastRainyAt(this, 0);
        Prefs.setEventLevel(this, 0);
        try {
            RainService.start(this);
        } catch (Exception e) {
            Prefs.setEnabled(this, false);
            Toast.makeText(this, "לא הצלחתי להפעיל את הבדיקה ברקע", Toast.LENGTH_LONG).show();
        }
        render();
        if (!getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName())) askBattery();
    }

    /** Battery: ask when not allowed yet, otherwise open the system list where it can be turned off. */
    private void onBatteryChip() {
        if (getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName())) {
            try { startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); }
            catch (Exception e) { open("package:" + getPackageName(), Settings.ACTION_APPLICATION_DETAILS_SETTINGS); }
            Toast.makeText(this, "בחר \"הכול\" ואז את איפה הגשם כדי לשנות", Toast.LENGTH_LONG).show();
        } else askBattery();
    }

    /** Location "all the time": ask when not allowed yet, otherwise open the app's permissions. */
    private void onBgChip() {
        if (RainService.hasBackgroundLocation(this)) {
            open("package:" + getPackageName(), Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            Toast.makeText(this, "הרשאות ← מיקום", Toast.LENGTH_LONG).show();
        } else askBackgroundLocation();
    }

    private void askBattery() {
        try {
            startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName())));
        } catch (Exception e) {
            try { startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); } catch (Exception ignored) {}
        }
    }

    private void askBackgroundLocation() {
        if (Build.VERSION.SDK_INT < 29) return;
        if (!LocationHelper.hasPermission(this)) { enable(); return; }
        new AlertDialog.Builder(this)
                .setTitle("מיקום \"כל הזמן\"")
                .setMessage("במסך הבא בחר \"אפשר כל הזמן\".\n\nכך הבדיקה חוזרת לבד אחרי הפעלה מחדש של הטלפון ואחרי עדכון. המיקום עדיין לא יוצא מהטלפון.")
                .setPositiveButton("המשך", (d, w) -> requestPermissions(new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION}, REQ_BG))
                .setNegativeButton("לא עכשיו", null)
                .show();
    }

    private void confirmReset() {
        new AlertDialog.Builder(this)
                .setTitle("לשחזר את הגדרות ברירת המחדל?")
                .setMessage("יחזרו להתחלה:\n"
                        + "• רגישות: גשם קל\n"
                        + "• קורת גג: התראה שקטה, ובלי סימון \"אני בפנים\"\n"
                        + "• שעות שינה: כבויות (23:00–07:00)\n"
                        + "• תזכורת כשהגשם ממשיך: כל 15 דקות\n"
                        + "• המקומות השמורים יימחקו\n"
                        + "• צליל ההתראה: צליל הגשם המקורי\n\n"
                        + "לא ישתנו: ההתראות נשארות פועלות או כבויות כמו עכשיו, וההרשאות בטלפון (מיקום, סוללה) נשארות כמו שהן.")
                .setPositiveButton("שחזור", (d, w) -> {
                    Prefs.resetDefaults(this);
                    Notifier.channels(this);
                    render();
                    Toast.makeText(this, "ההגדרות חזרו לברירת המחדל", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("ביטול", null)
                .show();
    }

    // ---- places and sleep --------------------------------------------------------------------

    private void addPlace() {
        if (!LocationHelper.hasPermission(this)) { enable(); return; }
        String[] names = {"בית", "עבודה", "הורים", "מקום אחר"};
        new AlertDialog.Builder(this)
                .setTitle("איך לקרוא למקום הזה?")
                .setItems(names, (d, which) -> {
                    String n = names[which];
                    Toast.makeText(this, "מאתר את המיקום...", Toast.LENGTH_SHORT).show();
                    new Thread(() -> {
                        Location l = LocationHelper.get(getApplicationContext(), 15000);
                        ui.post(() -> {
                            if (l == null) {
                                Toast.makeText(this, "לא הצלחתי לאתר מיקום. ודא שהמיקום פועל ונסה שוב.", Toast.LENGTH_LONG).show();
                                return;
                            }
                            try {
                                JSONArray a = new JSONArray(Prefs.places(this));
                                JSONObject p = new JSONObject();
                                p.put("n", n);
                                p.put("lat", Math.round(l.getLatitude() * 1e5) / 1e5);
                                p.put("lon", Math.round(l.getLongitude() * 1e5) / 1e5);
                                a.put(p);
                                Prefs.setPlaces(this, a.toString());
                                Toast.makeText(this, "נשמר: " + n, Toast.LENGTH_SHORT).show();
                            } catch (Exception ignored) {}
                            render();
                        });
                    }).start();
                })
                .setNegativeButton("ביטול", null)
                .show();
    }

    private void deletePlace(int idx) {
        try {
            JSONArray a = new JSONArray(Prefs.places(this));
            JSONArray b = new JSONArray();
            for (int i = 0; i < a.length(); i++) if (i != idx) b.put(a.get(i));
            Prefs.setPlaces(this, b.toString());
        } catch (Exception ignored) {}
        render();
    }

    private void pickSleep() {
        int f = Prefs.sleepFrom(this), t = Prefs.sleepTo(this);
        TimePickerDialog from = new TimePickerDialog(this, (v1, h1, m1) -> {
            TimePickerDialog to = new TimePickerDialog(this, (v2, h2, m2) -> {
                Prefs.setSleep(this, h1 * 60 + m1, h2 * 60 + m2);
                render();
            }, t / 60, t % 60, true);
            to.setTitle("קם בשעה");
            to.show();
        }, f / 60, f % 60, true);
        from.setTitle("הולך לישון בשעה");
        from.show();
    }

    private void open(String url) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (Exception ignored) {}
    }

    private void open(String data, String action) {
        try { startActivity(new Intent(action, Uri.parse(data))); } catch (Exception ignored) {}
    }
}
