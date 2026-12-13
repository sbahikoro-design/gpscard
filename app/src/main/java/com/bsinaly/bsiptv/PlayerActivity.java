package com.bsinaly.bsiptv;

import android.app.Activity;
import android.content.SharedPreferences;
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
            {15000, 30000, 2500, 5000},
            {30000, 60000, 5000, 10000},
            {60000, 120000, 7500, 15000}};
    private static final long ZAP_AUTO_HIDE_MS = 12000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private ExoPlayer player;
    private List<Channel> channels;
    private int position;
    private int audioGroupIndex = -1;
    private boolean warnedNoAudio = false;

    private SurfaceView surface;
    private TextView loading, chname;
    private View zapPanel;
    private ListView zapList;
    private ZapAdapter zapAdapter;
    private final Runnable hideName = () -> chname.setVisibility(View.GONE);
    private final Runnable hideZapRunnable = this::hideZap;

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

        // Appui sur l'écran (téléphone) : ouvre ou ferme la liste des chaînes
        findViewById(R.id.root).setOnClickListener(v -> {
            if (zapPanel.getVisibility() == View.VISIBLE) hideZap();
            else showZap();
        });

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

        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setUserAgent(Epg.UA)
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(15000)
                .setReadTimeoutMs(20000);
        DefaultExtractorsFactory extractors = new DefaultExtractorsFactory()
                .setTsExtractorFlags(DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES
                        | DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS)
                .setConstantBitrateSeekingEnabled(true);
        DefaultMediaSourceFactory sources = new DefaultMediaSourceFactory(
                new DefaultDataSource.Factory(this, http), extractors);

        player = new ExoPlayer.Builder(this, renderers)
                .setMediaSourceFactory(sources)
                .setLoadControl(new DefaultLoadControl.Builder()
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
                loading.setText("Erreur de lecture.\nOK : liste des chaînes  ·  Haut / Bas : changer");
                loading.setVisibility(View.VISIBLE);
            }

            @Override
            public void onTracksChanged(Tracks tracks) {
                checkAudio(tracks);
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
        // On oublie le choix de piste audio de la chaîne précédente
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_AUDIO).build());
        loading.setText("Chargement...");
        loading.setVisibility(View.VISIBLE);
        showName();
        Channel c = channels.get(i);
        recordWatched(c.url);
        MediaItem.Builder mb = new MediaItem.Builder().setUri(c.url);
        String low = c.url.toLowerCase(Locale.ROOT);
        if (low.contains(".m3u8") || low.contains("m3u8")) mb.setMimeType(MimeTypes.APPLICATION_M3U8);
        player.setMediaItem(mb.build());
        player.prepare();
        player.play();
        if (zapAdapter != null) zapAdapter.notifyDataSetChanged();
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
        sb.append("\nOK : liste des chaînes");
        chname.setText(sb.toString());
        chname.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideName);
        handler.postDelayed(hideName, 4000);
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
        if (zapVisible()) return super.onKeyDown(k, e);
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
