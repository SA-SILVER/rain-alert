package com.sasilver.rainalert;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Build;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Self-update from this app's own GitHub releases, checked when the app is opened.
 * Android itself refuses an update that isn't signed with the same key, so only
 * builds made with the owner's signing key can replace the app.
 * The first update asks for confirmation; after that Android 12+ installs silently.
 */
final class Updater {
    private Updater() {}

    static final String LATEST = "https://api.github.com/repos/SA-SILVER/rain-alert/releases/latest";
    /** The releases web page redirects to the newest tag. Unlike the API, it has no hourly limit per
     *  network (mobile networks share one address among many phones, so the API limit runs out). */
    static final String LATEST_PAGE = "https://github.com/SA-SILVER/rain-alert/releases/latest";
    /** Every release, including test builds not yet approved for everyone (web feed, no API limit). */
    static final String FEED = "https://github.com/SA-SILVER/rain-alert/releases.atom";
    static final String INSTALL_LINK = "https://github.com/SA-SILVER/rain-alert/releases/latest/download/rain-alert.apk";
    static final String ASSET = "https://github.com/SA-SILVER/rain-alert/releases/download/%s/rain-alert.apk";
    private static final long MIN_INTERVAL_MS = 60_000L;
    private static long lastCheck;
    static volatile String state = "";
    private static byte[] pendingApk;
    private static String pendingTag;

    interface Listener { void onState(String text, boolean needsPermission); }

    static long currentCode(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).getLongVersionCode(); }
        catch (Exception e) { return Long.MAX_VALUE; }
    }

    private static void say(Listener l, String text, boolean perm) {
        state = text;
        if (l != null) l.onState(text, perm);
    }

    /**
     * Checks GitHub for a newer release and downloads it in the background.
     * While the app is on screen the install waits until the user leaves it
     * (installing closes the app); otherwise it installs right away.
     */
    static void check(Context ctx, boolean force, Listener l) {
        long now = System.currentTimeMillis();
        if (!force && now - lastCheck < MIN_INTERVAL_MS) return;
        lastCheck = now;
        Context c = ctx.getApplicationContext();
        new Thread(() -> {
            try {
                String tag = latestTag();                                 // v1.0.N
                if (Prefs.beta(c)) {
                    String b = newestInFeed();
                    if (b != null && num(b) > num(tag)) tag = b;
                }
                long code = Long.parseLong(tag.substring(tag.lastIndexOf('.') + 1));
                if (code <= currentCode(c)) { say(l, "מעודכן", false); return; }
                String ver = tag.substring(1);
                if (pendingApk != null && tag.equals(pendingTag)) {
                    say(l, "גרסה " + ver + " מוכנה – תותקן כשתצא מהאפליקציה", false);
                    return;
                }
                String url = String.format(ASSET, tag);
                if (!c.getPackageManager().canRequestPackageInstalls()) {
                    say(l, "יש גרסה חדשה (" + ver + ")", true);
                    return;
                }
                say(l, "מוריד גרסה " + ver + "...", false);
                byte[] apk = download(url, 30_000_000);
                synchronized (Updater.class) { pendingApk = apk; pendingTag = tag; }
                if (MainActivity.visible) {
                    say(l, "גרסה " + ver + " מוכנה – תותקן כשתצא מהאפליקציה", false);
                } else {
                    installPending(c);
                }
            } catch (Exception e) {
                say(l, "בדיקת העדכון נכשלה (" + reason(e) + "). הקש כאן כדי לנסות שוב", false);
            }
        }).start();
    }

    static long num(String tag) {
        try { return Long.parseLong(tag.substring(tag.lastIndexOf('.') + 1)); } catch (Exception e) { return -1; }
    }

    /** Highest v1.0.N in the releases feed (test builds included), or null. */
    static String newestInFeed() {
        try {
            String xml = new String(download(FEED, 2_000_000), "UTF-8");
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("/releases/tag/(v1\\.0\\.\\d+)").matcher(xml);
            String best = null;
            while (m.find()) if (best == null || num(m.group(1)) > num(best)) best = m.group(1);
            return best;
        } catch (Exception e) { return null; }
    }

    private static String reason(Exception e) {
        String m = e.getMessage();
        if (e instanceof java.net.UnknownHostException) return "אין אינטרנט";
        if (e instanceof java.net.SocketTimeoutException) return "החיבור איטי";
        if (m != null && m.startsWith("HTTP ")) return m;
        return e.getClass().getSimpleName();
    }

    /** Newest release tag: from the web page redirect, or else from the API. */
    static String latestTag() throws IOException {
        IOException first = null;
        try {
            HttpURLConnection h = (HttpURLConnection) new URL(LATEST_PAGE).openConnection();
            h.setInstanceFollowRedirects(false);
            h.setConnectTimeout(15000);
            h.setReadTimeout(20000);
            h.setRequestProperty("User-Agent", "RainAlert-updater");
            try {
                int code = h.getResponseCode();
                String loc = h.getHeaderField("Location");
                if (code >= 300 && code < 400 && loc != null) {
                    String tag = loc.substring(loc.lastIndexOf('/') + 1);
                    if (tag.matches("v1\\.0\\.\\d+")) return tag;
                }
                first = new IOException("HTTP " + code);
            } finally { h.disconnect(); }
        } catch (IOException e) { first = e; }
        try {
            JSONObject rel = new JSONObject(new String(download(LATEST, 1_000_000), "UTF-8"));
            String tag = rel.getString("tag_name");
            if (tag.matches("v1\\.0\\.\\d+")) return tag;
        } catch (Exception ignored) {}
        throw first;
    }

    /** Installs a downloaded update, if there is one. Safe to call from the UI thread. */
    static void installPending(Context ctx) {
        final byte[] apk;
        synchronized (Updater.class) { apk = pendingApk; pendingApk = null; pendingTag = null; }
        if (apk == null) return;
        Context c = ctx.getApplicationContext();
        new Thread(() -> {
            try { install(c, apk); state = "מתקין עדכון..."; }
            catch (Exception e) { state = ""; }
        }).start();
    }

    private static void install(Context c, byte[] apk) throws IOException {
        PackageInstaller pi = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        p.setAppPackageName(c.getPackageName());
        p.setSize(apk.length);
        if (Build.VERSION.SDK_INT >= 31) {
            p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        }
        int id = pi.createSession(p);
        try (PackageInstaller.Session s = pi.openSession(id)) {
            try (OutputStream out = s.openWrite("base.apk", 0, apk.length)) {
                out.write(apk);
                s.fsync(out);
            }
            Intent i = new Intent(c, UpdateReceiver.class);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            PendingIntent status = PendingIntent.getBroadcast(c, 7, i, flags);
            s.commit(status.getIntentSender());
        }
    }

    private static byte[] download(String url, int max) throws IOException {
        for (int hop = 0; hop < 5; hop++) {
            HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
            h.setInstanceFollowRedirects(false);
            h.setConnectTimeout(15000);
            h.setReadTimeout(30000);
            h.setRequestProperty("User-Agent", "RainAlert-updater");
            h.setRequestProperty("Accept", url.contains("api.github.com") ? "application/vnd.github+json"
                    : url.endsWith(".atom") ? "application/atom+xml" : "application/octet-stream");
            try {
                int code = h.getResponseCode();
                if (code >= 300 && code < 400) {
                    String next = h.getHeaderField("Location");
                    if (next == null || !next.startsWith("https://")) throw new IOException("bad redirect");
                    url = next;
                    continue;
                }
                if (code != 200) throw new IOException("HTTP " + code);
                try (InputStream in = h.getInputStream()) {
                    ByteArrayOutputStream bo = new ByteArrayOutputStream();
                    byte[] buf = new byte[16384];
                    int r;
                    while ((r = in.read(buf)) > 0) {
                        bo.write(buf, 0, r);
                        if (bo.size() > max) throw new IOException("too large");
                    }
                    return bo.toByteArray();
                }
            } finally {
                h.disconnect();
            }
        }
        throw new IOException("too many redirects");
    }
}
