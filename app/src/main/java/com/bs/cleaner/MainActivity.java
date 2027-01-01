package com.bs.cleaner;

import android.Manifest;
import android.app.*;
import android.app.usage.*;
import android.content.*;
import android.content.pm.*;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.*;
import android.os.storage.StorageManager;
import android.provider.DocumentsContract;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.LruCache;
import android.view.*;
import android.webkit.MimeTypeMap;
import android.widget.*;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

public class MainActivity extends Activity {
    static final int HOME = 0, RESULTS = 1, APPS = 2, TRASH = 3;
    static final int[] CAT = {Item.DUP, Item.SIMILAR, Item.BIG, Item.APK, Item.TEMP, Item.OLD, Item.EMPTY};
    static final String[] CAT_NAME = {"Doublons", "Photos similaires", "Gros fichiers", "Fichiers APK", "Temporaires", "Vieux téléchargements", "Dossiers vides"};
    static final String[] CAT_HELP = {
            "Fichiers strictement identiques (SHA-256). Une copie est toujours conservée.",
            "Photos qui se ressemblent. Compare-les toi-même avant de choisir.",
            "Fichiers de 50 Mo et plus.",
            "Fichiers d'installation. Inutiles une fois l'application installée.",
            "Miniatures, journaux et téléchargements interrompus de plus d'un jour.",
            "Dans le dossier Téléchargements depuis plus de 90 jours.",
            "Dossiers qui ne contiennent aucun fichier."};

    FrameLayout frame;
    int screen = HOME, cat = 0, sort = 0;
    ScanEngine.Result result;
    boolean busy, treeMode;
    volatile boolean cancel;
    Uri tree;
    Dialog progress;
    TextView progressText, footer;
    ListView list;
    List<Item> shown = new ArrayList<>();
    List<Trash.Entry> trash = new ArrayList<>();
    List<AppRow> apps = new ArrayList<>();
    String pendingUninstall;
    boolean wantScan;
    final ExecutorService work = Executors.newSingleThreadExecutor(), thumbs = Executors.newFixedThreadPool(3);
    final LruCache<String, Bitmap> cache = new LruCache<String, Bitmap>(16 * 1024 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        frame = new FrameLayout(this);
        frame.setBackgroundColor(Ui.BG);
        frame.setOnApplyWindowInsetsListener((v, in) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                Insets i = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                v.setPadding(i.left, i.top, i.right, i.bottom);
            } else v.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(), in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
            return in;
        });
        setContentView(frame);
        home();
        if (access()) work.execute(() -> Trash.expire(roots(), System.currentTimeMillis()));
    }
    @Override protected void onResume() {
        super.onResume();
        if (busy) return;
        if (wantScan && access()) { wantScan = false; scanAll(); return; }
        if (screen == HOME) home();
        if (screen == APPS) {
            if (pendingUninstall != null && !installed(pendingUninstall)) toast("Application désinstallée");
            pendingUninstall = null;
            loadApps();
        }
    }
    @Override protected void onDestroy() {
        cancel = true;
        if (progress != null) progress.dismiss();
        work.shutdown(); thumbs.shutdownNow();
        super.onDestroy();
    }
    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() { if (screen != HOME) home(); else super.onBackPressed(); }

    // ---------- Accès et mémoires ----------
    boolean access() {
        if (Build.VERSION.SDK_INT >= 30) return Environment.isExternalStorageManager();
        return checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }
    void askAccess() {
        if (Build.VERSION.SDK_INT >= 30) {
            try { startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + getPackageName()))); }
            catch (ActivityNotFoundException e) { open(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)); }
        } else if (!getPreferences(0).getBoolean("asked", false) || shouldShowRequestPermissionRationale(Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
            getPreferences(0).edit().putBoolean("asked", true).apply();
            requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE}, 5);
        } else details(getPackageName());
    }
    boolean usage() {
        AppOpsManager m = getSystemService(AppOpsManager.class);
        return m.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), getPackageName()) == AppOpsManager.MODE_ALLOWED;
    }
    List<File> roots() {
        List<File> out = new ArrayList<>();
        for (File f : getExternalFilesDirs(null)) {
            if (f == null) continue;
            int p = f.getPath().indexOf("/Android/");
            if (p > 0) out.add(new File(f.getPath().substring(0, p)));
        }
        return out;
    }
    void open(Intent i) { try { startActivity(i); } catch (Exception e) { toast("Écran indisponible sur ce téléphone"); } }
    void details(String pkg) { open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg))); }
    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }
    void ui(Runnable r) { runOnUiThread(() -> { if (!isDestroyed()) r.run(); }); }

    // ---------- Accueil ----------
    void setScreen(int s, View v) { screen = s; frame.removeAllViews(); frame.addView(v, new FrameLayout.LayoutParams(-1, -1)); frame.requestApplyInsets(); }
    LinearLayout card(LinearLayout parent, int top) {
        LinearLayout c = Ui.col(this);
        int p = Ui.dp(this, 16);
        c.setPadding(p, p, p, p); c.setBackground(Ui.round(this, Ui.CARD, 20, false));
        parent.addView(c, Ui.lp(this, -1, -2, 0, top));
        return c;
    }
    void home() {
        ScrollView sv = new ScrollView(this);
        LinearLayout r = Ui.col(this);
        int p = Ui.dp(this, 20);
        r.setPadding(p, Ui.dp(this, 14), p, p);
        sv.addView(r);
        r.addView(Ui.text(this, "BS CLEANER", 28, Ui.MINT, true));
        r.addView(Ui.text(this, "Ton téléphone, léger et rangé", 14, Ui.SOFT, false));

        LinearLayout mem = Ui.row(this);
        mem.setPadding(p, p, p, p); mem.setBackground(Ui.round(this, Ui.CARD, 20, false));
        r.addView(mem, Ui.lp(this, -1, -2, 0, 16));
        StatFs s = new StatFs(Environment.getExternalStorageDirectory().getPath());
        long total = s.getTotalBytes(), free = s.getAvailableBytes();
        float used = total == 0 ? 0 : (total - free) / (float) total;
        Ui.Ring ring = new Ui.Ring(this);
        ring.set(used, Math.round(used * 100) + " %", "occupés");
        mem.addView(ring, new LinearLayout.LayoutParams(Ui.dp(this, 124), Ui.dp(this, 124)));
        LinearLayout info = Ui.col(this);
        info.setPadding(Ui.dp(this, 18), 0, 0, 0);
        info.addView(Ui.text(this, Ui.size(free), 24, Ui.TEXT, true));
        info.addView(Ui.text(this, "libres sur " + Ui.size(total), 14, Ui.SOFT, false));
        for (File root : roots()) {
            if (root.equals(Environment.getExternalStorageDirectory())) continue;
            try { info.addView(Ui.text(this, "Carte SD : " + Ui.size(new StatFs(root.getPath()).getAvailableBytes()) + " libres", 13, Ui.SOFT, false), Ui.lp(this, -2, -2, 0, 6)); }
            catch (Exception ignored) { }
        }
        mem.addView(info, new LinearLayout.LayoutParams(0, -2, 1));

        if (!access()) {
            LinearLayout c = card(r, 12);
            c.addView(Ui.text(this, "Une autorisation à donner", 16, Ui.AMBER, true));
            c.addView(Ui.text(this, "Active « Accès à tous les fichiers » pour analyser tout le téléphone. BS CLEANER n'a pas accès à Internet : tes fichiers ne sortent jamais du téléphone.", 14, Ui.SOFT, false), Ui.lp(this, -1, -2, 0, 4));
        }
        r.addView(Ui.button(this, result == null ? "Analyser mon téléphone" : "Relancer l'analyse", Ui.MINT, Ui.BG, this::startScan), Ui.lp(this, -1, Ui.dp(this, 58), 0, 14));
        if (result != null) summary(r);

        r.addView(Ui.text(this, "Outils", 18, Ui.TEXT, true), Ui.lp(this, -1, -2, 0, 22));
        tool(r, "Vider le cache des applications", "Sans toucher à tes comptes ni à tes données", this::clearCaches);
        tool(r, "Applications", "Taille, dernière utilisation, désinstallation", this::appsScreen);
        tool(r, "Photos similaires", "Rafales et photos presque identiques", this::findSimilar);
        tool(r, "Corbeille", "Restaurer ou libérer définitivement l'espace", this::trashScreen);
        tool(r, "Analyser un seul dossier", "Sans donner l'accès à tout le téléphone", () -> {
            if (!busy) try { startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), 1); } catch (ActivityNotFoundException e) { toast("Sélecteur de dossiers indisponible"); }
        });
        TextView sign = Ui.text(this, "BS CLEANER 2.0  •  © BSINALY  •  0779687995", 12, Ui.SOFT, false);
        sign.setGravity(Gravity.CENTER);
        r.addView(sign, Ui.lp(this, -1, -2, 0, 24));
        setScreen(HOME, sv);
    }
    void tool(LinearLayout r, String title, String sub, Runnable go) {
        LinearLayout c = card(r, 8);
        c.setBackground(Ui.round(this, Ui.CARD, 16, true));
        c.addView(Ui.text(this, title, 16, Ui.TEXT, true));
        c.addView(Ui.text(this, sub, 13, Ui.SOFT, false));
        c.setOnClickListener(v -> go.run());
    }
    void summary(LinearLayout r) {
        LinearLayout c = card(r, 14);
        ScanEngine.Result res = result;
        long gain = 0; int n = 0;
        for (Item i : res.items) if (ScanEngine.safe(i)) { gain += i.size; n++; }
        c.addView(Ui.text(this, n == 0 ? "Rien à nettoyer" : Ui.size(gain) + " à nettoyer sans risque", 20, Ui.MINT, true));
        c.addView(Ui.text(this, String.format(Locale.FRANCE, "%,d fichiers analysés, %s", res.files, Ui.size(res.bytes))
                + (treeMode ? " (dossier choisi)" : "") + (res.cancelled ? "\nAnalyse arrêtée : résultats partiels" : ""), 13, Ui.SOFT, false));
        if (n > 0) c.addView(Ui.button(this, "Nettoyage intelligent", Ui.CARD2, Ui.MINT, () -> {
            ScanEngine.smartSelect(result.items); confirmDelete();
        }), Ui.lp(this, -1, -2, 0, 12));
        if (res.bytes > 0) {
            c.addView(new Ui.Bar(this, res.byType), Ui.lp(this, -1, Ui.dp(this, 12), 0, 16));
            for (int i = 0; i < 6; i += 2) {
                LinearLayout line = Ui.row(this);
                for (int k = i; k < i + 2; k++) {
                    android.text.SpannableString t = new android.text.SpannableString("●  " + Ui.TYPE_NAMES[k] + "  " + Ui.size(res.byType[k]));
                    t.setSpan(new android.text.style.ForegroundColorSpan(Ui.TYPES[k]), 0, 1, 0);
                    TextView v = Ui.text(this, "", 12, Ui.SOFT, false); v.setText(t);
                    line.addView(v, new LinearLayout.LayoutParams(0, -2, 1));
                }
                c.addView(line, Ui.lp(this, -1, -2, 0, 7));
            }
        }
        for (int k = 0; k < CAT.length; k++) {
            int count = 0; long sum = 0;
            for (Item i : res.items) if (i.has(CAT[k])) { count++; if (CAT[k] != Item.DUP || !i.keeper) sum += i.size; }
            if (count == 0) continue;
            LinearLayout line = Ui.row(this);
            int pad = Ui.dp(this, 14);
            line.setPadding(pad, pad, pad, pad);
            line.setBackground(Ui.round(this, Ui.CARD, 16, true));
            LinearLayout left = Ui.col(this);
            left.addView(Ui.text(this, CAT_NAME[k], 16, Ui.TEXT, true));
            left.addView(Ui.text(this, String.format(Locale.FRANCE, "%,d élément%s", count, count > 1 ? "s" : ""), 13, Ui.SOFT, false));
            line.addView(left, new LinearLayout.LayoutParams(0, -2, 1));
            line.addView(Ui.text(this, CAT[k] == Item.EMPTY ? "Voir" : Ui.size(sum), 16, Ui.MINT, true));
            final int kk = k;
            line.setOnClickListener(v -> { cat = kk; sort = 0; for (Item i : result.items) i.selected = false; results(); });
            r.addView(line, Ui.lp(this, -1, -2, 0, 8));
        }
    }

    // ---------- Analyse ----------
    void startScan() {
        if (busy) return;
        if (access()) { scanAll(); return; }
        wantScan = true; askAccess();
    }
    @Override public void onRequestPermissionsResult(int c, String[] p, int[] g) {
        if (c == 5 && !access()) { wantScan = false; toast("Autorisation refusée : tu peux analyser un seul dossier"); }
        home();
    }
    @Override protected void onActivityResult(int r, int c, Intent d) {
        super.onActivityResult(r, c, d);
        if (r == 1 && c == RESULT_OK && d != null && d.getData() != null) { tree = d.getData(); scanTree(); }
        if (r == 2) toast(c == RESULT_OK ? "Cache des applications vidé" : "Nettoyage du cache annulé");
    }
    void begin(String title) {
        busy = true; cancel = false;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout c = Ui.col(this);
        int p = Ui.dp(this, 24); c.setPadding(p, p, p, p);
        c.setBackground(Ui.round(this, Ui.CARD, 22, false));
        c.addView(Ui.text(this, title, 18, Ui.TEXT, true));
        ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setIndeterminate(true);
        c.addView(bar, Ui.lp(this, -1, -2, 0, 12));
        progressText = Ui.text(this, "Préparation…", 14, Ui.SOFT, false);
        progressText.setMinLines(2);
        c.addView(progressText, Ui.lp(this, -1, -2, 0, 8));
        c.addView(Ui.button(this, "Arrêter", Ui.CARD2, Ui.TEXT, () -> { cancel = true; progressText.setText("Arrêt en cours…"); }), Ui.lp(this, -1, -2, 0, 12));
        progress = new Dialog(this);
        progress.requestWindowFeature(Window.FEATURE_NO_TITLE);
        progress.setContentView(c); progress.setCancelable(false);
        Window w = progress.getWindow();
        w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
        progress.show();
        w.setLayout(getResources().getDisplayMetrics().widthPixels - Ui.dp(this, 48), -2);
    }
    void end() {
        busy = false;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (progress != null) { progress.dismiss(); progress = null; }
    }
    void say(String s) { ui(() -> { if (progress != null && !cancel) progressText.setText(s); }); }

    final ScanEngine.Host host = new ScanEngine.Host() {
        long last;
        @Override public InputStream open(Item i) throws IOException { return stream(i); }
        @Override public void progress(String phase, int n, long bytes) {
            long t = SystemClock.uptimeMillis();
            if (t - last < 150) return;
            last = t;
            say(String.format(Locale.FRANCE, "%s\n%,d fichiers, %s", phase, n, Ui.size(bytes)));
        }
        @Override public boolean cancelled() { return cancel; }
        @Override public boolean apkInstalled(Item i) {
            if (i.file == null || !i.name.toLowerCase(Locale.ROOT).endsWith(".apk")) return false;
            try {
                PackageInfo a = getPackageManager().getPackageArchiveInfo(i.file.getPath(), 0);
                return a != null && code(getPackageManager().getPackageInfo(a.packageName, 0)) >= code(a);
            } catch (Exception e) { return false; }
        }
    };
    @SuppressWarnings("deprecation")
    static long code(PackageInfo p) { return Build.VERSION.SDK_INT >= 28 ? p.getLongVersionCode() : p.versionCode; }
    InputStream stream(Item i) throws IOException {
        return i.file != null ? new FileInputStream(i.file) : getContentResolver().openInputStream(Uri.parse(i.uri));
    }
    void scanAll() {
        if (busy) return;
        begin("Analyse en cours");
        work.execute(() -> {
            ScanEngine.Result r = null; String err = null;
            try { r = ScanEngine.scanFiles(roots(), host, System.currentTimeMillis()); }
            catch (Throwable e) { err = e.getClass().getSimpleName(); }
            done(r, err, false);
        });
    }
    void scanTree() {
        if (busy) return;
        begin("Analyse du dossier");
        work.execute(() -> {
            ScanEngine.Result r = new ScanEngine.Result(); String err = null;
            try {
                walkTree(DocumentsContract.getTreeDocumentId(tree), "", r, new HashSet<>());
                ScanEngine.finish(r, host, System.currentTimeMillis());
            } catch (Throwable e) { err = e.getClass().getSimpleName(); }
            done(r, err, true);
        });
    }
    void done(ScanEngine.Result r, String err, boolean isTree) {
        ui(() -> {
            end();
            if (err != null) { toast("Analyse impossible : " + err); home(); return; }
            result = r; treeMode = isTree;
            home();
        });
    }
    void walkTree(String id, String path, ScanEngine.Result r, Set<String> seen) {
        if (cancel || !seen.add(id)) return;
        String[] p = {"document_id", "_display_name", "mime_type", "_size", "last_modified"};
        List<String[]> dirs = new ArrayList<>();
        try (Cursor c = getContentResolver().query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, id), p, null, null, null)) {
            while (c != null && !cancel && c.moveToNext()) {
                String child = c.getString(0), name = String.valueOf(c.getString(1));
                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(c.getString(2))) { if (!name.equals(ScanEngine.TRASH_DIR)) dirs.add(new String[]{child, name}); }
                else if (!name.startsWith(".trashed-") && !name.startsWith(".pending-"))
                    ScanEngine.add(r, new Item(null, DocumentsContract.buildDocumentUriUsingTree(tree, child).toString(), name, path + "/" + name, c.getLong(3), c.getLong(4)), host);
            }
        } catch (Exception e) { r.unreadable++; }
        for (String[] d : dirs) walkTree(d[0], path + "/" + d[1], r, seen);
    }

    // ---------- Photos similaires ----------
    void findSimilar() {
        if (busy) return;
        if (result == null) { toast("Lance d'abord une analyse"); return; }
        List<Item> ph = new ArrayList<>();
        for (Item i : result.items) {
            i.flags &= ~Item.SIMILAR; i.simBest = false;
            String e = ScanEngine.ext(i.name);
            if (ScanEngine.type(i.name) == ScanEngine.IMAGE && !e.equals("gif") && i.size > 20480 && !i.has(Item.TEMP) && !(i.has(Item.DUP) && !i.keeper)) ph.add(i);
        }
        if (ph.size() < 2) { toast("Pas assez de photos à comparer"); return; }
        begin("Comparaison des photos");
        work.execute(() -> {
            int n = ph.size();
            long[] h = new long[n]; float[] ratio = new float[n]; int[] px = new int[n];
            AtomicInteger next = new AtomicInteger(), count = new AtomicInteger();
            Thread[] ts = new Thread[4];
            for (int t = 0; t < ts.length; t++) {
                ts[t] = new Thread(() -> {
                    int k;
                    while (!cancel && (k = next.getAndIncrement()) < n) {
                        try { visual(ph.get(k), k, h, ratio, px); } catch (Throwable ignored) { }
                        int d = count.incrementAndGet();
                        if (d % 10 == 0) say(String.format(Locale.FRANCE, "%,d photos sur %,d", d, n));
                    }
                });
                ts[t].start();
            }
            try { for (Thread t : ts) t.join(); } catch (InterruptedException ignored) { }
            int g = cancel ? -1 : ScanEngine.similar(ph, h, ratio, px);
            ui(() -> {
                end();
                if (g < 0) { toast("Comparaison arrêtée"); return; }
                if (g == 0) { toast("Aucune photo similaire trouvée"); return; }
                cat = 1; for (Item i : result.items) i.selected = false;
                results();
            });
        });
    }
    /** Empreinte visuelle (dHash 64 bits) : résiste au redimensionnement et à la compression. */
    void visual(Item it, int k, long[] h, float[] ratio, int[] px) throws IOException {
        BitmapFactory.Options o = new BitmapFactory.Options();
        Bitmap b = decode(it, 72, o);
        if (b == null) return;
        ratio[k] = o.outWidth / (float) o.outHeight; px[k] = o.outWidth * o.outHeight;
        Bitmap s = Bitmap.createScaledBitmap(b, 9, 8, true);
        long v = 0; int min = 255, max = 0;
        for (int y = 0; y < 8; y++) {
            int prev = 0;
            for (int x = 0; x < 9; x++) {
                int c = s.getPixel(x, y), g = (Color.red(c) * 3 + Color.green(c) * 6 + Color.blue(c)) / 10;
                min = Math.min(min, g); max = Math.max(max, g);
                if (x > 0) v = (v << 1) | (g > prev ? 1 : 0);
                prev = g;
            }
        }
        if (max - min > 24) h[k] = v; // images unies ignorées
    }
    /** Décode en petit ; o.outWidth et o.outHeight gardent la taille réelle. */
    Bitmap decode(Item it, int want, BitmapFactory.Options o) throws IOException {
        o.inJustDecodeBounds = true;
        try (InputStream in = stream(it)) { BitmapFactory.decodeStream(in, null, o); }
        int w = o.outWidth, h = o.outHeight;
        if (w <= 0 || h <= 0) return null;
        BitmapFactory.Options d = new BitmapFactory.Options();
        d.inSampleSize = 1;
        while (Math.min(w, h) / (d.inSampleSize * 2) >= want) d.inSampleSize *= 2;
        try (InputStream in = stream(it)) { return BitmapFactory.decodeStream(in, null, d); }
    }

    // ---------- Listes ----------
    LinearLayout bar(String title) {
        LinearLayout b = Ui.row(this);
        TextView back = Ui.text(this, "‹", 34, Ui.MINT, false);
        back.setGravity(Gravity.CENTER); back.setContentDescription("Retour");
        back.setOnClickListener(v -> home());
        b.addView(back, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 52)));
        TextView t = Ui.text(this, title, 20, Ui.TEXT, true);
        t.setSingleLine(); t.setEllipsize(TextUtils.TruncateAt.END);
        b.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        return b;
    }
    TextView link(LinearLayout bar, String s, Runnable r) {
        TextView t = Ui.text(this, s, 14, Ui.MINT, true);
        t.setGravity(Gravity.CENTER); t.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
        t.setOnClickListener(v -> r.run());
        bar.addView(t, new LinearLayout.LayoutParams(-2, Ui.dp(this, 48)));
        return t;
    }
    LinearLayout listScreen(LinearLayout top, String help, BaseAdapter a) {
        LinearLayout r = Ui.col(this);
        r.addView(top);
        TextView h = Ui.text(this, help, 13, Ui.SOFT, false);
        h.setPadding(Ui.dp(this, 20), 0, Ui.dp(this, 20), Ui.dp(this, 10));
        r.addView(h);
        list = new ListView(this);
        list.setDivider(null); list.setAdapter(a); list.setFastScrollEnabled(true);
        r.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        return r;
    }
    void results() {
        int flag = CAT[cat];
        shown = new ArrayList<>();
        for (Item i : result.items) if (i.has(flag)) shown.add(i);
        if (flag == Item.DUP) {
            Map<String, Long> w = new HashMap<>();
            for (Item i : shown) w.merge(i.group, i.size, Long::sum);
            shown.sort(Comparator.comparing((Item i) -> -w.get(i.group)).thenComparing(i -> i.group).thenComparing(i -> !i.keeper));
        } else if (flag == Item.SIMILAR) shown.sort(Comparator.comparing((Item i) -> i.simGroup).thenComparing(i -> !i.simBest));
        else if (sort == 1) shown.sort(Comparator.comparingLong(i -> i.modified));
        else if (sort == 2) shown.sort(Comparator.comparing(i -> i.name.toLowerCase(Locale.ROOT)));
        LinearLayout top = bar(CAT_NAME[cat]);
        if (flag != Item.DUP && flag != Item.SIMILAR)
            link(top, new String[]{"Taille", "Date", "Nom"}[sort], () -> { sort = (sort + 1) % 3; results(); });
        if (flag != Item.SIMILAR) link(top, "Tout", this::toggleAll);
        BaseAdapter ad = new ItemAdapter();
        LinearLayout r = listScreen(top, CAT_HELP[cat], ad);
        list.setOnItemClickListener((p, v, pos, id) -> {
            Item i = shown.get(pos);
            if (!i.selected && ScanEngine.lastCopy(i, result.items)) { toast("C'est la dernière copie : elle est protégée"); return; }
            i.selected = !i.selected; ad.notifyDataSetChanged(); foot();
        });
        list.setOnItemLongClickListener((p, v, pos, id) -> { preview(shown.get(pos)); return true; });
        footer = Ui.button(this, "", Ui.RED, Ui.BG, this::confirmDelete);
        LinearLayout.LayoutParams lp = Ui.lp(this, -1, Ui.dp(this, 54), 0, 8);
        lp.leftMargin = lp.rightMargin = Ui.dp(this, 16); lp.bottomMargin = Ui.dp(this, 12);
        r.addView(footer, lp);
        setScreen(RESULTS, r);
        foot();
    }
    void toggleAll() {
        boolean any = false;
        for (Item i : shown) any |= i.selected;
        for (Item i : shown) i.selected = false;
        if (!any) {
            Map<String, Integer> left = new HashMap<>();
            for (Item i : result.items) if (i.has(Item.DUP) && !i.selected) left.merge(i.group, 1, Integer::sum);
            for (Item i : shown) {
                if (CAT[cat] == Item.DUP && i.keeper) continue;
                if (i.has(Item.DUP)) { if (left.get(i.group) < 2) continue; left.merge(i.group, -1, Integer::sum); }
                i.selected = true;
            }
        }
        ((BaseAdapter) list.getAdapter()).notifyDataSetChanged(); foot();
    }
    void foot() {
        int n = 0; long s = 0;
        for (Item i : result.items) if (i.selected) { n++; s += i.size; }
        footer.setEnabled(n > 0);
        footer.setBackground(Ui.round(this, n > 0 ? Ui.RED : Ui.CARD2, 14, true)); footer.setTextColor(n > 0 ? Ui.BG : Ui.SOFT);
        footer.setText(n == 0 ? "Coche les éléments à supprimer" : "Supprimer " + n + " élément" + (n > 1 ? "s" : "") + " (" + Ui.size(s) + ")");
    }
    void preview(Item i) {
        if (i.has(Item.EMPTY)) { toast(i.path); return; }
        String m = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ScanEngine.ext(i.name));
        Uri u = i.file != null ? OpenProvider.uri(i.file) : Uri.parse(i.uri);
        try { startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(u, m == null ? "*/*" : m).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)); }
        catch (Exception e) { toast("Aucune application pour ouvrir ce fichier"); }
    }

    /** Ligne commune : vignette, deux textes, case à cocher. */
    final class Row {
        final LinearLayout v = Ui.row(MainActivity.this);
        final ImageView img = new ImageView(MainActivity.this);
        final TextView tag = Ui.text(MainActivity.this, "", 11, Ui.MINT, true), a = Ui.text(MainActivity.this, "", 15, Ui.TEXT, true),
                b = Ui.text(MainActivity.this, "", 12, Ui.SOFT, false), c = Ui.text(MainActivity.this, "", 12, Ui.MINT, true);
        final CheckBox box = new CheckBox(MainActivity.this);
        Row() {
            int p = Ui.dp(MainActivity.this, 10);
            v.setPadding(p * 2, p, p, p);
            FrameLayout f = new FrameLayout(MainActivity.this);
            f.setBackground(Ui.round(MainActivity.this, Ui.CARD2, 10, false)); f.setClipToOutline(true);
            tag.setGravity(Gravity.CENTER); img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            f.addView(tag, new FrameLayout.LayoutParams(-1, -1)); f.addView(img, new FrameLayout.LayoutParams(-1, -1));
            int s = Ui.dp(MainActivity.this, 50);
            v.addView(f, new LinearLayout.LayoutParams(s, s));
            LinearLayout t = Ui.col(MainActivity.this);
            t.setPadding(p + 4, 0, p, 0);
            a.setSingleLine(); a.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            b.setMaxLines(2); b.setEllipsize(TextUtils.TruncateAt.START);
            t.addView(a); t.addView(b); t.addView(c);
            v.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
            box.setClickable(false); box.setFocusable(false);
            v.addView(box);
            v.setTag(this);
        }
    }
    Row row(View v) { return v == null ? new Row() : (Row) v.getTag(); }

    final class ItemAdapter extends BaseAdapter {
        final SimpleDateFormat df = new SimpleDateFormat("dd/MM/yyyy", Locale.FRANCE);
        final List<Integer> band = new ArrayList<>();
        ItemAdapter() { // une teinte sur deux par groupe
            Object last = null; int n = 0;
            for (Item i : shown) {
                Object g = CAT[cat] == Item.DUP ? i.group : CAT[cat] == Item.SIMILAR ? (Object) i.simGroup : null;
                if (g != null && !g.equals(last)) n++;
                last = g; band.add(n % 2);
            }
        }
        @Override public int getCount() { return shown.size(); }
        @Override public Object getItem(int p) { return shown.get(p); }
        @Override public long getItemId(int p) { return p; }
        @Override public View getView(int p, View old, ViewGroup g) {
            Row r = row(old); Item i = shown.get(p);
            r.a.setText(i.name);
            String root = Environment.getExternalStorageDirectory().getPath() + "/", d = i.path.startsWith(root) ? i.path.substring(root.length()) : i.path;
            int cut = d.lastIndexOf('/');
            r.b.setText(cut > 0 ? d.substring(0, cut) : "Racine");
            String s = i.has(Item.EMPTY) ? "Dossier vide" : Ui.size(i.size) + (i.modified > 0 ? "  •  " + df.format(new Date(i.modified)) : "");
            if (CAT[cat] == Item.DUP && i.keeper) s += "  •  à garder";
            if (CAT[cat] == Item.SIMILAR && i.simBest) s += "  •  meilleure qualité";
            if (i.has(Item.APK) && i.apkInstalled) s += "  •  déjà installé";
            r.c.setText(s);
            r.box.setChecked(i.selected);
            r.v.setBackgroundColor(band.get(p) == 1 ? Ui.CARD : 0);
            String e = ScanEngine.ext(i.name).toUpperCase(Locale.ROOT);
            r.tag.setText(i.has(Item.EMPTY) ? "VIDE" : e.isEmpty() || e.length() > 5 ? "?" : e);
            thumb(r.img, i);
            return r.v;
        }
    }
    @SuppressWarnings("deprecation")
    void thumb(ImageView v, Item i) {
        String key = i.file != null ? i.path : i.uri;
        v.setTag(key);
        Bitmap hit = cache.get(key);
        v.setImageBitmap(hit);
        int t = ScanEngine.type(i.name);
        if (hit != null || i.has(Item.EMPTY) || (t != ScanEngine.IMAGE && !(t == ScanEngine.VIDEO && i.file != null))) return;
        thumbs.execute(() -> {
            if (!key.equals(v.getTag())) return; // ligne déjà recyclée
            Bitmap b = null;
            try {
                b = t == ScanEngine.IMAGE ? decode(i, 96, new BitmapFactory.Options())
                        : android.media.ThumbnailUtils.createVideoThumbnail(i.path, android.provider.MediaStore.Images.Thumbnails.MICRO_KIND);
            } catch (Throwable ignored) { }
            if (b == null) return;
            cache.put(key, b); Bitmap f = b;
            ui(() -> { if (key.equals(v.getTag())) v.setImageBitmap(f); });
        });
    }

    // ---------- Suppression ----------
    void confirmDelete() {
        if (busy) return;
        List<Item> sel = new ArrayList<>(); long size = 0; boolean files = true;
        for (Item i : result.items) if (i.selected) { sel.add(i); size += i.size; files &= i.file != null; }
        if (sel.isEmpty()) return;
        String what = sel.size() + " élément" + (sel.size() > 1 ? "s" : "") + ", " + Ui.size(size) + ".\n\n";
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle("Nettoyer la sélection ?").setNegativeButton("Annuler", null);
        if (files) b.setMessage(what + "Corbeille : récupérable pendant 30 jours, mais l'espace n'est libéré qu'une fois la corbeille vidée.\n\nDéfinitif : espace libéré tout de suite, sans retour possible.")
                .setPositiveButton("Corbeille", (d, w) -> delete(sel, true))
                .setNeutralButton("Définitif", (d, w) -> delete(sel, false));
        else b.setMessage(what + "La suppression est définitive pour un dossier choisi manuellement.").setPositiveButton("Supprimer", (d, w) -> delete(sel, false));
        b.show();
    }
    void delete(List<Item> sel, boolean bin) {
        if (busy) return;
        begin(bin ? "Mise à la corbeille" : "Suppression");
        List<Item> all = result.items;
        work.execute(() -> {
            List<File> roots = roots();
            Set<Item> gone = new HashSet<>(), chosen = new HashSet<>(sel);
            // Groupes de doublons dont une copie conservée existe toujours, vérifiée à l'instant
            Set<String> kept = new HashSet<>();
            for (Item i : all) if (i.has(Item.DUP) && !chosen.contains(i) && !kept.contains(i.group) && alive(i)) kept.add(i.group);
            List<Item> order = new ArrayList<>(sel);
            order.sort((a, c) -> Integer.compare(c.path.length(), a.path.length())); // sous-dossiers d'abord
            List<String> paths = new ArrayList<>();
            long freed = 0; int n = 0;
            for (Item i : order) {
                if (cancel) break;
                n++;
                if (n % 5 == 0) say(n + " sur " + order.size());
                if (i.has(Item.DUP) && !kept.contains(i.group)) continue;
                boolean ok = false;
                try {
                    if (i.file == null) ok = DocumentsContract.deleteDocument(getContentResolver(), Uri.parse(i.uri));
                    else if (i.has(Item.EMPTY)) ok = i.file.delete(); // refuse un dossier qui n'est plus vide
                    else if (alive(i)) ok = bin ? Trash.put(i.file, roots, System.currentTimeMillis()) : i.file.delete();
                } catch (Exception ignored) { }
                if (ok) { gone.add(i); freed += i.size; if (i.file != null) paths.add(i.path); }
            }
            if (!paths.isEmpty()) MediaScannerConnection.scanFile(this, paths.toArray(new String[0]), null, null);
            long f = freed; int miss = sel.size() - gone.size();
            ui(() -> {
                end();
                result.items.removeAll(gone);
                for (Item i : gone) if (!i.has(Item.EMPTY)) { result.files--; result.bytes -= i.size; result.byType[ScanEngine.type(i.name)] -= i.size; }
                for (Item i : result.items) i.selected = false;
                ScanEngine.regroup(result.items);
                toast((bin ? Ui.size(f) + " dans la corbeille" : Ui.size(f) + " libérés") + (miss > 0 ? " • " + miss + " non supprimé(s)" : ""));
                boolean more = false;
                for (Item i : result.items) more |= i.has(CAT[cat]);
                if (screen == RESULTS && more) results(); else home();
            });
        });
    }
    /** Le fichier est toujours là, inchangé depuis l'analyse. */
    boolean alive(Item i) {
        if (i.file != null) return i.file.isFile() && i.file.length() == i.size && i.file.lastModified() == i.modified;
        try (InputStream in = stream(i)) { return in != null; } catch (Exception e) { return false; }
    }

    // ---------- Corbeille ----------
    void trashScreen() {
        if (busy) return;
        if (!access()) { toast("Active d'abord l'accès à tous les fichiers"); askAccess(); return; }
        trash = Trash.list(roots());
        long s = 0; for (Trash.Entry e : trash) s += e.size;
        LinearLayout top = bar("Corbeille");
        SimpleDateFormat df = new SimpleDateFormat("dd/MM/yyyy", Locale.FRANCE);
        BaseAdapter ad = new BaseAdapter() {
            @Override public int getCount() { return trash.size(); }
            @Override public Object getItem(int p) { return trash.get(p); }
            @Override public long getItemId(int p) { return p; }
            @Override public View getView(int p, View o, ViewGroup g) {
                Row r = row(o); Trash.Entry e = trash.get(p);
                File f = new File(e.original);
                r.a.setText(f.getName()); r.b.setText(f.getParent());
                r.c.setText(Ui.size(e.size) + "  •  effacement le " + df.format(new Date(e.date + Trash.KEEP)));
                r.box.setChecked(e.selected);
                String x = ScanEngine.ext(f.getName()).toUpperCase(Locale.ROOT); r.tag.setText(x.isEmpty() || x.length() > 5 ? "?" : x);
                return r.v;
            }
        };
        if (!trash.isEmpty()) link(top, "Tout", () -> {
            boolean any = false; for (Trash.Entry e : trash) any |= e.selected;
            for (Trash.Entry e : trash) e.selected = !any;
            ad.notifyDataSetChanged();
        });
        LinearLayout r = listScreen(top, trash.isEmpty() ? "La corbeille est vide." : trash.size() + " fichier(s), " + Ui.size(s) + ". Effacement automatique 30 jours après la mise à la corbeille.", ad);
        list.setOnItemClickListener((p, v, pos, id) -> { trash.get(pos).selected = !trash.get(pos).selected; ad.notifyDataSetChanged(); });
        if (!trash.isEmpty()) {
            LinearLayout b = Ui.row(this);
            int m = Ui.dp(this, 16);
            b.setPadding(m, Ui.dp(this, 8), m, Ui.dp(this, 12));
            b.addView(Ui.button(this, "Restaurer", Ui.MINT, Ui.BG, () -> trashDo(true)), new LinearLayout.LayoutParams(0, -2, 1));
            LinearLayout.LayoutParams q = new LinearLayout.LayoutParams(0, -2, 1); q.leftMargin = Ui.dp(this, 10);
            b.addView(Ui.button(this, "Effacer", Ui.RED, Ui.BG, () -> trashDo(false)), q);
            r.addView(b);
        }
        setScreen(TRASH, r);
    }
    void trashDo(boolean restore) {
        List<Trash.Entry> sel = new ArrayList<>(); long s = 0;
        for (Trash.Entry e : trash) if (e.selected) { sel.add(e); s += e.size; }
        if (sel.isEmpty()) { toast("Coche d'abord des fichiers"); return; }
        if (restore) { trashRun(sel, true); return; }
        new AlertDialog.Builder(this).setTitle("Effacer définitivement ?").setMessage(sel.size() + " fichier(s), " + Ui.size(s) + ". Impossible de les récupérer ensuite.")
                .setNegativeButton("Annuler", null).setPositiveButton("Effacer", (d, w) -> trashRun(sel, false)).show();
    }
    void trashRun(List<Trash.Entry> sel, boolean restore) {
        if (busy) return;
        begin(restore ? "Restauration" : "Effacement");
        work.execute(() -> {
            int ok = 0; List<String> paths = new ArrayList<>();
            for (Trash.Entry e : sel) {
                if (cancel) break;
                if (restore) { File f = Trash.restore(e); if (f != null) { ok++; paths.add(f.getPath()); } }
                else if (Trash.purge(e)) ok++;
            }
            if (!paths.isEmpty()) MediaScannerConnection.scanFile(this, paths.toArray(new String[0]), null, null);
            int n = ok;
            ui(() -> { end(); toast(n + (restore ? " restauré(s)" : " effacé(s)") + " sur " + sel.size()); if (restore) result = null; trashScreen(); });
        });
    }

    // ---------- Applications ----------
    static final class AppRow { String pkg, name; Drawable icon; long size, cache, last; boolean system; }
    boolean installed(String p) { try { getPackageManager().getPackageInfo(p, 0); return true; } catch (Exception e) { return false; } }

    void clearCaches() {
        if (Build.VERSION.SDK_INT >= 30) {
            if (!access()) { toast("Active d'abord l'accès à tous les fichiers"); askAccess(); return; }
            try { startActivityForResult(new Intent(StorageManager.ACTION_CLEAR_APP_CACHE), 2); return; } catch (Exception ignored) { }
        }
        toast("Ce téléphone ne permet pas de tout vider d'un coup : choisis une application");
        appsScreen();
    }
    void appsScreen() { if (busy) return; apps = new ArrayList<>(); appsView("Chargement…"); loadApps(); }
    void loadApps() {
        boolean u = usage();
        work.execute(() -> {
            PackageManager pm = getPackageManager();
            Map<String, UsageStats> st = new HashMap<>();
            long now = System.currentTimeMillis();
            if (u) try { st = getSystemService(UsageStatsManager.class).queryAndAggregateUsageStats(now - 365 * ScanEngine.DAY, now); } catch (Exception ignored) { }
            StorageStatsManager ssm = getSystemService(StorageStatsManager.class);
            List<AppRow> out = new ArrayList<>();
            for (ApplicationInfo ai : pm.getInstalledApplications(0)) {
                boolean sys = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
                // Préinstallées : seulement celles que l'on peut ouvrir (Chrome, YouTube…)
                if (ai.packageName.equals(getPackageName()) || (sys && pm.getLaunchIntentForPackage(ai.packageName) == null)) continue;
                AppRow a = new AppRow();
                a.system = sys;
                a.pkg = ai.packageName; a.name = String.valueOf(ai.loadLabel(pm));
                try { a.icon = ai.loadIcon(pm); } catch (Throwable ignored) { }
                a.size = new File(ai.sourceDir).length();
                if (u) try {
                    StorageStats s = ssm.queryStatsForPackage(ai.storageUuid, ai.packageName, android.os.Process.myUserHandle());
                    a.size = s.getAppBytes() + s.getDataBytes(); a.cache = s.getCacheBytes();
                } catch (Exception ignored) { }
                UsageStats x = st.get(a.pkg);
                if (x != null) a.last = x.getLastTimeUsed();
                out.add(a);
            }
            out.sort((a, b) -> Long.compare(b.size, a.size));
            ui(() -> { if (screen == APPS) { apps = out; appsView(null); } });
        });
    }
    void appsView(String wait) {
        boolean u = usage();
        int pos = list != null && screen == APPS ? list.getFirstVisiblePosition() : 0;
        BaseAdapter ad = new BaseAdapter() {
            @Override public int getCount() { return apps.size(); }
            @Override public Object getItem(int p) { return apps.get(p); }
            @Override public long getItemId(int p) { return p; }
            @Override public View getView(int p, View o, ViewGroup g) {
                Row r = row(o); AppRow a = apps.get(p);
                r.box.setVisibility(View.GONE); r.img.setImageDrawable(a.icon);
                r.a.setText(a.name);
                r.b.setText(!u ? "Taille de l'installation seule" : a.last <= 0 ? "Aucune utilisation relevée depuis un an" : "Utilisée " + ago(a.last));
                r.c.setText(Ui.size(a.size) + (a.cache > 0 ? "  •  dont cache " + Ui.size(a.cache) : "") + (a.system ? "  •  préinstallée" : ""));
                return r.v;
            }
        };
        String help = wait != null ? wait : apps.size() + " applications, de la plus lourde à la plus légère. Touche une application pour agir.";
        LinearLayout r = listScreen(bar("Applications"), help, ad);
        if (!u) {
            LinearLayout.LayoutParams lp = Ui.lp(this, -1, -2, 0, 0);
            lp.leftMargin = lp.rightMargin = Ui.dp(this, 16); lp.bottomMargin = Ui.dp(this, 10);
            r.addView(Ui.button(this, "Voir la taille réelle et l'utilisation", Ui.CARD2, Ui.MINT, () -> {
                toast("Active BS CLEANER dans la liste"); open(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
            }), 2, lp);
        }
        list.setOnItemClickListener((p, v, i, id) -> {
            AppRow a = apps.get(i);
            new AlertDialog.Builder(this).setTitle(a.name).setItems(a.system ? new String[]{"Vider le cache (écran Stockage)"} : new String[]{"Vider le cache (écran Stockage)", "Désinstaller"}, (d, w) -> {
                if (w == 0) details(a.pkg);
                else { pendingUninstall = a.pkg; open(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + a.pkg))); }
            }).setNegativeButton("Fermer", null).show();
        });
        setScreen(APPS, r);
        list.setSelection(pos);
    }
    static String ago(long t) {
        long d = (System.currentTimeMillis() - t) / ScanEngine.DAY;
        return d <= 0 ? "aujourd'hui" : d == 1 ? "hier" : d < 60 ? "il y a " + d + " jours" : "il y a " + d / 30 + " mois";
    }
}
