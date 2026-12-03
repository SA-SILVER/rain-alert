package com.sasilver.rainalert;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.location.Location;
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
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.sasilver.rainalert.core.Nowcast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final int REQ_PERMS = 10, REQ_BG = 11;
    static volatile boolean visible;

    private SkyView sky;
    private LinearLayout col;
    private TextView place, hero, heroSub, status, meta, banner, detail, verT;
    private LinearLayout bannerCard;
    private MinuteBarsView bars;
    private RadarView radar;
    private Button toggle, battery, bgLoc, roofBtn, sleepTimes;
    private TextView batteryNote, roofState, refresh;
    private LinearLayout placesList;
    private CheckBox sleepBox;
    private String verName = "?";
    private boolean checking;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private float dp;

    private final Runnable refresher = new Runnable() {
        @Override public void run() { render(); ui.postDelayed(this, 20_000); }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        dp = getResources().getDisplayMetrics().density;
        Notifier.channels(this);
        try { verName = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
        catch (Exception ignored) {}

        // edge-to-edge sky behind the status bar
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(0x33000000);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);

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
        col.setPadding(px(20), px(36), px(20), px(32));
        sv.addView(col);
        root.addView(sv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.setOnApplyWindowInsetsListener((v, ins) -> {
            col.setPadding(px(20), ins.getSystemWindowInsetTop() + px(10), px(20), ins.getSystemWindowInsetBottom() + px(28));
            return ins;
        });

        buildHeader();
        buildHero();
        buildBanner();
        buildMinutesCard();
        buildRadarCard();
        buildAlertsCard();
        col.addView(buildRoofCard());
        buildBackgroundCard();
        buildPrivacyCard();

        verT = text("", 13, false, 0xCCFFFFFF);
        verT.setGravity(Gravity.CENTER);
        verT.setPadding(0, px(16), 0, 0);
        verT.setOnClickListener(v -> checkUpdate(true));
        col.addView(verT);
        showVersion(Updater.state);

        setContentView(root);
    }

    // ---- building blocks ---------------------------------------------------------

    private void buildHeader() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        place = text("📍 המיקום שלך", 30, true, Color.WHITE);
        row.addView(place, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        refresh = text("↻", 26, true, Color.WHITE);
        refresh.setGravity(Gravity.CENTER);
        refresh.setPadding(0, 0, 0, 0);
        refresh.setBackground(glass(px(22), 0x33FFFFFF));
        refresh.setOnClickListener(v -> refreshAll());
        row.addView(refresh, new LinearLayout.LayoutParams(px(44), px(44)));
        col.addView(row);
    }

    private void buildHero() {
        hero = text("", 92, false, Color.WHITE);
        hero.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        hero.setPadding(0, px(18), 0, 0);
        hero.setIncludeFontPadding(false);
        col.addView(hero);
        heroSub = text("", 18, false, 0xE6FFFFFF);
        col.addView(heroSub);
        status = text("", 26, true, Color.WHITE);
        status.setPadding(0, px(14), 0, px(2));
        col.addView(status);
        meta = text("", 15, false, 0xD9FFFFFF);
        col.addView(meta);
    }

    private void buildBanner() {
        bannerCard = card();
        banner = text("", 16, false, Color.WHITE);
        bannerCard.addView(banner);
        bannerCard.setOnClickListener(v -> { if (!Prefs.enabled(this)) onToggle(); });
        col.addView(bannerCard);
    }

    private void buildMinutesCard() {
        LinearLayout c = card();
        c.addView(text("15 הדקות הקרובות", 15, true, 0xE6FFFFFF));
        detail = text("", 16, false, Color.WHITE);
        c.addView(detail);
        c.addView(divider());
        bars = new MinuteBarsView(this);
        c.addView(bars);
        col.addView(c);
    }

    private void buildRadarCard() {
        LinearLayout c = card();
        c.addView(text("מכ\"ם סביבך", 15, true, 0xE6FFFFFF));
        radar = new RadarView(this);
        c.addView(radar);
        c.addView(text("הנקודה האדומה – אתה. החץ – לאן הגשם נע. תכלת = קל, כחול = בינוני, צהוב/כתום = חזק, אדום = עז.", 12.5f, false, 0xB3FFFFFF));
        col.addView(c);
    }

    private void buildAlertsCard() {
        LinearLayout c = card();
        c.addView(text("🔔 התראות", 18, true, Color.WHITE));
        toggle = pill("", true);
        toggle.setOnClickListener(v -> onToggle());
        c.addView(toggle);
        c.addView(text("רגישות", 15, true, 0xE6FFFFFF));
        RadioGroup rg = new RadioGroup(this);
        String[] labels = {"כל טפטוף", "גשם קל ומעלה (מומלץ)", "רק גשם ממשי"};
        int[] values = {10, 20, 30};
        for (int i = 0; i < 3; i++) {
            final int val = values[i];
            RadioButton r = radio(labels[i]);
            r.setOnClickListener(v -> Prefs.setThreshold(this, val));
            rg.addView(r);
            if (Prefs.threshold(this) == val) r.setChecked(true);
        }
        c.addView(rg);
        col.addView(c);
    }

    private void buildBackgroundCard() {
        LinearLayout c = card();
        c.addView(text("⚙️ פעולה ברקע", 18, true, Color.WHITE));
        batteryNote = text("", 15, false, 0xE6FFFFFF);
        c.addView(batteryNote);
        battery = pill("אפשר פעולה בלי הגבלת סוללה", false);
        battery.setOnClickListener(v -> askBattery());
        c.addView(battery);
        bgLoc = pill("אפשר מיקום \"כל הזמן\"", false);
        bgLoc.setOnClickListener(v -> askBackgroundLocation());
        c.addView(bgLoc);
        col.addView(c);
    }

    private void buildPrivacyCard() {
        LinearLayout c = card();
        c.addView(text("🔒 פרטיות", 18, true, Color.WHITE));
        c.addView(text("• המיקום שלך לא יוצא מהטלפון. האפליקציה מורידה תמונות מכ\"ם של אזור רחב (כ-500×500 ק\"מ) ומחשבת הכול בתוך הטלפון.\n"
                + "• אין חשבון, אין פרסומות ואין איסוף נתונים.\n"
                + "• מקומות קבועים ושעות שינה נשמרים רק בטלפון.\n"
                + "• חיבורים לאינטרנט: שירות המכ\"ם RainViewer ובדיקת עדכונים בגיטהאב. שניהם רואים רק את כתובת האינטרנט של הטלפון.", 14, false, 0xE6FFFFFF));
        TextView credit = text("נתוני מכ\"ם: RainViewer ↗", 14, true, Color.WHITE);
        credit.setOnClickListener(v -> open("https://www.rainviewer.com/"));
        c.addView(credit);
        col.addView(c);
    }

    // ---- lifecycle ----------------------------------------------------------------

    @Override protected void onResume() {
        super.onResume();
        visible = true;
        if (Prefs.enabled(this) && RainService.instance == null && LocationHelper.hasPermission(this)) {
            try { RainService.start(this); } catch (Exception ignored) {}
        }
        ui.post(refresher);
        // opening the app = a refresh
        if (LocationHelper.hasPermission(this) && System.currentTimeMillis() - Prefs.lastCheckAt(this) > 2 * 60_000L) {
            manualCheck();
        }
        checkUpdate(false);
    }

    @Override protected void onPause() {
        super.onPause();
        ui.removeCallbacks(refresher);
    }

    @Override protected void onStop() {
        super.onStop();
        visible = false;
        Updater.installPending(this); // install a downloaded update once the user leaves
    }

    private void refreshAll() {
        refresh.animate().rotationBy(360).setDuration(600).start();
        manualCheck();
        checkUpdate(true);
    }

    // ---- rendering ----------------------------------------------------------------

    private void render() {
        boolean on = Prefs.enabled(this);
        int minutes = Prefs.lastMinutes(this);
        int peak = Prefs.lastPeak(this);
        String roofNow = Prefs.lastRoof(this);

        // sky mood
        SkyView.Mood mood;
        if (minutes == 0) mood = SkyView.Mood.RAIN_NOW;
        else if (minutes > 0) mood = SkyView.Mood.RAIN_SOON;
        else if (minutes == -1) {
            int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
            mood = (h >= 6 && h < 18) ? SkyView.Mood.DRY_DAY : SkyView.Mood.DRY_NIGHT;
        } else mood = SkyView.Mood.NEUTRAL;
        sky.setMood(mood);

        // header: name of a saved place when inside one
        String placeName = "📍 המיקום שלך";
        if (roofNow.startsWith("ב") && !roofNow.startsWith("שעות") && Prefs.places(this).contains("\"" + roofNow.substring(1) + "\"")) {
            String n = roofNow.substring(1);
            placeName = (n.equals("בית") ? "🏠 " : "📍 ") + n;
        }
        place.setText(placeName);

        // hero
        if (minutes > 0) { hero.setText(minutes + " דק'"); heroSub.setText("עד שהגשם מתחיל"); }
        else if (minutes == 0) {
            hero.setText("גשם");
            String k = Nowcast.intensityHe(peak);
            heroSub.setText(k.isEmpty() ? "יורד עכשיו" : k + " עכשיו");
        }
        else if (minutes == -1) { hero.setText("יבש"); heroSub.setText("ברבע השעה הקרובה"); }
        else { hero.setText("—"); heroSub.setText(checking ? "בודק..." : "עוד אין נתונים"); }

        String s = Prefs.lastStatus(this);
        status.setText(s.isEmpty() ? (on ? "ממתין לבדיקה ראשונה..." : "ההתראות כבויות") : s);
        long at = Prefs.lastCheckAt(this);
        String m = checking ? "בודק עכשיו..." : (at == 0 ? "" : "נבדק " + DateUtils.getRelativeTimeSpanString(at,
                System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS));
        if (on) m += (m.isEmpty() ? "" : " · ") + "בדיקה כל 5 דקות";
        meta.setText(m);

        // banner
        String bannerText = null;
        boolean manualRoof = Prefs.roofUntil(this) > System.currentTimeMillis();
        if (!on) bannerText = "⚠️ ההתראות כבויות – הקש כאן כדי להפעיל אותן";
        else if (manualRoof || !roofNow.isEmpty()) {
            bannerText = "🏠 קורת גג: " + (manualRoof ? "סימנת שאתה בפנים" : roofNow)
                    + (Prefs.roofMode(this) == 1 ? " – התראות שקטות" : " – בלי התראות");
        }
        bannerCard.setVisibility(bannerText == null ? View.GONE : View.VISIBLE);
        if (bannerText != null) banner.setText(bannerText);

        // details + charts
        RainChecker.Outcome o = RainChecker.last;
        String d = Prefs.lastDetail(this);
        detail.setText(d.isEmpty() ? "המידע יופיע אחרי הבדיקה הראשונה." : d);
        bars.setData(o != null ? o.result : null);
        radar.setData(o);

        // alerts card
        toggle.setText(on ? "כבה התראות" : "הפעל התראות");
        stylePill(toggle, !on);

        // background card
        boolean ignoring = getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName());
        boolean bg = Build.VERSION.SDK_INT < 29
                || checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED;
        String bn = (ignoring ? "✓ פועלת בלי הגבלת סוללה.\n"
                : "• כדי שההתראות יגיעו גם כשהטלפון במנוחה – אפשר פעולה בלי הגבלת סוללה.\n")
                + (bg ? "✓ מיקום \"כל הזמן\" – ההתראות חוזרות לבד אחרי הפעלה מחדש או עדכון."
                : "• מומלץ: מיקום \"כל הזמן\", כדי שההתראות יחזרו לבד אחרי הפעלה מחדש של הטלפון ואחרי עדכון. המיקום עדיין לא יוצא מהטלפון.");
        batteryNote.setText(bn);
        battery.setVisibility(ignoring ? View.GONE : View.VISIBLE);
        bgLoc.setVisibility(bg ? View.GONE : View.VISIBLE);

        renderRoof();
    }

    // ---- "קורת גג" -------------------------------------------------------------------

    private LinearLayout buildRoofCard() {
        LinearLayout rc = card();
        rc.addView(text("🏠 קורת גג", 18, true, Color.WHITE));
        rc.addView(text("בבית, בעבודה או כשאתה ישן – בלי אזעקה. אם תצא והגשם עדיין בדרך, תקבל התראה רגילה.", 14.5f, false, 0xE6FFFFFF));
        roofState = text("", 15, true, Color.WHITE);
        rc.addView(roofState);

        roofBtn = pill("", false);
        roofBtn.setOnClickListener(v -> onRoofButton());
        rc.addView(roofBtn);

        rc.addView(text("כשאני תחת קורת גג:", 15, true, 0xE6FFFFFF));
        RadioGroup mode = new RadioGroup(this);
        String[] ml = {"התראה שקטה (בלי צליל ורטט)", "בלי התראות בכלל"};
        int[] mv = {1, 0};
        for (int i = 0; i < 2; i++) {
            final int val = mv[i];
            RadioButton r = radio(ml[i]);
            r.setOnClickListener(v -> { Prefs.setRoofMode(this, val); render(); });
            mode.addView(r);
            if (Prefs.roofMode(this) == val) r.setChecked(true);
        }
        rc.addView(mode);

        rc.addView(text("מקומות קבועים (רדיוס 200 מטר):", 15, true, 0xE6FFFFFF));
        placesList = new LinearLayout(this);
        placesList.setOrientation(LinearLayout.VERTICAL);
        rc.addView(placesList);
        Button addPlace = pill("➕ שמור את המיקום הנוכחי", false);
        addPlace.setOnClickListener(v -> addPlace());
        rc.addView(addPlace);

        sleepBox = new CheckBox(this);
        sleepBox.setText("שעות שינה");
        sleepBox.setTextSize(15.5f);
        sleepBox.setTextColor(Color.WHITE);
        sleepBox.setButtonTintList(ColorStateList.valueOf(Color.WHITE));
        sleepBox.setChecked(Prefs.sleepOn(this));
        sleepBox.setOnCheckedChangeListener((b, on) -> { Prefs.setSleepOn(this, on); renderRoof(); });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(10);
        sleepBox.setLayoutParams(lp);
        rc.addView(sleepBox);
        sleepTimes = pill("", false);
        sleepTimes.setOnClickListener(v -> pickSleep());
        rc.addView(sleepTimes);
        return rc;
    }

    private void renderRoof() {
        long until = Prefs.roofUntil(this), now = System.currentTimeMillis();
        boolean manualOn = until > now;
        roofBtn.setText(manualOn ? "ביטול – אני בחוץ" : "אני תחת קורת גג עכשיו");
        String st;
        if (manualOn) {
            st = until == Long.MAX_VALUE ? "פעיל: סימנת שאתה בפנים, עד שתבטל"
                    : "פעיל: סימנת שאתה בפנים, עד " + new SimpleDateFormat("HH:mm", Locale.US).format(new Date(until));
        } else if (Prefs.enabled(this) && !Prefs.lastRoof(this).isEmpty()) {
            st = "פעיל עכשיו: " + Prefs.lastRoof(this);
        } else {
            st = "לא פעיל עכשיו – התראות רגילות";
        }
        roofState.setText(st);

        placesList.removeAllViews();
        try {
            JSONArray a = new JSONArray(Prefs.places(this));
            if (a.length() == 0) placesList.addView(text("עוד לא נשמרו מקומות.", 14, false, 0xB3FFFFFF));
            for (int i = 0; i < a.length(); i++) {
                final int idx = i;
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                TextView name = text("📍 " + a.getJSONObject(i).getString("n"), 16, false, Color.WHITE);
                row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
                TextView del = text("מחק", 14, true, 0xFFFFC2C2);
                del.setPadding(px(12), px(8), px(12), px(8));
                del.setOnClickListener(v -> deletePlace(idx));
                row.addView(del);
                placesList.addView(row);
            }
        } catch (Exception ignored) {}

        sleepTimes.setText("🌙 " + Roof.hhmm(Prefs.sleepFrom(this)) + " – " + Roof.hhmm(Prefs.sleepTo(this)) + "  ·  לשינוי");
        sleepTimes.setEnabled(Prefs.sleepOn(this));
        sleepTimes.setAlpha(Prefs.sleepOn(this) ? 1f : 0.45f);
    }

    private void onRoofButton() {
        long now = System.currentTimeMillis();
        if (Prefs.roofUntil(this) > now) {
            Prefs.setRoofUntil(this, 0);
            render();
            return;
        }
        String[] items = {"לשעה", "לשלוש שעות", "עד הבוקר (07:00)", "עד שאבטל"};
        new AlertDialog.Builder(this)
                .setTitle("אני תחת קורת גג")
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

    private void addPlace() {
        if (!LocationHelper.hasPermission(this)) { onToggle(); return; }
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
                            renderRoof();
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
        renderRoof();
    }

    private void pickSleep() {
        int f = Prefs.sleepFrom(this), t = Prefs.sleepTo(this);
        TimePickerDialog from = new TimePickerDialog(this, (v1, h1, m1) -> {
            TimePickerDialog to = new TimePickerDialog(this, (v2, h2, m2) -> {
                Prefs.setSleep(this, h1 * 60 + m1, h2 * 60 + m2);
                renderRoof();
            }, t / 60, t % 60, true);
            to.setTitle("קם בשעה");
            to.show();
        }, f / 60, f % 60, true);
        from.setTitle("הולך לישון בשעה");
        from.show();
    }

    // ---- alerts on/off, permissions ------------------------------------------------------

    private void onToggle() {
        if (Prefs.enabled(this)) {
            Prefs.setEnabled(this, false);
            RainService.stop(this);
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
        if (req == REQ_BG) { render(); return; }
        if (req != REQ_PERMS) return;
        if (!LocationHelper.hasPermission(this)) {
            new AlertDialog.Builder(this)
                    .setTitle("צריך גישה למיקום")
                    .setMessage("בלי המיקום אי אפשר לדעת אם גשם מתקרב אליך. המיקום נשאר בטלפון ולא נשלח לשום מקום.\n\nאפשר לאשר בהגדרות: הרשאות ← מיקום.")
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
        Prefs.setEventLevel(this, 0);
        try {
            RainService.start(this);
        } catch (Exception e) {
            Prefs.setEnabled(this, false);
            Toast.makeText(this, "לא הצלחתי להפעיל את הבדיקה ברקע", Toast.LENGTH_LONG).show();
            return;
        }
        render();
        if (!getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName())) askBattery();
        ui.postDelayed(this::render, 4000);
        ui.postDelayed(this::render, 12000);
    }

    private void askBattery() {
        try {
            startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName())));
        } catch (Exception e) {
            try { startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); }
            catch (Exception ignored) {}
        }
    }

    private void askBackgroundLocation() {
        if (Build.VERSION.SDK_INT < 29) return;
        if (!LocationHelper.hasPermission(this)) { onToggle(); return; }
        new AlertDialog.Builder(this)
                .setTitle("מיקום \"כל הזמן\"")
                .setMessage("במסך הבא בחר \"אפשר כל הזמן\".\n\nכך הבדיקה ממשיכה לבד אחרי הפעלה מחדש של הטלפון ואחרי עדכון. המיקום עדיין לא יוצא מהטלפון.")
                .setPositiveButton("המשך", (d, w) -> requestPermissions(
                        new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION}, REQ_BG))
                .setNegativeButton("לא עכשיו", null)
                .show();
    }

    private void manualCheck() {
        if (checking) return;
        if (!LocationHelper.hasPermission(this)) { render(); return; }
        checking = true;
        render();
        new Thread(() -> {
            try { RainChecker.check(getApplicationContext(), true); }
            catch (Throwable ignored) {}
            ui.post(() -> { checking = false; render(); });
        }).start();
    }

    // ---- automatic update ------------------------------------------------------------

    private void showVersion(String st) {
        verT.setText("גרסה " + verName + (st == null || st.isEmpty() ? "" : " · " + st));
    }

    private void checkUpdate(boolean force) {
        Updater.check(this, force, (st, needsPermission) -> ui.post(() -> {
            showVersion(st);
            if (needsPermission && !isFinishing()) {
                new AlertDialog.Builder(this)
                        .setTitle("יש גרסה חדשה")
                        .setMessage("כדי שהאפליקציה תתעדכן לבד מעכשיו, צריך לאשר לה פעם אחת \"התקנת אפליקציות לא ידועות\".\n\nהיא תתקין רק גרסאות חדשות של עצמה, חתומות במפתח שלך – אנדרואיד חוסם כל קובץ אחר.")
                        .setPositiveButton("לאישור", (d, w) -> open("package:" + getPackageName(),
                                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES))
                        .setNegativeButton("לא עכשיו", null)
                        .show();
            }
        }));
    }

    // ---- small UI helpers -------------------------------------------------------------

    private int px(float v) { return Math.round(v * dp); }

    private TextView text(String s, float size, boolean bold, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setTextDirection(View.TEXT_DIRECTION_RTL);
        t.setGravity(Gravity.START);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setPadding(0, px(4), 0, px(4));
        t.setLineSpacing(0, 1.15f);
        t.setShadowLayer(6, 0, 1, 0x33000000);
        return t;
    }

    private GradientDrawable glass(float radius, int fill) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(radius);
        g.setStroke(px(1), 0x24FFFFFF);
        return g;
    }

    private LinearLayout card() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(px(18), px(14), px(18), px(16));
        l.setBackground(glass(px(26), 0x29FFFFFF));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(14);
        l.setLayoutParams(lp);
        return l;
    }

    private View divider() {
        View v = new View(this);
        v.setBackgroundColor(0x33FFFFFF);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(1));
        lp.topMargin = px(8);
        lp.bottomMargin = px(10);
        v.setLayoutParams(lp);
        return v;
    }

    private RadioButton radio(String label) {
        RadioButton r = new RadioButton(this);
        r.setText(label);
        r.setTextSize(15.5f);
        r.setTextColor(Color.WHITE);
        r.setButtonTintList(ColorStateList.valueOf(Color.WHITE));
        r.setId(View.generateViewId());
        return r;
    }

    private Button pill(String s, boolean primary) {
        Button b = new Button(this);
        b.setText(s);
        b.setTextSize(16.5f);
        b.setAllCaps(false);
        b.setStateListAnimator(null);
        stylePill(b, primary);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, px(52));
        lp.topMargin = px(10);
        b.setLayoutParams(lp);
        return b;
    }

    private void stylePill(Button b, boolean primary) {
        b.setBackground(glass(px(26), primary ? 0xF2FFFFFF : 0x33FFFFFF));
        b.setTextColor(primary ? 0xFF1F3B57 : Color.WHITE);
    }

    private void open(String url) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (Exception ignored) {}
    }

    private void open(String data, String action) {
        try { startActivity(new Intent(action, Uri.parse(data))); } catch (Exception ignored) {}
    }
}
