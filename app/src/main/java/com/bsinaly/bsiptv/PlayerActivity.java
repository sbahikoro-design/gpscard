package com.bsinaly.bsiptv;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.widget.FrameLayout;
import android.widget.SeekBar;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.Tracks;
import androidx.media3.common.VideoSize;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.extractor.DefaultExtractorsFactory;
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

public class PlayerActivity extends Activity {
    /** min, max, avant lecture, après coupure (ms) — Normal / Élevé / Maximum */
    private static final int[][] BUFFER = {
            // Démarrage rapide : la lecture commence dès 1 à 2,5 s de vidéo reçue
            {15000, 30000, 1000, 2500},
            {30000, 60000, 1500, 4000},
            {50000, 120000, 2500, 6000}};
    /** Au-delà, une chaîne qui charge toujours est considérée en panne → lien de secours. */
    private static final long START_TIMEOUT_MS = 20000;
    private static final long ZAP_AUTO_HIDE_MS = 12000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private ExoPlayer player;
    private List<Channel> channels;
    private int position;
    private int audioGroupIndex = -1;
    private boolean warnedNoAudio = false;
    private DefaultExtractorsFactory extractors;
    private Channel playing;
    private boolean everReady = false;
    private int reconnects = 0;
    private final HashSet<String> triedUrls = new HashSet<>();
    private final Runnable startWatchdog = () -> {
        if (player != null && !everReady) onChannelFailed("ne répond pas");
    };

    private SurfaceView surface;
    private TextView loading, chname;
    private View zapPanel;
    private ListView zapList;
    private ZapAdapter zapAdapter;
    private final Runnable hideName = () -> chname.setVisibility(View.GONE);
    private final Runnable hideZapRunnable = this::hideZap;

    // Barre de commandes
    private static final long CTL_AUTO_HIDE_MS = 6000;
    private static final String[] ASPECT_LABELS = {"Ajusté", "Remplir", "Étiré", "16:9", "4:3"};
    private View controls;
    private SeekBar seek;
    private TextView timePos, osd, volLabel;
    private Button timeDur, bPlay, bMute, bAspect;
    private AudioManager audio;
    private boolean userSeeking = false;
    private int aspectMode = 0;
    private int volBeforeMute = -1;
    private VideoSize lastVideoSize;
    private final Runnable hideCtlRunnable = this::hideControls;
    private final Runnable hideOsd = () -> osd.setVisibility(View.GONE);
    private final Runnable progressTick = new Runnable() {
        @Override
        public void run() {
            updateProgress();
            if (controls.getVisibility() == View.VISIBLE) handler.postDelayed(this, 500);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_player);
        surface = findViewById(R.id.player);
        loading = findViewById(R.id.loading);
        chname = findViewById(R.id.chname);
        zapPanel = findViewById(R.id.zapPanel);
        zapList = findViewById(R.id.zapList);
        TextView zapTitle = findViewById(R.id.zapTitle);
        Button audioBtn = findViewById(R.id.audioBtn);

        channels = Playlist.get();
        position = getIntent().getIntExtra("position", 0);
        if (channels == null || channels.isEmpty()) {
            // L'appli a été relancée par le système : on revient proprement à la liste
            finish();
            return;
        }

        zapTitle.setText("📺 " + Playlist.title() + "  ·  " + channels.size());
        zapAdapter = new ZapAdapter();
        zapList.setAdapter(zapAdapter);
        zapList.setOnItemClickListener((p, v, i, id) -> {
            hideZap();
            if (i != position) playAt(i);
        });
        audioBtn.setOnClickListener(v -> cycleAudio());

        setupControls();
        setupGestures();

        setupPlayer();
        playAt(position);
    }

    // ---------- Lecteur ----------

    private void setupPlayer() {
        int bi = getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE).getInt(MainActivity.KEY_BUFFER, 1);
        if (bi < 0 || bi >= BUFFER.length) bi = 0;
        int[] bf = BUFFER[bi];

        // Décodeurs : ceux du téléphone d'abord, puis FFmpeg (AC3, E-AC3, DTS, TrueHD…)
        // quand le téléphone ne sait pas décoder le son → plus de films muets.
        DefaultRenderersFactory renderers = new DefaultRenderersFactory(this)
                .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
                .setEnableDecoderFallback(true);

        extractors = new DefaultExtractorsFactory()
                .setTsExtractorFlags(DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES
                        | DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS)
                .setConstantBitrateSeekingEnabled(true);

        player = new ExoPlayer.Builder(this, renderers)
                .setLoadControl(new DefaultLoadControl.Builder()
                        .setPrioritizeTimeOverSizeThresholds(true)
                        .setBufferDurationsMs(bf[0], bf[1], bf[2], bf[3]).build())
                .build();
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                .setPreferredAudioLanguages("fr", "fra", "fre", "en")
                .build());
        player.setVideoSurfaceView(surface);
        player.addListener(new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_BUFFERING) {
                    loading.setText("Chargement...");
                    loading.setVisibility(View.VISIBLE);
                } else if (state == Player.STATE_READY) {
                    loading.setVisibility(View.GONE);
                    everReady = true;
                    handler.removeCallbacks(startWatchdog);
                } else if (state == Player.STATE_ENDED) {
                    loading.setText("Flux terminé.\nOK : liste des chaînes");
                    loading.setVisibility(View.VISIBLE);
                }
            }

            @Override
            public void onPlayerError(PlaybackException e) {
                if (e.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW && player != null) {
                    // Direct en retard : on se recale sur le direct
                    player.seekToDefaultPosition();
                    player.prepare();
                    return;
                }
                onChannelFailed("erreur");
            }

            @Override
            public void onTracksChanged(Tracks tracks) {
                checkAudio(tracks);
            }

            @Override
            public void onVideoSizeChanged(VideoSize size) {
                lastVideoSize = size;
                applyAspect();
            }

            @Override
            public void onIsPlayingChanged(boolean playing) {
                updatePlayButton();
            }
        });
        player.setPlayWhenReady(true);
    }

    private void playAt(int i) {
        if (player == null || channels.isEmpty()) return;
        if (i < 0) i = channels.size() - 1;
        if (i >= channels.size()) i = 0;
        position = i;
        audioGroupIndex = -1;
        warnedNoAudio = false;
        lastVideoSize = null;
        // On oublie le choix de piste audio de la chaîne précédente
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_AUDIO).build());
        showName();
        Channel c = channels.get(i);
        recordWatched(c.url);
        triedUrls.clear();
        reconnects = 0;
        startStream(c);
        if (zapAdapter != null) zapAdapter.notifyDataSetChanged();
    }

    /** Lance un flux avec les en-têtes que son serveur exige (agent, page d'origine). */
    private void startStream(Channel c) {
        playing = c;
        everReady = false;
        triedUrls.add(c.url);
        loading.setText("Chargement...");
        loading.setVisibility(View.VISIBLE);
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setUserAgent(c.userAgent != null && c.userAgent.length() > 0 ? c.userAgent : Epg.UA)
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(10000)
                .setReadTimeoutMs(15000);
        if (c.referer != null && c.referer.length() > 0) {
            java.util.HashMap<String, String> h = new java.util.HashMap<>();
            h.put("Referer", c.referer);
            String origin = c.referer.replaceAll("^(https?://[^/]+).*$", "$1");
            h.put("Origin", origin);
            http.setDefaultRequestProperties(h);
        }
        MediaItem.Builder mb = new MediaItem.Builder().setUri(c.url);
        String low = c.url.toLowerCase(Locale.ROOT);
        if (low.contains("m3u8")) mb.setMimeType(MimeTypes.APPLICATION_M3U8);
        else if (low.contains(".mpd")) mb.setMimeType(MimeTypes.APPLICATION_MPD);
        player.setMediaSource(new DefaultMediaSourceFactory(new DefaultDataSource.Factory(this, http), extractors)
                .createMediaSource(mb.build()));
        player.prepare();
        player.play();
        handler.removeCallbacks(startWatchdog);
        handler.postDelayed(startWatchdog, START_TIMEOUT_MS);
    }

    /** Chaîne en panne : on essaie un autre lien de la même chaîne, sinon on prévient. */
    private void onChannelFailed(String why) {
        handler.removeCallbacks(startWatchdog);
        if (playing != null && everReady && reconnects < 3) {
            // Coupure en cours de lecture : on se reconnecte au même flux
            reconnects++;
            final Channel c = playing;
            loading.setText("Reconnexion…");
            loading.setVisibility(View.VISIBLE);
            handler.postDelayed(() -> { if (player != null && playing == c) startStream(c); }, 1500);
            return;
        }
        if (playing != null && !everReady) {
            Channel alt = findAlternate(playing);
            if (alt != null) {
                loading.setText("Lien de secours…");
                loading.setVisibility(View.VISIBLE);
                startStream(alt);
                return;
            }
        }
        if (player != null) player.stop();
        loading.setText(("ne répond pas".equals(why) ? "Cette chaîne ne répond pas." : "Chaîne indisponible pour le moment.")
                + "\nHaut / Bas : chaîne suivante  ·  OK : liste");
        loading.setVisibility(View.VISIBLE);
    }

    private static String baseName(String n) {
        if (n == null) return "";
        return Genres.simplify(n.replaceAll("\\(.*?\\)|\\[.*?\\]", "")).replaceAll("[^a-z0-9]", "");
    }

    private Channel findAlternate(Channel c) {
        String id = c.normId, bn = baseName(c.name);
        for (Channel o : channels) {
            if (o.url == null || triedUrls.contains(o.url)) continue;
            boolean same = (id != null && id.length() > 0 && id.equals(o.normId))
                    || (bn.length() > 2 && bn.equals(baseName(o.name)));
            if (same) return o;
        }
        return null;
    }

    // ---------- Son ----------

    private List<Tracks.Group> audioGroups() {
        ArrayList<Tracks.Group> out = new ArrayList<>();
        if (player == null) return out;
        for (Tracks.Group g : player.getCurrentTracks().getGroups()) {
            if (g.getType() == C.TRACK_TYPE_AUDIO) out.add(g);
        }
        return out;
    }

    private void checkAudio(Tracks tracks) {
        if (warnedNoAudio) return;
        boolean hasAudio = false, playable = false;
        String codec = null;
        for (Tracks.Group g : tracks.getGroups()) {
            if (g.getType() != C.TRACK_TYPE_AUDIO) continue;
            hasAudio = true;
            if (g.isSupported()) playable = true;
            if (codec == null && g.length > 0) codec = g.getTrackFormat(0).sampleMimeType;
        }
        if (hasAudio && !playable) {
            warnedNoAudio = true;
            toastBig("🔇 Format du son non pris en charge" + (codec != null ? " (" + codec.replace("audio/", "") + ")" : ""));
        }
    }

    /** Passe à la piste audio suivante (langue ou version du son). */
    private void cycleAudio() {
        List<Tracks.Group> groups = audioGroups();
        ArrayList<Tracks.Group> ok = new ArrayList<>();
        for (Tracks.Group g : groups) if (g.isSupported()) ok.add(g);
        if (ok.isEmpty()) {
            toastBig(groups.isEmpty() ? "🔇 Cette chaîne n'a pas de son" : "🔇 Format du son non pris en charge");
            return;
        }
        if (ok.size() == 1) {
            toastBig("🔊 Une seule piste audio : " + describe(ok.get(0).getTrackFormat(0)));
            return;
        }
        int cur = audioGroupIndex;
        if (cur < 0) {
            for (int k = 0; k < ok.size(); k++) if (ok.get(k).isSelected()) cur = k;
        }
        int next = (cur + 1) % ok.size();
        audioGroupIndex = next;
        Tracks.Group g = ok.get(next);
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                .setOverrideForType(new TrackSelectionOverride(g.getMediaTrackGroup(), 0))
                .build());
        toastBig("🔊 Piste " + (next + 1) + "/" + ok.size() + " : " + describe(g.getTrackFormat(0)));
    }

    private static String describe(Format f) {
        StringBuilder sb = new StringBuilder();
        if (f.label != null) sb.append(f.label);
        else if (f.language != null && !"und".equals(f.language)) sb.append(new Locale(f.language).getDisplayLanguage(Locale.FRENCH));
        else sb.append("Son");
        if (f.sampleMimeType != null) sb.append(" (").append(f.sampleMimeType.replace("audio/", "")).append(")");
        return sb.toString();
    }

    private void toastBig(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    // ---------- Historique et favoris ----------

    private void recordWatched(String url) {
        if (url == null) return;
        SharedPreferences p = getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE);
        String old = p.getString(MainActivity.KEY_RECENTS, "");
        ArrayList<String> list = new ArrayList<>();
        list.add(url);
        if (old.length() > 0) {
            for (String u : old.split("\n")) {
                if (u.length() > 0 && !u.equals(url) && list.size() < 40) list.add(u);
            }
        }
        p.edit().putString("last_url", url).putString(MainActivity.KEY_RECENTS, String.join("\n", list)).apply();
    }

    private void toggleFavCurrent() {
        if (position < 0 || position >= channels.size()) return;
        String url = channels.get(position).url;
        if (url == null) return;
        SharedPreferences p = getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE);
        HashSet<String> favs = new HashSet<>(p.getStringSet(MainActivity.KEY_FAVS, new HashSet<>()));
        String msg;
        if (favs.contains(url)) {
            favs.remove(url);
            msg = "Retiré des favoris";
        } else {
            favs.add(url);
            msg = "⭐ Ajouté aux favoris";
        }
        p.edit().putStringSet(MainActivity.KEY_FAVS, favs).apply();
        chname.setText(msg);
        chname.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideName);
        handler.postDelayed(hideName, 2500);
    }

    // ---------- Bandeau du nom de la chaîne ----------

    private void showName() {
        if (position < 0 || position >= channels.size()) return;
        Channel c = channels.get(position);
        StringBuilder sb = new StringBuilder();
        sb.append(position + 1).append(".  ").append(c.name);
        Epg.Slot s = Epg.get(c.normId);
        if (s != null) {
            if (s.nowTitle != null) {
                sb.append("\n● En ce moment : ").append(s.nowTitle);
                if (s.nowStop > 0) sb.append("  (→ ").append(Epg.hhmm(s.nowStop)).append(")");
            }
            if (s.nextTitle != null) {
                sb.append("\n○ À suivre : ").append(s.nextTitle);
                if (s.nextStart > 0) sb.append("  (").append(Epg.hhmm(s.nextStart)).append(")");
            }
        }
        sb.append("\nOK : liste des chaînes  ·  ► : commandes");
        chname.setText(sb.toString());
        chname.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideName);
        handler.postDelayed(hideName, 4000);
    }

    // ---------- Barre de commandes ----------

    private void setupControls() {
        audio = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        controls = findViewById(R.id.controls);
        seek = findViewById(R.id.seek);
        timePos = findViewById(R.id.timePos);
        timeDur = findViewById(R.id.timeDur);
        osd = findViewById(R.id.osd);
        volLabel = findViewById(R.id.volLabel);
        bPlay = findViewById(R.id.bPlay);
        bMute = findViewById(R.id.bMute);
        bAspect = findViewById(R.id.bAspect);
        seek.setKeyProgressIncrement(10);

        bPlay.setOnClickListener(v -> togglePlay());
        findViewById(R.id.bRew).setOnClickListener(v -> seekBy(-10000));
        findViewById(R.id.bFwd).setOnClickListener(v -> seekBy(10000));
        findViewById(R.id.bVolDown).setOnClickListener(v -> changeVolume(-1));
        findViewById(R.id.bVolUp).setOnClickListener(v -> changeVolume(1));
        bMute.setOnClickListener(v -> toggleMute());
        bAspect.setOnClickListener(v -> {
            aspectMode = (aspectMode + 1) % ASPECT_LABELS.length;
            getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE).edit().putInt("aspect", aspectMode).apply();
            applyAspect();
            showOsd("⛶ " + ASPECT_LABELS[aspectMode]);
        });
        findViewById(R.id.bAudio).setOnClickListener(v -> cycleAudio());
        findViewById(R.id.bList).setOnClickListener(v -> {
            hideControls();
            showZap();
        });
        findViewById(R.id.bFav).setOnClickListener(v -> toggleFavCurrent());
        timeDur.setOnClickListener(v -> {
            // « DIRECT » : revenir au direct
            if (player != null && player.isCurrentMediaItemLive()) {
                player.seekToDefaultPosition();
                player.play();
                showOsd("● Retour au direct");
            }
        });
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                if (!fromUser || player == null) return;
                long d = player.getDuration();
                if (d == C.TIME_UNSET || d <= 0) return;
                long to = d * p / 1000;
                timePos.setText(fmt(to));
                if (!userSeeking) player.seekTo(to); // télécommande : Gauche / Droite
                armCtlTimer();
            }

            @Override
            public void onStartTrackingTouch(SeekBar sb) {
                userSeeking = true;
                handler.removeCallbacks(hideCtlRunnable);
            }

            @Override
            public void onStopTrackingTouch(SeekBar sb) {
                userSeeking = false;
                if (player != null) {
                    long d = player.getDuration();
                    if (d != C.TIME_UNSET && d > 0) player.seekTo(d * sb.getProgress() / 1000);
                }
                armCtlTimer();
            }
        });
        aspectMode = getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE).getInt("aspect", 0);
        if (aspectMode < 0 || aspectMode >= ASPECT_LABELS.length) aspectMode = 0;
        bAspect.setText("⛶ " + ASPECT_LABELS[aspectMode]);
        updateVolumeLabel();
    }

    private boolean controlsVisible() {
        return controls.getVisibility() == View.VISIBLE;
    }

    private void showControls(boolean focusPlay) {
        if (zapVisible()) hideZap();
        controls.setVisibility(View.VISIBLE);
        updateProgress();
        updatePlayButton();
        updateVolumeLabel();
        if (focusPlay) bPlay.requestFocus();
        handler.removeCallbacks(progressTick);
        handler.post(progressTick);
        armCtlTimer();
    }

    private void hideControls() {
        handler.removeCallbacks(hideCtlRunnable);
        handler.removeCallbacks(progressTick);
        controls.setVisibility(View.GONE);
    }

    private void armCtlTimer() {
        handler.removeCallbacks(hideCtlRunnable);
        handler.postDelayed(hideCtlRunnable, CTL_AUTO_HIDE_MS);
    }

    private void togglePlay() {
        if (player == null) return;
        if (player.isPlaying()) {
            player.pause();
            showOsd("⏸ Pause");
        } else {
            if (player.getPlaybackState() == Player.STATE_IDLE) player.prepare();
            if (player.getPlaybackState() == Player.STATE_ENDED) player.seekToDefaultPosition();
            player.play();
            showOsd("▶ Lecture");
        }
        updatePlayButton();
    }

    private void updatePlayButton() {
        if (bPlay == null || player == null) return;
        bPlay.setText(player.getPlayWhenReady() ? "⏸ Pause" : "▶ Lecture");
    }

    private void seekBy(long ms) {
        if (player == null || !player.isCurrentMediaItemSeekable()) {
            showOsd("Avance / retour impossible sur ce flux");
            return;
        }
        long d = player.getDuration();
        long to = Math.max(0, player.getCurrentPosition() + ms);
        if (d != C.TIME_UNSET && d > 0) to = Math.min(to, d);
        player.seekTo(to);
        showOsd((ms < 0 ? "⏪ " : "⏩ ") + fmt(to));
        updateProgress();
    }

    private void updateProgress() {
        if (player == null || seek == null) return;
        long d = player.getDuration();
        long pos = player.getCurrentPosition();
        boolean live = player.isCurrentMediaItemLive();
        boolean seekable = d != C.TIME_UNSET && d > 0 && player.isCurrentMediaItemSeekable();
        seek.setEnabled(seekable);
        if (seekable) {
            if (!userSeeking) {
                seek.setProgress((int) (pos * 1000 / d));
                seek.setSecondaryProgress((int) (player.getBufferedPosition() * 1000 / d));
            }
            if (live) {
                long behind = Math.max(0, d - pos);
                timePos.setText(behind < 15000 ? "● DIRECT" : "−" + fmt(behind));
                timeDur.setText("● DIRECT");
            } else {
                if (!userSeeking) timePos.setText(fmt(pos));
                timeDur.setText(fmt(d));
            }
        } else {
            seek.setProgress(live ? 1000 : 0);
            seek.setSecondaryProgress(0);
            timePos.setText(live ? "● DIRECT" : fmt(pos));
            timeDur.setText(live ? "● DIRECT" : "--:--");
        }
    }

    private static String fmt(long ms) {
        long t = Math.max(0, ms / 1000);
        long h = t / 3600, m = (t % 3600) / 60, sec = t % 60;
        return h > 0 ? String.format(Locale.US, "%d:%02d:%02d", h, m, sec)
                : String.format(Locale.US, "%02d:%02d", m, sec);
    }

    // ---------- Volume ----------

    private void changeVolume(int dir) {
        if (audio == null) return;
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                dir > 0 ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER, 0);
        volBeforeMute = -1;
        updateVolumeLabel();
        showOsd("🔊 " + volumePercent() + " %");
    }

    private void toggleMute() {
        if (audio == null) return;
        int cur = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        if (cur > 0) {
            volBeforeMute = cur;
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0);
            showOsd("🔇 Son coupé");
        } else {
            int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, volBeforeMute > 0 ? volBeforeMute : Math.max(1, max / 2), 0);
            volBeforeMute = -1;
            showOsd("🔊 " + volumePercent() + " %");
        }
        updateVolumeLabel();
    }

    private int volumePercent() {
        int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        return max <= 0 ? 0 : Math.round(100f * audio.getStreamVolume(AudioManager.STREAM_MUSIC) / max);
    }

    private void updateVolumeLabel() {
        if (audio == null || volLabel == null) return;
        int p = volumePercent();
        volLabel.setText(p + " %");
        bMute.setText(p == 0 ? "🔈 Son" : "🔇 Muet");
    }

    private void showOsd(String s) {
        osd.setText(s);
        osd.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideOsd);
        handler.postDelayed(hideOsd, 1200);
    }

    // ---------- Format de l'image ----------

    private void applyAspect() {
        if (bAspect != null) bAspect.setText("⛶ " + ASPECT_LABELS[aspectMode]);
        View root = findViewById(R.id.root);
        int W = root.getWidth(), H = root.getHeight();
        if (W == 0 || H == 0) {
            root.post(this::applyAspect);
            return;
        }
        float ratio;
        VideoSize vs = lastVideoSize;
        if (aspectMode == 3) ratio = 16f / 9f;
        else if (aspectMode == 4) ratio = 4f / 3f;
        else if (vs != null && vs.width > 0 && vs.height > 0) ratio = vs.width * vs.pixelWidthHeightRatio / vs.height;
        else ratio = 16f / 9f;
        int w, h;
        if (aspectMode == 2) { // Étiré : tout l'écran
            w = W;
            h = H;
        } else if (aspectMode == 1) { // Remplir : tout l'écran, l'image déborde
            if ((float) W / H > ratio) { w = W; h = Math.round(W / ratio); }
            else { h = H; w = Math.round(H * ratio); }
        } else { // Ajusté, 16:9, 4:3 : toute l'image visible
            if ((float) W / H > ratio) { h = H; w = Math.round(H * ratio); }
            else { w = W; h = Math.round(W / ratio); }
        }
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h);
        lp.gravity = android.view.Gravity.CENTER;
        surface.setLayoutParams(lp);
    }

    // ---------- Gestes (téléphone) ----------

    private void setupGestures() {
        final View root = findViewById(R.id.root);
        final GestureDetector gd = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            private float accum = 0;
            private boolean vertical = false;

            @Override
            public boolean onDown(MotionEvent e) {
                accum = 0;
                vertical = false;
                return true;
            }

            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                if (zapVisible()) hideZap();
                else if (controlsVisible()) hideControls();
                else showControls(false);
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                // Double appui : à gauche −10 s, à droite +10 s, au centre lecture / pause
                float x = e.getX() / root.getWidth();
                if (x < 0.35f) seekBy(-10000);
                else if (x > 0.65f) seekBy(10000);
                else togglePlay();
                return true;
            }

            @Override
            public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy) {
                if (e1 == null) return false;
                if (!vertical && Math.abs(dy) > Math.abs(dx) * 1.5f) vertical = true;
                if (!vertical) return false;
                accum += dy;
                float step = root.getHeight() / 15f;
                if (e1.getX() > root.getWidth() / 2f) {
                    // Moitié droite : volume
                    while (Math.abs(accum) >= step) {
                        changeVolume(accum > 0 ? 1 : -1);
                        accum -= Math.signum(accum) * step;
                    }
                } else {
                    // Moitié gauche : luminosité
                    WindowManager.LayoutParams lp = getWindow().getAttributes();
                    float b = lp.screenBrightness < 0 ? 0.5f : lp.screenBrightness;
                    b = Math.max(0.02f, Math.min(1f, b + dy / root.getHeight()));
                    lp.screenBrightness = b;
                    getWindow().setAttributes(lp);
                    showOsd("☀ " + Math.round(b * 100) + " %");
                }
                return true;
            }
        });
        root.setOnTouchListener((v, ev) -> gd.onTouchEvent(ev));
    }

    /** Touches multimédia de la télécommande, valables partout. */
    private boolean handleMediaKey(int k) {
        switch (k) {
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_SPACE:
                togglePlay();
                return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY:
                if (player != null && !player.isPlaying()) togglePlay();
                return true;
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
                if (player != null && player.isPlaying()) togglePlay();
                return true;
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                seekBy(30000);
                return true;
            case KeyEvent.KEYCODE_MEDIA_REWIND:
                seekBy(-30000);
                return true;
            case KeyEvent.KEYCODE_VOLUME_MUTE:
                toggleMute();
                return true;
            default:
                return false;
        }
    }

    @Override
    public boolean onKeyUp(int k, KeyEvent e) {
        if (k == KeyEvent.KEYCODE_VOLUME_UP || k == KeyEvent.KEYCODE_VOLUME_DOWN) {
            // Le système règle le volume ; on met à jour l'affichage
            updateVolumeLabel();
            showOsd("🔊 " + volumePercent() + " %");
        }
        return super.onKeyUp(k, e);
    }

    // ---------- Liste de zapping ----------

    private boolean zapVisible() {
        return zapPanel.getVisibility() == View.VISIBLE;
    }

    private void showZap() {
        handler.removeCallbacks(hideName);
        chname.setVisibility(View.GONE);
        zapAdapter.notifyDataSetChanged();
        zapPanel.setVisibility(View.VISIBLE);
        zapList.requestFocus();
        zapList.setSelectionFromTop(position, zapList.getHeight() / 3);
        zapList.post(() -> {
            zapList.requestFocus();
            zapList.setSelectionFromTop(position, zapList.getHeight() / 3);
        });
        armZapTimer();
    }

    private void hideZap() {
        handler.removeCallbacks(hideZapRunnable);
        zapPanel.setVisibility(View.GONE);
    }

    private void armZapTimer() {
        handler.removeCallbacks(hideZapRunnable);
        handler.postDelayed(hideZapRunnable, ZAP_AUTO_HIDE_MS);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int kc = e.getKeyCode();
        if (e.getAction() == KeyEvent.ACTION_DOWN && handleMediaKey(kc)) return true;
        if (!zapVisible() && controlsVisible()) {
            armCtlTimer();
            if (kc == KeyEvent.KEYCODE_BACK) {
                if (e.getAction() == KeyEvent.ACTION_DOWN) hideControls();
                return true;
            }
            return super.dispatchKeyEvent(e);
        }
        if (zapVisible()) {
            armZapTimer();
            int k = e.getKeyCode();
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                if (k == KeyEvent.KEYCODE_BACK || k == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    hideZap();
                    return true;
                }
                if (k == KeyEvent.KEYCODE_CHANNEL_UP || k == KeyEvent.KEYCODE_CHANNEL_DOWN
                        || k == KeyEvent.KEYCODE_PAGE_UP || k == KeyEvent.KEYCODE_PAGE_DOWN) {
                    int step = Math.max(1, zapList.getLastVisiblePosition() - zapList.getFirstVisiblePosition());
                    int sel = Math.max(0, zapList.getSelectedItemPosition());
                    boolean up = k == KeyEvent.KEYCODE_CHANNEL_UP || k == KeyEvent.KEYCODE_PAGE_UP;
                    int to = Math.max(0, Math.min(channels.size() - 1, sel + (up ? -step : step)));
                    zapList.setSelection(to);
                    return true;
                }
            } else if (e.getAction() == KeyEvent.ACTION_UP && (k == KeyEvent.KEYCODE_BACK || k == KeyEvent.KEYCODE_DPAD_RIGHT)) {
                return true;
            }
        }
        return super.dispatchKeyEvent(e);
    }

    @Override
    public boolean onKeyDown(int k, KeyEvent e) {
        if (zapVisible() || controlsVisible()) return super.onKeyDown(k, e);
        switch (k) {
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_CHANNEL_UP:
                playAt(position - 1);
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_CHANNEL_DOWN:
                playAt(position + 1);
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_GUIDE:
                showZap();
                return true;
            case KeyEvent.KEYCODE_INFO:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                showName();
                showControls(true);
                return true;
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_BOOKMARK:
                toggleFavCurrent();
                return true;
            case KeyEvent.KEYCODE_MEDIA_AUDIO_TRACK:
                cycleAudio();
                return true;
            default:
                return super.onKeyDown(k, e);
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (zapVisible()) {
            hideZap();
            return;
        }
        if (controlsVisible()) {
            hideControls();
            return;
        }
        super.onBackPressed();
    }

    private class ZapAdapter extends BaseAdapter {
        private final LayoutInflater inf = LayoutInflater.from(PlayerActivity.this);

        @Override
        public int getCount() {
            return channels.size();
        }

        @Override
        public Object getItem(int i) {
            return channels.get(i);
        }

        @Override
        public long getItemId(int i) {
            return i;
        }

        @Override
        public View getView(int i, View v, ViewGroup parent) {
            if (v == null) v = inf.inflate(R.layout.row_zap, parent, false);
            Channel c = channels.get(i);
            TextView name = v.findViewById(R.id.zapName);
            TextView epg = v.findViewById(R.id.zapEpg);
            boolean playing = i == position;
            name.setText((playing ? "▶ " : "") + (i + 1) + ".  " + c.name);
            name.setTextColor(playing ? 0xFF4FC3F7 : 0xFFECEFF1);
            Epg.Slot s = Epg.get(c.normId);
            if (s != null && s.nowTitle != null) {
                epg.setText("● " + s.nowTitle);
                epg.setVisibility(View.VISIBLE);
            } else {
                epg.setVisibility(View.GONE);
            }
            return v;
        }
    }

    // ---------- Cycle de vie ----------

    @Override
    protected void onStart() {
        super.onStart();
        if (player == null && channels != null && !channels.isEmpty()) {
            setupPlayer();
            playAt(position);
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        handler.removeCallbacksAndMessages(null);
        if (player != null) {
            player.release();
            player = null;
        }
    }
}
