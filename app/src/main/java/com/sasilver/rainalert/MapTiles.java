package com.sasilver.rainalert;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Street-map tiles from OpenStreetMap (tile.openstreetmap.org), used lightly:
 * identified by name, kept on the phone, never downloaded in bulk.
 * Tiles are kept on the phone, so an area is downloaded once. Only the tile
 * address (an area of several km) is sent, never the exact location.
 */
final class MapTiles {
    private MapTiles() {}

    static final String ATTRIBUTION = "© OpenStreetMap contributors";
    private static final int MAX_DISK_TILES = 600;

    interface Callback { void onTile(); }

    private static final LruCache<String, Bitmap> MEM = new LruCache<String, Bitmap>(28 * 1024 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };
    private static final Map<String, Long> PENDING = new HashMap<>();
    private static final ExecutorService POOL = Executors.newFixedThreadPool(3);

    private static String key(int z, int x, int y) { return z + "_" + x + "_" + y; }

    /** Returns the tile if available now; otherwise starts loading it and calls back later. */
    static Bitmap get(Context ctx, int z, int x, int y, Callback cb) {
        int n = 1 << z;
        if (y < 0 || y >= n) return null;
        x = ((x % n) + n) % n;
        String k = key(z, x, y);
        Bitmap b = MEM.get(k);
        if (b != null) return b;
        synchronized (PENDING) {
            Long t = PENDING.get(k);
            if (t != null && System.currentTimeMillis() - t < 60_000) return null; // loading, or failed recently
            PENDING.put(k, System.currentTimeMillis());
        }
        final Context c = ctx.getApplicationContext();
        final int fx = x;
        POOL.execute(() -> {
            Bitmap bmp = load(c, z, fx, y, k);
            if (bmp != null) {
                MEM.put(k, bmp);
                synchronized (PENDING) { PENDING.remove(k); }
                if (cb != null) cb.onTile();
            }
        });
        return null;
    }

    private static Bitmap load(Context c, int z, int x, int y, String k) {
        File dir = new File(c.getFilesDir(), "osm_tiles");
        File f = new File(dir, k + ".png");
        try {
            if (f.exists()) {
                Bitmap b = BitmapFactory.decodeFile(f.getAbsolutePath());
                if (b != null) return b;
            }
            String url = "https://tile.openstreetmap.org/" + z + "/" + x + "/" + y + ".png";
            HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
            h.setConnectTimeout(10000);
            h.setReadTimeout(15000);
            h.setRequestProperty("User-Agent", "EifoHaGeshem-personal/1.0 (Android; github.com/SA-SILVER/rain-alert)");
            try {
                if (h.getResponseCode() != 200) return null;
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                try (InputStream in = h.getInputStream()) {
                    byte[] buf = new byte[16384];
                    int r;
                    while ((r = in.read(buf)) > 0) { bo.write(buf, 0, r); if (bo.size() > 2_000_000) return null; }
                }
                byte[] data = bo.toByteArray();
                Bitmap b = BitmapFactory.decodeByteArray(data, 0, data.length);
                if (b == null) return null;
                if (!dir.exists()) dir.mkdirs();
                try (FileOutputStream out = new FileOutputStream(f)) { out.write(data); }
                trim(dir);
                return b;
            } finally {
                h.disconnect();
            }
        } catch (Exception e) {
            return null;
        }
    }

    /** Removes tiles kept from the earlier map source. */
    static void cleanupOld(Context c) {
        File old = new File(c.getFilesDir(), "tiles");
        File[] fs = old.listFiles();
        if (fs != null) for (File f : fs) f.delete();
        old.delete();
    }

    /** Keeps the tile folder small: removes the oldest tiles beyond the limit. */
    private static synchronized void trim(File dir) {
        File[] fs = dir.listFiles();
        if (fs == null || fs.length <= MAX_DISK_TILES) return;
        Arrays.sort(fs, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        for (int i = 0; i < fs.length - MAX_DISK_TILES; i++) fs[i].delete();
    }
}
