package com.bsinaly.bsiptv;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Arrays;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Logos : cache mémoire + disque, fond de vignette choisi pour que chaque logo reste lisible. */
final class ImageLoader {
    private ImageLoader() {}

    static final class Logo {
        Bitmap bmp;
        /** Logo sombre et transparent : il lui faut un fond clair. */
        boolean dark;
    }

    private static final int MAX_PX = 360;
    private static final long DISK_MAX = 40L * 1024 * 1024;
    private static final ExecutorService POOL = Executors.newFixedThreadPool(4, r -> {
        Thread t = new Thread(r, "logos");
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Set<String> FAILED = ConcurrentHashMap.newKeySet();
    private static final LruCache<String, Logo> CACHE =
            new LruCache<String, Logo>((int) Math.min(20 << 20, Runtime.getRuntime().maxMemory() / 10)) {
                @Override
                protected int sizeOf(String k, Logo l) { return l.bmp.getByteCount(); }
            };
    static File dir;

    static void trim() { CACHE.evictAll(); }

    private static final int[][] TINTS = {
            {0xFF1E3A8A, 0xFF101B3D}, {0xFF9A3412, 0xFF3B1408}, {0xFF166534, 0xFF0A2A17}, {0xFF6B21A8, 0xFF280C40},
            {0xFF0F766E, 0xFF062F2C}, {0xFF9D174D, 0xFF3D091E}, {0xFF92660B, 0xFF392704}, {0xFF334155, 0xFF141B26}};

    static int[] tint(Channel c) { return TINTS[Math.abs(c.name.hashCode() % TINTS.length)]; }

    static void bg(View v, int a, int b, float radiusDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{a, b});
        g.setCornerRadius(radiusDp * v.getResources().getDisplayMetrics().density);
        v.setBackground(g);
        v.setClipToOutline(true);
    }

    /** Remplit une vignette : logo de la chaîne, ou ses initiales sur un dégradé. */
    static void tile(final Channel c, final View tile, final ImageView img, final TextView mono, final float radius) {
        mono.setText(c.initials());
        String url = c.logo;
        img.setTag(url);
        Logo l = url == null ? null : CACHE.get(url);
        if (l != null) {
            show(l, tile, img, mono, radius);
            return;
        }
        img.setImageDrawable(null);
        mono.setVisibility(View.VISIBLE);
        int[] t = tint(c);
        bg(tile, t[0], t[1], radius);
        if (url == null || url.isEmpty() || FAILED.contains(url)) return;
        POOL.execute(() -> {
            if (!url.equals(img.getTag())) return; // la vignette a déjà défilé hors de l'écran
            Logo r = CACHE.get(url);
            if (r == null) r = fetch(url);
            if (r == null) {
                FAILED.add(url);
                return;
            }
            CACHE.put(url, r);
            final Logo ok = r;
            MAIN.post(() -> {
                if (url.equals(img.getTag())) show(ok, tile, img, mono, radius);
            });
        });
    }

    private static void show(Logo l, View tile, ImageView img, TextView mono, float radius) {
        mono.setVisibility(View.INVISIBLE);
        img.setImageBitmap(l.bmp);
        if (l.dark) bg(tile, 0xFFF3F5FA, 0xFFD9DFEB, radius);
        else bg(tile, 0xFF22304F, 0xFF141D33, radius);
    }

    /** Grand logo sans fond, pour la chaîne à la une. */
    static void poster(final Channel c, final ImageView img) {
        final String url = c.logo;
        img.setTag(url);
        img.setImageDrawable(null);
        img.setBackground(null);
        if (url == null || url.isEmpty() || FAILED.contains(url)) return;
        POOL.execute(() -> {
            Logo r = CACHE.get(url);
            if (r == null) r = fetch(url);
            if (r == null) return;
            CACHE.put(url, r);
            final Logo ok = r;
            MAIN.post(() -> {
                if (!url.equals(img.getTag())) return;
                int pad = ok.dark ? Ui.dp(img.getContext(), 14) : 0;
                img.setPadding(pad, pad, pad, pad);
                if (ok.dark) bg(img, 0xFFF3F5FA, 0xFFD9DFEB, 14);
                img.setImageBitmap(ok.bmp);
            });
        });
    }

    private static Logo fetch(String url) {
        try {
            File f = dir == null ? null : new File(dir, Integer.toHexString(url.hashCode()) + "_" + url.length());
            byte[] data = null;
            if (f != null && f.exists()) {
                try (InputStream in = new FileInputStream(f)) { data = readAll(in); }
            }
            Bitmap b = data == null ? null : decode(data);
            if (b == null) {
                data = download(url);
                if (data == null) return null;
                b = decode(data);
                if (b == null) return null;
                if (f != null) {
                    File tmp = new File(dir, f.getName() + ".tmp" + Thread.currentThread().getId());
                    try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(data); }
                    if (!tmp.renameTo(f)) tmp.delete();
                }
            }
            Logo l = new Logo();
            l.bmp = b;
            l.dark = isDark(b);
            return l;
        } catch (Throwable t) {
            return null;
        }
    }

    private static byte[] download(String url) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) BSIPTV/" + App.VERSION);
            if (c.getResponseCode() / 100 != 2) return null;
            try (InputStream in = c.getInputStream()) { return readAll(in); }
        } catch (Throwable t) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) {
            o.write(buf, 0, n);
            if (o.size() > 4 << 20) throw new Exception("logo trop lourd");
        }
        return o.toByteArray();
    }

    private static Bitmap decode(byte[] d) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(d, 0, d.length, o);
        if (o.outWidth <= 0) return null;
        int s = 1;
        while (Math.max(o.outWidth, o.outHeight) / (s * 2) >= MAX_PX) s *= 2;
        o.inJustDecodeBounds = false;
        o.inSampleSize = s;
        Bitmap b = BitmapFactory.decodeByteArray(d, 0, d.length, o);
        if (b == null) return null;
        float k = Math.min(1f, Math.min(MAX_PX / (float) b.getWidth(), MAX_PX * 0.6f / b.getHeight()));
        if (k >= 1f) return b;
        Bitmap r = Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * k)), Math.max(1, Math.round(b.getHeight() * k)), true);
        if (r != b) b.recycle();
        return r;
    }

    private static boolean isDark(Bitmap b) {
        Bitmap s = Bitmap.createScaledBitmap(b, 24, 24, true);
        double lum = 0, w = 0;
        int clear = 0;
        for (int y = 0; y < 24; y++) for (int x = 0; x < 24; x++) {
            int p = s.getPixel(x, y), a = Color.alpha(p);
            if (a < 40) { clear++; continue; }
            lum += a * (0.299 * Color.red(p) + 0.587 * Color.green(p) + 0.114 * Color.blue(p));
            w += a;
        }
        return clear > 40 && w > 0 && lum / w < 95;
    }

    /** Limite la place prise par les logos sur le stockage. */
    static void cleanDisk() {
        POOL.execute(() -> {
            File[] fs = dir == null ? null : dir.listFiles();
            if (fs == null) return;
            long total = 0;
            for (File f : fs) total += f.length();
            if (total < DISK_MAX) return;
            Arrays.sort(fs, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
            for (File f : fs) {
                if (total < DISK_MAX / 2) break;
                total -= f.length();
                f.delete();
            }
        });
    }
}
