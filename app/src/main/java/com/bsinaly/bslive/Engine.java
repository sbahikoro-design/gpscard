package com.bsinaly.bslive;

import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.util.Size;
import android.view.TextureView;
import com.pedro.common.ConnectChecker;
import com.pedro.encoder.input.sources.video.Camera2Source;
import com.pedro.encoder.input.video.CameraHelper;
import com.pedro.library.base.recording.RecordController;
import com.pedro.library.generic.GenericStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Locale;

/** Caméra, encodage, envoi du direct, enregistrement et passage des spots. Survit à la fermeture de l'écran studio. */
final class Engine implements ConnectChecker {
    static final int IDLE = 0, CONNECTING = 1, LIVE = 2, RETRY = 3;
    static final int[] HEIGHTS = {480, 720, 720, 1080}, KBPS = {1000, 2000, 3500, 5000};
    static final String[] QUALITY = {"Auto", "Économie", "Normale", "Haute", "Full HD"};
    static final String[] QHINT = {"L'application choisit selon votre réseau, puis s'ajuste pendant le direct", "480p, réseau faible. Environ 0,5 Go par heure", "720p, bonne 4G. Environ 1 Go par heure", "720p détaillé, très bonne 4G. Environ 1,6 Go par heure", "1080p, Wi-Fi ou 5G. Environ 2,3 Go par heure"};
    static Engine I;

    private final Context cx; private GenericStream s; private Camera2Source cam; MixMic mic; private Compositor comp;
    volatile int status = IDLE; volatile String error = ""; volatile long since; volatile int kbps;
    private boolean everLive; private String url = ""; private int maxRate, ceil, rate, calm, tight; static javax.net.ssl.TrustManager trust;
    boolean portrait; int width, height; boolean torch;
    private File recFile; volatile long recSince; private PowerManager.WakeLock wake;
    private SpotPlayer player; private final ArrayDeque<String> queue = new ArrayDeque<>(); private Runnable imageEnd;

    static Engine get(Context c) { if (I == null) I = new Engine(c.getApplicationContext()); return I; }
    private Engine(Context c) { cx = c; }
    boolean busy() { return s != null && (s.isStreaming() || s.isRecording()); }
    boolean recording() { return s != null && s.isRecording(); }
    /** Un seul écran tient la caméra : un ancien studio qui se ferme en retard ne coupe pas le nouveau. */
    private Object owner; int prepared = -1;
    void claim(Object a) { if (owner != a) { previewOff(); owner = a; } }
    boolean owned(Object a) { return owner == a; }
    /** Réglage réel : en automatique, choisi d'après le type et le débit annoncé du réseau. */
    int level() {
        if (Store.quality > 0) return Store.quality - 1;
        android.net.NetworkCapabilities n = net(); if (n == null) return 1; int up = n.getLinkUpstreamBandwidthKbps();
        if (up > 0 && up < 1500) return 0; return n.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) && up > 8000 ? 2 : 1;
    }
    private android.net.NetworkCapabilities net() { android.net.ConnectivityManager c = cx.getSystemService(android.net.ConnectivityManager.class); return c.getNetworkCapabilities(c.getActiveNetwork()); }
    boolean online() { android.net.NetworkCapabilities n = net(); return n != null && n.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) && n.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED); }
    String netName() { android.net.NetworkCapabilities n = net(); return n == null ? "aucun" : n.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) ? "Wi-Fi" : n.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) ? "réseau mobile" : "connecté"; }
    int battery() { return cx.getSystemService(android.os.BatteryManager.class).getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY); }
    boolean charging() { return cx.getSystemService(android.os.BatteryManager.class).isCharging(); }
    long free() { File d = cx.getExternalFilesDir(null); return (d == null ? cx.getFilesDir() : d).getUsableSpace(); }

    // — surveillance, deux fois par seconde tant que le moteur existe —
    volatile String warn = ""; private long lastBits, lastFix, hotSince; private int fixes; private boolean watching;
    private final Runnable guard = new Runnable() { @Override public void run() { if (s == null) { watching = false; return; } try { check(); } catch (Throwable e) { App.log("surveillance", e); } App.ui.postDelayed(this, 700); } };
    private void check() {
        long now = SystemClock.elapsedRealtime(); if (App.m.expire(System.currentTimeMillis())) App.changed(); Cams.watch(App.m.showPoster || !App.m.playing.isEmpty());
        // image figée (appel, autre application) : on rouvre la caméra
        if (comp != null && (busy() || s.isOnPreview()) && comp.lastFrame > 0 && now - comp.lastFrame > 4000 && now - lastFix > 6000) {
            lastFix = now; Camera2Source c = new Camera2Source(cx);
            try { s.changeVideoSource(c); cam = c; if (!c.isRunning()) c.start(s.getGlInterface().getSurfaceTexture()); torch = false; shown = -1; turn(); fixes++; android.util.Log.i("BSTEST", "camera relancee"); } catch (Throwable e) { App.log("camera", e); }
        }
        // direct qui n'envoie plus rien sans que la coupure soit signalée
        if (status == LIVE && lastBits > 0 && now - lastBits > 10000) { lastBits = now; kbps = 0; if (s.getStreamClient().reTry(500, "gel")) { status = RETRY; App.changed(); } }
        if (recording() && recFile != null && free() < recFile.length() + 400L * 1024 * 1024) { unrecord(); App.toast("Mémoire presque pleine : le film s'arrête, le direct continue."); }
        int hot = Build.VERSION.SDK_INT >= 29 ? cx.getSystemService(PowerManager.class).getCurrentThermalStatus() : 0;
        ceil = hot >= 4 ? maxRate / 2 : hot == 3 ? maxRate * 7 / 10 : maxRate; if (rate > ceil && s.isStreaming()) { rate = ceil; s.setVideoBitrateOnFly(rate); }
        int b = battery(); String w = hot >= 3 ? "Téléphone chaud, mettez-le à l'ombre" : b > 0 && b <= 15 && !charging() ? "Batterie " + b + " %, branchez" : mic != null && busy() && mic.broken ? "Micro occupé par une autre appli" : ""; warn = w;
    }
    long lastFrame() { return comp == null ? 0 : comp.lastFrame; } int repaired() { return fixes; }
    android.view.Surface slot(int i) { Compositor c = comp; return c == null || s == null ? null : c.slot(i); }
    boolean ready() { return s != null; }

    /** Prépare caméra et encodeurs. Renvoie un message d'erreur, ou null. */
    String prepare(boolean tall, int quality) {
        if (busy()) return null;
        close(); portrait = tall; prepared = quality;
        try {
            cam = new Camera2Source(cx); mic = new MixMic();
            s = new GenericStream(cx, this, cam, mic);
            String err = null;
            for (int q = quality; q >= 0; q--) {
                Size z = pick(HEIGHTS[q]); width = z.getWidth(); height = z.getHeight(); maxRate = KBPS[q] * 1000;
                try { if (s.prepareVideo(width, height, maxRate, 30, 2, tall ? 90 : 0) && s.prepareAudio(MixMic.RATE, true, 128000)) { err = null; break; } err = "encodeur"; }
                catch (IllegalArgumentException e) { err = "" + e.getMessage(); App.log("video", e); }
            }
            if (err != null) { close(); return "Cette caméra ne peut pas être utilisée (" + err + ")."; }
            rate = ceil = maxRate; warn = ""; if (!watching) { watching = true; App.ui.postDelayed(guard, 500); }
            return null;
        } catch (Throwable e) { App.log("prepare", e); close(); return "La caméra n'a pas pu s'ouvrir. Fermez les autres applications qui l'utilisent."; }
    }
    private Size pick(int h) { return pick(cam, h); }
    static Size pick(Camera2Source cam, int h) {
        Size best = null;
        for (Size z : cam.getCameraResolutions(CameraHelper.Facing.BACK)) {
            if (Math.abs(z.getWidth() / (float) z.getHeight() - 16 / 9f) > .03f || z.getWidth() % 2 != 0 || z.getHeight() % 2 != 0) continue;
            if (best == null || Math.abs(z.getHeight() - h) < Math.abs(best.getHeight() - h)) best = z;
        }
        return best == null ? new Size(1280, 720) : best;
    }
    private void dress() { // un compositeur neuf à chaque démarrage du moteur graphique
        comp = new Compositor(); s.getGlInterface().setFilter(comp);
    }
    void preview(TextureView v) {
        if (s == null || s.isOnPreview() || !v.isAvailable()) return;
        boolean fresh = !s.getGlInterface().isRunning();
        try { s.startPreview(v); if (fresh) dress(); turn(); } catch (Throwable e) { App.log("apercu", e); error = "La caméra est occupée par une autre application."; }
    }
    void previewSize(int w, int h) { if (s != null && s.isOnPreview()) s.getGlInterface().setPreviewResolution(w, h); }
    void previewOff() { if (s != null && s.isOnPreview()) { if (!busy()) stopSpot(); s.stopPreview(); torch = false; } }
    /** Suit le sens réel du téléphone (paysage normal ou inversé). */
    int side = 0; private int shown = -1; // sens de l'écran donné par le studio : 0 à 3
    void turn() {
        if (s == null) return; shown = side; int o = side == 0 ? 0 : side == 1 ? 270 : side == 2 ? 180 : 90; s.setOrientation(o);
        android.util.Log.i("BSTEST", "sens ecran=" + side + " appli=" + CameraHelper.getCameraOrientation(cx) + " image=" + o);
    }
    void side(int r) { side = r; if (s != null && shown != r) turn(); }
    void close() {
        stopSpot();
        if (s != null) end(s, cam, mic);
        s = null; status = IDLE;
    }

    /** Ferme une seule fois : la bibliothèque libère mal ses surfaces si on les lui fait fermer deux fois. */
    static void end(com.pedro.library.base.StreamBase x, Camera2Source c, MixMic a) {
        try {
            if (x.isStreaming()) x.stopStream(); if (x.isRecording()) x.stopRecord(); if (x.isOnPreview()) x.stopPreview();
            if (x.getGlInterface().isRunning()) x.release(); else { if (c.isRunning()) c.stop(); if (a.isRunning()) a.stop(); c.release(); }
        } catch (Throwable e) { App.log("fermeture", e); }
    }
    // — direct —
    boolean live(String endpoint) {
        if (s == null || s.isStreaming()) return false;
        url = endpoint; error = ""; everLive = false; status = CONNECTING;
        s.getStreamClient().setReTries(3); if (trust != null) s.getStreamClient().addCertificates(trust); rate = maxRate; calm = tight = 0; hold(true);
        boolean fresh = !s.getGlInterface().isRunning();
        try { s.startStream(url); if (fresh) dress(); } catch (Throwable e) { App.log("direct", e); fail("Le direct n'a pas pu démarrer sur ce téléphone. Essayez une qualité plus basse."); return false; }
        Store.mark(true); lastBits = 0; App.changed(); return true;
    }
    void unlive() {
        Store.mark(false); if (bye != null) { App.ui.removeCallbacks(bye); bye = null; }
        if (s != null && s.isStreaming()) s.stopStream();
        status = IDLE; kbps = 0; since = 0; if (!busy()) hold(false); App.changed();
    }
    private Runnable bye; boolean leaving() { return bye != null; }
    /** Montre l'affiche de fin quelques secondes, puis coupe proprement. */
    void goodbye() {
        if (bye != null) return; Ctl.run("scene", "n", 3); bye = () -> { bye = null; unlive(); unrecord(); App.m.showPoster = false; App.changed(); }; App.ui.postDelayed(bye, 8000); App.changed();
    }
    private void fail(String msg) { unlive(); error = msg; App.changed(); }
    @Override public void onConnectionStarted(String u) { }
    @Override public void onConnectionSuccess() {
        App.ui.post(() -> { status = LIVE; if (!everLive) since = SystemClock.elapsedRealtime(); everLive = true; if (s != null) { s.getStreamClient().setReTries(100000); s.requestKeyframe(); } App.changed(); });
    }
    @Override public void onConnectionFailed(String why) {
        App.ui.post(() -> {
            if (s == null || !s.isStreaming()) return;
            App.log("connexion", new Exception(why));
            if (s.getStreamClient().reTry(everLive ? 3000 : 2000, why)) { status = everLive ? RETRY : CONNECTING; kbps = 0; App.changed(); }
            else fail("Connexion refusée. Vérifiez Internet, puis recopiez la clé de diffusion : elle change parfois à chaque direct.");
        });
    }
    @Override public void onDisconnect() { }
    @Override public void onAuthError() { App.ui.post(() -> fail("Le serveur a refusé l'identification.")); }
    @Override public void onAuthSuccess() { }
    @Override public void onNewBitrate(long b) {
        kbps = (int) (b / 1000); lastBits = SystemClock.elapsedRealtime();
        App.ui.post(this::pace);
    }

    /** Baisse le débit seulement quand l'envoi s'accumule, et le remonte dès que le réseau respire. */
    private void pace() {
        if (s == null || !s.isStreaming()) return; int old = rate;
        if (s.getStreamClient().hasCongestion()) { calm = 0; if (++tight >= 2) { tight = 0; rate = Math.max(300000, rate * 7 / 10); } }
        else { tight = 0; if (++calm >= 6 && rate < ceil) { calm = 0; rate = Math.min(ceil, rate * 12 / 10); } }
        if (rate != old) s.setVideoBitrateOnFly(rate);
    }

    // — enregistrement —
    boolean record() {
        if (s == null || s.isRecording()) return false;
        File d = cx.getExternalFilesDir(Environment.DIRECTORY_MOVIES); if (d == null) d = cx.getFilesDir();
        recFile = new File(d, "BS_LIVE_" + new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.FRANCE).format(new Date()) + ".mp4");
        boolean fresh = !s.getGlInterface().isRunning();
        try {
            hold(true);
            s.startRecord(recFile.getAbsolutePath(), null, new RecordController.Listener() {
                @Override public void onStatusChange(RecordController.Status st) { }
                @Override public void onError(Exception e) { App.log("enregistrement", e == null ? new Exception("?") : e); }
                @Override public void onNewBitrate(long b) { }
            });
            if (fresh) dress(); recSince = SystemClock.elapsedRealtime(); App.changed(); return true;
        } catch (Throwable e) { App.log("enregistrement", e); if (!busy()) hold(false); return false; }
    }
    void unrecord() {
        if (s == null || !s.isRecording()) return;
        s.stopRecord(); recSince = 0; if (!busy()) hold(false); App.changed();
        File f = recFile; new Thread(() -> gallery(f), "galerie").start();
    }
    private void gallery(File f) {
        if (f == null || f.length() < 1000) return;
        ContentValues v = new ContentValues(); v.put(MediaStore.Video.Media.DISPLAY_NAME, f.getName()); v.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
        if (Build.VERSION.SDK_INT < 29) { // anciens Android : le fichier reste dans le dossier de l'application
            android.media.MediaScannerConnection.scanFile(cx, new String[]{f.getAbsolutePath()}, null, null); App.toast("Vidéo enregistrée : " + f.getName()); return;
        }
        v.put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/BS LIVE"); v.put(MediaStore.Video.Media.IS_PENDING, 1);
        Uri u = null;
        try {
            u = cx.getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v);
            try (InputStream i = new FileInputStream(f); OutputStream o = cx.getContentResolver().openOutputStream(u)) { byte[] b = new byte[1 << 18]; int n; while ((n = i.read(b)) > 0) o.write(b, 0, n); }
            v.clear(); v.put(MediaStore.Video.Media.IS_PENDING, 0); cx.getContentResolver().update(u, v, null, null); f.delete();
            App.toast("Vidéo enregistrée dans la galerie, dossier BS LIVE");
        } catch (Exception e) {
            App.log("galerie", e); if (u != null) try { cx.getContentResolver().delete(u, null, null); } catch (RuntimeException ignored) { }
            App.toast("Copie vers la galerie impossible. La vidéo reste dans le dossier de l'application.");
        }
    }
    private void hold(boolean on) {
        Intent i = new Intent(cx, LiveService.class);
        if (on) {
            if (wake == null) { wake = ((PowerManager) cx.getSystemService(Context.POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "bslive:direct"); wake.setReferenceCounted(false); }
            wake.acquire(8 * 3600000L);
            try { cx.startForegroundService(i); } catch (RuntimeException e) { App.log("service", e); }
        } else { if (wake != null && wake.isHeld()) wake.release(); cx.stopService(i); }
    }

    // — caméra —
    void flip() { if (cam != null) try { cam.switchCamera(); torch = false; } catch (RuntimeException e) { App.log("camera", e); } }
    void torch() { if (cam == null) return; try { if (torch) cam.disableLantern(); else cam.enableLantern(); torch = !torch; } catch (Throwable e) { torch = false; App.toast("Pas de lampe sur cette caméra"); } }
    Camera2Source cam() { return cam; }

    // — spots —
    void playAll() { queue.clear(); for (M.Spot x : App.m.spots) queue.add(x.id); next(); }
    private void next() { String id = queue.poll(); if (id != null) play(id, true); }
    void play(String id, boolean chain) {
        M.Spot x = App.m.spot(id); if (x == null || comp == null) return;
        if (!chain) queue.clear();
        halt(); App.m.showPoster = false; App.m.event = null;
        if (x.video) {
            player = new SpotPlayer(cx, comp, mic, this::ended);
            if (!player.play(Uri.parse(x.uri))) { player = null; App.toast("Ce spot ne peut pas être lu : " + x.name); next(); return; }
        } else { imageEnd = this::ended; App.ui.postDelayed(imageEnd, Math.max(3, x.seconds) * 1000L); }
        App.m.playing = id; App.changed();
    }
    private void ended() { halt(); if (!queue.isEmpty()) next(); App.changed(); }
    private void halt() {
        if (player != null) { player.stop(); player = null; }
        if (imageEnd != null) { App.ui.removeCallbacks(imageEnd); imageEnd = null; }
        App.m.playing = "";
    }
    void stopSpot() { queue.clear(); halt(); App.changed(); }
}
