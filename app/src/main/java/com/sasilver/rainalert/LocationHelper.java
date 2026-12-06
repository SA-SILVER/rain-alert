package com.sasilver.rainalert;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Looper;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** Gets the phone's location using Android's own LocationManager (no Google libraries). */
final class LocationHelper {
    private LocationHelper() {}

    private static volatile Location latest;

    static boolean hasPermission(Context c) {
        return c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    static final LocationListener LISTENER = new LocationListener() {
        @Override public void onLocationChanged(Location l) { remember(l); }
        @Override public void onStatusChanged(String p, int s, Bundle b) {}
        @Override public void onProviderEnabled(String p) {}
        @Override public void onProviderDisabled(String p) {}
    };

    private static void remember(Location l) {
        if (l == null) return;
        Location cur = latest;
        if (cur == null || l.getElapsedRealtimeNanos() >= cur.getElapsedRealtimeNanos()) latest = l;
    }

    private static List<String> providers(LocationManager lm) {
        List<String> out = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 31 && lm.isProviderEnabled(LocationManager.FUSED_PROVIDER)) {
            out.add(LocationManager.FUSED_PROVIDER);
        }
        if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) out.add(LocationManager.NETWORK_PROVIDER);
        if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) out.add(LocationManager.GPS_PROVIDER);
        return out;
    }

    /** Low-power continuous updates while the service runs. */
    @SuppressWarnings("MissingPermission")
    static void startUpdates(Context c) {
        if (!hasPermission(c)) return;
        LocationManager lm = c.getSystemService(LocationManager.class);
        try {
            String p = lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
                    ? LocationManager.NETWORK_PROVIDER
                    : (Build.VERSION.SDK_INT >= 31 && lm.isProviderEnabled(LocationManager.FUSED_PROVIDER)
                        ? LocationManager.FUSED_PROVIDER : LocationManager.GPS_PROVIDER);
            lm.requestLocationUpdates(p, 3 * 60_000L, 250f, LISTENER, Looper.getMainLooper());
        } catch (Exception ignored) {}
    }

    static void stopUpdates(Context c) {
        try { c.getSystemService(LocationManager.class).removeUpdates(LISTENER); } catch (Exception ignored) {}
    }

    private static double ageMin(Location l) {
        return (SystemClock.elapsedRealtimeNanos() - l.getElapsedRealtimeNanos()) / 6e10;
    }

    /** Blocking. Call from a background thread. Returns null if no location is available. */
    @SuppressWarnings("MissingPermission")
    static volatile Location debugLocation;   // set only by the debug screenshot mode

    static Location get(Context c, long timeoutMs) {
        if (debugLocation != null) return debugLocation;
        if (!hasPermission(c)) return null;
        LocationManager lm = c.getSystemService(LocationManager.class);
        List<String> ps;
        try { ps = providers(lm); } catch (Exception e) { ps = new ArrayList<>(); }

        Location best = latest;
        for (String p : new String[]{LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER, LocationManager.PASSIVE_PROVIDER}) {
            try {
                Location l = lm.getLastKnownLocation(p);
                if (l != null && (best == null || l.getElapsedRealtimeNanos() > best.getElapsedRealtimeNanos())) best = l;
            } catch (Exception ignored) {}
        }
        if (best != null && ageMin(best) < 8) return best;

        if (!ps.isEmpty()) {
            String provider = ps.get(0);
            AtomicReference<Location> got = new AtomicReference<>();
            CountDownLatch latch = new CountDownLatch(1);
            try {
                if (Build.VERSION.SDK_INT >= 30) {
                    CancellationSignal cancel = new CancellationSignal();
                    lm.getCurrentLocation(provider, cancel, c.getMainExecutor(), l -> {
                        got.set(l);
                        latch.countDown();
                    });
                    if (!latch.await(timeoutMs, TimeUnit.MILLISECONDS)) cancel.cancel();
                } else {
                    LocationListener once = new LocationListener() {
                        @Override public void onLocationChanged(Location l) { got.set(l); latch.countDown(); }
                        @Override public void onStatusChanged(String p, int s, Bundle b) {}
                        @Override public void onProviderEnabled(String p) {}
                        @Override public void onProviderDisabled(String p) {}
                    };
                    lm.requestSingleUpdate(provider, once, Looper.getMainLooper());
                    latch.await(timeoutMs, TimeUnit.MILLISECONDS);
                    lm.removeUpdates(once);
                }
            } catch (Exception ignored) {}
            Location l = got.get();
            if (l != null) { remember(l); return l; }
        }
        // fall back to an older fix (up to 3 hours) rather than nothing
        if (best != null && ageMin(best) < 180) return best;
        return null;
    }
}
