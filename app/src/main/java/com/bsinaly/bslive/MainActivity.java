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
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b); Ui.bars(this, Ui.INK, true);
        LinearLayout root = Ui.col(this); root.setBackgroundColor(Ui.BG); root.setFitsSystemWindows(true);
        ScrollView s = new ScrollView(this); s.setBackgroundColor(Ui.BG); LinearLayout in = Ui.col(this); s.addView(in);
        LinearLayout top = Ui.col(this); top.setBackgroundColor(Ui.INK); int p = Ui.dp(this, 18); top.setPadding(p, Ui.dp(this, 14), p, Ui.dp(this, 20)); in.addView(top);
        LinearLayout t = Ui.row(this); top.addView(t);
        t.addView(Ui.text(this, "BS LIVE", 40, Draw.C9, Ui.WHITE), Ui.lp(0, -2, 1));
        t.addView(Ui.button(this, "Je suis le 2e téléphone", Ui.DARK2, Ui.WHITE, v -> startActivity(new Intent(this, RemoteActivity.class))));
        top.addView(new StageView(this, null, false, 1), Ui.wide(this, 14));
        list = Ui.col(this); list.setPadding(p, Ui.dp(this, 8), p, Ui.dp(this, 20)); in.addView(list);
        root.addView(s, Ui.lp(-1, 0, 1));
        LinearLayout foot = Ui.col(this); foot.setPadding(p, Ui.dp(this, 10), p, Ui.dp(this, 12)); foot.setBackgroundColor(Ui.WHITE);
        android.widget.Button go = Ui.button(this, "Ouvrir le studio", Ui.RED, Ui.WHITE, v -> startActivity(new Intent(this, StudioActivity.class))); go.setTypeface(Draw.C8); go.setTextSize(24); go.setMinHeight(Ui.dp(this, 62)); foot.addView(go, Ui.lp(-1, -2, 0));
        root.addView(foot); setContentView(root);
    }
    @Override protected void onStart() { super.onStart(); App.watchers.add(refresh); fill(); }
    @Override protected void onStop() { super.onStop(); App.watchers.remove(refresh); }
    private void fill() {
        list.removeAllViews(); M m = App.m; int n = m.spots.size();
        item(0, "Ma chaîne", m.logo.isEmpty() ? "Ajoutez votre logo" : m.channel.isEmpty() ? "Logo chargé, ajoutez le nom" : m.channel, !m.logo.isEmpty());
        item(1, "Le match", m.t[0].name.isEmpty() || m.t[1].name.isEmpty() ? "Entrez les deux équipes" : m.t[0].name + " – " + m.t[1].name, !m.t[0].name.isEmpty() && !m.t[1].name.isEmpty());
        item(2, "Score et affiches", "Tableau " + M.SCORES[m.scoreStyle] + ", affiche " + M.POSTERS[m.posterStyle], true);
        item(3, "Textes", m.ticker.isEmpty() ? "Écrivez votre bandeau défilant" : m.ticker, !m.ticker.isEmpty());
        item(4, "Spots", n == 0 ? "Ajoutez une vidéo ou une image" : n + (n > 1 ? " spots prêts" : " spot prêt"), n > 0);
        item(5, "Où diffuser", Store.endpoint().isEmpty() ? "Collez la clé de diffusion " + Store.DEST[Store.dest] : Store.DEST[Store.dest] + ", " + (Store.portrait ? "vertical" : "horizontal") + ", qualité " + Ctl_low(Engine.QUALITY[Store.quality]), !Store.endpoint().isEmpty());
        item(6, "Qui tient le score ?", Store.duo ? "On est deux : le 2e téléphone s'en charge" : "Je gère seul sur ce téléphone", true);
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
