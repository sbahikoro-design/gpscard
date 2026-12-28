package com.bsinaly.bslive;

import android.content.Context;
import android.media.MediaCodec;
import android.os.SystemClock;
import com.pedro.common.AudioCodec;
import com.pedro.common.VideoCodec;
import com.pedro.encoder.input.sources.video.VideoSource;
import com.pedro.library.base.StreamBase;
import com.pedro.library.util.streamclient.StreamBaseClient;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.ArrayBlockingQueue;

/** Côté caméra : encode l'image et l'envoie au studio par le réseau local. */
final class CamStream extends StreamBase {
    interface Watch { void change(int state, boolean air); }
    static final int SEARCH = 0, ON = 1, BADCODE = 2, FULL = 3;
    private final String ip, code, id, name; private final Watch watch; final MixMic mic; private final int w, h;
    private final ArrayBlockingQueue<byte[]> q = new ArrayBlockingQueue<>(90); private volatile byte[] config; private volatile Socket k; private volatile boolean run, drop = true; private volatile int state = -1; private volatile boolean air; volatile int sent, lost;

    CamStream(Context c, VideoSource v, MixMic m, String ip, String code, String id, String name, int w, int h, Watch x) { super(c, v, m); mic = m; this.ip = ip; this.code = code; this.id = id; this.name = name; this.w = w; this.h = h; watch = x; m.tap = this::sound; }

    static byte[] pack(int type, byte[] b) { return pack(type, new byte[0], b, b.length); }
    private static byte[] pack(int type, byte[] head, byte[] b, int n) { ByteBuffer o = ByteBuffer.allocate(5 + head.length + n); o.put((byte) type).putInt(head.length + n).put(head).put(b, 0, n); return o.array(); }
    private void say(int s) { if (s != state) { state = s; App.ui.post(() -> watch.change(s, air)); } }
    void thumb(byte[] jpeg) { if (state == ON && q.size() < 20) q.offer(pack(Cams.THUMB, jpeg)); }
    private void sound(short[] s) { if (state != ON || q.size() > 60) return; ByteBuffer b = ByteBuffer.allocate(s.length * 2).order(ByteOrder.LITTLE_ENDIAN); b.asShortBuffer().put(s); q.offer(pack(Cams.SOUND, b.array())); }

    void go() { run = true; new Thread(this::link, "liaison").start(); }
    void end() { run = false; Socket s = k; if (s != null) new Thread(() -> { try { s.close(); } catch (IOException ignored) { } }).start(); }
    private static String line(InputStream i) throws IOException { StringBuilder b = new StringBuilder(); int c; while ((c = i.read()) >= 0 && c != '\n') if (c != '\r' && b.length() < 500) b.append((char) c); if (c < 0 && b.length() == 0) throw new IOException("fin"); return b.toString(); }
    private void link() {
        while (run) {
            try (Socket s = new Socket()) {
                k = s; s.setTcpNoDelay(true); s.connect(new InetSocketAddress(ip, Relay.PORT), 4000); s.setSoTimeout(5000); OutputStream o = s.getOutputStream(); InputStream i = new BufferedInputStream(s.getInputStream());
                o.write(("POST /cam HTTP/1.1\r\nX-Code: " + code + "\r\nX-Id: " + id + "\r\nX-Nom: " + URLEncoder.encode(name, "UTF-8") + "\r\n\r\n").getBytes("UTF-8")); o.flush();
                String r = line(i); while (!line(i).isEmpty()) { }
                if (r.contains(" 403") || r.contains(" 429")) { say(BADCODE); return; } if (r.contains(" 409")) { say(FULL); SystemClock.sleep(3000); continue; } if (!r.contains(" 200")) throw new IOException(r);
                q.clear(); drop = true; sent = lost = 0; if (config != null) o.write(config); s.setSoTimeout(0); say(ON); requestKeyframe();
                Thread t = new Thread(() -> { try { int a, v; while ((a = i.read()) >= 0 && (v = i.read()) >= 0) order(a, v); } catch (IOException ignored) { } finally { try { s.close(); } catch (IOException ignored) { } } }, "ordres"); t.start();
                while (run && !s.isClosed()) { byte[] b = q.poll(1000, java.util.concurrent.TimeUnit.MILLISECONDS); o.write(b == null ? pack(Cams.ALIVE, new byte[0]) : b); }
            } catch (InterruptedException e) { return; } catch (IOException e) { App.log("liaison", e); }
            air = false; if (run) { say(SEARCH); SystemClock.sleep(1500); }
        }
    }
    private void order(int a, int v) {
        if (a == Cams.KEY) requestKeyframe(); else if (a == Cams.RATE) { if (isStreaming()) setVideoBitrateOnFly(Math.max(5, v) * 100000); } else if (a == Cams.STATE) { air = v == 1; App.ui.post(() -> watch.change(state, air)); }
    }
    private static byte[] nal(ByteBuffer b) { byte[] x = new byte[b.remaining()]; b.duplicate().get(x); if (x.length > 4 && x[0] == 0 && x[1] == 0 && (x[2] == 1 || (x[2] == 0 && x[3] == 1))) return x; byte[] y = new byte[x.length + 4]; y[3] = 1; System.arraycopy(x, 0, y, 4, x.length); return y; }

    @Override protected void onVideoInfoImp(ByteBuffer sps, ByteBuffer pps, ByteBuffer vps) {
        byte[] s = nal(sps), p = nal(pps); ByteBuffer b = ByteBuffer.allocate(8 + s.length + p.length); b.putShort((short) w).putShort((short) h).putInt(s.length).put(s).put(p); config = pack(Cams.CONFIG, b.array()); if (state == ON) q.offer(config);
    }
    @Override protected void getVideoDataImp(ByteBuffer v, MediaCodec.BufferInfo i) {
        if (state != ON) return; sent++; boolean key = (i.flags & MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0; if (drop && !key) { lost++; return; }
        ByteBuffer d = v.duplicate(); d.position(i.offset); d.limit(i.offset + i.size); byte[] b = new byte[i.size]; d.get(b);
        boolean ok = q.size() < 70 && q.offer(pack(Cams.VIDEO, ByteBuffer.allocate(9).put((byte) (key ? 1 : 0)).putLong(i.presentationTimeUs).array(), b, b.length));
        if (ok) drop = false; else { lost++; drop = true; requestKeyframe(); } // réseau trop lent : on saute jusqu'à la prochaine image complète
    }
    @Override protected void onAudioInfoImp(int r, boolean s) { }
    @Override protected void getAudioDataImp(ByteBuffer b, MediaCodec.BufferInfo i) { }
    @Override protected void startStreamImp(String u) { }
    @Override protected void stopStreamImp() { }
    @Override protected void setVideoCodecImp(VideoCodec c) { }
    @Override protected void setAudioCodecImp(AudioCodec c) { }
    @Override public StreamBaseClient getStreamClient() { return null; }
}
