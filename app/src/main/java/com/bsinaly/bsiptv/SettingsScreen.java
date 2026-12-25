package com.bsinaly.bsiptv;

import android.app.AlertDialog;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.net.URLEncoder;

/** Réglages et ajout de ses propres listes. */
final class SettingsScreen extends Screen {
    private final LinearLayout box;

    SettingsScreen(MainActivity a) {
        super(a);
        ScrollView s = new ScrollView(a);
        s.setClipToPadding(false);
        s.setPadding(Ui.dp(a, 20), Ui.dp(a, 16), Ui.dp(a, 20), Ui.dp(a, 24));
        box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        s.addView(box, new ScrollView.LayoutParams(-1, -2));
        view = s;
        build();
    }

    private void title(String t) {
        BsText v = new BsText(a);
        v.bold();
        v.setTextSize(box.getChildCount() == 0 ? 24 : 16);
        v.setTextColor(a.getColor(box.getChildCount() == 0 ? R.color.text : R.color.text2));
        v.setPadding(Ui.dp(a, 4), box.getChildCount() == 0 ? 0 : Ui.dp(a, 16), 0, Ui.dp(a, 10));
        v.setText(t);
        box.addView(v);
    }

    private interface Val { String get(); }

    private void item(int icon, String label, String sub, final Val val, final Runnable click) {
        View v = LayoutInflater.from(a).inflate(R.layout.setting, box, false);
        ((ImageView) v.findViewById(R.id.ico)).setImageResource(icon);
        ((TextView) v.findViewById(R.id.lab)).setText(label);
        TextView s = v.findViewById(R.id.sub);
        s.setText(sub);
        s.setVisibility(sub.isEmpty() ? View.GONE : View.VISIBLE);
        final TextView r = v.findViewById(R.id.val);
        r.setText(val == null ? "" : val.get());
        v.setOnClickListener(x -> {
            click.run();
            if (val != null) r.setText(val.get());
        });
        box.addView(v);
    }

    private void toggle(int icon, String label, String sub, final String key, final boolean def) {
        item(icon, label, sub, () -> Repo.prefs.getBoolean(key, def) ? "Oui" : "Non",
                () -> Repo.prefs.edit().putBoolean(key, !Repo.prefs.getBoolean(key, def)).apply());
    }

    static int idx(String key, int def, int n) {
        int i = Repo.prefs.getInt(key, def);
        return i < 0 || i >= n ? def : i;
    }

    private void build() {
        title("Réglages");
        item(R.drawable.ic_quality, "Qualité de l'image", "Baisse-la pour consommer moins de données",
                () -> Repo.QUALITY_LABEL[idx("quality", 0, 4)],
                () -> Repo.prefs.edit().putInt("quality", (idx("quality", 0, 4) + 1) % 4).apply());
        item(R.drawable.ic_bolt, "Démarrage des chaînes", "« Connexion lente » coupe moins, mais démarre moins vite",
                () -> Repo.BUFFER[idx("buffer", 1, 3)],
                () -> Repo.prefs.edit().putInt("buffer", (idx("buffer", 1, 3) + 1) % 3).apply());
        toggle(R.drawable.ic_play, "Reprendre au lancement", "Ouvre directement la dernière chaîne regardée", "autoplay", false);
        if (App.TV) toggle(R.drawable.ic_eye, "Aperçu en direct", "Montre l'image de la chaîne choisie sur l'accueil", "preview", Hero.previewDefault(a));
        item(R.drawable.ic_close, "Masquer les chaînes hors ligne", "Une chaîne en panne est réessayée après 3 jours",
                () -> Repo.prefs.getBoolean("hideDown", false) ? "Oui" : "Non",
                () -> {
                    Repo.prefs.edit().putBoolean("hideDown", !Repo.prefs.getBoolean("hideDown", false)).apply();
                    a.onRepoChanged();
                });
        title("Mon accès");
        final String c = Access.code();
        item(R.drawable.ic_key, c.length() == 10 ? "Code " + c.substring(0, 3) + " " + c.substring(3, 6) + " " + c.substring(6) : "Code", Access.remaining(), null, () -> {
            a.toast("Vérification…");
            Access.check((ok, t) -> {
                view.setTag(null);
                if (Repo.ready) refresh();
                a.toast(ok ? (t.isEmpty() ? Access.remaining() : t) : t);
            });
        });
        item(R.drawable.ic_swap, "Entrer un autre code", "", null, () -> confirm("Fermer cet accès et entrer un autre code ?", "Continuer", Access::forget));
        if (Access.personal()) {
        title("Tes propres chaînes");
        item(R.drawable.ic_link, "Ajouter un lien M3U", "Elles apparaissent dans « Ma liste »", null, this::askM3u);
        item(R.drawable.ic_key, "Ajouter un compte Xtream", "Serveur, identifiant et mot de passe de ton abonnement", null, this::askXtream);
        if (Repo.sourceFile().exists()) item(R.drawable.ic_trash, "Retirer ma liste", "", null, () -> confirm("Retirer ta liste ?", "Retirer", Repo::resetSource));
        }
        title("Entretien");
        item(R.drawable.ic_refresh, "Actualiser le guide des programmes", "", null, () -> {
            a.toast("Mise à jour du guide…");
            Repo.loadEpg(true, () -> a.toast("Guide à jour : " + Epg.MAP.size() + " chaînes"));
        });
        item(R.drawable.ic_trash, "Effacer l'historique", "Récents et état des chaînes. Les favoris restent.", null,
                () -> confirm("Effacer l'historique ?", "Effacer", Repo::clearHistory));
        item(R.drawable.ic_info, "BSIPTV " + App.VERSION, "Par BSINALY · 0779687995", null, () -> a.toast(Repo.all.size() + " chaînes dans l'appli"));
    }

    @Override
    void refresh() {
        String has = Repo.sourceFile().exists() + "|" + Access.personal() + Access.code() + Access.remaining();
        if (has.equals(view.getTag())) return;
        view.setTag(has);
        boolean f = box.hasFocus();
        box.removeAllViews();
        build();
        if (f) takeFocus();
    }

    private void confirm(String t, String yes, Runnable r) {
        new AlertDialog.Builder(a).setTitle(t).setPositiveButton(yes, (d, i) -> r.run()).setNegativeButton("Annuler", null).show();
    }

    private EditText field(String hint, int type) {
        EditText e = new EditText(a);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setInputType(type);
        e.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN);
        return e;
    }

    private LinearLayout form(View... v) {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(a, 24);
        l.setPadding(p, Ui.dp(a, 12), p, 0);
        for (View x : v) l.addView(x, new LinearLayout.LayoutParams(-1, -2));
        return l;
    }

    private void askM3u() {
        final EditText u = field("https://…", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        u.setText(Repo.prefs.getString("src_url", "").contains("get.php") ? "" : Repo.prefs.getString("src_url", ""));
        new AlertDialog.Builder(a).setTitle("Lien de ta liste M3U").setView(form(u))
                .setPositiveButton("Ajouter", (d, i) -> add(u.getText().toString().trim()))
                .setNegativeButton("Annuler", null).show();
    }

    private void askXtream() {
        final EditText h = field("http://serveur:port", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI),
                u = field("Identifiant", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS),
                p = field("Mot de passe", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        new AlertDialog.Builder(a).setTitle("Compte Xtream").setView(form(h, u, p))
                .setPositiveButton("Ajouter", (d, i) -> {
                    String host = h.getText().toString().trim();
                    if (host.isEmpty() || u.length() == 0) { a.toast("Remplis le serveur et l'identifiant."); return; }
                    if (!host.startsWith("http")) host = "http://" + host;
                    while (host.endsWith("/")) host = host.substring(0, host.length() - 1);
                    try {
                        add(host + "/get.php?username=" + URLEncoder.encode(u.getText().toString().trim(), "UTF-8")
                                + "&password=" + URLEncoder.encode(p.getText().toString().trim(), "UTF-8") + "&type=m3u_plus&output=ts");
                    } catch (Exception e) { a.toast("Lien invalide."); }
                }).setNegativeButton("Annuler", null).show();
    }

    private void add(String url) {
        if (url.isEmpty()) return;
        if (!url.startsWith("http")) url = "http://" + url;
        a.toast("Téléchargement de ta liste…");
        Repo.addSource(url, (ok, msg) -> a.toast(msg));
    }
}
