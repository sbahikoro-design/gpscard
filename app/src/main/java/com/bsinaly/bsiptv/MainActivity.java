package com.bsinaly.bsiptv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.util.List;
import java.util.Random;

public class MainActivity extends Activity implements Repo.Listener, Access.Listener, CardAdapter.Host {
    private static final String[] TABS = {"Accueil", "Chaînes", "Films", "Recherche", "Réglages"};
    private static final int[] ICONS = {R.drawable.ic_home, R.drawable.ic_tv, R.drawable.ic_movie, R.drawable.ic_search, R.drawable.ic_settings};

    private final Screen[] screens = new Screen[TABS.length];
    private final View[] navs = new View[TABS.length];
    private FrameLayout content, all;
    private LinearLayout root;
    private GateView gate;
    private View splash;
    private int tab = -1, wanted = 0;
    private boolean resumed = false;
    private long backAt = -10000;
    private static boolean autoplayed = false;
    private static final Random RND = new Random();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(null); // l'écran est reconstruit depuis Repo, rien à restaurer
        Access.testDirectory(getIntent().getStringExtra("annuaire"));
        if (b == null && !isTaskRoot() && Intent.ACTION_MAIN.equals(getIntent().getAction())) {
            finish(); // appli déjà ouverte derrière (souvent une chaîne en lecture) : on y revient, sans empiler
            return;
        }
        if (b != null) wanted = b.getInt("tab", 0);
        boolean side = Ui.wide(this);
        root = new LinearLayout(this);
        root.setOrientation(side ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        root.setBackgroundColor(getColor(R.color.bg));
        content = new FrameLayout(this);
        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(side ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        nav.setGravity(Gravity.CENTER);
        nav.setBackgroundColor(getColor(side ? R.color.bg : R.color.surface));
        int p = Ui.dp(this, 6);
        nav.setPadding(side && App.TV ? Ui.dp(this, 14) : p, p, p, p);
        for (int i = 0; i < TABS.length; i++) {
            final int n = i;
            View v = LayoutInflater.from(this).inflate(R.layout.nav_item, nav, false);
            ((ImageView) v.findViewById(R.id.ico)).setImageResource(ICONS[i]);
            ((TextView) v.findViewById(R.id.lab)).setText(TABS[i]);
            v.setContentDescription(TABS[i]);
            v.setOnClickListener(x -> {
                if (n == tab) screens[n].top();
                show(n);
                if (App.TV || n == 3) screens[n].takeFocus();
            });
            LinearLayout.LayoutParams lp = side ? new LinearLayout.LayoutParams(Ui.dp(this, 74), Ui.dp(this, App.TV ? 62 : 54))
                    : new LinearLayout.LayoutParams(0, Ui.dp(this, 54), 1);
            if (App.TV) lp.setMargins(0, Ui.dp(this, 5), 0, Ui.dp(this, 5));
            navs[i] = v;
            nav.addView(v, lp);
        }
        if (side) {
            root.addView(nav, new LinearLayout.LayoutParams(-2, -1));
            root.addView(content, new LinearLayout.LayoutParams(0, -1, 1));
        } else {
            root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
            root.addView(nav, new LinearLayout.LayoutParams(-1, -2));
        }
        all = new FrameLayout(this);
        all.addView(root);
        if (!Repo.ready) all.addView(splash = splash());
        setContentView(all);
        Repo.listen(this);
        Access.listen(this);
        onAccessChanged();
        if (Repo.ready) onRepoChanged();
        showCrash();
    }

    /** Écran de code tant que l'accès n'est pas ouvert, l'appli ensuite. */
    @Override
    public void onAccessChanged() {
        if (isFinishing() || root == null) return;
        if (Access.ok()) {
            if (gate != null) {
                all.removeView(gate);
                gate = null;
                root.setVisibility(View.VISIBLE);
                if (!Repo.ready && splash == null) all.addView(splash = splash());
                if (Repo.ready) onRepoChanged();
            }
            if (Repo.ready) notice();
            return;
        }
        if (gate == null) {
            if (tab >= 0) { // on repart d'un accueil neuf : rien de l'ancien accès ne reste à l'écran
                screens[tab].onHide();
                navs[tab].setActivated(false);
                content.removeAllViews();
                java.util.Arrays.fill(screens, null);
                tab = -1;
                wanted = 0;
            }
            if (splash != null) { all.removeView(splash); splash = null; }
            root.setVisibility(View.GONE);
            gate = new GateView(this);
            all.addView(gate, new FrameLayout.LayoutParams(-1, -1));
            gate.post(() -> { if (gate != null) gate.focus(); });
        } else gate.refresh();
    }

    private void notice() {
        String s = resumed ? Access.notice() : null;
        if (s != null && !isFinishing()) new AlertDialog.Builder(this).setMessage(s).setPositiveButton("D'accord", null).show();
    }

    private View splash() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER);
        l.setBackgroundColor(getColor(R.color.bg));
        l.setClickable(true);
        ImageView i = new ImageView(this);
        i.setImageResource(R.drawable.ic_launcher);
        l.addView(i, new LinearLayout.LayoutParams(Ui.dp(this, 150), Ui.dp(this, 150)));
        ProgressBar pb = new ProgressBar(this);
        pb.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(getColor(R.color.accent)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 34), Ui.dp(this, 34));
        lp.topMargin = Ui.dp(this, 26);
        l.addView(pb, lp);
        return l;
    }

    int columns() {
        int w = getResources().getConfiguration().screenWidthDp - 28 - (Ui.wide(this) ? (App.TV ? 94 : 86) : 0);
        return Math.max(2, w / (App.TV ? 164 : 124));
    }

    private Screen screen(int i) {
        if (screens[i] == null) {
            screens[i] = i == 0 ? new HomeScreen(this) : i == 1 ? new BrowseScreen(this, false) : i == 2 ? new BrowseScreen(this, true)
                    : i == 3 ? new SearchScreen(this) : new SettingsScreen(this);
            screens[i].view.setVisibility(View.GONE);
            content.addView(screens[i].view, new FrameLayout.LayoutParams(-1, -1));
        }
        return screens[i];
    }

    void show(int i) {
        if (!Repo.ready) { wanted = i; return; }
        if (i == tab) return;
        if (tab >= 0) {
            screens[tab].onHide();
            screens[tab].view.setVisibility(View.GONE);
            navs[tab].setActivated(false);
        }
        boolean first = screens[i] == null;
        Screen s = screen(i);
        tab = i;
        if (!first) s.refresh();
        s.view.setAlpha(0f);
        s.view.setVisibility(View.VISIBLE);
        s.view.animate().alpha(1f).setDuration(180).start();
        navs[i].setActivated(true);
        if (resumed) s.onShow();
    }

    void showCat(String id) {
        boolean films = id.equals(Repo.CAT_FILMS) || id.startsWith("g:");
        show(films ? 2 : 1);
        ((BrowseScreen) screens[films ? 2 : 1]).select(id);
        if (App.TV) screens[tab].takeFocus();
    }

    @Override
    public void onRepoChanged() {
        if (!Repo.ready || gate != null) return;
        if (tab < 0) {
            show(wanted);
            if (App.TV) screens[tab].view.post(() -> { if (tab >= 0) screens[tab].takeFocus(); });
            if (splash != null) {
                final View s = splash;
                splash = null;
                s.animate().alpha(0f).setDuration(250).withEndAction(() -> all.removeView(s)).start();
            }
            Channel c = Repo.last();
            if (!autoplayed && Repo.prefs.getBoolean("autoplay", false) && c != null && resumed) {
                List<Channel> l = Repo.byId.get(Repo.CAT_REC).list;
                open(l, 0, "Récents", Repo.CAT_REC);
            }
            autoplayed = true;
            notice();
        } else screens[tab].refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        if (tab >= 0) {
            screens[tab].refresh();
            screens[tab].onShow();
            Repo.loadEpg(false, null);
        }
    }

    @Override
    protected void onPause() {
        resumed = false;
        if (tab >= 0) screens[tab].onHide(); // libère l'aperçu avant d'ouvrir le lecteur
        super.onPause();
    }

    @Override
    protected void onSaveInstanceState(Bundle o) {
        o.putInt("tab", Math.max(0, tab));
    }

    @Override
    protected void onDestroy() {
        Repo.unlisten(this);
        Access.unlisten(this);
        super.onDestroy();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (gate == null && tab >= 0 && screens[tab].back()) return;
        if (tab > 0) {
            show(0);
            if (App.TV) screens[0].takeFocus();
            return;
        }
        if (App.TV && android.os.SystemClock.elapsedRealtime() - backAt > 2500) {
            backAt = android.os.SystemClock.elapsedRealtime();
            Toast.makeText(this, "Appuie encore sur Retour pour quitter", Toast.LENGTH_SHORT).show();
            return;
        }
        super.onBackPressed();
    }

    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        int k = e.getKeyCode();
        if (gate != null) return gate.key(e) || super.dispatchKeyEvent(e);
        if (e.getAction() == android.view.KeyEvent.ACTION_DOWN && tab >= 0 && Ui.wide(this)
                && (k == android.view.KeyEvent.KEYCODE_DPAD_LEFT || k == android.view.KeyEvent.KEYCODE_DPAD_RIGHT)) {
            View f = getCurrentFocus();
            boolean inNav = false;
            for (View n : navs) inNav |= n.isFocused();
            if (inNav && k == android.view.KeyEvent.KEYCODE_DPAD_RIGHT) return screens[tab].takeFocus() || super.dispatchKeyEvent(e);
            if (!inNav && f != null && k == android.view.KeyEvent.KEYCODE_DPAD_LEFT && !(f instanceof android.widget.EditText && ((android.widget.EditText) f).getSelectionStart() > 0)) {
                View to = f.focusSearch(View.FOCUS_LEFT);
                for (View n : navs) if (to == n) return navs[tab].requestFocus(); // toujours sur l'onglet ouvert
            }
        }
        return super.dispatchKeyEvent(e);
    }

    // ---------- Vignettes ----------

    @Override
    public void open(List<Channel> l, int pos, CardAdapter from) { open(l, pos, from.title, from.cat); }

    void open(List<Channel> l, int pos, String title, String cat) {
        if (tab >= 0) screens[tab].onHide();
        Repo.setPlaying(l, title, cat);
        startActivity(new Intent(this, PlayerActivity.class).putExtra("position", pos));
    }

    /** Une chaîne au hasard parmi celles qui marchent, avec une préférence pour l'Afrique et la France. */
    void lucky() {
        String[] ids = {"cc:ci", "cc:af", Repo.CAT_AFR, Repo.CAT_FR, "Musique", "Sport"};
        Cat k = Repo.byId.get(ids[RND.nextInt(ids.length)]);
        List<Channel> l = Repo.sorted(k == null ? Repo.all : k.list);
        if (l.isEmpty()) return;
        int ok = 0;
        while (ok < l.size() && !Repo.isDown(l.get(ok))) ok++;
        open(l, RND.nextInt(Math.max(1, ok)), "Surprise", k == null ? Repo.CAT_ALL : k.id);
    }

    @Override
    public void focused(Channel c) { if (tab >= 0) screens[tab].focused(c); }

    @Override
    public void menu(final Channel c) {
        final boolean down = Repo.isDown(c);
        new AlertDialog.Builder(this).setTitle(c.name).setItems(new String[]{
                Repo.isFav(c) ? "Retirer des favoris" : "Ajouter aux favoris",
                down ? "Marquer comme disponible" : "Signaler hors ligne", "Surprends-moi"}, (d, i) -> {
            if (i == 0) toast(Repo.toggleFav(c) ? "Ajoutée aux favoris" : "Retirée des favoris");
            else if (i == 1) {
                Repo.mark(c, down);
                onRepoChanged();
            } else lucky();
        }).show();
    }

    void toast(String s) { if (!isFinishing()) Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    // ---------- Après un plantage ----------

    private void showCrash() {
        final File f = App.crashFile(this);
        if (!f.exists()) return;
        String s = "";
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] d = new byte[(int) f.length()];
            int n = in.read(d);
            s = new String(d, 0, Math.max(0, n), "UTF-8");
        } catch (Exception ignored) {
        }
        f.delete();
        final String text = s;
        new AlertDialog.Builder(this).setTitle("L'appli s'est arrêtée la dernière fois")
                .setMessage(text.substring(0, Math.min(700, text.length())))
                .setPositiveButton("Continuer", null)
                .setNeutralButton("Copier le rapport", (d, i) -> {
                    ClipboardManager m = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    if (m != null) m.setPrimaryClip(ClipData.newPlainText("BSIPTV", text));
                }).show();
    }
}
