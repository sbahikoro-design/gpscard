package com.bsinaly.bsiptv;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Toutes les données de l'appli : chaînes, catégories, favoris, historique, état des chaînes. */
final class Repo {
    private Repo() {}

    interface Listener { void onRepoChanged(); }

    static final String CAT_ALL = "all", CAT_FAV = "fav", CAT_REC = "rec", CAT_AFR = "afr", CAT_FR = "fr",
            CAT_FILMS = "films", CAT_USER = "user", BOUQUET = "bq:";
    static final String[] BUFFER = {"Rapide", "Équilibré", "Connexion lente"};
    static final int[] QUALITY = {0, 720, 480, 360};
    static final String[] QUALITY_LABEL = {"Automatique", "720p maximum", "480p (économie)", "360p (très économe)"};

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final ArrayList<Listener> LISTENERS = new ArrayList<>();
    static Context app;
    static SharedPreferences prefs;

    // Remplacés d'un bloc sur le fil principal : l'affichage ne voit jamais une liste à moitié chargée
    static volatile boolean ready = false;
    static List<Channel> all = new ArrayList<>();
    static List<Cat> cats = new ArrayList<>();
    static Map<String, Cat> byId = new HashMap<>();
    private static Map<String, Channel> byUrl = new HashMap<>();
    private static final LinkedHashSet<String> favs = new LinkedHashSet<>();
    /** Lien → jour de la dernière panne constatée sur cet appareil. */
    private static final HashMap<String, Long> down = new HashMap<>();
    private static boolean epgLoading = false;
    static long epgAt = 0;

    // Liste en cours de lecture (jamais dans l'Intent : trop volumineuse pour Android)
    static List<Channel> playing = new ArrayList<>();
    static String playingTitle = "", playingCat = "";

    static void init(Context c) {
        app = c.getApplicationContext();
        prefs = app.getSharedPreferences("bsiptv", Context.MODE_PRIVATE);
        try {
            favs.addAll(prefs.getStringSet("favs", new HashSet<>()));
            for (String l : prefs.getString("down", "").split("\n")) {
                int i = l.indexOf(' ');
                if (i > 0) down.put(l.substring(i + 1), Long.parseLong(l.substring(0, i)));
            }
        } catch (Throwable t) {
            prefs.edit().remove("down").apply();
        }
        ImageLoader.dir = new File(app.getCacheDir(), "logos");
        ImageLoader.dir.mkdirs();
        ImageLoader.cleanDisk();
        if (Access.ok()) load();
    }

    /** Plus d'accès : rien ne reste affiché. */
    static void clear() {
        all = new ArrayList<>();
        cats = new ArrayList<>();
        byId = new HashMap<>();
        byUrl = new HashMap<>();
        ready = false;
        epgAt = 0;
    }

    static void listen(Listener l) { if (!LISTENERS.contains(l)) LISTENERS.add(l); }

    static void unlisten(Listener l) { LISTENERS.remove(l); }

    private static void changed() {
        for (Listener l : new ArrayList<>(LISTENERS)) l.onRepoChanged();
    }

    // ---------- Chargement ----------

    static void load() {
        IO.execute(() -> {
            long t0 = System.currentTimeMillis();
            final ArrayList<Channel> list = new ArrayList<>(6000);
            final HashMap<String, Channel> urls = new HashMap<>(8000);
            final HashMap<String, Channel> same = new HashMap<>(8000);
            final LinkedHashMap<String, String> names = new LinkedHashMap<>();
            for (Access.Bouquet b : Access.bouquets()) {
                if (b.builtIn()) {
                    HashSet<String> only = b.categories.isEmpty() ? null : new HashSet<>(b.categories);
                    try { parse(app.getAssets().open("afrique.m3u"), null, only, list, urls, same); } catch (Exception ignored) { }
                    try { parse(app.getAssets().open("verified.m3u"), null, only, list, urls, same); } catch (Exception ignored) { }
                    continue;
                }
                names.put(b.id, b.name);
                if (b.type.equals("chaine")) {
                    String one = "#EXTINF:-1 group-title=\"" + b.name.replace('"', ' ') + "\"," + b.name + "\n" + b.url;
                    try { parse(new java.io.ByteArrayInputStream(one.getBytes("UTF-8")), b.id, null, list, urls, same); } catch (Exception ignored) { }
                } else if (b.file().exists()) {
                    try { parse(new FileInputStream(b.file()), b.id, null, list, urls, same); } catch (Exception ignored) { }
                }
            }
            File f = sourceFile();
            if (Access.personal() && f.exists() && f.length() > 0) {
                names.put(CAT_USER, "Ma liste");
                try { parse(new FileInputStream(f), CAT_USER, null, list, urls, same); } catch (Exception ignored) { }
            }
            final ArrayList<Cat> built = build(list, names);
            android.util.Log.i("BSIPTV", "CHARGEMENT " + list.size() + " chaînes en " + (System.currentTimeMillis() - t0) + " ms");
            MAIN.post(() -> {
                if (!Access.ok()) return;
                all = list;
                byUrl = urls;
                cats = built;
                byId = new HashMap<>();
                for (Cat c : built) {
                    byId.put(c.id, c);
                    for (Cat s : c.subs) byId.put(s.id, s);
                }
                refreshDynamic();
                ready = true;
                changed();
                loadEpg(false, null);
            });
        });
    }

    /** bouquet : identifiant du bouquet lu, ou null pour les chaînes de l'appli. only : catégories permises, ou null. */
    static void parse(InputStream in, String bouquet, Set<String> only, List<Channel> out, Map<String, Channel> urls, Map<String, Channel> same)
            throws Exception {
        final boolean user = bouquet != null;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"), 65536)) {
            String group = null, name = null, id = null, logo = null, ua = null, ref = null, line;
            while ((line = r.readLine()) != null) {
                String t = line.trim();
                if (t.isEmpty()) continue;
                if (t.startsWith("#EXTVLCOPT:http-user-agent=")) {
                    ua = t.substring(t.indexOf('=') + 1).trim();
                } else if (t.startsWith("#EXTVLCOPT:http-referrer=") || t.startsWith("#EXTVLCOPT:http-referer=")) {
                    ref = t.substring(t.indexOf('=') + 1).trim();
                } else if (t.startsWith("#EXTINF")) {
                    ua = ref = null;
                    logo = attr(t, "tvg-logo");
                    group = attr(t, "group-title");
                    id = attr(t, "tvg-id");
                    int comma = comma(t);
                    name = comma >= 0 ? t.substring(comma + 1).trim() : "Chaîne";
                } else if (!t.startsWith("#")) {
                    if (user && urls.containsKey(t)) {
                        urls.get(t).inBouquets.add(new String[]{bouquet, group == null || group.trim().isEmpty() ? "Autres" : group.trim()});
                    } else if (!urls.containsKey(t) && allowed(only, group, id)) {
                        ArrayList<String> groups = new ArrayList<>();
                        String country = Africa.fromTvgId(id);
                        if (group != null) {
                            for (String g : group.split(";")) {
                                if (g.startsWith("AFR:")) {
                                    String cc = g.substring(4).trim().toLowerCase(Locale.ROOT);
                                    if (Africa.isAfrican(cc)) country = cc;
                                } else if (!g.trim().isEmpty()) groups.add(g.trim());
                            }
                        }
                        if (id != null && id.indexOf('@') >= 0) id = id.substring(0, id.indexOf('@'));
                        Channel ch = new Channel(name != null ? name : t, t, logo, groups.toArray(new String[0]),
                                Epg.norm(id), country, user);
                        ch.userAgent = ua;
                        ch.referer = ref;
                        if (user) ch.inBouquets.add(new String[]{bouquet, group == null || group.trim().isEmpty() ? "Autres" : group.trim()});
                        // Même chaîne, autre lien : un seul affichage, le second sert de secours
                        String k = ch.normId.isEmpty() ? null : (user ? bouquet + "|" : "") + ch.normId + "|" + ch.key;
                        Channel first = k == null ? null : same.get(k);
                        if (first != null) {
                            first.alts.add(ch);
                            urls.put(t, first);
                        } else {
                            if (k != null) same.put(k, ch);
                            urls.put(t, ch);
                            out.add(ch);
                        }
                    }
                    group = name = id = logo = ua = ref = null;
                }
            }
        }
    }

    private static boolean allowed(Set<String> only, String group, String id) {
        if (only == null) return true;
        if (Africa.fromTvgId(id) != null && only.contains("Afrique")) return true;
        if (group == null || group.trim().isEmpty()) return only.contains("Général");
        for (String g : group.split(";")) if (only.contains(g.startsWith("AFR:") ? "Afrique" : mapGroup(g))) return true;
        return false;
    }

    /** Virgule qui sépare les attributs du nom (ignore celles entre guillemets). */
    private static int comma(String s) {
        boolean q = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"') q = !q;
            else if (c == ',' && !q) return i;
        }
        return -1;
    }

    private static String attr(String s, String key) {
        int i = s.indexOf(key + "=\"");
        if (i < 0) return null;
        int st = i + key.length() + 2, e = s.indexOf('"', st);
        return e < 0 ? null : s.substring(st, e);
    }

    static String mapGroup(String g) {
        String l = g.trim().toLowerCase(Locale.ROOT);
        if (l.equals("zzfr")) return "Français";
        if (l.equals("zzafrique")) return "Afrique";
        if (l.contains("cinema") || l.contains("ciné") || l.contains("film") || l.contains("movie") || l.contains("vod")) return "Films";
        if (l.contains("serie") || l.contains("séri") || l.contains("tv show") || l.contains("show tv")) return "Séries";
        if (l.startsWith("general") || l.equals("undefined") || l.isEmpty()) return "Général";
        if (l.startsWith("news") || l.contains("info") || l.contains("actual")) return "Infos";
        if (l.startsWith("entertain") || l.contains("divertis")) return "Divertissement";
        if (l.contains("sport")) return "Sport";
        if (l.startsWith("kids") || l.startsWith("animation") || l.contains("enfant")) return "Enfants";
        if (l.startsWith("music") || l.contains("musique")) return "Musique";
        if (l.contains("docu")) return "Documentaires";
        if (l.startsWith("culture")) return "Culture";
        if (l.startsWith("comedy") || l.contains("comédie")) return "Comédie";
        if (l.startsWith("relig")) return "Religieux";
        return g.trim();
    }

    private static <K> void put(Map<K, List<Channel>> m, K k, Channel c) {
        List<Channel> l = m.get(k);
        if (l == null) m.put(k, l = new ArrayList<>());
        l.add(c);
    }

    private static final String[] ORDER = {"Afrique", "Français", "Films", "Infos", "Sport", "Musique", "Séries",
            "Divertissement", "Enfants", "Documentaires", "Culture", "Comédie", "Religieux", "Général"};

    static ArrayList<Cat> build(List<Channel> list, Map<String, String> names) {
        LinkedHashMap<String, List<Channel>> map = new LinkedHashMap<>();
        LinkedHashMap<String, List<Channel>> genres = new LinkedHashMap<>(), countries = new LinkedHashMap<>();
        LinkedHashMap<String, LinkedHashMap<String, List<Channel>>> mine = new LinkedHashMap<>();
        for (String k : names.keySet()) mine.put(k, new LinkedHashMap<>());
        for (Channel c : list) {
            LinkedHashSet<String> in = new LinkedHashSet<>();
            for (String g : c.groups) in.add(mapGroup(g));
            if (c.country != null) in.add("Afrique");
            if (in.isEmpty()) in.add("Général");
            for (String[] b : c.inBouquets) if (mine.containsKey(b[0])) put(mine.get(b[0]), b[1], c);
            if (c.user) in.retainAll(java.util.Arrays.asList(ORDER)); // ses groupes propres restent dans son bouquet
            for (String k : in) put(map, k, c);
            if (c.country != null) put(countries, c.country, c);
            if (in.contains("Films")) put(genres, Genres.of(c), c);
        }
        ArrayList<Cat> out = new ArrayList<>();
        out.add(new Cat(CAT_FAV, "Favoris", new ArrayList<>()));
        out.add(new Cat(CAT_REC, "Récents", new ArrayList<>()));
        for (Map.Entry<String, LinkedHashMap<String, List<Channel>>> m : mine.entrySet()) {
            LinkedHashSet<Channel> every = new LinkedHashSet<>();
            for (List<Channel> l : m.getValue().values()) every.addAll(l);
            if (every.isEmpty()) continue;
            Cat u = new Cat(m.getKey().equals(CAT_USER) ? CAT_USER : BOUQUET + m.getKey(), names.get(m.getKey()), new ArrayList<>(every));
            if (m.getValue().size() > 1) for (Map.Entry<String, List<Channel>> e : m.getValue().entrySet())
                u.subs.add(new Cat("u:" + m.getKey() + ":" + e.getKey(), e.getKey(), e.getValue()));
            out.add(u);
        }
        for (String k : ORDER) {
            List<Channel> l = map.remove(k);
            if (l == null) continue;
            Cat c = new Cat(k.equals("Afrique") ? CAT_AFR : k.equals("Français") ? CAT_FR : k.equals("Films") ? CAT_FILMS : k, k, l);
            out.add(c);
            if (k.equals("Afrique")) {
                ArrayList<String> cc = new ArrayList<>();
                for (String w : Africa.WEST) if (countries.containsKey(w)) cc.add(w);
                if (countries.containsKey(Africa.PAN)) cc.add(Math.min(1, cc.size()), Africa.PAN);
                ArrayList<String> rest = new ArrayList<>(countries.keySet());
                rest.removeAll(cc);
                Collections.sort(rest, (a, b) -> countries.get(b).size() - countries.get(a).size());
                cc.addAll(rest);
                for (String w : cc) c.subs.add(new Cat("cc:" + w, Africa.label(w), countries.get(w)));
            } else if (k.equals("Films")) {
                ArrayList<String> gs = new ArrayList<>(genres.keySet());
                Collections.sort(gs, (a, b) -> a.equals(Genres.OTHER) ? 1 : b.equals(Genres.OTHER) ? -1
                        : genres.get(b).size() - genres.get(a).size());
                for (String g : gs) c.subs.add(new Cat("g:" + g, g, genres.get(g)));
            }
        }
        ArrayList<String> rest = new ArrayList<>(map.keySet());
        Collections.sort(rest, (a, b) -> map.get(b).size() - map.get(a).size());
        for (String k : rest) if (map.get(k).size() >= 5) out.add(new Cat(k, k, map.get(k)));
        out.add(new Cat(CAT_ALL, "Toutes les chaînes", list));
        return out;
    }

    private static void refreshDynamic() {
        Cat f = byId.get(CAT_FAV), r = byId.get(CAT_REC);
        if (f != null) f.list = resolve(favs);
        if (r != null) r.list = resolve(java.util.Arrays.asList(prefs.getString("recents", "").split("\n")));
    }

    private static List<Channel> resolve(Iterable<String> urls) {
        LinkedHashSet<Channel> s = new LinkedHashSet<>();
        for (String u : urls) {
            Channel c = byUrl.get(u);
            if (c != null) s.add(c);
        }
        return new ArrayList<>(s);
    }

    // ---------- Présentation ----------

    /** Chaînes en panne à la fin (ou masquées, selon le réglage). */
    static List<Channel> sorted(List<Channel> in) {
        boolean hide = prefs.getBoolean("hideDown", false);
        ArrayList<Channel> ok = new ArrayList<>(in.size()), bad = new ArrayList<>();
        for (Channel c : in) (isDown(c) ? bad : ok).add(c);
        if (!hide || ok.isEmpty()) ok.addAll(bad);
        return ok;
    }

    static List<Channel> search(String q) {
        String[] words = Genres.simplify(q.trim()).split("\\s+");
        ArrayList<Channel> start = new ArrayList<>(), other = new ArrayList<>();
        next:
        for (Channel c : all) {
            for (String w : words) if (!c.key.contains(w)) continue next;
            (c.key.startsWith(words[0]) ? start : other).add(c);
        }
        start.addAll(other);
        return sorted(start);
    }

    static void setPlaying(List<Channel> l, String title, String cat) {
        playing = new ArrayList<>(l);
        playingTitle = title;
        playingCat = cat;
    }

    // ---------- Favoris et historique ----------

    static boolean isFav(Channel c) {
        if (favs.contains(c.url)) return true;
        for (Channel a : c.alts) if (favs.contains(a.url)) return true;
        return false;
    }

    static boolean toggleFav(Channel c) {
        boolean was = isFav(c);
        favs.remove(c.url);
        for (Channel a : c.alts) favs.remove(a.url);
        if (!was) favs.add(c.url);
        prefs.edit().putStringSet("favs", new HashSet<>(favs)).apply();
        refreshDynamic();
        changed();
        return !was;
    }

    static void watched(Channel c) {
        LinkedHashSet<String> l = new LinkedHashSet<>();
        l.add(c.url);
        for (String u : prefs.getString("recents", "").split("\n")) if (!u.isEmpty() && l.size() < 40) l.add(u);
        prefs.edit().putString("recents", android.text.TextUtils.join("\n", l)).apply();
        refreshDynamic();
    }

    static void clearHistory() {
        prefs.edit().remove("recents").remove("last_url").remove("down").apply();
        down.clear();
        refreshDynamic();
        changed();
    }

    static Channel last() {
        Cat r = byId.get(CAT_REC);
        return r == null || r.list.isEmpty() ? null : r.list.get(0);
    }

    // ---------- État des chaînes ----------

    static boolean isDown(Channel c) {
        Long t = down.get(c.url);
        return t != null && System.currentTimeMillis() - t < 3 * 86400000L; // on lui redonne sa chance après 3 jours
    }

    static void mark(Channel c, boolean works) {
        boolean had = down.containsKey(c.url);
        if (works) { if (!had) return; down.remove(c.url); }
        else down.put(c.url, System.currentTimeMillis());
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Long> e : down.entrySet()) sb.append(e.getValue()).append(' ').append(e.getKey()).append('\n');
        prefs.edit().putString("down", sb.toString()).apply();
    }

    // ---------- Guide des programmes ----------

    static void loadEpg(final boolean force, final Runnable done) {
        if (epgLoading || all.isEmpty()) return;
        if (!force && System.currentTimeMillis() - epgAt < Epg.MAX_AGE_MS) return;
        epgLoading = true;
        final HashSet<String> ids = new HashSet<>();
        for (Channel c : all) if (!c.normId.isEmpty()) ids.add(c.normId);
        Thread t = new Thread(() -> {
            Epg.loadAll(ids, app.getCacheDir(), force);
            MAIN.post(() -> {
                epgLoading = false;
                epgAt = System.currentTimeMillis();
                changed();
                if (done != null) done.run();
            });
        }, "guide");
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    // ---------- Liste de l'utilisateur ----------

    interface Result { void done(boolean ok, String message); }

    static File sourceFile() { return new File(app.getFilesDir(), "source.m3u"); }

    static void resetSource() {
        sourceFile().delete();
        prefs.edit().remove("src_url").apply();
        load();
    }

    static void addSource(final String url, final Result cb) {
        new Thread(() -> {
            final File tmp = new File(app.getFilesDir(), "source.tmp");
            String err = download(url, tmp);
            int n = 0;
            if (err == null) {
                ArrayList<Channel> l = new ArrayList<>();
                try { parse(new FileInputStream(tmp), CAT_USER, null, l, new HashMap<>(), new HashMap<>()); } catch (Exception ignored) { }
                n = l.size();
                if (n == 0) err = "Ce lien ne contient pas de liste de chaînes.";
            }
            // L'ancienne liste n'est remplacée que si la nouvelle est bonne
            if (err == null && !tmp.renameTo(sourceFile())) err = "Enregistrement impossible (stockage plein ?).";
            tmp.delete();
            final String e = err;
            final int count = n;
            MAIN.post(() -> {
                if (e == null) {
                    prefs.edit().putString("src_url", url).apply();
                    load();
                }
                cb.done(e == null, e == null ? count + " chaînes ajoutées dans « Ma liste »" : e);
            });
        }, "source").start();
    }

    static String download(String url, File out) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestProperty("User-Agent", Epg.UA);
            c.setConnectTimeout(20000);
            c.setReadTimeout(45000);
            int code = c.getResponseCode();
            if (code == 401 || code == 403) return "Accès refusé : vérifie l'identifiant et le mot de passe.";
            if (code / 100 != 2) return "Le serveur a répondu « erreur " + code + " ».";
            try (InputStream in = c.getInputStream(); FileOutputStream fo = new FileOutputStream(out)) {
                byte[] buf = new byte[32768];
                int n;
                while ((n = in.read(buf)) > 0) fo.write(buf, 0, n);
            }
            return null;
        } catch (java.net.MalformedURLException | ClassCastException e) {
            return "Ce lien n'est pas valide.";
        } catch (Throwable t) {
            return "Connexion impossible. Vérifie Internet et le lien.";
        } finally {
            if (c != null) c.disconnect();
        }
    }
}
