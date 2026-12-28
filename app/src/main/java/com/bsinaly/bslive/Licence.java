package com.bsinaly.bslive;

import android.annotation.SuppressLint;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import org.json.JSONObject;

/** Licence d'utilisation : un code à 10 chiffres donné par l'administrateur, lié à ce téléphone, valable un certain temps. */
final class Licence {
    interface Done { void done(boolean ok, String text); }
    private static final String FILE = "https://raw.githubusercontent.com/sbahikoro-design/gpscard/bs-live/serveur.txt", COPY = "https://cdn.jsdelivr.net/gh/sbahikoro-design/gpscard@bs-live/serveur.txt";
    private static final long EVERY = 30 * 60000L; private static SharedPreferences p; private static volatile String code = "", server = ""; private static volatile long expire, seen, grace, base, at, tried; private static volatile boolean blocked, busy, lab; /* lab : version d'essai, jamais distribuée */ static volatile String reason = "";

    static void init() {
        p = App.I.getSharedPreferences("licence", 0); String hw = hardware(), was = p.getString("appareil", ""); if (!was.isEmpty() && !hw.isEmpty() && !was.equals(hw)) p.edit().clear().putString("appareil", hw).putString("raison", "Cette licence appartient à un autre téléphone.").apply(); // copie d'un autre appareil
        read(); lab = (App.I.getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0; if (server.isEmpty() && !lab) try (InputStream i = App.I.getAssets().open("serveur.txt")) { server = address(text(i)); } catch (Exception ignored) { }
        App.ui.post(new Runnable() { @Override public void run() { if (SystemClock.elapsedRealtime() - tried > EVERY || tried == 0) check(null); App.ui.postDelayed(this, 60000); } });
    }
    private static void read() { code = p.getString("code", ""); server = p.getString("serveur", server); expire = p.getLong("fin", 0); seen = p.getLong("vu", 0); grace = p.getLong("libre", 72) * 3600000L; blocked = p.getBoolean("bloque", false); reason = p.getString("raison", ""); }
    /** Heure du serveur, sans se fier à l'horloge du téléphone si elle a été reculée. */
    static long now() { return base > 0 ? base + SystemClock.elapsedRealtime() - at : Math.max(System.currentTimeMillis(), seen); }
    /** Tant que l'administrateur n'a pas mis son serveur en ligne, l'appli reste ouverte. */
    static boolean needed() { return !server.isEmpty(); }
    static boolean ok() {
        if (!needed()) return true; if (code.isEmpty() || blocked) return false; long n = now();
        if (expire > 0 && n >= expire) { reason = "Votre licence est terminée."; return false; } if (n - seen > grace) { reason = "Connectez-vous à Internet pour vérifier votre licence."; return false; } return true;
    }
    static boolean hasCode() { return !code.isEmpty(); }
    static String code() { return code; }
    static String contact() { return p.getString("contact", "0779687995"); }
    static String left() {
        if (expire == 0) return "Sans limite de durée"; long m = Math.max(0, expire - now()) / 60000; String s = m < 60 ? Math.max(1, m) + " min" : m < 2880 ? m / 60 + " h" : m / 1440 + " jours";
        return "Encore " + s + ", jusqu'au " + new SimpleDateFormat("d MMMM yyyy", Locale.FRANCE).format(new Date(expire));
    }
    /** Message à montrer une fois : annonce de l'administrateur, ou fin proche. */
    static String notice() {
        if (!needed() || !ok()) return null; String s = p.getString("message", ""); if (!s.isEmpty() && !s.equals(p.getString("lu", ""))) { p.edit().putString("lu", s).apply(); return s; }
        long d = now() / 86400000L; if (expire > 0 && expire - now() < 3 * 86400000L && p.getLong("prevenu", 0) != d && now() - p.getLong("debut", 0) > 86400000L) { p.edit().putLong("prevenu", d).apply(); return left() + ".\nPour prolonger : " + contact(); } return null;
    }
    @SuppressLint("HardwareIds") private static String hardware() {
        try { String a = Settings.Secure.getString(App.I.getContentResolver(), Settings.Secure.ANDROID_ID); if (a == null || a.length() < 8) return ""; byte[] h = MessageDigest.getInstance("SHA-256").digest(("bslive" + a).getBytes("UTF-8")); StringBuilder b = new StringBuilder(); for (int i = 0; i < 12; i++) b.append(String.format("%02x", h[i])); return b.toString(); } catch (Exception e) { return ""; }
    }
    static String device() { String i = p.getString("appareil", ""); if (i.isEmpty()) { i = hardware(); if (i.isEmpty()) i = java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 24); p.edit().putString("appareil", i).apply(); } return i; }
    /** Essais automatiques seulement : adresse d'un ordinateur hôte, qui n'existe pas sur un vrai téléphone. */
    static void test(String u) { if (u.startsWith("http://10.0.2.2:")) p.edit().putString("annuaire", u).apply(); }

    private static String address(String t) { for (String l : t.split("\n")) if (l.trim().startsWith("http")) return l.trim(); return ""; }
    private static String text(InputStream i) throws Exception { StringBuilder b = new StringBuilder(); try (BufferedReader r = new BufferedReader(new InputStreamReader(i, "UTF-8"))) { char[] c = new char[4096]; int n; while ((n = r.read(c)) > 0 && b.length() < 200000) b.append(c, 0, n); } return b.toString(); }
    private static String get(String u) throws Exception { HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection(); try { c.setConnectTimeout(15000); c.setReadTimeout(40000); c.setUseCaches(false); if (c.getResponseCode() / 100 != 2) throw new Exception("HTTP " + c.getResponseCode()); return text(c.getInputStream()); } finally { c.disconnect(); } }
    private static void locate() {
        String t = p.getString("annuaire", ""); if (lab && t.isEmpty()) return; String[] w = {t.isEmpty() ? FILE : t, COPY};
        for (String u : w) try { String a = address(get(u)); if (!a.isEmpty() && !a.equals(server)) { server = a; p.edit().putString("serveur", a).apply(); } return; } catch (Exception e) { if (!t.isEmpty()) return; }
    }
    /** Au retour dans l'appli : une suspension ou une prolongation se voit tout de suite. */
    static void fresh() { if (tried > 0 && SystemClock.elapsedRealtime() - tried > 60000) check(null); }
    static void check(Done d) { ask(code, d); }
    static void activate(String c, Done d) { ask(c, d); }
    private static void ask(String c, Done d) {
        if (busy) { if (d != null) d.done(false, "Vérification déjà en cours…"); return; } busy = true; tried = SystemClock.elapsedRealtime();
        new Thread(() -> {
            boolean was = ok(), g = false; String s = "";
            try {
                locate();
                if (needed() && !c.isEmpty()) {
                    String b = get(server + (server.contains("?") ? "&" : "?") + "api=acces&code=" + c + "&appareil=" + device() + "&version=" + BuildInfo.version() + "&modele=" + URLEncoder.encode(Build.MANUFACTURER + " " + Build.MODEL, "UTF-8")).trim();
                    if (!b.startsWith("{")) s = "Le service est indisponible. Réessayez dans quelques minutes."; else { JSONObject j = new JSONObject(b); g = j.optBoolean("ok"); s = g ? accept(c, j) : refuse(c, j); }
                }
            } catch (Throwable e) { App.log("licence", e); s = "Le service n'est pas joignable. Vérifiez Internet, puis réessayez."; }
            boolean f = g; String z = s; App.ui.post(() -> { busy = false; if (d != null) d.done(f, z); if (was != ok() || f) App.changed(); });
        }, "licence").start();
    }
    private static String refuse(String c, JSONObject j) {
        String e = j.optString("erreur"), t = j.optString("texte", "Licence refusée."); SharedPreferences.Editor x = p.edit(); if (!j.optString("contact").isEmpty()) x.putString("contact", j.optString("contact"));
        if (c.equals(code) && !e.equals("serveur") && !e.equals("attente")) { blocked = true; reason = t; x.putBoolean("bloque", true).putString("raison", t); } x.apply(); return t; // un ennui passager du serveur ne coupe pas une licence valable
    }
    private static String accept(String c, JSONObject j) {
        base = j.optLong("maintenant", System.currentTimeMillis()); at = SystemClock.elapsedRealtime(); SharedPreferences.Editor x = p.edit().putString("code", c).putLong("fin", j.optLong("expire")).putLong("vu", base).putLong("libre", Math.max(1, j.optLong("horsLigneH", 72))).putBoolean("bloque", false).putString("raison", "").putString("contact", j.optString("contact", contact())).putString("message", j.optString("message"));
        if (!c.equals(code)) x.putLong("debut", base).remove("prevenu"); x.apply(); read(); return "";
    }
}
