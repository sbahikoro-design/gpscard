package com.bsinaly.bslive;

import android.app.Application;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.LruCache;
import android.widget.Toast;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArraySet;

public class App extends Application {
    static App I;
    static final M m = new M();
    static final Handler ui = new Handler(Looper.getMainLooper());
    static final CopyOnWriteArraySet<Runnable> watchers = new CopyOnWriteArraySet<>();
    private static final LruCache<String, Bitmap> pics = new LruCache<String, Bitmap>(48 << 20) { @Override protected int sizeOf(String k, Bitmap b) { return b.getAllocationByteCount(); } };

    @Override public void onCreate() {
        super.onCreate(); I = this;
        Draw.C6 = Typeface.createFromAsset(getAssets(), "f/c6.ttf"); Draw.C8 = Typeface.createFromAsset(getAssets(), "f/c8.ttf"); Draw.C9 = Typeface.createFromAsset(getAssets(), "f/c9i.ttf");
        Draw.B5 = Typeface.createFromAsset(getAssets(), "f/b5.ttf"); Draw.B7 = Typeface.createFromAsset(getAssets(), "f/b7.ttf");
        Draw.images = App::pic; Store.load(this); Licence.init();
    }
    static void log(String where, Throwable e) { Log.w("BSLIVE", where, e); }
    static void toast(String s) { ui.post(() -> Toast.makeText(I, s, Toast.LENGTH_LONG).show()); }
    private static final Runnable save = () -> Store.save(I);
    private static final Runnable tell = () -> { for (Runnable r : watchers) r.run(); };
    /** À appeler après toute modification : sauvegarde différée et écrans rafraîchis. */
    static void changed() { ui.removeCallbacks(save); ui.postDelayed(save, 400); ui.removeCallbacks(tell); ui.post(tell); }

    static Bitmap pic(String path) {
        if (path == null || path.isEmpty()) return null;
        Bitmap b = pics.get(path);
        if (b == null) { b = BitmapFactory.decodeFile(path); if (b != null) pics.put(path, b); }
        return b;
    }
    /** Copie une image choisie dans l'application, transparence conservée. Renvoie son chemin, ou null. */
    static String importImage(Uri u, int max) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true;
            try (InputStream i = I.getContentResolver().openInputStream(u)) { BitmapFactory.decodeStream(i, null, o); }
            if (o.outWidth <= 0) return null;
            o.inJustDecodeBounds = false; o.inSampleSize = Math.max(1, Integer.highestOneBit(Math.max(o.outWidth, o.outHeight) / max));
            Bitmap b; try (InputStream i = I.getContentResolver().openInputStream(u)) { b = BitmapFactory.decodeStream(i, null, o); }
            if (b == null) return null;
            int rot = 0; try (InputStream i = I.getContentResolver().openInputStream(u)) {
                int e = new android.media.ExifInterface(i).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1); rot = e == 6 ? 90 : e == 3 ? 180 : e == 8 ? 270 : 0;
            } catch (Exception ignored) { }
            float k = Math.min(1, max / (float) Math.max(b.getWidth(), b.getHeight()));
            android.graphics.Matrix mx = new android.graphics.Matrix(); mx.postScale(k, k); mx.postRotate(rot);
            b = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), mx, true);
            File d = new File(I.getFilesDir(), "img"); d.mkdirs(); File f = new File(d, UUID.randomUUID() + ".png");
            try (FileOutputStream w = new FileOutputStream(f)) { b.compress(b.hasAlpha() ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG, 92, w); }
            return f.getAbsolutePath();
        } catch (Exception | OutOfMemoryError e) { log("image", e); return null; }
    }
    static void drop(String path) { if (path != null && path.startsWith("file://")) path = Uri.parse(path).getPath();
        if (path != null && path.startsWith(I.getFilesDir().getAbsolutePath())) { pics.remove(path); new File(path).delete(); } }
}
