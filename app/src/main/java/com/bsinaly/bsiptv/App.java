package com.bsinaly.bsiptv;

import android.app.Application;
import android.app.UiModeManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.os.Build;

import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;

public class App extends Application {
    static final String VERSION = "16.0";
    static Typeface MEDIUM, BOLD;
    static boolean TV;

    @Override
    public void onCreate() {
        super.onCreate();
        try {
            MEDIUM = Typeface.createFromAsset(getAssets(), "fonts/medium.ttf");
            BOLD = Typeface.createFromAsset(getAssets(), "fonts/bold.ttf");
        } catch (Throwable t) {
            MEDIUM = Typeface.DEFAULT;
            BOLD = Typeface.DEFAULT_BOLD;
        }
        UiModeManager ui = (UiModeManager) getSystemService(Context.UI_MODE_SERVICE);
        PackageManager pm = getPackageManager();
        // Certaines box ne se déclarent pas « télévision » mais n'ont pas d'écran tactile
        TV = (ui != null && ui.getCurrentModeType() == Configuration.UI_MODE_TYPE_TELEVISION)
                || pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
                || !pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)
                && !pm.hasSystemFeature("android.hardware.faketouch");
        installCrashLog();
        Access.init(this);
        Repo.init(this);
    }

    static File crashFile(Context c) {
        return new File(c.getFilesDir(), "plantage.txt");
    }

    /** En cas de plantage, garde la cause exacte pour l'afficher au prochain lancement. */
    private void installCrashLog() {
        final Thread.UncaughtExceptionHandler old = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            try (FileOutputStream fo = new FileOutputStream(crashFile(this))) {
                StringWriter sw = new StringWriter();
                e.printStackTrace(new PrintWriter(sw));
                String s = "BSIPTV " + VERSION + " · Android " + Build.VERSION.RELEASE + " · "
                        + Build.MANUFACTURER + " " + Build.MODEL + "\n" + sw;
                fo.write(s.substring(0, Math.min(s.length(), 6000)).getBytes("UTF-8"));
            } catch (Throwable ignored) {
            }
            if (old != null) old.uncaughtException(t, e);
        });
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_RUNNING_LOW) ImageLoader.trim();
    }
}
