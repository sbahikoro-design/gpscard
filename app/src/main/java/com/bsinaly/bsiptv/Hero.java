package com.bsinaly.bsiptv;

import android.app.ActivityManager;
import android.content.Context;
import android.net.ConnectivityManager;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.media3.common.C;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;

/** Chaîne à la une. Sur la télé, elle suit la vignette choisie et montre un aperçu en direct, sans le son. */
final class Hero {
    final View view;
    private final View back, shade;
    private final ImageView logo;
    private final TextureView video;
    private final TextView where, name, now, next;
    private final ProgressBar prog;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private ExoPlayer player;
    private Channel shown;
    private boolean active = false;
    private final Runnable startPreview = this::preview;

    Hero(Context c, ViewGroup parent) {
        view = LayoutInflater.from(c).inflate(R.layout.hero, parent, false);
        back = view.findViewById(R.id.hBack);
        shade = view.findViewById(R.id.hShade);
        logo = view.findViewById(R.id.hLogo);
        video = view.findViewById(R.id.hVideo);
        where = view.findViewById(R.id.hWhere);
        name = view.findViewById(R.id.hName);
        now = view.findViewById(R.id.hNow);
        next = view.findViewById(R.id.hNext);
        prog = view.findViewById(R.id.hProg);
    }

    /** Réglage pour la télé : aperçu 16:9 à droite, pas de boutons. */
    void tv(int heightPx) {
        view.findViewById(R.id.hBtns).setVisibility(View.GONE);
        video.setLayoutParams(new FrameLayout.LayoutParams(heightPx * 16 / 9, heightPx, Gravity.RIGHT));
        name.setPadding(0, name.getPaddingTop(), heightPx * 5 / 4, 0);
        now.setPadding(0, now.getPaddingTop(), heightPx * 5 / 4, 0);
        next.setPadding(0, next.getPaddingTop(), heightPx * 5 / 4, 0);
    }

    /** Téléphone tenu droit : le logo en haut, le texte en dessous. */
    void portrait() {
        Context c = view.getContext();
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(Ui.dp(c, 210), Ui.dp(c, 112), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        p.topMargin = Ui.dp(c, 34);
        logo.setLayoutParams(p);
        android.widget.LinearLayout box = view.findViewById(R.id.hBox);
        box.setGravity(Gravity.BOTTOM);
        box.setPadding(box.getPaddingLeft(), 0, box.getPaddingRight(), Ui.dp(c, 12));
        shade.setBackgroundResource(R.drawable.hero_shade_v);
    }

    Channel channel() { return shown; }

    void show(Channel c) {
        if (c == null) return;
        boolean same = c == shown;
        shown = c;
        name.setText(c.name);
        String q = c.quality();
        where.setText((c.country != null ? Africa.label(c.country) : c.groups.length > 0 ? Repo.mapGroup(c.groups[0]) : "Général")
                + (q.isEmpty() ? "" : "  ·  " + q));
        Epg.Slot s = Epg.get(c.normId);
        int p = Epg.progress(s);
        now.setText(p >= 0 ? s.nowTitle : Repo.isDown(c) ? "Ne répondait pas la dernière fois" : "");
        now.setVisibility(now.length() == 0 ? View.GONE : View.VISIBLE);
        prog.setVisibility(p >= 0 ? View.VISIBLE : View.GONE);
        prog.setProgress(Math.max(0, p));
        boolean n = s != null && s.nextTitle != null;
        next.setText(n ? "À suivre à " + Epg.hhmm(s.nextStart) + " : " + s.nextTitle : "");
        next.setVisibility(n ? View.VISIBLE : View.GONE);
        if (same) return;
        int[] t = ImageLoader.tint(c);
        back.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.RIGHT_LEFT, new int[]{t[0], t[1]}));
        ImageLoader.poster(c, logo);
        stopPreview();
        if (active && App.TV) handler.postDelayed(startPreview, 1300);
    }

    void active(boolean on) {
        active = on;
        stopPreview();
        if (on && App.TV && shown != null) handler.postDelayed(startPreview, 1300);
    }

    static boolean previewDefault(Context c) {
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        return am == null || !am.isLowRamDevice();
    }

    private void preview() {
        Context c = view.getContext();
        if (!active || shown == null || player != null || Repo.isDown(shown)) return;
        if (!Repo.prefs.getBoolean("preview", previewDefault(c))) return;
        ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm != null && cm.isActiveNetworkMetered()) return; // pas d'aperçu sur un forfait limité
        try {
            final ExoPlayer p = new ExoPlayer.Builder(c.getApplicationContext(), Streams.renderers(c))
                    .setLoadControl(new DefaultLoadControl.Builder().setBufferDurationsMs(6000, 10000, 1000, 2000).build()).build();
            player = p;
            p.setTrackSelectionParameters(p.getTrackSelectionParameters().buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).setMaxVideoSize(960, 540).build());
            p.setVideoTextureView(video);
            p.addListener(new Player.Listener() {
                @Override
                public void onRenderedFirstFrame() {
                    if (player != p) return;
                    video.animate().alpha(1f).setDuration(350).start();
                    logo.animate().alpha(0f).setDuration(350).start();
                }

                @Override
                public void onPlayerError(PlaybackException e) { if (player == p) stopPreview(); }
            });
            p.setMediaSource(Streams.source(c, shown));
            p.prepare();
            p.play();
        } catch (Throwable t) {
            stopPreview();
        }
    }

    private void stopPreview() {
        handler.removeCallbacks(startPreview);
        video.animate().cancel();
        video.setAlpha(0f);
        logo.animate().cancel();
        logo.setAlpha(1f);
        if (player != null) {
            ExoPlayer p = player;
            player = null;
            p.release();
        }
    }
}
