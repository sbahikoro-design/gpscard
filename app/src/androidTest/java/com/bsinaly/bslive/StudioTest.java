package com.bsinaly.bslive;

import static org.junit.Assert.*;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.SystemClock;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Scanner;
import org.junit.Test;
import org.junit.runner.RunWith;

/** Parcours complet : écrans, direct vers un vrai serveur RTMP, but, affiche, spot vidéo, coupure de main, enregistrement. */
@RunWith(AndroidJUnit4.class)
public class StudioTest {
    private final android.app.Instrumentation in = InstrumentationRegistry.getInstrumentation(); private final Context cx = in.getTargetContext();
    private void ui(Runnable r) { in.runOnMainSync(r); }
    private void shot(String n) throws Exception { SystemClock.sleep(1400); Bitmap b = in.getUiAutomation().takeScreenshot(); if (b == null) return; File d = new File(cx.getExternalFilesDir(null), "essai"); d.mkdirs(); try (FileOutputStream o = new FileOutputStream(new File(d, n + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 90, o); } }
    private Activity open(Class<?> c, int s) { Activity a = in.startActivitySync(new Intent(cx, c).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("s", s)); return a; }
    private int http(String path, String code, String body, StringBuilder out) throws Exception {
        HttpURLConnection u = (HttpURLConnection) new URL("http://127.0.0.1:8787" + path).openConnection(); u.setRequestProperty("X-Code", code);
        if (body != null) { u.setDoOutput(true); u.getOutputStream().write(body.getBytes("UTF-8")); } int r = u.getResponseCode(); if (r == 200) try (Scanner s = new Scanner(u.getInputStream(), "UTF-8").useDelimiter("\\A")) { out.append(s.next()); } return r;
    }
    @Test public void parcours() throws Exception {
        for (String p : new String[]{"CAMERA", "RECORD_AUDIO", "POST_NOTIFICATIONS"}) in.getUiAutomation().grantRuntimePermission(cx.getPackageName(), "android.permission." + p);
        M m = App.m; Activity h = open(MainActivity.class, 0); shot("01_accueil_vide");
        // — direct de chaîne : aucune équipe, aucun score —
        assertEquals("ma chaîne par défaut", M.SHOW, m.mode);
        ui(() -> { m.channel = "Ma Chaîne"; m.topic = "Le grand débat"; m.theme = "L'avenir de l'anacarde"; m.people.add(new M.Person("Yao Kouassi", "Animateur")); m.people.add(new M.Person("Awa Koné", "Productrice")); m.ticker = "Bienvenue sur notre direct ! Abonnez-vous et partagez"; m.accent = 0xFF1769C2;
            assertFalse("clé vide", Store.paste("abc")); Store.dest = 3; assertTrue("adresse complète", Store.paste(" rtmp://10.0.2.2:1940/live/chaine-essai ")); assertEquals("rtmp://10.0.2.2:1940/live/chaine-essai", Store.endpoint()); App.changed(); });
        shot("02_accueil_chaine"); for (int i : new int[]{1, 2, 5}) { ui(() -> { if (i == 5) Store.dest = 0; }); Activity a = open(EditActivity.class, i); shot("0" + (i + 2) + "_chaine_page"); ui(a::finish); } ui(() -> Store.dest = 3);
        Activity c1 = open(StudioActivity.class, 0); SystemClock.sleep(5000); shot("20_chaine_studio"); Engine e = Engine.I; assertTrue("caméra prête : " + e.error, e.ready());
        ui(() -> ((StudioActivity) c1).launch(Store.endpoint(), true)); for (int i = 0; i < 40 && e.status != Engine.LIVE; i++) SystemClock.sleep(500); assertEquals("direct chaîne : " + e.error, Engine.LIVE, e.status); assertTrue("affiche d'attente", m.showPoster); shot("20a_bientot");
        ui(() -> m.countdownTo = System.currentTimeMillis() + 1500); SystemClock.sleep(4000); assertFalse("retour auto à la caméra", m.showPoster);
        ui(() -> Ctl.run("person", "n", 1)); SystemClock.sleep(1200); shot("20b_invitee"); SystemClock.sleep(7500); assertFalse("le nom se retire seul", m.showTitle);
        // coupure du serveur : l'application doit revenir seule en direct
        boolean cut = false; for (int i = 0; i < 80 && !cut; i++) { SystemClock.sleep(500); cut = e.status == Engine.RETRY; } assertTrue("coupure vue", cut); android.util.Log.i("BSTEST", "coupure"); for (int i = 0; i < 80 && e.status != Engine.LIVE; i++) SystemClock.sleep(500); assertEquals("reconnexion", Engine.LIVE, e.status); android.util.Log.i("BSTEST", "reconnecte");
        // caméra arrêtée par une autre application : elle doit se rouvrir
        int before = e.repaired(); ui(() -> e.cam().stop()); for (int i = 0; i < 30 && e.repaired() == before; i++) SystemClock.sleep(500); SystemClock.sleep(3000); assertTrue("caméra relancée", e.repaired() > before && SystemClock.elapsedRealtime() - e.lastFrame() < 1500);
        ui(e::goodbye); SystemClock.sleep(2500); shot("20c_fin"); SystemClock.sleep(8000); assertEquals("fin propre", Engine.IDLE, e.status); assertFalse(e.recording()); ui(c1::finish); SystemClock.sleep(1500);
        // arrêt brutal simulé
        ui(() -> Store.mark(true)); Activity c2 = open(StudioActivity.class, 0); SystemClock.sleep(4000); shot("20d_reprendre"); ui(() -> Store.mark(false)); ui(c2::finish); SystemClock.sleep(1500);
        // — match —
        ui(() -> { m.setMode(M.MATCH); m.accent = 0xFFE8331C; m.comp = "Grand Tournoi, finale"; m.t[0].name = "Étoile du Nord"; m.t[0].abbr = "ETO"; m.t[1].name = "Racing Club"; m.t[1].abbr = "RAC"; m.when = "Dimanche 16h00"; m.venue = "Terrain municipal"; m.ticker = "Bienvenue sur notre direct ! Abonnez-vous et partagez"; m.showTicker = true;
            Store.dest = 3; Store.server[3] = "rtmp://10.0.2.2:1935/live"; Store.key[3] = "essai"; Store.quality = 1; Store.duo = true; App.changed(); });
        shot("08_accueil_match"); for (int i = 0; i < 7; i++) { int k = i; ui(() -> Store.dest = k == 5 ? 0 : 3); Activity a = open(EditActivity.class, i); shot("1" + i + "_page"); ui(a::finish); } ui(() -> Store.dest = 3);
        File f = new File(cx.getFilesDir(), "spot.mp4"); try (InputStream i = in.getContext().getAssets().open("spot.mp4"); FileOutputStream o = new FileOutputStream(f)) { byte[] b = new byte[65536]; int n; while ((n = i.read(b)) > 0) o.write(b, 0, n); }
        ui(() -> { M.Spot s = new M.Spot(); s.id = "v"; s.video = true; s.name = "Boulangerie du Centre"; s.uri = Uri.fromFile(f).toString(); m.spots.add(s); App.changed(); });
        android.util.Log.i("BSTEST", "TOURNER"); Activity st = open(StudioActivity.class, 0); SystemClock.sleep(7000); shot("20_studio_duo"); assertTrue("caméra prête : " + e.error, e.ready());
        StringBuilder o = new StringBuilder(); assertEquals(403, http("/etat", "0000", null, o)); assertEquals(200, http("/etat", Store.code, null, o)); assertFalse("clé exposée", o.toString().contains("essai"));
        assertEquals(403, http("/cmd", Store.code, "{\"a\":\"inconnu\"}", o));
        ui(() -> { Store.duo = false; App.changed(); }); shot("21_studio_seul");
        ui(() -> assertTrue(e.live(Store.endpoint()))); for (int i = 0; i < 40 && e.status != Engine.LIVE; i++) SystemClock.sleep(500); assertEquals("direct : " + e.error, Engine.LIVE, e.status);
        ui(() -> assertTrue(e.record())); ui(() -> Ctl.run("next")); SystemClock.sleep(4000); shot("22_direct");
        assertEquals(200, http("/cmd", Store.code, "{\"a\":\"goal\",\"t\":0}", o)); SystemClock.sleep(900); shot("23_but"); assertEquals(1, m.t[0].score); ui(() -> Ctl.run("scorer", "p", "Koné")); shot("24_buteur"); SystemClock.sleep(3000);
        ui(() -> Ctl.run("poster", "n", 3, "on", true)); SystemClock.sleep(3000); shot("25_affiche"); ui(() -> Ctl.run("poster", "on", false));
        ui(() -> e.play("v", false)); SystemClock.sleep(2500); shot("26_spot"); SystemClock.sleep(5500); assertEquals("le spot doit finir seul", "", m.playing); shot("27_retour");
        assertEquals("toujours en direct", Engine.LIVE, e.status); File rec = new File(cx.getExternalFilesDir("Movies"), ""); ui(e::unrecord); ui(e::unlive); SystemClock.sleep(4000);
        try (android.database.Cursor c = cx.getContentResolver().query(android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI, new String[]{"_display_name", "_size", "duration"}, null, null, null)) { assertTrue("vidéo absente de la galerie", c.moveToFirst()); android.util.Log.i("BSTEST", "film " + c.getString(0) + " " + c.getLong(1) + " octets"); assertTrue(c.getLong(1) > 100000); }
        ui(st::finish); SystemClock.sleep(1500);
        // liaison chiffrée, comme celle exigée par Facebook
        Engine.trust = new javax.net.ssl.X509TrustManager() { public void checkClientTrusted(java.security.cert.X509Certificate[] c, String t) { } public void checkServerTrusted(java.security.cert.X509Certificate[] c, String t) { } public java.security.cert.X509Certificate[] getAcceptedIssuers() { return new java.security.cert.X509Certificate[0]; } };
        ui(() -> { Store.server[3] = "rtmps://10.0.2.2:1936/live"; Store.key[3] = "FB-123-0-essai"; }); Activity w = open(StudioActivity.class, 0); SystemClock.sleep(3000); assertTrue("caméra au retour", e.ready()); android.util.Log.i("BSTEST", "RETOURNER"); SystemClock.sleep(6000); shot("28_autre_sens"); ui(() -> assertTrue(e.live(Store.endpoint()))); for (int i = 0; i < 30 && e.status != Engine.LIVE; i++) SystemClock.sleep(500); assertEquals("chiffré : " + e.error, Engine.LIVE, e.status); SystemClock.sleep(6000); assertEquals(Engine.LIVE, e.status); ui(e::unlive); ui(w::finish); SystemClock.sleep(1500); android.util.Log.i("BSTEST", "REDRESSER");
        // vertical, puis clé refusée : message clair et aucun blocage
        ui(() -> { Store.portrait = true; Store.server[3] = "rtmp://10.0.2.2:1999/live"; }); Activity v = open(StudioActivity.class, 0); SystemClock.sleep(5000); shot("30_vertical"); android.util.Log.i("BSTEST", "vertical pret=" + e.ready() + " portrait=" + e.portrait + " " + e.width + "x" + e.height + " err=" + e.error); boolean[] go = {false}; ui(() -> go[0] = e.live(Store.endpoint())); android.util.Log.i("BSTEST", "demarre=" + go[0] + " err=" + e.error); for (int i = 0; i < 80 && e.status != Engine.IDLE; i++) SystemClock.sleep(500); assertEquals(Engine.IDLE, e.status); SystemClock.sleep(800); assertTrue("message : " + e.error, e.error.contains("clé")); shot("31_refus"); ui(v::finish); ui(h::finish);
    }
}
