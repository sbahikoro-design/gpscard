package com.bsinaly.bslive;

import static org.junit.Assert.*;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.SystemClock;
import android.util.Log;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Scanner;
import org.junit.Test;
import org.junit.runner.RunWith;

/** Studio à plusieurs téléphones, puis licence. Les autres appareils sont simulés sur l'ordinateur hôte. */
@RunWith(AndroidJUnit4.class)
public class PlusieursTest {
    private final android.app.Instrumentation in = InstrumentationRegistry.getInstrumentation(); private final Context cx = in.getTargetContext();
    private void ui(Runnable r) { in.runOnMainSync(r); }
    interface Cond { boolean ok(); } private void wait(String n, int s, Cond c) { for (int i = 0; i < s * 5 && !c.ok(); i++) SystemClock.sleep(200); assertTrue(n, c.ok()); }
    private void shot(String n) throws Exception { SystemClock.sleep(1500); Bitmap b = in.getUiAutomation().takeScreenshot(); if (b == null) return; File d = new File(cx.getExternalFilesDir(null), "essai"); d.mkdirs(); try (FileOutputStream o = new FileOutputStream(new File(d, n + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 90, o); } }
    private Activity open(Class<?> c, Object... kv) { Intent i = new Intent(cx, c).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); for (int k = 0; k < kv.length; k += 2) i.putExtra((String) kv[k], (String) kv[k + 1]); return in.startActivitySync(i); }
    private String http(String u, byte[] body, String... h) throws Exception { HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection(); for (int i = 0; i < h.length; i += 2) c.setRequestProperty(h[i], h[i + 1]); if (body != null) { c.setDoOutput(true); c.setFixedLengthStreamingMode(body.length); c.getOutputStream().write(body); } int r = c.getResponseCode(); if (r != 200) return "" + r; try (Scanner s = new Scanner(c.getInputStream(), "UTF-8").useDelimiter("\\A")) { return s.hasNext() ? s.next() : ""; } }
    private void rights() { for (String p : new String[]{"CAMERA", "RECORD_AUDIO", "POST_NOTIFICATIONS"}) in.getUiAutomation().grantRuntimePermission(cx.getPackageName(), "android.permission." + p); }

    @Test public void a_cameras() throws Exception {
        rights(); M m = App.m; ui(() -> { m.setMode(M.SHOW); m.showPoster = false; m.showTicker = true; m.ticker = "Le direct sous tous les angles"; m.channel = "Ma Chaîne"; m.spots.clear(); m.people.clear(); Store.portrait = false; Store.quality = 2; Store.duo = true; Store.intro = false; Store.dest = 3; Store.server[3] = "rtmp://10.0.2.2:1941/live"; Store.key[3] = "plusieurs"; Relay.start(); App.changed(); });
        Activity st = open(StudioActivity.class); wait("studio", 20, () -> Engine.I != null && Engine.I.ready()); Engine e = Engine.I; SystemClock.sleep(3000);
        Log.i("BSTEST", "CAMERAS " + Store.code); wait("deux caméras", 40, () -> Cams.list.size() == 2 && Cams.list.get(0).seen && Cams.list.get(1).seen); Cams.Cam a = Cams.find("tribune123456"), b = Cams.find("scene123456"); assertNotNull(a); assertNotNull(b);
        ui(() -> assertTrue(e.live(Store.endpoint()))); wait("direct " + e.error, 20, () -> e.status == Engine.LIVE);
        ui(() -> { android.view.ViewGroup root = st.findViewById(android.R.id.content); android.view.View t = text(root, "Plans"); assertNotNull(t); t.performClick(); }); int n0 = a.shown; ui(() -> Ctl.run("cam", "id", a.id)); assertEquals(a.slot, Cams.slot(Cams.main)); shot("40_plan_tribune"); assertTrue("la caméra distante bouge : " + (a.shown - n0), a.shown - n0 > 20);
        ui(() -> { Ctl.run("cam2", "id", b.id); Ctl.run("plan", "n", 1); }); shot("41_incruste"); ui(() -> { Ctl.run("plan", "n", 2); Ctl.run("mic", "id", a.id); }); shot("42_moitie"); SystemClock.sleep(2500);
        String s = http("http://127.0.0.1:8787/etat", null, "X-Code", Store.code); assertTrue(s.contains("Tribune")); assertTrue(http("http://127.0.0.1:8787/vue", null, "X-Code", Store.code, "X-Id", a.id).length() > 500); assertEquals("403", http("http://127.0.0.1:8787/vue", null, "X-Code", "0000", "X-Id", a.id));
        ByteArrayOutputStream o = new ByteArrayOutputStream(); try (InputStream i = in.getContext().getAssets().open("spot.mp4")) { byte[] x = new byte[65536]; int n; while ((n = i.read(x)) > 0) o.write(x, 0, n); }
        assertEquals("{}", http("http://127.0.0.1:8787/media", o.toByteArray(), "X-Code", Store.code, "X-Nom", "Reportage%20march%C3%A9.mp4", "Content-Type", "video/mp4")); assertEquals("Reportage marché", m.spots.get(0).name); assertEquals("415", http("http://127.0.0.1:8787/media", "faux".getBytes(), "X-Code", Store.code, "X-Nom", "x.mp4", "Content-Type", "video/mp4"));
        ui(() -> { Ctl.run("plan", "n", 0); Ctl.run("spot", "id", m.spots.get(0).id); }); SystemClock.sleep(2500); assertFalse(m.playing.isEmpty()); wait("fin du spot reçu", 12, () -> m.playing.isEmpty());
        ui(() -> Ctl.run("cam", "id", b.id)); wait("Scène à l'antenne", 3, () -> Cams.main.equals(b.id)); wait("Scène partie : retour au studio", 90, () -> Cams.main.isEmpty()); assertEquals("toujours en direct", Engine.LIVE, e.status); shot("43_retour_studio");
        ui(() -> Ctl.run("auto", "n", 8)); wait("changement automatique", 12, () -> Cams.main.equals(a.id)); ui(() -> Ctl.run("auto", "n", 0)); SystemClock.sleep(1500); ui(e::unlive); ui(st::finish); SystemClock.sleep(1500);
        for (int i = 0; i < 10; i++) { // fermetures répétées, caméra distante à l'antenne
            Activity x = open(StudioActivity.class); wait("réouverture " + i, 15, () -> e.ready() && a.seen && Cams.slot(a.id) == a.slot && SystemClock.elapsedRealtime() - e.lastFrame() < 800); ui(() -> Ctl.run("cam", "id", a.id)); SystemClock.sleep(500 + i * 90); ui(x::finish); SystemClock.sleep(300 + (i % 3) * 700);
        }
        Log.i("BSTEST", "fermetures ok"); ui(Relay::stop);
    }
    private static android.view.View text(android.view.ViewGroup g, String s) { for (int i = 0; i < g.getChildCount(); i++) { android.view.View v = g.getChildAt(i); if (v instanceof android.widget.TextView && s.contentEquals(((android.widget.TextView) v).getText())) return v; if (v instanceof android.view.ViewGroup) { v = text((android.view.ViewGroup) v, s); if (v != null) return v; } } return null; }

    @Test public void b_telephone_camera() throws Exception {
        rights(); Activity r = open(RemoteActivity.class); shot("50_rejoindre"); ui(r::finish); CamActivity f = (CamActivity) open(CamActivity.class, "ip", "10.0.2.2", "code", "9999", "nom", "Test"); wait("mauvais code", 15, () -> f.state == CamStream.BADCODE); ui(f::finish); SystemClock.sleep(2500);
        CamActivity c = (CamActivity) open(CamActivity.class, "ip", "10.0.2.2", "code", "4321", "nom", "Côté public"); wait("relié", 20, () -> c.state == CamStream.ON); wait("à l'antenne", 12, () -> c.air); shot("29_camera_antenne"); SystemClock.sleep(6000); Log.i("BSTEST", "images encodees=" + c.s.sent + " sautees=" + c.s.lost); assertTrue("images perdues", c.s.lost < 5); ui(c::finish); SystemClock.sleep(2000);
    }
    private Object[] act(String code) { Object[] r = {null, ""}; ui(() -> Licence.activate(code, (ok, t) -> { r[0] = ok; r[1] = t; })); wait("réponse", 20, () -> r[0] != null); return r; }
    @Test public void c_licence() throws Exception {
        String S = "http://10.0.2.2:8096"; assertTrue("ouvert tant qu'aucun serveur", Licence.ok()); String j = http(S + "/_jeton", null);
        ui(() -> Licence.test(S + "/serveur.txt")); boolean[] d = {false}; ui(() -> Licence.check((ok, t) -> d[0] = true)); wait("serveur trouvé", 20, () -> d[0]); assertTrue(Licence.needed()); assertFalse(Licence.ok());
        Activity h = open(MainActivity.class); shot("60_licence"); assertEquals(false, act("1234567890")[0]); String k = http(S + "/_appel?f=creerCodes", ("[\"" + j + "\",{\"client\":\"Awa\",\"duree\":1,\"unite\":\"annee\"}]").getBytes()).replaceAll("\\D", "");
        Object[] g = act(k); assertEquals("" + g[1], true, g[0]); assertTrue(Licence.ok()); assertTrue(Licence.left(), Licence.left().contains("36")); shot("61_licence_active"); http(S + "/_fin?code=" + k + "&s=4", null); d[0] = false; ui(() -> Licence.check((ok, t) -> d[0] = true)); wait("vérifié", 20, () -> d[0]); SystemClock.sleep(5000); assertFalse("finie", Licence.ok()); ui(App::changed); shot("62_licence_finie"); ui(h::finish);
    }
}
