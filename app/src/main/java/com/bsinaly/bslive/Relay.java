package com.bsinaly.bslive;

import android.os.SystemClock;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

/** Petit serveur local : le deuxième téléphone, sur le même Wi-Fi ou partage de connexion, pilote l'habillage. */
final class Relay {
    static final int PORT = 8787, FIND = 8788; static final String ASK = "BSLIVE?", ANS = "BSLIVE!";
    private static ServerSocket web; private static DatagramSocket udp; private static ExecutorService pool; private static byte[] page;
    static volatile long lastSeen;
    private static final Map<String, long[]> bad = new ConcurrentHashMap<>();

    static boolean on() { return web != null; }
    static boolean paired() { return lastSeen > 0 && SystemClock.elapsedRealtime() - lastSeen < 4000; }
    static synchronized void start() {
        if (web != null) return;
        try {
            if (page == null) try (InputStream i = App.I.getAssets().open("remote.html")) { page = read(i, 1 << 20); }
            ServerSocket s = new ServerSocket(); s.setReuseAddress(true); s.bind(new InetSocketAddress(PORT)); web = s;
            pool = new java.util.concurrent.ThreadPoolExecutor(0, 40, 30, java.util.concurrent.TimeUnit.SECONDS, new java.util.concurrent.SynchronousQueue<>());
            new Thread(() -> { while (!s.isClosed()) try { Socket c = s.accept(); try { pool.execute(() -> serve(c)); } catch (RuntimeException e) { c.close(); } } catch (IOException | RuntimeException e) { if (!s.isClosed()) SystemClock.sleep(100); } }, "relais").start();
        } catch (IOException e) { App.log("relais", e); web = null; return; }
        new Thread(() -> {
            try (DatagramSocket d = new DatagramSocket(null)) {
                d.setReuseAddress(true); d.bind(new InetSocketAddress(FIND)); udp = d; byte[] b = new byte[64];
                while (web != null) {
                    DatagramPacket p = new DatagramPacket(b, b.length); d.receive(p);
                    if (!ASK.equals(new String(p.getData(), 0, p.getLength(), StandardCharsets.UTF_8))) continue;
                    byte[] r = (ANS + (App.m.channel.isEmpty() ? android.os.Build.MODEL : App.m.channel)).getBytes(StandardCharsets.UTF_8); d.send(new DatagramPacket(r, r.length, p.getSocketAddress()));
                }
            } catch (IOException e) { if (web != null) App.log("annonce", e); }
        }, "annonce").start();
    }
    static synchronized void stop() {
        ServerSocket s = web; web = null; lastSeen = 0; Cams.closeAll();
        if (s != null) try { s.close(); } catch (IOException ignored) { }
        if (udp != null) { udp.close(); udp = null; } if (pool != null) { pool.shutdownNow(); pool = null; }
    }
    private static byte[] read(InputStream i, int max) throws IOException { ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[8192]; int n; while ((n = i.read(b)) > 0 && o.size() < max) o.write(b, 0, n); return o.toByteArray(); }
    private static String line(InputStream i) throws IOException { StringBuilder b = new StringBuilder(); int c; while ((c = i.read()) >= 0 && c != '\n') { if (c != '\r') b.append((char) c); if (b.length() > 4096) throw new IOException("ligne"); } return b.toString(); }

    private static void serve(Socket c) {
        try (Socket k = c) {
            k.setSoTimeout(5000); InputStream in = new java.io.BufferedInputStream(k.getInputStream());
            String[] rq = line(in).split(" "); if (rq.length < 2) return;
            String code = "", h, id = "", nom = "", type = ""; long len = 0; int n = 0;
            while (!(h = line(in)).isEmpty() && n++ < 60) { int i = h.indexOf(':'); if (i < 0) continue; String a = h.substring(0, i).trim().toLowerCase(), v = h.substring(i + 1).trim(); if (a.equals("x-code")) code = v; if (a.equals("content-length")) len = Long.parseLong(v); if (a.equals("x-id")) id = v.replaceAll("[^A-Za-z0-9]", ""); if (a.equals("x-nom")) nom = java.net.URLDecoder.decode(v, "UTF-8").replaceAll("\\p{Cntrl}", " ").trim(); if (a.equals("content-type")) type = v; }
            if (nom.length() > 60) nom = nom.substring(0, 60);
            String path = rq[1].split("\\?")[0];
            if (path.equals("/")) { send(k, 200, "text/html; charset=utf-8", page); return; }
            if (!java.util.Arrays.asList("/etat", "/cmd", "/cam", "/media", "/vue").contains(path)) { send(k, 404, "text/plain", new byte[0]); return; }
            String ip = k.getInetAddress().getHostAddress(); long[] f = bad.computeIfAbsent(ip, x -> new long[2]); long now = SystemClock.elapsedRealtime();
            if (f[0] >= 8 && now - f[1] < 120000) { send(k, 429, "application/json", "{}".getBytes()); return; } // trop d'essais : pause de deux minutes
            if (!code.equals(Store.code)) { if (f[0] >= 8) f[0] = 0; f[0]++; f[1] = now; send(k, 403, "application/json", "{}".getBytes()); return; }
            f[0] = 0;
            if (path.equals("/cam")) { // liaison vidéo : la connexion reste ouverte
                if (id.length() < 6 || (Cams.find(id) == null && Cams.list.size() >= Cams.MAX)) { send(k, 409, "text/plain", new byte[0]); return; }
                k.getOutputStream().write("HTTP/1.1 200 OK\r\n\r\n".getBytes()); k.setTcpNoDelay(true); k.setSoTimeout(5000); Cams.join(k, in, id, nom.isEmpty() ? "Caméra" : nom); return;
            }
            if (path.equals("/vue")) { byte[] j = null; if (id.isEmpty()) { android.graphics.Bitmap b = Cams.local; if (b != null) { ByteArrayOutputStream o = new ByteArrayOutputStream(); b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 60, o); j = o.toByteArray(); } } else { Cams.Cam cm = Cams.find(id); if (cm != null) j = cm.jpeg; } send(k, j == null ? 404 : 200, "image/jpeg", j == null ? new byte[0] : j); return; }
            if (path.equals("/media")) { media(k, in, len, nom, type); return; }
            lastSeen = now;
            if (path.equals("/cmd")) {
                if (len <= 0 || len > 8192) { send(k, 400, "application/json", "{}".getBytes()); return; }
                byte[] b = new byte[(int) len]; int g = 0, r; while (g < len && (r = in.read(b, g, (int) len - g)) > 0) g += r;
                JSONObject o = new JSONObject(new String(b, 0, g, StandardCharsets.UTF_8));
                if (!Ctl.allowed(o.optString("a"))) { send(k, 403, "application/json", "{}".getBytes()); return; }
                java.util.concurrent.CountDownLatch l = new java.util.concurrent.CountDownLatch(1); App.ui.post(() -> { try { Ctl.exec(o); } finally { l.countDown(); } }); l.await(2, java.util.concurrent.TimeUnit.SECONDS);
            }
            send(k, 200, "application/json; charset=utf-8", Ctl.state().toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) { App.log("requete", e); }
    }
    /** Vidéo ou image envoyée par un autre téléphone : elle rejoint la liste des spots. */
    private static void media(Socket k, InputStream in, long len, String nom, String type) throws IOException {
        boolean vid = type.startsWith("video/"), img = type.startsWith("image/"); java.io.File d = new java.io.File(App.I.getFilesDir(), "recu"); d.mkdirs();
        if (!vid && !img) { send(k, 415, "text/plain", new byte[0]); return; } if (len <= 0 || len > 2L << 30 || d.getUsableSpace() < len + (400L << 20)) { send(k, 413, "text/plain", new byte[0]); return; }
        String uid = java.util.UUID.randomUUID().toString(); java.io.File f = new java.io.File(d, uid); k.setSoTimeout(20000); long g = 0;
        try (OutputStream o = new java.io.FileOutputStream(f)) { byte[] b = new byte[65536]; int r; while (g < len && (r = in.read(b, 0, (int) Math.min(b.length, len - g))) > 0) { o.write(b, 0, r); g += r; } } catch (IOException e) { f.delete(); throw e; }
        M.Spot s = new M.Spot(); s.id = uid; s.video = vid; s.name = nom.replaceAll("\\.[A-Za-z0-9]{2,4}$", ""); if (s.name.isEmpty()) s.name = vid ? "Vidéo reçue" : "Image reçue"; boolean ok = g == len;
        if (ok && img) { s.uri = App.importImage(android.net.Uri.fromFile(f), 1920); f.delete(); ok = s.uri != null; }
        else if (ok) { s.uri = android.net.Uri.fromFile(f).toString(); android.media.MediaMetadataRetriever m = new android.media.MediaMetadataRetriever(); try { m.setDataSource(f.getAbsolutePath()); ok = m.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) != null; } catch (RuntimeException e) { ok = false; } finally { try { m.release(); } catch (Exception ignored) { } } }
        if (!ok) { f.delete(); send(k, 415, "text/plain", new byte[0]); return; }
        App.m.spots.add(s); App.changed(); App.toast("Reçu : " + s.name + ". À lancer dans Spots."); android.util.Log.i("BSTEST", "media recu " + s.name); send(k, 200, "application/json", "{}".getBytes());
    }
    private static void send(Socket k, int st, String type, byte[] b) throws IOException {
        OutputStream o = k.getOutputStream();
        o.write(("HTTP/1.1 " + st + " OK\r\nContent-Type: " + type + "\r\nContent-Length: " + b.length + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII)); o.write(b); o.flush();
    }

    /** Adresses de ce téléphone sur le Wi-Fi ou le partage de connexion (jamais celle du réseau mobile). */
    static List<InterfaceAddress> nets() {
        List<InterfaceAddress> r = new ArrayList<>();
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                String s = n.getName(); if (!n.isUp() || n.isLoopback() || n.isPointToPoint() || s.startsWith("rmnet") || s.startsWith("ccmni") || s.startsWith("tun") || s.startsWith("dummy")) continue;
                for (InterfaceAddress a : n.getInterfaceAddresses()) if (a.getAddress() instanceof Inet4Address && a.getAddress().isSiteLocalAddress()) r.add(a);
            }
        } catch (IOException e) { App.log("reseau", e); }
        return r;
    }
    static String address() { List<InterfaceAddress> l = nets(); return l.isEmpty() ? "" : "http://" + l.get(l.size() - 1).getAddress().getHostAddress() + ":" + PORT; }

    /** Cherche un studio BS LIVE sur le même réseau. Renvoie adresse → nom. */
    static Map<String, String> find() {
        Map<String, String> r = new HashMap<>();
        try (DatagramSocket d = new DatagramSocket()) {
            d.setBroadcast(true); d.setSoTimeout(350); byte[] q = ASK.getBytes(StandardCharsets.UTF_8), b = new byte[256];
            for (int k = 0; k < 4 && r.isEmpty(); k++) {
                List<InetAddress> to = new ArrayList<>(); to.add(InetAddress.getByName("255.255.255.255"));
                for (InterfaceAddress a : nets()) { if (a.getBroadcast() != null) to.add(a.getBroadcast()); byte[] g = a.getAddress().getAddress(); g[3] = 1; to.add(InetAddress.getByAddress(g)); }
                for (InetAddress a : to) try { d.send(new DatagramPacket(q, q.length, a, FIND)); } catch (IOException ignored) { }
                long end = SystemClock.elapsedRealtime() + 900;
                while (SystemClock.elapsedRealtime() < end) try { DatagramPacket p = new DatagramPacket(b, b.length); d.receive(p); String s = new String(p.getData(), 0, p.getLength(), StandardCharsets.UTF_8); if (s.startsWith(ANS)) r.put(p.getAddress().getHostAddress(), s.substring(ANS.length())); } catch (IOException ignored) { }
            }
        } catch (IOException e) { App.log("recherche", e); }
        return r;
    }
}
