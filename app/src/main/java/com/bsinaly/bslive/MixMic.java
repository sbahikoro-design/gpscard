package com.bsinaly.bslive;

import android.annotation.SuppressLint;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.SystemClock;
import com.pedro.common.TimeUtils;
import com.pedro.encoder.Frame;
import com.pedro.encoder.input.audio.GetMicrophoneData;
import com.pedro.encoder.input.sources.audio.AudioSource;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

/** Micro du téléphone, remplacé par le son du spot pendant qu'un spot vidéo passe. Sortie stéréo 16 bits. */
final class MixMic extends AudioSource {
    static final int RATE = 44100, N = 1024;
    private final ArrayBlockingQueue<short[]> spot = new ArrayBlockingQueue<>(24);
    private volatile GetMicrophoneData out; private volatile boolean running; private Thread th;
    interface Tap { void sound(short[] mono); }
    volatile Tap tap; volatile boolean muted, spotMode; volatile float level; volatile boolean broken;

    @Override protected boolean create(int sampleRate, boolean isStereo, boolean ec, boolean ns) { return true; }
    @Override public boolean isRunning() { return running; }
    @Override public void release() { }
    void spotStart() { spot.clear(); spotMode = true; }
    void spotEnd() { spotMode = false; spot.clear(); }
    /** Bloc de N échantillons stéréo ; attend si le tampon est plein. */
    boolean feed(short[] b) throws InterruptedException { return spot.offer(b, 400, TimeUnit.MILLISECONDS); }

    @Override public void start(GetMicrophoneData cb) {
        out = cb; if (running) return; running = true;
        th = new Thread(this::run, "son"); th.setPriority(Thread.MAX_PRIORITY); th.start();
    }
    @Override public void stop() {
        running = false; Thread t = th; th = null;
        if (t != null && t != Thread.currentThread()) try { t.join(600); } catch (InterruptedException ignored) { }
        out = null;
    }
    @SuppressLint("MissingPermission") private AudioRecord open() {
        int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        for (int src : new int[]{MediaRecorder.AudioSource.CAMCORDER, MediaRecorder.AudioSource.MIC}) try {
            AudioRecord r = new AudioRecord(src, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, N * 2) * 4);
            if (r.getState() == AudioRecord.STATE_INITIALIZED) { r.startRecording(); if (r.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING) return r; }
            r.release();
        } catch (RuntimeException e) { App.log("micro", e); }
        return null;
    }
    private void run() {
        AudioRecord rec = open(); broken = rec == null;
        short[] in = new short[N]; long next = SystemClock.elapsedRealtimeNanos(), retry = 0;
        while (running) {
            int n = rec == null ? -1 : rec.read(in, 0, N);
            if (n <= 0) { // micro indisponible : du silence, au bon rythme, pour que le direct continue
                if (rec != null) { rec.release(); rec = null; broken = true; retry = SystemClock.elapsedRealtime(); next = SystemClock.elapsedRealtimeNanos(); }
                if (SystemClock.elapsedRealtime() - retry > 5000) { rec = open(); broken = rec == null; retry = SystemClock.elapsedRealtime(); }
                n = N; java.util.Arrays.fill(in, (short) 0);
                next += N * 1000000000L / RATE; long w = next - SystemClock.elapsedRealtimeNanos();
                if (w > 0) SystemClock.sleep(w / 1000000); else next -= w;
            }
            byte[] o = new byte[n * 4]; int peak = 0;
            short[] sp = spotMode ? spot.poll() : null; Cams.Cam far = spotMode || tap != null || Cams.mic.isEmpty() ? null : Cams.find(Cams.mic); short[] fv = far == null ? null : far.voice();
            Tap tp = tap; if (tp != null && n == N) { short[] x = new short[N]; if (!muted) System.arraycopy(in, 0, x, 0, N); tp.sound(x); }
            for (int i = 0; i < n; i++) {
                int l, r;
                if (spotMode) { l = sp == null ? 0 : sp[2 * i]; r = sp == null ? 0 : sp[2 * i + 1]; }
                else if (far != null) l = r = fv == null || muted || i >= fv.length ? 0 : fv[i];
                else l = r = muted ? 0 : in[i];
                peak = Math.max(peak, Math.abs(l));
                o[4 * i] = (byte) l; o[4 * i + 1] = (byte) (l >> 8); o[4 * i + 2] = (byte) r; o[4 * i + 3] = (byte) (r >> 8);
            }
            level = Math.max(peak / 32768f, level * .85f);
            GetMicrophoneData cb = out;
            if (cb != null && running) cb.inputPCMData(new Frame(o, 0, o.length, TimeUtils.getCurrentTimeMicro()));
        }
        if (rec != null) { try { rec.stop(); } catch (RuntimeException ignored) { } rec.release(); }
        level = 0;
    }
}
