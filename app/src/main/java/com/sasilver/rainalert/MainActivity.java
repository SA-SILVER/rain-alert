package com.sasilver.rainalert;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {
    private static final int REQ_PERMS = 10;
    private static final String RELEASES = "https://github.com/SA-SILVER/rain-alert/releases/latest";

    private TextView status, detail, when, batteryNote;
    private RadarView radar;
    private Button toggle, checkNow, battery;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private float dp;

    private final Runnable refresher = new Runnable() {
        @Override public void run() { render(); ui.postDelayed(this, 20_000); }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        dp = getResources().getDisplayMetrics().density;
        Notifier.channels(this);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        getWindow().setStatusBarColor(Color.rgb(30, 111, 217));

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Color.rgb(246, 248, 251));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int pad = px(16);
        col.setPadding(pad, pad, pad, px(32));
        sv.addView(col);

        TextView title = text("☔ התראת גשם", 26, true, Color.rgb(20, 40, 80));
        col.addView(title);
        TextView sub = text("התראה כשגשם עומד להתחיל במקום שבו אתה נמצא, ב-15 הדקות הקרובות.", 14, false, Color.DKGRAY);
        col.addView(sub);

        LinearLayout card = card();
        status = text("", 21, true, Color.rgb(20, 40, 80));
        detail = text("", 15, false, Color.rgb(60, 60, 60));
        when = text("", 13, false, Color.GRAY);
        card.addView(status);
        card.addView(detail);
        card.addView(when);
        col.addView(card);

        radar = new RadarView(this);
        LinearLayout rc = card();
        rc.addView(radar);
        TextView legend = text("הנקודה האדומה – אתה. החץ – לאן הגשם נע. צבעים: תכלת = קל, כחול = בינוני, צהוב/כתום = חזק, אדום = עז.", 12, false, Color.GRAY);
        rc.addView(legend);
        col.addView(rc);

        toggle = button("");
        toggle.setOnClickListener(v -> onToggle());
        col.addView(toggle);

        checkNow = button("בדוק עכשיו");
        checkNow.setOnClickListener(v -> manualCheck());
        col.addView(checkNow);

        LinearLayout sc = card();
        sc.addView(text("רגישות", 17, true, Color.rgb(20, 40, 80)));
        RadioGroup rg = new RadioGroup(this);
        String[] labels = {"כל טפטוף", "גשם קל ומעלה (מומלץ)", "רק גשם ממשי"};
        int[] values = {10, 20, 30};
        for (int i = 0; i < 3; i++) {
            RadioButton r = new RadioButton(this);
            r.setText(labels[i]);
            r.setTextSize(15);
            r.setId(View.generateViewId());
            final int val = values[i];
            r.setOnClickListener(v -> Prefs.setThreshold(this, val));
            rg.addView(r);
            if (Prefs.threshold(this) == val) r.setChecked(true);
        }
        sc.addView(rg);
        col.addView(sc);

        LinearLayout bc = card();
        bc.addView(text("פעולה ברקע", 17, true, Color.rgb(20, 40, 80)));
        batteryNote = text("", 14, false, Color.DKGRAY);
        bc.addView(batteryNote);
        battery = button("אפשר פעולה ברקע");
        battery.setOnClickListener(v -> askBattery());
        bc.addView(battery);
        col.addView(bc);

        LinearLayout pc = card();
        pc.addView(text("פרטיות", 17, true, Color.rgb(20, 40, 80)));
        pc.addView(text("• המיקום שלך לא יוצא מהטלפון. האפליקציה מורידה תמונות מכ\"ם של אזור רחב (בערך 500×500 ק\"מ) ומחשבת הכול בתוך הטלפון.\n"
                + "• אין חשבון, אין פרסומות ואין איסוף נתונים.\n"
                + "• החיבור היחיד לאינטרנט הוא לשירות המכ\"ם RainViewer (שרואה, כמו כל אתר, את כתובת האינטרנט של הטלפון).", 14, false, Color.DKGRAY));
        TextView credit = text("נתוני מכ\"ם: RainViewer (rainviewer.com)", 13, false, Color.rgb(30, 111, 217));
        credit.setOnClickListener(v -> open("https://www.rainviewer.com/"));
        pc.addView(credit);
        col.addView(pc);

        String ver;
        try { ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
        catch (Exception e) { ver = "?"; }
        TextView verT = text("גרסה " + ver + " · בדוק אם יש גרסה חדשה", 13, false, Color.rgb(30, 111, 217));
        verT.setGravity(Gravity.CENTER);
        verT.setPadding(0, px(12), 0, 0);
        verT.setOnClickListener(v -> open(RELEASES));
        col.addView(verT);

        setContentView(sv);
        sv.setFitsSystemWindows(true);
    }

    @Override protected void onResume() {
        super.onResume();
        // If alerts are on but the service isn't running (e.g. after a reboot), restart it now.
        if (Prefs.enabled(this) && RainService.instance == null && LocationHelper.hasPermission(this)) {
            try { RainService.start(this); } catch (Exception ignored) {}
        }
        radar.setData(RainChecker.last);
        ui.post(refresher);
    }

    @Override protected void onPause() {
        super.onPause();
        ui.removeCallbacks(refresher);
    }

    private void render() {
        boolean on = Prefs.enabled(this);
        toggle.setText(on ? "כבה התראות" : "הפעל התראות");
        styleButton(toggle, on ? Color.rgb(120, 130, 145) : Color.rgb(30, 111, 217));

        long at = Prefs.lastCheckAt(this);
        String s = Prefs.lastStatus(this);
        status.setText(s.isEmpty() ? (on ? "ממתין לבדיקה ראשונה..." : "ההתראות כבויות") : s);
        detail.setText(Prefs.lastDetail(this));
        detail.setVisibility(Prefs.lastDetail(this).isEmpty() ? View.GONE : View.VISIBLE);
        String w = at == 0 ? "" : "בדיקה אחרונה: " + DateUtils.getRelativeTimeSpanString(at,
                System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS);
        if (on) w += (w.isEmpty() ? "" : " · ") + "בודק כל 5 דקות";
        when.setText(w);
        radar.setData(RainChecker.last);

        boolean ignoring = getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName());
        batteryNote.setText(ignoring
                ? "✓ האפליקציה רשאית לפעול ברקע."
                : "כדי שההתראות יגיעו גם כשהטלפון במנוחה, צריך לאשר לאפליקציה לפעול ברקע (חיסכון בסוללה לא יעצור אותה).");
        battery.setVisibility(ignoring ? View.GONE : View.VISIBLE);
    }

    private void onToggle() {
        if (Prefs.enabled(this)) {
            Prefs.setEnabled(this, false);
            RainService.stop(this);
            Prefs.saveStatus(this, 0, "", "");
            render();
            return;
        }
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
        if (req != REQ_PERMS) return;
        if (!LocationHelper.hasPermission(this)) {
            new AlertDialog.Builder(this)
                    .setTitle("צריך גישה למיקום")
                    .setMessage("בלי המיקום אי אפשר לדעת אם גשם מתקרב אליך. המיקום נשאר בטלפון ולא נשלח לשום מקום.\n\nאפשר לאשר בהגדרות: הרשאות ← מיקום ← \"רק בזמן השימוש באפליקציה\".")
                    .setPositiveButton("להגדרות", (d, w) -> open("package:" + getPackageName(), Settings.ACTION_APPLICATION_DETAILS_SETTINGS))
                    .setNegativeButton("סגור", null)
                    .show();
            return;
        }
        enableNow();
    }

    private void enableNow() {
        Prefs.setEnabled(this, true);
        Prefs.setLastRainyAt(this, 0);
        try {
            RainService.start(this);
        } catch (Exception e) {
            Prefs.setEnabled(this, false);
            status.setText("לא הצלחתי להפעיל את הבדיקה ברקע");
            return;
        }
        render();
        if (!getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName())) askBattery();
        ui.postDelayed(this::render, 4000);
        ui.postDelayed(this::render, 12000);
    }

    private void askBattery() {
        try {
            Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Exception e) {
            try { startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); }
            catch (Exception ignored) {}
        }
    }

    private void manualCheck() {
        if (!LocationHelper.hasPermission(this)) { onToggle(); return; }
        checkNow.setEnabled(false);
        checkNow.setText("בודק...");
        new Thread(() -> {
            RainChecker.Outcome o;
            try { o = RainChecker.check(getApplicationContext(), true); }
            catch (Throwable t) { o = null; }
            final RainChecker.Outcome fo = o;
            ui.post(() -> {
                checkNow.setEnabled(true);
                checkNow.setText("בדוק עכשיו");
                render();
                radar.setData(fo);
            });
        }).start();
    }

    // ---- small UI helpers -----------------------------------------------------

    private int px(float v) { return Math.round(v * dp); }

    private TextView text(String s, float size, boolean bold, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setTextDirection(View.TEXT_DIRECTION_RTL);
        t.setGravity(Gravity.START);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, px(4), 0, px(4));
        t.setLineSpacing(0, 1.15f);
        return t;
    }

    private LinearLayout card() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(px(16), px(12), px(16), px(12));
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.WHITE);
        g.setCornerRadius(px(14));
        g.setStroke(px(1), Color.rgb(222, 228, 236));
        l.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(12);
        l.setLayoutParams(lp);
        return l;
    }

    private Button button(String s) {
        Button b = new Button(this);
        b.setText(s);
        b.setTextSize(17);
        b.setAllCaps(false);
        styleButton(b, Color.rgb(30, 111, 217));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, px(54));
        lp.topMargin = px(12);
        b.setLayoutParams(lp);
        return b;
    }

    private void styleButton(Button b, int color) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(px(12));
        b.setBackground(g);
        b.setTextColor(Color.WHITE);
    }

    private void open(String url) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (Exception ignored) {}
    }

    private void open(String data, String action) {
        try { startActivity(new Intent(action, Uri.parse(data))); } catch (Exception ignored) {}
    }
}
