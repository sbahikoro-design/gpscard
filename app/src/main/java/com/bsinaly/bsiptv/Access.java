package com.bsinaly.bsiptv;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Accès par code : ce que l'administrateur a ouvert, et jusqu'à quand. */
final class Access {
    private Access() {}

    /** L'adresse du serveur peut être changée ici sans refaire l'appli. */
    private static final String SERVER_FILE = "https://raw.githubusercontent.com/sbahikoro-design/gpscard/bsiptv/serveur.txt";
    private static final String SERVER_COPY = "https://cdn.jsdelivr.net/gh/sbahikoro-design/gpscard@bsiptv/serveur.txt";
    private static final long CHECK_EVERY = 30 * 60000L, RELOAD_EVERY = 12 * 3600000L;

    interface Listener { void onAccessChanged(); }

    interface Done { void done(boolean ok, String text); }

    static final class Bouquet {
        String id, name, type, url;
        final ArrayList<String> categories = new ArrayList<>();

        boolean builtIn() { return "integre".equals(type); }

        File file() { return new File(app.getFilesDir(), "bq_" + id + "_" + Integer.toHexString(url.hashCode()) + ".m3u"); }
    }

    private static Context app;
    private static SharedPreferences p;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ArrayList<Listener> LISTENERS = new ArrayList<>();
    private static volatile List<Bouquet> list = new ArrayList<>();
    private static volatile String code = "";
    private static volatile long expire, lastServer, graceMs;
    private static volatile boolean blocked, perso;
    // Heure du serveur, suivie sans dépendre de l'horloge de la box (souvent fausse au démarrage)
    private static volatile long baseServer, baseElapsed;
    private static volatile boolean busy;
    private static boolean wasOk;
    /** Pourquoi l'accès est fermé, pour l'écran de code. */
    static volatile String reason = "";

    static void init(Context c) {
        app = c.getApplicationContext();
        p = app.getSharedPreferences("acces", Context.MODE_PRIVATE);
        refuseCopy();
        read();
        wasOk = ok();
        MAIN.postDelayed(new Runnable() {
            private int n = 0;

            @Override
            public void run() {
                boolean now = ok();
                if (now != wasOk) changed();
                if (!code.isEmpty() && !blocked && ++n % 30 == 0 && now() - lastServer > CHECK_EVERY) check(null);
                MAIN.postDelayed(this, 2000);
            }
        }, 2000);
        if (!code.isEmpty()) check(null);
    }

    private static void read() {
        try {
            code = p.getString("code", "");
            blocked = p.getBoolean("blocked", false);
            reason = p.getString("reason", "");
            lastServer = p.getLong("server", 0);
            String s = p.getString("json", "");
            if (s.isEmpty()) return;
            JSONObject j = new JSONObject(s);
            expire = j.optLong("expire", 0);
            graceMs = Math.max(1, j.optLong("horsLigneH", 72)) * 3600000L;
            perso = j.optBoolean("perso", false);
            ArrayList<Bouquet> l = new ArrayList<>();
            JSONArray a = j.getJSONArray("bouquets");
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Bouquet b = new Bouquet();
                b.id = o.getString("id").replaceAll("[^A-Za-z0-9]", "");
                b.name = o.getString("nom");
                b.type = o.getString("type");
                b.url = o.optString("url", "");
                JSONArray k = o.optJSONArray("categories");
                for (int n = 0; k != null && n < k.length(); n++) b.categories.add(k.getString(n));
                l.add(b);
            }
            list = l;
        } catch (Throwable t) {
            list = new ArrayList<>();
        }
    }

    static void listen(Listener l) { if (!LISTENERS.contains(l)) LISTENERS.add(l); }

    static void unlisten(Listener l) { LISTENERS.remove(l); }

    private static void changed() {
        boolean was = wasOk;
        wasOk = ok();
        if (!wasOk && was) Repo.clear();
        for (Listener l : new ArrayList<>(LISTENERS)) l.onAccessChanged();
    }

    // ---------- État ----------

    static long now() {
        if (baseServer > 0) return baseServer + SystemClock.elapsedRealtime() - baseElapsed;
        // Pas encore vu le serveur : jamais avant sa dernière heure connue, même si l'horloge a été reculée
        return Math.max(System.currentTimeMillis(), lastServer);
    }

    static boolean ok() {
        if (code.isEmpty() || blocked || list.isEmpty()) return false;
        long n = now();
        if (expire > 0 && n >= expire) { reason = "Ton accès est terminé."; return false; }
        if (n - lastServer > graceMs) { reason = "Connecte-toi à Internet pour vérifier ton accès."; return false; }
        return true;
    }

    static boolean hasCode() { return !code.isEmpty(); }

    static boolean checking() { return busy; }

    static String code() { return code; }

    static List<Bouquet> bouquets() { return ok() ? list : new ArrayList<>(); }

    static boolean personal() { return perso; }

    static String contact() { return p.getString("contact", "0779687995"); }

    static String remaining() {
        if (expire == 0) return "Sans limite de durée";
        long m = (expire - now()) / 60000;
        String left = m < 60 ? Math.max(1, m) + " min" : m < 48 * 60 ? m / 60 + " h" : m / 1440 + " jours";
        return "Encore " + left + ", jusqu'au " + new SimpleDateFormat("d MMMM yyyy à HH:mm", Locale.FRANCE).format(new Date(expire));
    }

    /** Avertissement à montrer à l'ouverture, ou null. */
    static String notice() {
        if (!ok()) return null;
        String msg = p.getString("message", "");
        if (!msg.isEmpty() && !msg.equals(p.getString("messageLu", ""))) {
            p.edit().putString("messageLu", msg).apply();
            return msg;
        }
        long left = expire - now(), day = now() / 86400000L;
        if (expire > 0 && left < 3 * 86400000L && p.getLong("prevenu", 0) != day && now() - p.getLong("debut", 0) > 86400000L) {
            p.edit().putLong("prevenu", day).apply();
            return "Ton accès se termine bientôt.\n" + remaining() + ".\nPour le prolonger : " + contact();
        }
        return null;
    }

    // ---------- Serveur ----------

    /** Banc d'essai seulement : ces adresses n'existent que dans un téléphone virtuel. */
    static void testDirectory(String u) {
        if (u != null && u.startsWith("http://10.0.2.2:")) p.edit().putString("annuaire", u).apply();
    }

    private static String address(String text) {
        for (String l : text.split("\n")) if (l.trim().startsWith("http")) return l.trim();
        return "";
    }

    /** L'appli trouve seule le serveur de l'administrateur : personne n'a d'adresse à taper. */
    private static String findServer() {
        String test = p.getString("annuaire", "");
        String known = p.getString("serveurAuto", "");
        String[] places = {test.isEmpty() ? SERVER_FILE : test, SERVER_COPY};
        for (int i = 0; i < places.length; i++) {
            if (i > 0 && !known.isEmpty()) return known; // la dernière adresse connue avant la copie de secours
            try {
                String l = address(get(places[i]));
                if (!l.isEmpty()) {
                    p.edit().putString("serveurAuto", l).apply();
                    return l;
                }
            } catch (Exception ignored) {
            }
        }
        try (BufferedReader r = new BufferedReader(new InputStreamReader(app.getAssets().open("serveur.txt"), "UTF-8"))) {
            StringBuilder sb = new StringBuilder();
            for (String l; (l = r.readLine()) != null; ) sb.append(l).append('\n');
            String l = address(sb.toString());
            if (!l.isEmpty()) return l;
        } catch (Exception ignored) {
        }
        return p.getString("serveur", ""); // adresse tapée dans une version d'avant la 16.2
    }

    /** Identifiant de cet appareil : l'adresse MAC n'est plus lisible depuis Android 6, l'identifiant Android la remplace. */
    @SuppressLint("HardwareIds")
    private static String hardware() {
        try {
            String a = Settings.Secure.getString(app.getContentResolver(), Settings.Secure.ANDROID_ID);
            if (a == null || a.length() < 8) return "";
            byte[] h = MessageDigest.getInstance("SHA-256").digest(("bsiptv" + a).getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 12; i++) sb.append(String.format("%02x", h[i]));
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    static String device() {
        String id = p.getString("appareil", "");
        if (id.isEmpty()) {
            id = hardware();
            if (id.isEmpty()) id = java.util.UUID.randomUUID().toString().replace("-", "");
            p.edit().putString("appareil", id).apply();
        }
        return id;
    }

    /** Un accès recopié depuis un autre appareil ne sert à rien : tout est oublié. */
    private static void refuseCopy() {
        String was = p.getString("appareil", ""), is = hardware();
        if (was.isEmpty() || is.isEmpty() || was.equals(is)) return;
        String srv = p.getString("serveur", ""), auto = p.getString("serveurAuto", ""), test = p.getString("annuaire", "");
        p.edit().clear().putString("serveur", srv).putString("serveurAuto", auto).putString("annuaire", test).putString("appareil", is)
                .putString("reason", "Cet accès appartient à un autre appareil.").apply();
    }

    private static String get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(15000);
            c.setReadTimeout(40000); // Apps Script met parfois plusieurs secondes à se réveiller
            c.setUseCaches(false);
            if (c.getResponseCode() / 100 != 2) throw new Exception("HTTP " + c.getResponseCode());
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"))) {
                char[] b = new char[8192];
                int n;
                while ((n = r.read(b)) > 0 && sb.length() < 2000000) sb.append(b, 0, n);
            }
            return sb.toString();
        } finally {
            c.disconnect();
        }
    }

    /** Vérifie le code déjà entré (accès prolongé, suspendu, bouquets changés…). */
    static void check(Done d) { ask(code, d); }

    static void activate(String c, Done d) { ask(c, d); }

    private static void ask(final String c, final Done d) {
        if (busy || c.isEmpty()) {
            if (d != null) d.done(false, "Vérification déjà en cours…");
            return;
        }
        busy = true;
        new Thread(() -> {
            boolean good = false;
            String text;
            try {
                String srv = findServer();
                if (srv.isEmpty()) text = "Le service n'est pas joignable. Vérifie Internet, puis réessaie.";
                else {
                    String body = get(srv + (srv.contains("?") ? "&" : "?") + "api=acces&code=" + c + "&appareil=" + device()
                            + "&version=" + App.VERSION + "&modele=" + URLEncoder.encode(Build.MANUFACTURER + " " + Build.MODEL, "UTF-8")).trim();
                    if (!body.startsWith("{")) text = "Le service est momentanément indisponible. Réessaie dans quelques minutes.";
                    else {
                        JSONObject j = new JSONObject(body);
                        good = j.optBoolean("ok");
                        text = good ? accept(c, body, j) : refuse(c, j);
                    }
                }
            } catch (Throwable t) {
                text = "Le service n'est pas joignable. Vérifie Internet, puis réessaie.";
            }
            final boolean g = good;
            final String s = text;
            MAIN.post(() -> {
                busy = false;
                if (!g && !ok() && !c.equals(code)) reason = s;
                changed();
                if (d != null) d.done(g, s);
            });
        }, "acces").start();
    }

    private static String refuse(String c, JSONObject j) {
        String e = j.optString("erreur"), t = j.optString("texte", "Accès refusé.");
        if (!j.optString("contact").isEmpty()) p.edit().putString("contact", j.optString("contact")).apply();
        // Un ennui passager du serveur ne coupe jamais un accès valable
        if (c.equals(code) && !e.equals("serveur") && !e.equals("attente")) {
            blocked = true;
            reason = t;
            p.edit().putBoolean("blocked", true).putString("reason", t).apply();
        }
        return t;
    }

    private static String accept(String c, String body, JSONObject j) {
        String before = p.getString("shape", "");
        baseServer = j.optLong("maintenant", System.currentTimeMillis());
        baseElapsed = SystemClock.elapsedRealtime();
        String shape = j.optJSONArray("bouquets") + "|" + j.optBoolean("perso");
        SharedPreferences.Editor ed = p.edit().putString("json", body).putString("code", c).putLong("server", baseServer)
                .putBoolean("blocked", false).putString("reason", "").putString("shape", shape)
                .putString("contact", j.optString("contact", contact())).putString("message", j.optString("message"));
        if (!c.equals(code)) ed.putLong("debut", baseServer).remove("prevenu");
        ed.apply();
        boolean open = ok() && c.equals(code);
        read();
        if (list.isEmpty()) return "Aucun bouquet n'est ouvert pour ce code. Contacte le " + contact() + ".";
        String bad = "";
        boolean fresh = false;
        ArrayList<String> keep = new ArrayList<>();
        for (Bouquet b : list) {
            if (!b.type.equals("m3u")) continue;
            File f = b.file();
            keep.add(f.getName());
            // Une liste déjà là reste utilisable si son serveur est en panne
            if (f.exists() && System.currentTimeMillis() - f.lastModified() < RELOAD_EVERY && System.currentTimeMillis() >= f.lastModified()) continue;
            File tmp = new File(app.getFilesDir(), f.getName() + ".tmp");
            String err = Repo.download(b.url, tmp);
            if (err == null && hasChannels(tmp) && tmp.renameTo(f)) fresh = true;
            else if (!f.exists()) bad += (bad.isEmpty() ? "" : ", ") + b.name;
            tmp.delete();
        }
        File[] all = app.getFilesDir().listFiles();
        if (all != null) for (File f : all) if (f.getName().startsWith("bq_") && !keep.contains(f.getName())) f.delete();
        if (fresh || !open || !shape.equals(before) || !Repo.ready) Repo.load();
        android.util.Log.i("BSIPTV", "ACCES OK " + list.size() + " bouquets");
        return bad.isEmpty() ? "" : "Bouquet injoignable pour l'instant : " + bad;
    }

    private static boolean hasChannels(File f) {
        try (InputStream in = new java.io.FileInputStream(f); BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"))) {
            String l;
            for (int i = 0; i < 400 && (l = r.readLine()) != null; i++) if (l.contains("#EXTINF")) return true;
        } catch (Exception ignored) {
        }
        return false;
    }

    /** Oublie le code sur cet appareil. */
    static void forget() {
        p.edit().remove("code").remove("json").remove("blocked").remove("reason").remove("shape").apply();
        code = "";
        reason = "";
        list = new ArrayList<>();
        blocked = false;
        expire = 0;
        changed();
    }
}
