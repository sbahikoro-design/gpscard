package com.bsinaly.bsiptv;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PictureInPictureParams;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Rational;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.Tracks;
import androidx.media3.common.VideoSize;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.recyclerview.widget.RecyclerView;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class PlayerActivity extends Activity {
    /** min, max, avant lecture, après coupure (ms) */
    private static final int[][] BUFFER = {
            {15000, 30000, 800, 2000}, {30000, 60000, 1500, 4000}, {50000, 120000, 5000, 10000}};
    private static final long START_TIMEOUT = 15000, STALL_TIMEOUT = 20000;
    private static final int MAX_RETRY = 6;
    private static final String[] ASPECT = {"Image entière", "Plein écran", "Étirée", "16:9", "4:3"};
    private static WeakReference<PlayerActivity> current = new WeakReference<>(null);
    private static long sleepAt = 0; // minuterie, gardée d'une chaîne à l'autre

    private final Handler h = new Handler(Looper.getMainLooper());
    private ExoPlayer player;
    private List<Channel> channels = new ArrayList<>();
    private String listTitle = "", listCat = "";
    private int pos;
    /** Chaîne affichée, et lien réellement ouvert (peut être un lien de secours). */
    private Channel channel, stream;
    private Channel previous;
    private int altIndex, retries;
    private boolean started, failed, wasPip;
    private long startedAt;
    private String digits = "";

    private FrameLayout root;
    private SurfaceView video;
    private View cover, wait, spin, failBtns, top, controls, zap;
    private TextView waitTxt, pName, pNow, pNext, clock, timePos, timeDur, osd, zTitle, zCount;
    private ProgressBar pProg;
    private SeekBar seek;
    private ImageView bPlay, bMute, bFav;
    private RecyclerView zList;
    private ZapAdapter zapA;
    private ArrayList<Cat> zCats = new ArrayList<>();
    private int zCat;
    private String zTitleNow = "", zIdNow = "";
    private AudioManager audio;
    private ConnectivityManager net;
    private ConnectivityManager.NetworkCallback netCb;
    private VideoSize size;
    private int aspect;
    private boolean dragging, sideways;
    private float downX;

    private final Runnable tune = this::openStream;
    private final Runnable startWatch = () -> { if (!started) broken(true); };
    private final Runnable stallWatch = () -> { if (started) broken(true); };
    private final Runnable hideBanner = () -> { if (controls.getVisibility() != View.VISIBLE) Ui.fade(top, false); };
    private final Runnable hideControls = this::hideControls;
    private final Runnable hideZap = this::hideZap;
    private final Runnable digitGo = this::applyDigits;
    private final Runnable hideOsd = new Runnable() { @Override public void run() { Ui.fade(osd, false); } };
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            progress();
            if (!Access.ok()) { // accès terminé ou suspendu pendant la lecture
                finish();
                return;
            }
            if (sleepAt > 0 && System.currentTimeMillis() >= sleepAt) {
                sleepAt = 0;
                finish();
                return;
            }
            h.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(null);
        PlayerActivity old = current.get();
        if (old != null && old != this) old.finish(); // jamais deux lecteurs en même temps
        current = new WeakReference<>(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_player);
        immersive();

        channels = Repo.playing;
        listTitle = Repo.playingTitle;
        listCat = Repo.playingCat;
        pos = b != null ? b.getInt("position") : getIntent().getIntExtra("position", 0);
        if (channels.isEmpty() || !Access.ok()) { // appli relancée par Android : retour propre à l'accueil
            finish();
            return;
        }
        pos = Math.max(0, Math.min(pos, channels.size() - 1));
        audio = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        net = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        bind();
        gestures();
        channel = channels.get(pos);
        previous = Repo.last();
        if (previous == channel) previous = null;
    }

    @Override
    protected void onSaveInstanceState(Bundle o) { o.putInt("position", pos); }

    @SuppressWarnings("deprecation")
    private void immersive() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams p = getWindow().getAttributes();
            p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(p);
        }
    }

    @Override
    public void onWindowFocusChanged(boolean on) {
        super.onWindowFocusChanged(on);
        if (on) immersive();
    }

    // ---------- Écran ----------

    private void on(int id, Runnable r) {
        findViewById(id).setOnClickListener(v -> {
            r.run();
            if (controls.getVisibility() == View.VISIBLE) keepControls();
        });
    }

    private void bind() {
        root = findViewById(R.id.root);
        video = findViewById(R.id.video);
        cover = findViewById(R.id.cover);
        wait = findViewById(R.id.wait);
        spin = findViewById(R.id.spin);
        waitTxt = findViewById(R.id.waitTxt);
        failBtns = findViewById(R.id.failBtns);
        top = findViewById(R.id.top);
        controls = findViewById(R.id.controls);
        zap = findViewById(R.id.zap);
        pName = findViewById(R.id.pName);
        pNow = findViewById(R.id.pNow);
        pNext = findViewById(R.id.pNext);
        pProg = findViewById(R.id.pProg);
        clock = findViewById(R.id.clock);
        timePos = findViewById(R.id.timePos);
        timeDur = findViewById(R.id.timeDur);
        seek = findViewById(R.id.seek);
        osd = findViewById(R.id.osd);
        bPlay = findViewById(R.id.bPlay);
        bMute = findViewById(R.id.bMute);
        bFav = findViewById(R.id.bFav);
        zTitle = findViewById(R.id.zTitle);
        zCount = findViewById(R.id.zCount);
        findViewById(R.id.bBack).setVisibility(App.TV ? View.GONE : View.VISIBLE);
        findViewById(R.id.bBack).setOnClickListener(v -> finish());

        on(R.id.bList, () -> { hideControls(); showZap(); });
        on(R.id.bPrev, () -> step(-1));
        on(R.id.bNext, () -> step(1));
        on(R.id.bRew, () -> jump(-10000));
        on(R.id.bFwd, () -> jump(10000));
        on(R.id.bPlay, this::togglePlay);
        on(R.id.bFav, this::toggleFav);
        on(R.id.bLast, this::lastChannel);
        on(R.id.bMute, this::toggleMute);
        on(R.id.bAudio, this::chooseAudio);
        on(R.id.bQual, this::chooseQuality);
        on(R.id.bTimer, this::chooseTimer);
        on(R.id.bPip, this::pip);
        on(R.id.bAspect, () -> {
            aspect = (aspect + 1) % ASPECT.length;
            Repo.prefs.edit().putInt("aspect", aspect).apply();
            applyAspect();
            osd(ASPECT[aspect]);
        });
        on(R.id.timeDur, () -> {
            if (player != null && player.isCurrentMediaItemLive()) {
                player.seekToDefaultPosition();
                player.play();
                osd("Retour au direct");
            }
        });
        findViewById(R.id.bPip).setVisibility(canPip() ? View.VISIBLE : View.GONE);
        findViewById(R.id.fNext).setOnClickListener(v -> step(1));
        findViewById(R.id.fRetry).setOnClickListener(v -> play(pos));
        findViewById(R.id.fList).setOnClickListener(v -> showZap());
        aspect = SettingsScreen.idx("aspect", 0, ASPECT.length);

        seek.setKeyProgressIncrement(10);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean user) {
                if (!user || player == null) return;
                long d = player.getDuration();
                if (d == C.TIME_UNSET || d <= 0) return;
                timePos.setText(fmt(d * p / 1000));
                if (!dragging) player.seekTo(d * p / 1000);
                keepControls();
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) { dragging = true; h.removeCallbacks(hideControls); }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
                dragging = false;
                if (player != null && player.getDuration() > 0) player.seekTo(player.getDuration() * s.getProgress() / 1000);
                keepControls();
            }
        });

        zapA = new ZapAdapter(this::zapPick, i -> {
            Channel c = zapA.list.get(i);
            osd(Repo.toggleFav(c) ? "Ajoutée aux favoris" : "Retirée des favoris");
            icons();
        });
        zList = Ui.vlist(this, 1);
        if (App.TV) {
            androidx.leanback.widget.VerticalGridView g = (androidx.leanback.widget.VerticalGridView) zList;
            g.setWindowAlignmentOffsetPercent(40);
            g.setItemAlignmentOffsetPercent(50);
        }
        zList.setClipChildren(true);
        zList.setPadding(0, 0, 0, Ui.dp(this, 20));
        zList.setAdapter(zapA);
        zList.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(RecyclerView r, int x, int y) { if (zap.getVisibility() == View.VISIBLE) keepZap(); }
        });
        ((FrameLayout) findViewById(R.id.zBox)).addView(zList, new FrameLayout.LayoutParams(-1, -1));
        findViewById(R.id.zPrev).setOnClickListener(v -> zapCat(-1));
        findViewById(R.id.zNext).setOnClickListener(v -> zapCat(1));
        root.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> {
            if (r - l != or - ol || bt - t != ob - ot) root.post(this::applyAspect);
        });
        int zw = Math.min(Ui.dp(this, 400), getResources().getDisplayMetrics().widthPixels * 7 / 10);
        zap.getLayoutParams().width = zw;
    }

    // ---------- Lecture ----------

    private int bufferBytes() {
        android.app.ActivityManager am = (android.app.ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
        int mb = am == null ? 128 : am.getMemoryClass();
        return Math.max(16, Math.min(64, mb / 4)) << 20;
    }

    private void createPlayer() {
        int[] b = BUFFER[SettingsScreen.idx("buffer", 1, 3)];
        player = new ExoPlayer.Builder(this, Streams.renderers(this))
                .setLoadControl(new DefaultLoadControl.Builder().setBufferDurationsMs(b[0], b[1], b[2], b[3])
                        // Plafond selon la mémoire de l'appareil : une petite box ne doit jamais saturer
                        .setTargetBufferBytes(bufferBytes()).setPrioritizeTimeOverSizeThresholds(false).build())
                // Coupe ou baisse le son lors d'un appel, met en pause quand le casque se débranche
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_NONE)
                .build();
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                .setPreferredAudioLanguages("fr", "fra", "fre", "en").build());
        applyQuality();
        player.setVideoSurfaceView(video);
        player.addListener(new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int s) {
                h.removeCallbacks(stallWatch);
                if (s == Player.STATE_READY) {
                    h.removeCallbacks(startWatch);
                    if (!started) {
                        started = true;
                        startedAt = SystemClock.elapsedRealtime();
                        Repo.mark(channel, true);
                    }
                    failed = false;
                    wait.setVisibility(View.GONE);
                } else if (s == Player.STATE_BUFFERING) {
                    waiting(started ? "" : channel.name);
                    if (started) h.postDelayed(stallWatch, STALL_TIMEOUT);
                } else if (s == Player.STATE_ENDED) {
                    // Un direct ne se termine pas : le serveur a coupé, on se reconnecte
                    if (player != null && player.getDuration() != C.TIME_UNSET && !player.isCurrentMediaItemLive()
                            && player.getDuration() > 60000) fail("La vidéo est terminée.");
                    else broken(false);
                }
                icons();
            }

            @Override
            public void onPlayerError(PlaybackException e) {
                if (e.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW && player != null) {
                    player.seekToDefaultPosition();
                    player.prepare();
                    return;
                }
                broken(false);
            }

            @Override
            public void onTracksChanged(Tracks t) {
                boolean has = false, ok = false;
                for (Tracks.Group g : t.getGroups()) if (g.getType() == C.TRACK_TYPE_AUDIO) { has = true; ok |= g.isSupported(); }
                if (has && !ok) osd("Le son de cette chaîne n'est pas lisible ici");
            }

            @Override
            public void onVideoSizeChanged(VideoSize s) { size = s; applyAspect(); }

            @Override
            public void onRenderedFirstFrame() {
                cover.setVisibility(View.GONE);
                android.util.Log.i("BSIPTV", "IMAGE OK " + channel.name); }

            @Override
            public void onIsPlayingChanged(boolean p) { icons(); }
        });
    }

    /** Choisit une chaîne de la liste ; le flux s'ouvre après un court délai pour zapper vite sans tout charger. */
    private void play(int i) {
        if (channels.isEmpty()) return;
        int n = channels.size();
        pos = ((i % n) + n) % n;
        Channel c = channels.get(pos);
        if (channel != null && c != channel) previous = channel;
        channel = c;
        altIndex = 0;
        retries = 0;
        failed = false;
        stream = c;
        started = false;
        h.removeCallbacks(startWatch);
        h.removeCallbacks(stallWatch);
        if (player != null) player.stop();
        cover.setVisibility(View.VISIBLE); // jamais l'image de la chaîne d'avant sous le nom de la nouvelle
        waiting(c.name);
        banner();
        h.removeCallbacks(tune);
        h.postDelayed(tune, 280);
    }

    private void step(int d) {
        // On saute les chaînes connues comme hors ligne
        int n = channels.size(), i = pos;
        for (int k = 0; k < n; k++) {
            i = ((i + d) % n + n) % n;
            if (!Repo.isDown(channels.get(i))) break;
        }
        play(i);
    }

    private void openStream() {
        if (player == null || stream == null) return;
        started = false;
        h.removeCallbacks(startWatch);
        h.removeCallbacks(stallWatch);
        size = null;
        try {
            player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                    .clearOverridesOfType(C.TRACK_TYPE_AUDIO).build());
            player.setMediaSource(Streams.source(this, stream));
            player.prepare();
            player.play();
            h.postDelayed(startWatch, START_TIMEOUT);
            Repo.watched(channel);
        } catch (Throwable t) {
            broken(false);
        }
    }

    private boolean online() {
        return net == null || net.getActiveNetwork() != null;
    }

    private boolean validated() {
        if (net == null) return true;
        android.net.NetworkCapabilities c = net.getNetworkCapabilities(net.getActiveNetwork());
        return c == null || c.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED);
    }

    /** Coupure ou panne : reconnexion si ça marchait, sinon lien de secours, sinon message clair. */
    private void broken(boolean silent) {
        h.removeCallbacks(startWatch);
        h.removeCallbacks(stallWatch);
        h.removeCallbacks(tune);
        if (player == null) return;
        if (started && SystemClock.elapsedRealtime() - startedAt > 30000) retries = 0;
        boolean worked = started || retries > 0;
        player.stop();
        if (!online()) {
            fail("Pas de connexion Internet.\nLa lecture reprendra dès son retour.");
            return;
        }
        if (worked && retries < MAX_RETRY) {
            retries++;
            waiting("Reconnexion…");
            h.postDelayed(tune, Math.min(8000, 1000L * retries));
            return;
        }
        if (altIndex < channel.alts.size()) {
            stream = channel.alts.get(altIndex++);
            retries = 0;
            waiting("Essai d'un autre lien…");
            h.post(tune);
            return;
        }
        if (!validated()) { // forfait épuisé ou Wi-Fi sans Internet : la chaîne n'y est pour rien
            fail("Internet ne répond pas.\nVérifie ta connexion ou ton forfait.");
            return;
        }
        Repo.mark(channel, false);
        android.util.Log.i("BSIPTV", "HORS LIGNE " + channel.name);
        fail(channel.name + (silent ? " ne répond pas." : " n'est pas disponible en ce moment."));
    }

    private void waiting(String t) {
        failed = false;
        spin.setVisibility(View.VISIBLE);
        failBtns.setVisibility(View.GONE);
        waitTxt.setText(t);
        wait.setVisibility(View.VISIBLE);
    }

    private void fail(String t) {
        failed = true;
        cover.setVisibility(View.VISIBLE);
        spin.setVisibility(View.GONE);
        waitTxt.setText(t);
        failBtns.setVisibility(inPip() ? View.GONE : View.VISIBLE);
        wait.setVisibility(View.VISIBLE);
        hideControls();
        if (zap.getVisibility() != View.VISIBLE) findViewById(R.id.fNext).requestFocus();
    }

    // ---------- Bandeau et commandes ----------

    private void info() {
        pName.setText(channel.name);
        ImageLoader.tile(channel, findViewById(R.id.tile), findViewById(R.id.logo), findViewById(R.id.mono), 9);
        Epg.Slot s = Epg.get(channel.normId);
        int p = Epg.progress(s);
        pNow.setText(p >= 0 ? s.nowTitle + "  ·  jusqu'à " + Epg.hhmm(s.nowStop) : listTitle + "  ·  " + (pos + 1) + " sur " + channels.size());
        pProg.setVisibility(p >= 0 ? View.VISIBLE : View.GONE);
        pProg.setProgress(Math.max(0, p));
        boolean n = s != null && s.nextTitle != null;
        pNext.setText(n ? "À suivre à " + Epg.hhmm(s.nextStart) + " : " + s.nextTitle : "");
        pNext.setVisibility(n ? View.VISIBLE : View.GONE);
        clock.setText(new java.text.SimpleDateFormat("HH:mm", Locale.FRANCE).format(new Date()));
        icons();
    }

    private void banner() {
        info();
        Ui.fade(top, true);
        h.removeCallbacks(hideBanner);
        h.postDelayed(hideBanner, 4500);
    }

    private void icons() {
        if (channel == null) return;
        boolean playing = player != null && player.getPlayWhenReady();
        bPlay.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
        bFav.setImageResource(Repo.isFav(channel) ? R.drawable.ic_fav : R.drawable.ic_fav_off);
        bMute.setImageResource(player != null && player.getVolume() == 0f ? R.drawable.ic_mute : R.drawable.ic_vol);
        findViewById(R.id.bLast).setEnabled(previous != null);
    }

    private boolean controlsOn() { return controls.getVisibility() == View.VISIBLE; }

    private void showControls() {
        if (zap.getVisibility() == View.VISIBLE) hideZap();
        info();
        progress();
        h.removeCallbacks(hideBanner);
        Ui.fade(top, true);
        Ui.fade(controls, true);
        controls.post(() -> { if (App.TV || !root.isInTouchMode()) bPlay.requestFocus(); });
        keepControls();
    }

    private void hideControls() {
        h.removeCallbacks(hideControls);
        h.removeCallbacks(hideBanner);
        Ui.fade(controls, false);
        Ui.fade(top, false);
        root.requestFocus();
    }

    private void keepControls() {
        h.removeCallbacks(hideControls);
        h.postDelayed(hideControls, 6000);
    }

    private void progress() {
        if (player == null || !controlsOn()) return;
        long d = player.getDuration(), p = player.getCurrentPosition();
        boolean live = player.isCurrentMediaItemLive() || d == C.TIME_UNSET;
        boolean can = d != C.TIME_UNSET && d > 0 && player.isCurrentMediaItemSeekable();
        seek.setEnabled(can);
        seek.setFocusable(can);
        timeDur.setFocusable(live && can);
        findViewById(R.id.bRew).setEnabled(can);
        findViewById(R.id.bFwd).setEnabled(can);
        if (!dragging) {
            seek.setProgress(can ? (int) (p * 1000 / d) : 1000);
            seek.setSecondaryProgress(can ? (int) (player.getBufferedPosition() * 1000 / d) : 0);
            timePos.setText(live ? (can && d - p > 60000 ? "−" + fmt(d - p) : "") : fmt(p));
        }
        timeDur.setText(live ? "● DIRECT" : fmt(d));
        clock.setText(new java.text.SimpleDateFormat("HH:mm", Locale.FRANCE).format(new Date()));
    }

    private static String fmt(long ms) {
        long t = Math.max(0, ms / 1000), hh = t / 3600;
        return hh > 0 ? String.format(Locale.US, "%d:%02d:%02d", hh, t % 3600 / 60, t % 60) : String.format(Locale.US, "%02d:%02d", t / 60, t % 60);
    }

    private void osd(String s) {
        osd.setText(s);
        Ui.fade(osd, true);
        h.removeCallbacks(hideOsd);
        h.postDelayed(hideOsd, 1500);
    }

    private void togglePlay() {
        if (player == null) return;
        if (failed) { play(pos); return; }
        if (player.getPlayWhenReady()) { player.pause(); osd("Pause"); }
        else {
            if (player.isCurrentMediaItemLive() && !player.isCurrentMediaItemSeekable()) player.seekToDefaultPosition();
            player.play();
            osd("Lecture");
        }
    }

    private void jump(long ms) {
        if (player == null || !player.isCurrentMediaItemSeekable() || player.getDuration() == C.TIME_UNSET) {
            osd("Ce direct ne permet pas d'avancer ou de reculer");
            return;
        }
        player.seekTo(Math.max(0, Math.min(player.getDuration(), player.getCurrentPosition() + ms)));
        osd((ms < 0 ? "− " : "+ ") + Math.abs(ms) / 1000 + " s");
        progress();
    }

    private void toggleFav() {
        osd(Repo.toggleFav(channel) ? "Ajoutée aux favoris" : "Retirée des favoris");
        icons();
    }

    private void lastChannel() {
        if (previous == null) return;
        int i = channels.indexOf(previous);
        if (i < 0) { // elle vient d'une autre liste
            channels = new ArrayList<>(channels);
            channels.add(pos + 1, previous);
            i = pos + 1;
        }
        play(i);
    }

    private void toggleMute() {
        if (player == null) return;
        boolean mute = player.getVolume() > 0f;
        player.setVolume(mute ? 0f : 1f);
        osd(mute ? "Son coupé" : "Son rétabli");
        icons();
    }

    private void volume(int d) {
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, d > 0 ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER, 0);
        if (d > 0 && player != null && player.getVolume() == 0f) player.setVolume(1f);
        showVolume();
    }

    private void showVolume() {
        int max = Math.max(1, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
        osd("Volume " + Math.round(100f * audio.getStreamVolume(AudioManager.STREAM_MUSIC) / max) + " %");
        icons();
    }

    private void choose(String title, String[] items, int sel, final ZapAdapter.Pick r) {
        AlertDialog d = new AlertDialog.Builder(this).setTitle(title).setSingleChoiceItems(items, sel, (x, i) -> {
            r.pick(i);
            x.dismiss();
        }).setNegativeButton("Fermer", null).create();
        d.setOnDismissListener(x -> immersive());
        d.show();
    }

    private void chooseAudio() {
        if (player == null) return;
        final ArrayList<Tracks.Group> gs = new ArrayList<>();
        final ArrayList<String> names = new ArrayList<>();
        int sel = -1;
        for (Tracks.Group g : player.getCurrentTracks().getGroups()) {
            if (g.getType() != C.TRACK_TYPE_AUDIO || !g.isSupported()) continue;
            if (g.isSelected()) sel = gs.size();
            Format f = g.getTrackFormat(0);
            String n = f.label != null ? f.label : f.language != null && !"und".equals(f.language)
                    ? new Locale(f.language).getDisplayLanguage(Locale.FRENCH) : "Piste " + (gs.size() + 1);
            gs.add(g);
            names.add(n);
        }
        if (gs.isEmpty()) { osd("Aucune piste audio pour l'instant"); return; }
        choose("Piste audio", names.toArray(new String[0]), sel, i -> {
            if (player != null) player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                    .setOverrideForType(new TrackSelectionOverride(gs.get(i).getMediaTrackGroup(), 0)).build());
        });
    }

    private void applyQuality() {
        int q = Repo.QUALITY[SettingsScreen.idx("quality", 0, 4)];
        if (player != null) player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                .setMaxVideoSize(Integer.MAX_VALUE, q == 0 ? Integer.MAX_VALUE : q).build());
    }

    private void chooseQuality() {
        choose("Qualité de l'image", Repo.QUALITY_LABEL, SettingsScreen.idx("quality", 0, 4), i -> {
            Repo.prefs.edit().putInt("quality", i).apply();
            applyQuality();
            osd(Repo.QUALITY_LABEL[i]);
        });
    }

    private void chooseTimer() {
        final int[] min = {0, 15, 30, 60, 90, 120};
        String[] l = {"Désactivée", "15 minutes", "30 minutes", "1 heure", "1 h 30", "2 heures"};
        choose("Éteindre dans…", l, sleepAt == 0 ? 0 : -1, i -> {
            sleepAt = min[i] == 0 ? 0 : System.currentTimeMillis() + min[i] * 60000L;
            osd(min[i] == 0 ? "Minuterie désactivée" : "Arrêt dans " + l[i]);
        });
    }

    private void applyAspect() {
        int W = root.getWidth(), H = root.getHeight();
        if (W == 0 || H == 0) return;
        float r = aspect == 3 ? 16f / 9 : aspect == 4 ? 4f / 3
                : size != null && size.width > 0 && size.height > 0 ? size.width * size.pixelWidthHeightRatio / size.height : 16f / 9;
        int w = W, hh = H;
        boolean wider = (float) W / H > r;
        if (!inPip() && aspect == 1) { if (wider) hh = Math.round(W / r); else w = Math.round(H * r); }
        else if (inPip() || aspect != 2) { if (wider) w = Math.round(H * r); else hh = Math.round(W / r); }
        FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) video.getLayoutParams();
        if (p.width == w && p.height == hh) return;
        p.width = w;
        p.height = hh;
        p.gravity = Gravity.CENTER;
        video.setLayoutParams(p);
    }

    // ---------- Liste de zapping ----------

    private void showZap() {
        hideControls();
        zapA.list = channels;
        zapA.playingUrl = channel.url;
        zTitleNow = listTitle;
        zIdNow = listCat;
        zCats = new ArrayList<>();
        for (Cat c : Repo.cats) {
            if (!c.list.isEmpty()) zCats.add(c);
            if (c.id.equals(Repo.CAT_AFR) || c.id.equals(Repo.CAT_FILMS)) zCats.addAll(c.subs);
        }
        zCat = -1;
        for (int i = 0; i < zCats.size(); i++) if (zCats.get(i).id.equals(listCat)) zCat = i;
        zapHead();
        zapA.notifyDataSetChanged();
        Ui.fade(zap, true);
        zList.post(() -> {
            Ui.select(zList, pos);
            if (App.TV || !root.isInTouchMode()) zList.requestFocus();
        });
        keepZap();
    }

    private void zapHead() {
        zTitle.setText(zTitleNow);
        zCount.setText(zapA.list.size() + " chaînes");
    }

    private void zapCat(int d) {
        if (zCats.isEmpty()) return;
        zCat = zCat < 0 ? (d > 0 ? 0 : zCats.size() - 1) : ((zCat + d) % zCats.size() + zCats.size()) % zCats.size();
        Cat c = zCats.get(zCat);
        zTitleNow = c.title;
        zIdNow = c.id;
        zapA.list = c.id.equals(Repo.CAT_FAV) || c.id.equals(Repo.CAT_REC) ? new ArrayList<>(c.list) : Repo.sorted(c.list);
        boolean f = zList.hasFocus();
        zapHead();
        zapA.notifyDataSetChanged();
        Ui.select(zList, Math.max(0, zapA.list.indexOf(channel)));
        if (f) zList.post(() -> zList.requestFocus());
        keepZap();
    }

    private void zapPick(int i) {
        if (i >= zapA.list.size()) return;
        Channel c = zapA.list.get(i);
        channels = zapA.list;
        listTitle = zTitleNow;
        listCat = zIdNow;
        hideZap();
        if (c == channel && !failed) { pos = i; banner(); }
        else play(i);
    }

    private void hideZap() {
        h.removeCallbacks(hideZap);
        if (zap.getVisibility() != View.VISIBLE) return;
        Ui.fade(zap, false);
        if (failed) findViewById(R.id.fNext).requestFocus();
        else root.requestFocus();
    }

    private void keepZap() {
        h.removeCallbacks(hideZap);
        h.postDelayed(hideZap, 15000);
    }

    // ---------- Télécommande ----------

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        if (channel == null) return super.dispatchKeyEvent(e);
        if (zap.getVisibility() == View.VISIBLE) {
            keepZap();
            boolean head = findViewById(R.id.zPrev).hasFocus() || findViewById(R.id.zNext).hasFocus();
            if (k == KeyEvent.KEYCODE_BACK) { if (!down) hideZap(); return true; }
            if (!head && (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT)) {
                if (down) zapCat(k == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1);
                return true;
            }
            return super.dispatchKeyEvent(e);
        }
        if (down && media(k)) return true;
        if (controlsOn()) {
            keepControls();
            if (k == KeyEvent.KEYCODE_BACK) { if (!down) hideControls(); return true; }
            return super.dispatchKeyEvent(e);
        }
        if (k == KeyEvent.KEYCODE_VOLUME_UP || k == KeyEvent.KEYCODE_VOLUME_DOWN) {
            boolean r = super.dispatchKeyEvent(e);
            if (down && !App.TV) h.postDelayed(this::showVolume, 60);
            return r;
        }
        if (failed && failBtns.getVisibility() == View.VISIBLE && (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT
                || k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER)) return super.dispatchKeyEvent(e);
        if (down && direct(k)) return true;
        return super.dispatchKeyEvent(e);
    }

    /** Touches valables partout dans le lecteur. */
    private boolean media(int k) {
        if (k >= KeyEvent.KEYCODE_0 && k <= KeyEvent.KEYCODE_9) return digit(k - KeyEvent.KEYCODE_0);
        if (k >= KeyEvent.KEYCODE_NUMPAD_0 && k <= KeyEvent.KEYCODE_NUMPAD_9) return digit(k - KeyEvent.KEYCODE_NUMPAD_0);
        switch (k) {
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: case KeyEvent.KEYCODE_SPACE: togglePlay(); return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY: if (player != null && !player.getPlayWhenReady()) togglePlay(); return true;
            case KeyEvent.KEYCODE_MEDIA_PAUSE: if (player != null && player.getPlayWhenReady()) togglePlay(); return true;
            case KeyEvent.KEYCODE_MEDIA_STOP: finish(); return true;
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD: jump(30000); return true;
            case KeyEvent.KEYCODE_MEDIA_REWIND: jump(-30000); return true;
            case KeyEvent.KEYCODE_CHANNEL_UP: case KeyEvent.KEYCODE_MEDIA_NEXT: case KeyEvent.KEYCODE_PAGE_UP: step(1); return true;
            case KeyEvent.KEYCODE_CHANNEL_DOWN: case KeyEvent.KEYCODE_MEDIA_PREVIOUS: case KeyEvent.KEYCODE_PAGE_DOWN: step(-1); return true;
            case KeyEvent.KEYCODE_LAST_CHANNEL: lastChannel(); return true;
            case KeyEvent.KEYCODE_MEDIA_AUDIO_TRACK: chooseAudio(); return true;
            case KeyEvent.KEYCODE_GUIDE: showZap(); return true;
            case KeyEvent.KEYCODE_MENU: case KeyEvent.KEYCODE_BOOKMARK: toggleFav(); return true;
            default: return false;
        }
    }

    /** Croix directionnelle quand rien n'est affiché. */
    private boolean direct(int k) {
        switch (k) {
            case KeyEvent.KEYCODE_DPAD_UP: step(-1); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: step(1); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_DPAD_LEFT: showZap(); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: case KeyEvent.KEYCODE_INFO: showControls(); return true;
            default: return false;
        }
    }

    private boolean digit(int d) {
        if (digits.length() >= 4) digits = "";
        digits += d;
        int n = Integer.parseInt(digits);
        osd(digits + (n >= 1 && n <= channels.size() ? "  " + channels.get(n - 1).name : ""));
        h.removeCallbacks(digitGo);
        h.postDelayed(digitGo, 1600);
        return true;
    }

    private void applyDigits() {
        int n = digits.isEmpty() ? 0 : Integer.parseInt(digits);
        digits = "";
        if (n >= 1 && n <= channels.size()) play(n - 1);
        else osd("Pas de chaîne n° " + n);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (zap.getVisibility() == View.VISIBLE) hideZap();
        else if (controlsOn()) hideControls();
        else super.onBackPressed();
    }

    // ---------- Gestes ----------

    private void gestures() {
        root.setFocusable(true);
        final GestureDetector g = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            private float acc;
            private int axis; // 0 inconnu, 1 vertical, 2 horizontal

            @Override public boolean onDown(MotionEvent e) { acc = 0; axis = 0; return true; }

            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                if (zap.getVisibility() == View.VISIBLE) hideZap();
                else if (controlsOn()) hideControls();
                else showControls();
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                float x = e.getX() / root.getWidth();
                if (x < 0.33f) jump(-10000);
                else if (x > 0.67f) jump(10000);
                else togglePlay();
                return true;
            }

            @Override public void onLongPress(MotionEvent e) { showZap(); }

            @Override
            public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) {
                if (a == null || a.getY() < root.getHeight() * 0.08f) return false;
                if (axis == 0) axis = Math.abs(dy) > Math.abs(dx) ? 1 : 2;
                if (axis == 2) { sideways = true; return true; }
                acc += dy;
                float stepPx = root.getHeight() / 18f;
                if (a.getX() > root.getWidth() / 2f) {
                    while (Math.abs(acc) >= stepPx) {
                        volume(acc > 0 ? 1 : -1);
                        acc -= Math.signum(acc) * stepPx;
                    }
                } else {
                    WindowManager.LayoutParams p = getWindow().getAttributes();
                    float v = p.screenBrightness < 0 ? 0.5f : p.screenBrightness;
                    p.screenBrightness = Math.max(0.02f, Math.min(1f, v + dy / root.getHeight()));
                    getWindow().setAttributes(p);
                    osd("Luminosité " + Math.round(p.screenBrightness * 100) + " %");
                }
                return true;
            }
        });
        root.setOnTouchListener((v, e) -> {
            boolean r = g.onTouchEvent(e);
            // Balayer de côté, même lentement : chaîne suivante ou précédente
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { downX = e.getX(); sideways = false; }
            else if (e.getActionMasked() == MotionEvent.ACTION_UP && sideways && Math.abs(e.getX() - downX) > root.getWidth() * 0.15f) {
                sideways = false;
                step(e.getX() < downX ? 1 : -1);
            }
            return r;
        });
    }

    // ---------- Image dans l'image ----------

    private boolean canPip() {
        return Build.VERSION.SDK_INT >= 26 && !App.TV && getPackageManager().hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE);
    }

    private boolean inPip() { return Build.VERSION.SDK_INT >= 24 && isInPictureInPictureMode(); }

    private void pip() {
        if (!canPip() || failed) return;
        try {
            enterPictureInPictureMode(new PictureInPictureParams.Builder().setAspectRatio(new Rational(16, 9)).build());
        } catch (Throwable t) {
            osd("Indisponible sur cet appareil");
        }
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (player != null && player.isPlaying()) pip();
    }

    @Override
    public void onPictureInPictureModeChanged(boolean in, Configuration c) {
        super.onPictureInPictureModeChanged(in, c);
        wasPip = in;
        if (in) {
            for (View v : new View[]{top, controls, zap, osd}) { v.animate().cancel(); v.setVisibility(View.GONE); }
            failBtns.setVisibility(View.GONE);
        } else if (failed) failBtns.setVisibility(View.VISIBLE);
        root.post(this::applyAspect);
    }

    // ---------- Cycle de vie ----------

    @Override
    protected void onStart() {
        super.onStart();
        if (channel == null) return;
        if (player == null) {
            createPlayer();
            play(pos);
        }
        h.removeCallbacks(tick);
        h.post(tick);
        if (net != null && netCb == null) {
            netCb = new ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(Network n) {
                    h.post(() -> { if (failed && player != null && !Repo.isDown(channel)) play(pos); }); // Internet revenu
                }
            };
            try {
                net.registerNetworkCallback(new android.net.NetworkRequest.Builder()
                        .addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET).build(), netCb);
            } catch (Throwable t) {
                netCb = null;
            }
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        h.removeCallbacksAndMessages(null);
        if (net != null && netCb != null) {
            try { net.unregisterNetworkCallback(netCb); } catch (Throwable ignored) { }
            netCb = null;
        }
        if (player != null) {
            player.release();
            player = null;
        }
        if (wasPip) finish(); // petite fenêtre fermée par l'utilisateur
    }

    @Override
    protected void onDestroy() {
        if (current.get() == this) current.clear();
        super.onDestroy();
    }
}
