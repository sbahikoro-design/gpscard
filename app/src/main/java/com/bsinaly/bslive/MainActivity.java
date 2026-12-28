package com.bsinaly.bslive;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Accueil : aperçu de l'habillage, préparation, puis entrée dans le studio. */
public class MainActivity extends Activity {
    private LinearLayout list; private final Runnable refresh = this::fill;
    private boolean gate;
    @Override protected void onCreate(Bundle b) { super.onCreate(b); Ui.bars(this, Ui.INK, true); build(); }
    private void build() {
        gate = !Licence.ok(); if (gate) { lock(); return; }
        LinearLayout root = Ui.col(this); root.setBackgroundColor(Ui.BG); root.setFitsSystemWindows(true);
        ScrollView s = new ScrollView(this); s.setBackgroundColor(Ui.BG); LinearLayout in = Ui.col(this); s.addView(in);
        LinearLayout top = Ui.col(this); top.setBackgroundColor(Ui.INK); int p = Ui.dp(this, 18); top.setPadding(p, Ui.dp(this, 14), p, Ui.dp(this, 20)); in.addView(top);
        LinearLayout t = Ui.row(this); top.addView(t);
        t.addView(Ui.text(this, "BS LIVE", 40, Draw.C9, Ui.WHITE), Ui.lp(0, -2, 1));
        t.addView(Ui.button(this, "Rejoindre", Ui.DARK2, Ui.WHITE, v -> startActivity(new Intent(this, RemoteActivity.class))));
        top.addView(new StageView(this, null, false, 1), Ui.wide(this, 14));
        list = Ui.col(this); list.setPadding(p, Ui.dp(this, 8), p, Ui.dp(this, 20)); in.addView(list);
        root.addView(s, Ui.lp(-1, 0, 1));
        LinearLayout foot = Ui.col(this); foot.setPadding(p, Ui.dp(this, 10), p, Ui.dp(this, 12)); foot.setBackgroundColor(Ui.WHITE);
        android.widget.Button go = Ui.button(this, "Ouvrir le studio", Ui.RED, Ui.WHITE, v -> startActivity(new Intent(this, StudioActivity.class))); go.setTypeface(Draw.C8); go.setTextSize(24); go.setMinHeight(Ui.dp(this, 62)); foot.addView(go, Ui.lp(-1, -2, 0));
        root.addView(foot); setContentView(root);
    }
    @Override protected void onStart() { super.onStart(); App.watchers.add(refresh); fill(); Licence.fresh(); }
    @Override protected void onStop() { super.onStop(); App.watchers.remove(refresh); }
    /** Écran de licence : un seul champ, un seul bouton. */
    private void lock() {
        ScrollView sv = new ScrollView(this); sv.setBackgroundColor(Ui.INK); sv.setFillViewport(true); sv.setFitsSystemWindows(true); LinearLayout c = Ui.col(this); int p = Ui.dp(this, 24); c.setPadding(p, p, p, p); c.setGravity(Gravity.CENTER_VERTICAL); sv.addView(c);
        c.addView(Ui.text(this, "BS LIVE", 64, Draw.C9, Ui.WHITE)); c.addView(Ui.text(this, "Entrez votre code de licence", 26, Draw.C8, Ui.YEL), Ui.wide(this, 2)); c.addView(Ui.text(this, "Il a 10 chiffres et fonctionne sur ce téléphone seulement.", 16, Draw.B5, 0xFFD5DCE4), Ui.wide(this, 6));
        android.widget.EditText e = Ui.field(this, "10 chiffres", Licence.code(), false, null); e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER); e.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(14)}); e.setTypeface(Draw.C8); e.setTextSize(34); e.setGravity(Gravity.CENTER); e.setLetterSpacing(.06f); c.addView(e, Ui.wide(this, 20));
        TextView t = Ui.text(this, Licence.reason, 16, Draw.B7, 0xFFFFB4A8); t.setMinHeight(Ui.dp(this, 26)); android.widget.Button go = Ui.button(this, "Activer", Ui.RED, Ui.WHITE, null); go.setTypeface(Draw.C8); go.setTextSize(24); go.setMinHeight(Ui.dp(this, 62));
        go.setOnClickListener(v -> { String s = e.getText().toString().replaceAll("\\D", ""); if (s.length() != 10) { t.setText("Le code a 10 chiffres."); return; } go.setEnabled(false); go.setText("Vérification…"); Licence.activate(s, (ok, m) -> { go.setEnabled(true); go.setText("Activer"); t.setText(m); if (ok) { App.toast("Licence activée. " + Licence.left()); swap(); } }); });
        c.addView(t, Ui.wide(this, 8)); c.addView(go, Ui.wide(this, 8)); String ct = Licence.contact(); c.addView(Ui.button(this, "Obtenir un code : " + ct, Ui.DARK2, Ui.WHITE, v -> { try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://wa.me/" + ct.replaceAll("\\D", "").replaceAll("^(\\d{10})$", "225$1") + "?text=" + android.net.Uri.encode("Bonjour, je voudrais un code de licence BS LIVE.")))); } catch (RuntimeException x) { App.toast("Appelez le " + ct); } }), Ui.wide(this, 14));
        c.addView(Ui.button(this, "Rejoindre un studio, sans licence", Ui.INK, Ui.WHITE, v -> startActivity(new Intent(this, RemoteActivity.class))), Ui.wide(this, 6)); setContentView(sv);
    }
    private void swap() { if (gate != !Licence.ok()) { list = null; build(); } }
    private void fill() {
        swap(); if (gate || list == null) return; String nt = Licence.notice(); if (nt != null) new android.app.AlertDialog.Builder(this).setMessage(nt).setPositiveButton("Compris", null).show();
        list.removeAllViews(); M m = App.m; int n = m.spots.size(); boolean match = m.match(), key = !Store.endpoint().isEmpty();
        list.addView(Ui.text(this, "Quel direct faites-vous ?", 24, Draw.C8, Ui.INK), Ui.wide(this, 10));
        LinearLayout r = Ui.row(this); String[] sub = {"Émission, causerie, infos", "Score, chrono, buts", "Cérémonie, concert, fête"};
        for (int i = 0; i < 3; i++) {
            int k = i; boolean on = m.mode == i; LinearLayout c = Ui.col(this); int p = Ui.dp(this, 11); c.setPadding(p, p, Ui.dp(this, 6), p); c.setMinimumHeight(Ui.dp(this, 104)); Ui.paint(c, on ? Ui.INK : Ui.WHITE, 0, 12); c.setSelected(on);
            TextView t = Ui.text(this, M.MODES[i], 20, Draw.C8, on ? Ui.YEL : Ui.INK); t.setSingleLine(); c.addView(t); c.addView(Ui.text(this, sub[i], 14, Draw.B5, on ? Ui.WHITE : Ui.SOFT), Ui.wide(this, 4));
            c.setOnClickListener(v -> { m.setMode(k); App.changed(); }); LinearLayout.LayoutParams q = Ui.lp(0, -1, 1); q.leftMargin = i == 0 ? 0 : Ui.dp(this, 8); r.addView(c, q);
        }
        list.addView(r, Ui.wide(this, 10));
        if (!key) item(5, "Relier ma page " + Store.DEST[Store.dest], "À faire une fois : coller la clé de diffusion", false);
        if (match) item(1, "Le match", m.t[0].name.isEmpty() || m.t[1].name.isEmpty() ? "Entrez les deux équipes" : m.t[0].name + " – " + m.t[1].name, !m.t[0].name.isEmpty() && !m.t[1].name.isEmpty());
        else item(1, m.mode == M.EVENT ? "L'événement" : "Mon émission", m.topic.isEmpty() ? "Titre et invités, facultatif" : m.topic + (m.people.isEmpty() ? "" : ", " + m.people.size() + (m.people.size() > 1 ? " personnes" : " personne")), true);
        item(0, "Logo et nom de la chaîne", m.logo.isEmpty() ? "Ajoutez votre logo" : m.channel.isEmpty() ? "Logo chargé, ajoutez le nom" : m.channel, !m.logo.isEmpty());
        item(2, match ? "Score et affiches" : "Affiches", (match ? "Tableau " + M.SCORES[m.scoreStyle] + ", affiche " : "Modèle ") + m.posters()[m.posterStyle], true);
        item(3, "Bandeau défilant", m.ticker.isEmpty() ? "Facultatif" : m.ticker, true);
        item(4, "Spots", n == 0 ? "Vidéos ou images, facultatif" : n + (n > 1 ? " spots prêts" : " spot prêt"), true);
        item(6, "Équipe et caméras", Store.duo ? "Studio ouvert aux autres téléphones" : "Je suis seul sur ce téléphone", true);
        if (key) item(5, "Où diffuser", Store.DEST[Store.dest] + ", " + (Store.portrait ? "vertical" : "horizontal") + ", qualité " + Ctl_low(Engine.QUALITY[Store.quality]), true);
        if (Licence.needed()) { TextView l = Ui.text(this, "Licence : " + Licence.left() + "\nContact : " + Licence.contact(), 15, Draw.B5, Ui.SOFT); list.addView(l, Ui.wide(this, 18)); }
    }
    private static String Ctl_low(String s) { return s.equals("Full HD") ? s : s.toLowerCase(); }
    private void item(int id, String title, String sub, boolean ok) {
        LinearLayout r = Ui.row(this); int p = Ui.dp(this, 16); r.setPadding(p, Ui.dp(this, 12), p, Ui.dp(this, 12)); Ui.paint(r, Ui.WHITE, 0, 12); r.setClickable(true);
        LinearLayout c = Ui.col(this); c.addView(Ui.text(this, title, 22, Draw.C8, Ui.INK));
        TextView s = Ui.text(this, sub, 15, Draw.B5, ok ? Ui.SOFT : 0xFFB01A08); s.setSingleLine(); s.setEllipsize(android.text.TextUtils.TruncateAt.END); c.addView(s, Ui.wide(this, 3)); r.addView(c, Ui.lp(0, -2, 1));
        TextView a = Ui.text(this, "›", 28, Draw.B5, Ui.SOFT); a.setGravity(Gravity.CENTER); a.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO); r.addView(a);
        r.setOnClickListener(v -> startActivity(new Intent(this, EditActivity.class).putExtra("s", id))); list.addView(r, Ui.wide(this, 10));
    }
}
