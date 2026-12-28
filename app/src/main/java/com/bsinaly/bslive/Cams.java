package com.bsinaly.bslive;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaCodec;
import android.media.MediaFormat;
import android.os.Build;
import android.os.SystemClock;
import android.view.Surface;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

/** Les autres téléphones qui filment : réception, décodage, et choix du plan à l'antenne. */
final class Cams {
    static final int MAX = 3;
    // messages caméra → studio : type, longueur, contenu
    static final int CONFIG = 1, VIDEO = 2, SOUND = 3, THUMB = 4, ALIVE = 5;
    // messages studio → caméra : type, valeur
    static final int STATE = 1, KEY = 2, RATE = 3;
    static final CopyOnWriteArrayList<Cam> list = new CopyOnWriteArrayList<>();
    /** "" = la caméra de ce téléphone. layout : 0 plein écran, 1 incrustation, 2 moitié-moitié. auto : secondes entre deux plans, 0 = manuel. */
    static volatile String main = "", two = "", mic = ""; static volatile int layout = 0, auto = 0; static volatile long since; static volatile Bitmap local;

    static Cam find(String id) { for (Cam c : list) if (c.id.equals(id)) return c; return null; }
    static Cam at(int slot) { for (Cam c : list) if (c.slot == slot) return c; return null; }
    static int slot(String id) { Cam c = id.isEmpty() ? null : find(id); return c == null || !c.seen ? 0 : c.slot; }
    static void air(String id) { if (!id.isEmpty() && find(id) == null) return; if (id.equals(two)) two = main; main = id; since = SystemClock.elapsedRealtime(); tell(); }
    static void second(String id) { if (!id.isEmpty() && find(id) == null) return; if (id.equals(main)) main = two; two = id; if (layout == 0) layout = 1; tell(); }
    static void arrange(int n) { if (n > 0 && two.equals(main)) { two = ""; if (main.isEmpty()) for (Cam c : list) { two = c.id; break; } if (two.equals(main)) n = 0; } layout = n; tell(); }
    private static void tell() { for (Cam c : list) c.push(); App.changed(); }
    /** Appelé en continu par le moteur : caméra perdue, changement automatique. */
    static void watch(boolean busyScreen) {
        long now = SystemClock.elapsedRealtime(); boolean ch = false;
        Cam c = find(main); if (!main.isEmpty() && (c == null || c.lost(now))) { App.toast((c == null ? "Une caméra" : c.name) + " ne répond plus, retour à ce téléphone"); main = ""; if (two.isEmpty()) layout = 0; since = now; ch = true; }
        Cam d = find(two); if (!two.isEmpty() && (d == null || d.lost(now))) { two = ""; layout = 0; ch = true; }
        if (!mic.isEmpty() && find(mic) == null) { mic = ""; ch = true; }
        if (auto > 0 && !busyScreen && now - since > auto * 1000L) { // plan suivant parmi les caméras en bonne santé
            int n = list.size(), at = main.isEmpty() ? -1 : list.indexOf(c); String next = main; for (int i = 1; i <= n + 1; i++) { int k = at + i; if (k >= n) k -= n + 1; if (k == -1) { next = ""; break; } if (list.get(k).seen && !list.get(k).lost(now)) { next = list.get(k).id; break; } }
            since = now; if (!next.equals(main)) { air(next); return; }
        }
        if (ch) tell();
    }
    static void closeAll() { for (Cam c : list) c.close(); main = two = mic = ""; layout = 0; }

    /** Une caméra distante vient de se présenter. Bloque jusqu'à son départ. */
    static void join(Socket k, InputStream in, String id, String name) throws IOException {
        Cam old = find(id), c = new Cam(k, id, name);
        synchronized (list) { if (old != null) { old.close(); list.remove(old); c.slot = old.slot; } else { for (int i = 1; i <= MAX; i++) if (at(i) == null) { c.slot = i; break; } if (c.slot == 0) throw new IOException("complet"); } list.add(c); }
        App.changed(); if (old == null) App.toast(name + " est connecté comme caméra"); android.util.Log.i("BSTEST", "camera distante " + name + " creneau " + c.slot);
        try { c.run(new DataInputStream(in)); }
        finally { c.close(); synchronized (list) { list.remove(c); } App.changed(); android.util.Log.i("BSTEST", "camera partie " + name); }
    }

    static final class Cam {
        final Socket k; final String id, name; volatile int slot; volatile int w = 16, h = 9; volatile boolean seen, open = true; volatile long lastShown, born = SystemClock.elapsedRealtime(); volatile Bitmap thumb; volatile Surface using; volatile byte[] jpeg; volatile int shown;
        private static final class Pk { byte[] b; boolean key; long ts; }
        private final ArrayBlockingQueue<Pk> q = new ArrayBlockingQueue<>(60); private final ArrayBlockingQueue<short[]> pcm = new ArrayBlockingQueue<>(16); private volatile byte[] sps, pps; private volatile int cfg; private boolean skip = true, primed;
        private final OutputStream out;
        Cam(Socket s, String i, String n) throws IOException { k = s; id = i; name = n; out = s.getOutputStream(); }
        boolean lost(long now) { return !open || now - (seen ? lastShown : born) > (seen ? 2500 : 8000); }
        void close() { open = false; try { k.close(); } catch (IOException ignored) { } }
        private static final java.util.concurrent.ExecutorService io = java.util.concurrent.Executors.newSingleThreadExecutor();
        private void send(int t, int v) { io.execute(() -> { try { synchronized (out) { out.write(new byte[]{(byte) t, (byte) v}); out.flush(); } } catch (IOException e) { close(); } }); }
        /** Dit au téléphone s'il est à l'antenne, et règle son débit en conséquence. */
        void push() { boolean air = id.equals(main) || (layout > 0 && id.equals(two)); send(STATE, air ? 1 : 0); send(RATE, air ? 40 : 15); }

        void run(DataInputStream in) throws IOException {
            Thread t = new Thread(this::decode, "camera-" + slot); t.start(); push(); send(KEY, 0);
            while (open) {
                int type = in.readUnsignedByte(), n = in.readInt(); if (n < 0 || n > 4 << 20) throw new IOException("taille"); byte[] b = new byte[n]; in.readFully(b);
                if (type == CONFIG && n > 8) { ByteBuffer x = ByteBuffer.wrap(b); w = x.getShort() & 0xFFFF; h = x.getShort() & 0xFFFF; int a = x.getInt(); if (a <= 0 || a > x.remaining()) continue; byte[] s = new byte[a], p = new byte[x.remaining() - a]; x.get(s); x.get(p); sps = s; pps = p; cfg++; }
                else if (type == VIDEO && n > 9) { Pk p = new Pk(); p.key = b[0] != 0; p.ts = ByteBuffer.wrap(b, 1, 8).getLong(); p.b = b; if (skip && !p.key) continue; if (!q.offer(p)) { q.clear(); skip = true; send(KEY, 0); } else skip = false; }
                else if (type == SOUND && n == MixMic.N * 2) { short[] s = new short[MixMic.N]; ByteBuffer.wrap(b).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(s); while (!pcm.offer(s)) pcm.poll(); }
                else if (type == THUMB) { jpeg = b; thumb = BitmapFactory.decodeByteArray(b, 0, n); }
            }
        }
        /** Son de cette caméra, avec une petite réserve pour absorber les irrégularités du Wi-Fi. */
        short[] voice() { if (!primed) { if (pcm.size() < 4) return null; primed = true; } while (pcm.size() > 9) pcm.poll(); short[] s = pcm.poll(); if (s == null) primed = false; return s; }

        private void decode() {
            MediaCodec dc = null; Surface used = null; int done = -1; MediaCodec.BufferInfo bi = new MediaCodec.BufferInfo();
            while (open) try {
                Engine e = Engine.I; Surface s = e == null ? null : e.slot(slot);
                if (s == null || !s.isValid() || cfg == 0) { if (dc != null) { dc.release(); dc = null; } using = null; q.clear(); skip = true; seen = false; born = SystemClock.elapsedRealtime(); SystemClock.sleep(60); continue; }
                if (dc == null || s != used || done != cfg) {
                    if (dc != null) dc.release(); dc = null; done = cfg; used = s; using = s; q.clear(); skip = true;
                    MediaFormat f = MediaFormat.createVideoFormat("video/avc", w, h); f.setByteBuffer("csd-0", ByteBuffer.wrap(sps)); f.setByteBuffer("csd-1", ByteBuffer.wrap(pps)); if (Build.VERSION.SDK_INT >= 30) f.setInteger(MediaFormat.KEY_LOW_LATENCY, 1);
                    MediaCodec x = MediaCodec.createDecoderByType("video/avc"); try { x.configure(f, s, null, 0); x.start(); } catch (RuntimeException z) { x.release(); throw z; } dc = x; send(KEY, 0);
                }
                Pk p = q.poll(8, TimeUnit.MILLISECONDS);
                if (p != null) { int i = dc.dequeueInputBuffer(40000); if (i >= 0) { ByteBuffer b = dc.getInputBuffer(i); b.clear(); b.put(p.b, 9, p.b.length - 9); dc.queueInputBuffer(i, 0, p.b.length - 9, p.ts, p.key ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0); } else { skip = true; q.clear(); send(KEY, 0); } }
                int o; while ((o = dc.dequeueOutputBuffer(bi, 0)) >= 0 || o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { if (o < 0) continue; dc.releaseOutputBuffer(o, true); lastShown = SystemClock.elapsedRealtime(); shown++; if (!seen) { seen = true; App.changed(); } }
            } catch (InterruptedException x) { break; } catch (Throwable x) { App.log("camera distante", x); if (dc != null) try { dc.release(); } catch (Throwable ignored) { } dc = null; using = null; SystemClock.sleep(400); }
            if (dc != null) try { dc.release(); } catch (Throwable ignored) { }
            using = null;
        }
    }
}
