package com.sasilver.rainalert;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import com.sasilver.rainalert.core.Geo;
import com.sasilver.rainalert.core.RadarGrid;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Downloads past radar frames from the public RainViewer API.
 * Only map tiles are requested; the request never contains the exact location
 * (tiles cover ~500 x 500 km), and there are no cookies or accounts.
 */
final class RadarClient {
    private RadarClient() {}

    static final String MAPS_URL = "https://api.rainviewer.com/public/weather-maps.json";
    static final int ZOOM = 7;
    static final int SIZE = 512; // 2 x 2 tiles of 256 px
    private static final int FRAMES = 3;

    static final class Frames {
        List<RadarGrid> grids = new ArrayList<>();
        double ux, uy, kmPerPx;
    }

    private static final Map<String, RadarGrid> CACHE = new LinkedHashMap<String, RadarGrid>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, RadarGrid> e) { return size() > 8; }
    };

    static Frames load(double lat, double lon) throws Exception {
        JSONObject root = new JSONObject(new String(get(MAPS_URL, false), "UTF-8"));
        String host = root.getString("host");
        JSONArray past = root.getJSONObject("radar").getJSONArray("past");
        if (past.length() == 0) throw new IOException("no radar frames");

        double gx = Geo.pixelX(lon, ZOOM), gy = Geo.pixelY(lat, ZOOM);
        int x0 = (int) Math.floor(gx / 256.0 - 0.5);
        int y0 = (int) Math.floor(gy / 256.0 - 0.5);

        Frames out = new Frames();
        out.ux = gx - x0 * 256.0;
        out.uy = gy - y0 * 256.0;
        out.kmPerPx = Geo.kmPerPixel(lat, ZOOM);

        int from = Math.max(0, past.length() - FRAMES);
        for (int i = from; i < past.length(); i++) {
            JSONObject f = past.getJSONObject(i);
            long time = f.getLong("time");
            String path = f.getString("path");
            String key = path + "|" + x0 + "|" + y0;
            RadarGrid g;
            synchronized (CACHE) { g = CACHE.get(key); }
            if (g == null) {
                g = mosaic(host, path, time, x0, y0);
                synchronized (CACHE) { CACHE.put(key, g); }
            }
            out.grids.add(g);
        }
        return out;
    }

    private static RadarGrid mosaic(String host, String path, long time, int x0, int y0) throws IOException {
        int[] argb = new int[SIZE * SIZE];
        int n = 1 << ZOOM;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inPremultiplied = false; // keep exact colours for decoding dBZ
        o.inPreferredConfig = Bitmap.Config.ARGB_8888;
        for (int ty = 0; ty < 2; ty++) {
            for (int tx = 0; tx < 2; tx++) {
                int x = ((x0 + tx) % n + n) % n, y = y0 + ty;
                if (y < 0 || y >= n) continue;
                String url = host + path + "/256/" + ZOOM + "/" + x + "/" + y + "/2/0_0.png";
                byte[] png = get(url, true);
                if (png == null || png.length == 0) continue;
                Bitmap b = BitmapFactory.decodeByteArray(png, 0, png.length, o);
                if (b == null) continue;
                int w = Math.min(256, b.getWidth()), h = Math.min(256, b.getHeight());
                b.getPixels(argb, ty * 256 * SIZE + tx * 256, SIZE, 0, 0, w, h);
                b.recycle();
            }
        }
        return RadarGrid.fromArgb(time, SIZE, SIZE, argb);
    }

    /** @param allowMissing return null on 404 (tile outside coverage). */
    private static byte[] get(String url, boolean allowMissing) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(12000);
        c.setUseCaches(false);
        c.setRequestProperty("User-Agent", "RainAlert-personal/1.0 (Android)");
        try {
            int code = c.getResponseCode();
            if (code == 404 && allowMissing) return null;
            if (code != 200) throw new IOException("HTTP " + code);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int r;
                while ((r = in.read(buf)) > 0) {
                    bo.write(buf, 0, r);
                    if (bo.size() > 4_000_000) throw new IOException("too large");
                }
                return bo.toByteArray();
            }
        } finally {
            c.disconnect();
        }
    }
}
