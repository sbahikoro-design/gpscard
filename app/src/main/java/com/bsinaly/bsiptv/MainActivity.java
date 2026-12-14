package com.bsinaly.bsiptv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class MainActivity extends Activity {
    static final String PREFS = "bsiptv";
    static final String KEY_BUFFER = "buffer";
    static final String KEY_FAVS = "favs";
    static final String KEY_RECENTS = "recents";
    static final String KEY_SRC_URL = "src_url";
    static final String[] BUFFER_LABELS = {"Normal", "Élevé", "Maximum"};

    private static final String CAT_ALL = "Toutes les chaînes";
    private static final String CAT_FAV = "⭐ Favoris";
    private static final String CAT_RECENT = "🕒 Récents";
    static final String CAT_FILMS = "🎬 Films";
    /** Préfixe des sous-catégories de films par genre. */
    static final String GENRE_PREFIX = "      🎞 ";
    static final String CAT_AFRICA = "🌍 Afrique";
    /** Préfixe des sous-catégories « pays » de l'Afrique. */
    static final String COUNTRY_PREFIX = "      ";
    private static final String[] PREFERRED = {CAT_ALL, CAT_FAV, CAT_RECENT, CAT_AFRICA, "🇫🇷 Français", CAT_FILMS,
            "📺 Séries", "Général", "Infos", "Divertissement", "Sport", "Enfants", "Musique",
            "Documentaires", "Culture", "Comédie", "Religieux"};

    private final ArrayList<Channel> all = new ArrayList<>();
    private final LinkedHashMap<String, ArrayList<Channel>> catMap = new LinkedHashMap<>();
    private final ArrayList<String> catLabels = new ArrayList<>();
    private ArrayList<Channel> current = new ArrayList<>();
    private String currentLabel = CAT_ALL;
    private Set<String> favCache = new HashSet<>();
    private int selectedCat = 0;
    private boolean firstResume = true;
    private boolean epgLoading = false;

    private SharedPreferences prefs;
    private Button bufferBtn;
    private ListView catList;
    private TextView crumb;
    private GridView grid;
    private GridAdapter gridAdapter;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_main);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        refreshFavCache();

        bufferBtn = findViewById(R.id.bufferBtn);
        crumb = findViewById(R.id.crumb);
        catList = findViewById(R.id.categories);
        grid = findViewById(R.id.grid);
        gridAdapter = new GridAdapter();
        grid.setAdapter(gridAdapter);
        updateBufferLabel();

        bufferBtn.setOnClickListener(v -> {
            int i = (prefs.getInt(KEY_BUFFER, 1) + 1) % BUFFER_LABELS.length;
            prefs.edit().putInt(KEY_BUFFER, i).apply();
            updateBufferLabel();
            Toast.makeText(this, "Tampon réseau : " + BUFFER_LABELS[i], Toast.LENGTH_SHORT).show();
        });
        findViewById(R.id.sourceBtn).setOnClickListener(v -> openSourceMenu());
        findViewById(R.id.searchBtn).setOnClickListener(v -> askSearch());

        catList.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(android.widget.AdapterView<?> p, View v, int i, long id) {
                showCategory(i);
            }

            @Override
            public void onNothingSelected(android.widget.AdapterView<?> p) {
            }
        });
        catList.setOnItemClickListener((p, v, i, id) -> {
            showCategory(i);
            grid.requestFocus();
        });
        grid.setOnItemClickListener((p, v, i, id) -> {
            if (i < 0 || i >= current.size()) return;
            Playlist.set(current, currentLabel);
            Intent it = new Intent(this, PlayerActivity.class);
            it.putExtra("position", i);
            startActivity(it);
        });
        grid.setOnItemLongClickListener((p, v, i, id) -> {
            if (i >= 0 && i < current.size()) toggleFav(current.get(i));
            return true;
        });

        loadPlaylist();
        buildCategories();
        refreshUi(true);
        loadEpgAsync(true, false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (firstResume) {
            firstResume = false;
        } else {
            refreshFavCache();
            reloadKeepingCategory();
        }
    }

    // ---------- Guide des programmes ----------

    private void loadEpgAsync(final boolean toast, final boolean force) {
        if (epgLoading || all.isEmpty()) return;
        epgLoading = true;
        final HashSet<String> ids = new HashSet<>();
        for (Channel c : all) {
            if (c.normId != null && c.normId.length() > 0) ids.add(c.normId);
        }
        final File cache = getCacheDir();
        new Thread(() -> {
            Epg.MAP.clear();
            Epg.loadAll(ids, cache, force);
            runOnUiThread(() -> {
                epgLoading = false;
                gridAdapter.notifyDataSetChanged();
                if (toast) {
                    Toast.makeText(this, "📺 Guide EPG chargé (" + Epg.MAP.size() + " chaînes)", Toast.LENGTH_LONG).show();
                }
            });
        }).start();
    }

    // ---------- Sources ----------

    private File sourceFile() {
        return new File(getFilesDir(), "source.m3u");
    }

    private void openSourceMenu() {
        new AlertDialog.Builder(this).setTitle("Menu")
                .setItems(new String[]{"➕  Lien M3U / M3U8", "🔑  Compte Xtream Codes", "📺  Rafraîchir le guide EPG", "♻️  Revenir aux listes par défaut"},
                        (d, i) -> {
                            if (i == 0) askM3u();
                            else if (i == 1) askXtream();
                            else if (i == 2) {
                                Toast.makeText(this, "Mise à jour du guide…", Toast.LENGTH_SHORT).show();
                                loadEpgAsync(true, true);
                            } else resetSource();
                        }).show();
    }

    private static boolean isGo(int action, KeyEvent e) {
        return action == EditorInfo.IME_ACTION_GO || action == EditorInfo.IME_ACTION_DONE
                || action == EditorInfo.IME_ACTION_NEXT || action == EditorInfo.IME_ACTION_SEARCH
                || (e != null && e.getKeyCode() == KeyEvent.KEYCODE_ENTER);
    }

    private void askM3u() {
        final EditText et = new EditText(this);
        et.setInputType(android.text.InputType.TYPE_TEXT_VARIATION_URI | android.text.InputType.TYPE_CLASS_TEXT);
        et.setImeOptions(EditorInfo.IME_ACTION_GO);
        et.setHint("http://...  (lien .m3u / .m3u8)");
        final AlertDialog d = new AlertDialog.Builder(this).setTitle("Lien M3U / M3U8").setView(et)
                .setPositiveButton("Charger", (x, i) -> {
                    String s = et.getText().toString().trim();
                    if (s.length() > 0) loadUserSource(s);
                })
                .setNegativeButton("Annuler", null).create();
        et.setOnEditorActionListener((v, a, e) -> {
            if (!isGo(a, e)) return false;
            String s = et.getText().toString().trim();
            d.dismiss();
            if (s.length() > 0) loadUserSource(s);
            return true;
        });
        d.show();
    }

    private void askSearch() {
        final EditText et = new EditText(this);
        et.setSingleLine(true);
        et.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        et.setHint("Nom de chaîne ou de film…");
        final AlertDialog d = new AlertDialog.Builder(this).setTitle("🔍 Rechercher").setView(et)
                .setPositiveButton("Chercher", (x, i) -> runSearch(et.getText().toString()))
                .setNegativeButton("Annuler", null).create();
        et.setOnEditorActionListener((v, a, e) -> {
            if (!isGo(a, e)) return false;
            d.dismiss();
            runSearch(et.getText().toString());
            return true;
        });
        d.show();
    }

    private void runSearch(String q) {
        if (q == null) return;
        String s = Genres.simplify(q.trim());
        if (s.length() == 0) return;
        ArrayList<Channel> res = new ArrayList<>();
        for (Channel c : all) {
            if (c.name != null && Genres.simplify(c.name).contains(s)) res.add(c);
        }
        if (res.isEmpty()) {
            Toast.makeText(this, "Aucun résultat pour « " + q.trim() + " »", Toast.LENGTH_SHORT).show();
            return;
        }
        current = res;
        currentLabel = "🔎 « " + q.trim() + " »";
        gridAdapter.notifyDataSetChanged();
        grid.setSelection(0);
        crumb.setText(currentLabel + "  ·  " + res.size() + " résultats");
        grid.requestFocus();
    }

    private void askXtream() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (getResources().getDisplayMetrics().density * 16);
        box.setPadding(pad, pad, pad, 0);
        final EditText host = new EditText(this);
        host.setHint("http://serveur:port");
        host.setInputType(android.text.InputType.TYPE_TEXT_VARIATION_URI | android.text.InputType.TYPE_CLASS_TEXT);
        final EditText user = new EditText(this);
        user.setHint("Utilisateur");
        final EditText pass = new EditText(this);
        pass.setHint("Mot de passe");
        pass.setImeOptions(EditorInfo.IME_ACTION_GO);
        box.addView(host);
        box.addView(user);
        box.addView(pass);
        final AlertDialog d = new AlertDialog.Builder(this).setTitle("Compte Xtream Codes").setView(box)
                .setPositiveButton("Charger", (x, i) -> loadXtream(host.getText().toString(), user.getText().toString(), pass.getText().toString()))
                .setNegativeButton("Annuler", null).create();
        pass.setOnEditorActionListener((v, a, e) -> {
            if (!isGo(a, e)) return false;
            d.dismiss();
            loadXtream(host.getText().toString(), user.getText().toString(), pass.getText().toString());
            return true;
        });
        d.show();
    }

    private void loadXtream(String h, String u, String p) {
        String host = h.trim(), user = u.trim(), pass = p.trim();
        if (host.length() == 0 || user.length() == 0) return;
        if (!host.startsWith("http")) host = "http://" + host;
        if (host.endsWith("/")) host = host.substring(0, host.length() - 1);
        try {
            loadUserSource(host + "/get.php?username=" + URLEncoder.encode(user, "UTF-8")
                    + "&password=" + URLEncoder.encode(pass, "UTF-8") + "&type=m3u_plus&output=ts");
        } catch (Exception e) {
            Toast.makeText(this, "Lien invalide", Toast.LENGTH_SHORT).show();
        }
    }

    private void resetSource() {
        prefs.edit().remove(KEY_SRC_URL).apply();
        File f = sourceFile();
        if (f.exists()) f.delete();
        reloadAll();
        Toast.makeText(this, "Listes par défaut restaurées", Toast.LENGTH_SHORT).show();
    }

    private void loadUserSource(final String url) {
        Toast.makeText(this, "Téléchargement de la source...", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            final boolean ok = download(url, sourceFile());
            runOnUiThread(() -> {
                if (ok) {
                    prefs.edit().putString(KEY_SRC_URL, url).apply();
                    reloadAll();
                    Toast.makeText(this, "Source chargée : " + all.size() + " entrées", Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(this, "Échec du chargement. Vérifie le lien.", Toast.LENGTH_LONG).show();
                }
            });
        }).start();
    }

    private static boolean download(String url, File out) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestProperty("User-Agent", Epg.UA);
            c.setConnectTimeout(20000);
            c.setReadTimeout(30000);
            c.setInstanceFollowRedirects(true);
            c.connect();
            if (c.getResponseCode() / 100 != 2) return false;
            try (InputStream in = c.getInputStream(); FileOutputStream fo = new FileOutputStream(out)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) fo.write(buf, 0, n);
            }
            return out.length() > 0;
        } catch (Throwable t) {
            return false;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    // ---------- Catégories ----------

    private void reloadAll() {
        all.clear();
        catMap.clear();
        catLabels.clear();
        loadPlaylist();
        buildCategories();
        refreshUi(true);
    }

    private void refreshCatAdapter() {
        ArrayList<String> rows = new ArrayList<>();
        for (String l : catLabels) rows.add(l + "   (" + catMap.get(l).size() + ")");
        catList.setAdapter(new ArrayAdapter<>(this, R.layout.row_cat, rows));
    }

    private void refreshUi(boolean focus) {
        refreshCatAdapter();
        if (catLabels.isEmpty()) {
            Toast.makeText(this, "Aucune chaîne chargée", Toast.LENGTH_LONG).show();
            return;
        }
        showCategory(0);
        if (focus) {
            catList.requestFocus();
            catList.setSelection(0);
        }
    }

    private void reloadKeepingCategory() {
        String keep = (selectedCat >= 0 && selectedCat < catLabels.size()) ? catLabels.get(selectedCat) : CAT_ALL;
        catMap.clear();
        catLabels.clear();
        buildCategories();
        refreshCatAdapter();
        int idx = catLabels.indexOf(keep);
        if (idx < 0) idx = 0;
        showCategory(idx);
        catList.setSelection(idx);
    }

    private void showCategory(int i) {
        if (i < 0 || i >= catLabels.size()) return;
        selectedCat = i;
        String label = catLabels.get(i);
        current = catMap.get(label);
        currentLabel = label.trim();
        gridAdapter.notifyDataSetChanged();
        grid.setSelection(0);
        crumb.setText(currentLabel + "  ·  " + current.size() + (label.startsWith(GENRE_PREFIX) ? " films" : " chaînes"));
    }

    private void updateBufferLabel() {
        int i = prefs.getInt(KEY_BUFFER, 1);
        if (i < 0 || i >= BUFFER_LABELS.length) i = 0;
        bufferBtn.setText("Tampon : " + BUFFER_LABELS[i]);
    }

    static String mapGroup(String g) {
        String t = g.trim();
        String l = t.toLowerCase();
        if (l.equals("zzfr")) return "🇫🇷 Français";
        if (l.equals("zzafrique")) return CAT_AFRICA;
        if (l.contains("cinema") || l.contains("ciné") || l.contains("film") || l.startsWith("movie")
                || l.contains("movies") || l.contains("vod")) return CAT_FILMS;
        if (l.contains("serie") || l.contains("séri") || l.contains("tv show") || l.contains("show tv")) return "📺 Séries";
        if (l.startsWith("general") || l.equals("undefined") || l.length() == 0) return "Général";
        if (l.startsWith("news") || l.contains("info") || l.contains("actual")) return "Infos";
        if (l.startsWith("entertain") || l.contains("divertis")) return "Divertissement";
        if (l.startsWith("sport")) return "Sport";
        if (l.startsWith("kids") || l.startsWith("animation") || l.contains("enfant")) return "Enfants";
        if (l.startsWith("music") || l.contains("musique")) return "Musique";
        if (l.startsWith("documentary") || l.contains("docu")) return "Documentaires";
        if (l.startsWith("culture")) return "Culture";
        if (l.startsWith("comedy") || l.contains("comédie")) return "Comédie";
        if (l.startsWith("relig")) return "Religieux";
        return t;
    }

    private void buildCategories() {
        final LinkedHashMap<String, ArrayList<Channel>> map = new LinkedHashMap<>();
        map.put(CAT_ALL, new ArrayList<>(all));
        final LinkedHashMap<String, ArrayList<Channel>> genres = new LinkedHashMap<>();
        final LinkedHashMap<String, ArrayList<Channel>> countries = new LinkedHashMap<>();

        for (Channel c : all) {
            LinkedHashSet<String> cats = new LinkedHashSet<>();
            for (String g : c.groups) {
                if (g != null && g.trim().length() > 0) cats.add(mapGroup(g));
            }
            if (c.country != null) cats.add(CAT_AFRICA);
            if (cats.isEmpty()) cats.add("Général");
            for (String k : cats) {
                ArrayList<Channel> l = map.get(k);
                if (l == null) map.put(k, l = new ArrayList<>());
                l.add(c);
            }
            if (c.country != null) {
                String key = COUNTRY_PREFIX + Africa.label(c.country);
                ArrayList<Channel> l = countries.get(key);
                if (l == null) countries.put(key, l = new ArrayList<>());
                l.add(c);
            }
            if (cats.contains(CAT_FILMS)) {
                String key = GENRE_PREFIX + Genres.of(c);
                ArrayList<Channel> l = genres.get(key);
                if (l == null) genres.put(key, l = new ArrayList<>());
                l.add(c);
            }
        }

        if (favCache != null && !favCache.isEmpty()) {
            ArrayList<Channel> favs = new ArrayList<>();
            for (Channel c : all) if (favCache.contains(c.url)) favs.add(c);
            if (!favs.isEmpty()) map.put(CAT_FAV, favs);
        }

        String rec = prefs.getString(KEY_RECENTS, "");
        if (rec.length() > 0) {
            HashMap<String, Channel> byUrl = new HashMap<>();
            for (Channel c : all) if (!byUrl.containsKey(c.url)) byUrl.put(c.url, c);
            ArrayList<Channel> recents = new ArrayList<>();
            for (String u : rec.split("\n")) {
                Channel c = byUrl.get(u);
                if (c != null) recents.add(c);
            }
            if (!recents.isEmpty()) map.put(CAT_RECENT, recents);
        }

        // Genres de films : du plus fourni au moins fourni, « Autres films » en dernier
        ArrayList<String> genreKeys = new ArrayList<>(genres.keySet());
        final String other = GENRE_PREFIX + Genres.OTHER;
        Collections.sort(genreKeys, (a, b) -> {
            if (a.equals(other)) return 1;
            if (b.equals(other)) return -1;
            return genres.get(b).size() - genres.get(a).size();
        });

        // Pays africains : Afrique de l'Ouest dans l'ordre fixé, puis les autres du plus fourni au moins fourni
        ArrayList<String> countryKeys = new ArrayList<>();
        String panKey = COUNTRY_PREFIX + Africa.label(Africa.PAN);
        if (countries.containsKey(panKey)) countryKeys.add(panKey);
        for (String cc : Africa.WEST) {
            String k = COUNTRY_PREFIX + Africa.label(cc);
            if (countries.containsKey(k)) countryKeys.add(k);
        }
        ArrayList<String> otherCountries = new ArrayList<>();
        for (String k : countries.keySet()) if (!countryKeys.contains(k)) otherCountries.add(k);
        Collections.sort(otherCountries, (a, b) -> countries.get(b).size() - countries.get(a).size());
        countryKeys.addAll(otherCountries);

        ArrayList<String> order = new ArrayList<>();
        order.add(CAT_ALL);
        for (String p : PREFERRED) {
            if (p.equals(CAT_ALL) || !map.containsKey(p)) continue;
            order.add(p);
            if (p.equals(CAT_FILMS) && genreKeys.size() > 1) order.addAll(genreKeys);
            if (p.equals(CAT_AFRICA)) order.addAll(countryKeys);
        }
        ArrayList<String> rest = new ArrayList<>();
        for (String k : map.keySet()) if (!order.contains(k)) rest.add(k);
        Collections.sort(rest, (a, b) -> map.get(b).size() - map.get(a).size());
        order.addAll(rest);

        for (String k : order) {
            ArrayList<Channel> l = map.containsKey(k) ? map.get(k) : genres.containsKey(k) ? genres.get(k) : countries.get(k);
            if (l == null) continue;
            catMap.put(k, l);
            catLabels.add(k);
        }
    }

    // ---------- Favoris ----------

    private void refreshFavCache() {
        favCache = new HashSet<>(prefs.getStringSet(KEY_FAVS, new HashSet<>()));
    }

    private void toggleFav(Channel c) {
        if (c == null || c.url == null) return;
        HashSet<String> s = new HashSet<>(prefs.getStringSet(KEY_FAVS, new HashSet<>()));
        if (s.contains(c.url)) {
            s.remove(c.url);
            Toast.makeText(this, "Retiré des favoris", Toast.LENGTH_SHORT).show();
        } else {
            s.add(c.url);
            Toast.makeText(this, "⭐ Ajouté aux favoris", Toast.LENGTH_SHORT).show();
        }
        prefs.edit().putStringSet(KEY_FAVS, s).apply();
        favCache = s;
        reloadKeepingCategory();
    }

    // ---------- Lecture de la liste M3U ----------

    private final HashSet<String> loadedUrls = new HashSet<>();

    private void loadPlaylist() {
        loadedUrls.clear();
        try {
            loadFrom(getAssets().open("verified.m3u"));
        } catch (Exception ignored) {
        }
        try {
            // Chaînes africaines ajoutées en v14.1 (iptv-org + Free-TV), avec leur pays
            loadFrom(getAssets().open("afrique.m3u"));
        } catch (Exception ignored) {
        }
        File f = sourceFile();
        if (f.exists() && f.length() > 0) {
            try {
                loadFrom(new FileInputStream(f));
            } catch (Exception ignored) {
            }
        }
    }

    private void loadFrom(InputStream in) {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"))) {
            String group = null, name = null, id = null, logo = null, ua = null, ref = null, line;
            while ((line = r.readLine()) != null) {
                String t = line.trim();
                if (t.length() == 0) continue;
                if (t.startsWith("#EXTVLCOPT:http-user-agent=")) {
                    ua = t.substring(t.indexOf('=') + 1).trim();
                } else if (t.startsWith("#EXTVLCOPT:http-referrer=") || t.startsWith("#EXTVLCOPT:http-referer=")) {
                    ref = t.substring(t.indexOf('=') + 1).trim();
                } else if (t.startsWith("#EXTINF")) {
                    ua = ref = null;
                    logo = attr(t, "tvg-logo");
                    group = attr(t, "group-title");
                    id = attr(t, "tvg-id");
                    int comma = lastTopLevelComma(t);
                    name = comma >= 0 ? t.substring(comma + 1).trim() : "Chaîne";
                } else if (!t.startsWith("#")) {
                    if (!loadedUrls.add(t)) {
                        group = name = id = logo = ua = ref = null;
                        continue;
                    }
                    ArrayList<String> groups = new ArrayList<>();
                    String country = Africa.fromTvgId(id);
                    if (group != null && group.length() > 0) {
                        for (String g : group.split(";")) {
                            if (g.startsWith("AFR:")) {
                                String cc = g.substring(4).trim().toLowerCase();
                                if (Africa.isAfrican(cc)) country = cc;
                            } else {
                                groups.add(g);
                            }
                        }
                    }
                    if (groups.isEmpty()) groups.add("Undefined");
                    if (id != null) {
                        int at = id.indexOf('@');
                        if (at >= 0) id = id.substring(0, at);
                    }
                    Channel ch = new Channel(name != null ? name : t, t, logo, groups.toArray(new String[0]), Epg.norm(id), country);
                    ch.userAgent = ua;
                    ch.referer = ref;
                    all.add(ch);
                    group = name = id = logo = ua = ref = null;
                }
            }
        } catch (Exception ignored) {
        }
    }

    /** Virgule qui sépare les attributs du nom (ignore les virgules entre guillemets). */
    private static int lastTopLevelComma(String s) {
        boolean q = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"') q = !q;
            else if (c == ',' && !q) return i;
        }
        return -1;
    }

    private static String attr(String s, String key) {
        String k = key + "=\"";
        int i = s.indexOf(k);
        if (i < 0) return null;
        int st = i + k.length();
        int e = s.indexOf('"', st);
        return e < 0 ? null : s.substring(st, e);
    }

    // ---------- Grille ----------

    private class GridAdapter extends BaseAdapter {
        private final LayoutInflater inf = LayoutInflater.from(MainActivity.this);

        @Override
        public int getCount() {
            return current.size();
        }

        @Override
        public Object getItem(int i) {
            return current.get(i);
        }

        @Override
        public long getItemId(int i) {
            return i;
        }

        @Override
        public View getView(int i, View v, ViewGroup parent) {
            if (v == null) v = inf.inflate(R.layout.cell_channel, parent, false);
            Channel c = current.get(i);
            TextView name = v.findViewById(R.id.name);
            ImageView logo = v.findViewById(R.id.logo);
            TextView epg = v.findViewById(R.id.epg);
            name.setText(c.url != null && favCache.contains(c.url) ? "⭐ " + c.name : c.name);
            Epg.Slot s = Epg.get(c.normId);
            if (s != null && s.nowTitle != null) {
                epg.setText("● " + s.nowTitle);
                epg.setVisibility(View.VISIBLE);
            } else {
                epg.setVisibility(View.GONE);
            }
            ImageLoader.load(c.logo, logo, R.drawable.logo_ph);
            return v;
        }
    }
}
