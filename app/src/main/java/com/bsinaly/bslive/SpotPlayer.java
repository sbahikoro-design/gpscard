package com.bsinaly.bslive;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaPlayer;
import android.net.Uri;
import android.view.Surface;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;

/** Passe un spot vidéo dans le direct : image vers le compositeur, son décodé vers le mélangeur. */
final class SpotPlayer {
    private final Context cx; private final Compositor comp; private final MixMic mic; private final Runnable end;
    private MediaPlayer mp; private volatile boolean on = true;
    SpotPlayer(Context c, Compositor k, MixMic m, Runnable onEnd) { cx = c; comp = k; mic = m; end = onEnd; }

    boolean play(Uri uri) {
        Surface sf = comp.spotSurface(); if (sf == null) return false;
        try {
            mp = new MediaPlayer(); mp.setDataSource(cx, uri); mp.setSurface(sf); mp.setVolume(0, 0);
            mp.setOnVideoSizeChangedListener((p, w, h) -> { if (w > 0 && h > 0) { comp.spotW = w; comp.spotH = h; } });
            mp.setOnPreparedListener(p -> {
                if (!on) return;
                Runnable show = () -> { if (on) comp.spotOn = true; }; // attendre la première image évite un écran noir
                p.setOnInfoListener((q, what, x) -> { if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) show.run(); return false; }); App.ui.postDelayed(show, 1500);
                mic.spotStart(); p.start();
                new Thread(() -> sound(uri), "son-spot").start();
            });
            mp.setOnCompletionListener(p -> finish());
            mp.setOnErrorListener((p, a, b) -> { finish(); return true; });
            mp.prepareAsync(); return true;
        } catch (Exception e) { App.log("spot", e); stop(); return false; }
    }
    private void finish() { if (on) { stop(); end.run(); } }
    void stop() {
        on = false; comp.spotOn = false; mic.spotEnd();
        if (mp != null) { MediaPlayer p = mp; mp = null; try { p.pause(); } catch (RuntimeException ignored) { } App.ui.postDelayed(p::release, 350); }
    }
    private void sound(Uri uri) {
        MediaExtractor ex = new MediaExtractor(); MediaCodec dc = null;
        try {
            ex.setDataSource(cx, uri, null); MediaFormat f = null;
            for (int i = 0; i < ex.getTrackCount(); i++) { MediaFormat g = ex.getTrackFormat(i); if (g.getString(MediaFormat.KEY_MIME).startsWith("audio/")) { f = g; ex.selectTrack(i); break; } }
            if (f == null) return;
            int rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE), ch = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            dc = MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME)); dc.configure(f, null, null, 0); dc.start();
            MediaCodec.BufferInfo bi = new MediaCodec.BufferInfo(); boolean eos = false;
            short[] blk = new short[MixMic.N * 2]; int fill = 0; double pos = 0; short pl = 0, pr = 0;
            while (on) {
                if (!eos) {
                    int i = dc.dequeueInputBuffer(5000);
                    if (i >= 0) {
                        int n = ex.readSampleData(dc.getInputBuffer(i), 0);
                        if (n < 0) { dc.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); eos = true; }
                        else { dc.queueInputBuffer(i, 0, n, ex.getSampleTime(), 0); ex.advance(); }
                    }
                }
                int o = dc.dequeueOutputBuffer(bi, 5000);
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { rate = dc.getOutputFormat().getInteger(MediaFormat.KEY_SAMPLE_RATE); ch = dc.getOutputFormat().getInteger(MediaFormat.KEY_CHANNEL_COUNT); }
                if (o < 0) continue;
                ByteBuffer b = dc.getOutputBuffer(o); b.position(bi.offset); b.limit(bi.offset + bi.size);
                ShortBuffer s = b.order(ByteOrder.nativeOrder()).asShortBuffer(); int n = s.remaining() / ch; double step = rate / (double) MixMic.RATE;
                for (int k = 0; k < n && on; k++) { // rééchantillonnage linéaire vers 44,1 kHz stéréo
                    short l = s.get(k * ch), r = ch > 1 ? s.get(k * ch + 1) : l;
                    while (pos < 1) {
                        blk[fill++] = (short) (pl + (l - pl) * pos); blk[fill++] = (short) (pr + (r - pr) * pos); pos += step;
                        if (fill == blk.length) { while (on && !mic.feed(blk)) { } blk = new short[MixMic.N * 2]; fill = 0; }
                    }
                    pos -= 1; pl = l; pr = r;
                }
                dc.releaseOutputBuffer(o, false);
                if ((bi.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
            }
        } catch (Exception e) { App.log("son spot", e); }
        finally { if (dc != null) dc.release(); ex.release(); }
    }
}
