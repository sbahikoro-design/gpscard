package com.bsinaly.bsiptv;

import android.view.View;
import android.widget.LinearLayout;

import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

/** Chaînes par catégorie (puis pays), ou films par genre. */
final class BrowseScreen extends Screen {
    private final boolean films;
    private final BsText head;
    private final RecyclerView chips, subs, grid;
    private final ChipAdapter chipA, subA;
    private final CardAdapter cards;
    private final BsText empty;
    private ArrayList<Cat> cats = new ArrayList<>();
    private Cat cat, sub;

    BrowseScreen(MainActivity a, boolean films) {
        super(a);
        this.films = films;
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int side = Ui.dp(a, 20);
        head = new BsText(a);
        head.bold();
        head.setTextSize(24);
        head.setTextColor(a.getColor(R.color.text));
        head.setPadding(side, Ui.dp(a, 16), side, Ui.dp(a, 10));
        box.addView(head);

        chipA = new ChipAdapter(i -> { cat = cats.get(i); sub = null; apply(true); }, App.TV);
        subA = new ChipAdapter(i -> { sub = i == 0 ? null : cat.subs.get(i - 1); apply(true); }, App.TV);
        chips = Ui.hlist(a);
        chips.setPadding(side, 0, side, 0);
        chips.setAdapter(chipA);
        subs = Ui.hlist(a);
        subs.setPadding(side, 0, side, 0);
        subs.setAdapter(subA);
        if (!films) box.addView(chips, row());
        box.addView(subs, row());

        empty = new BsText(a);
        empty.setTextSize(16);
        empty.setTextColor(a.getColor(R.color.text2));
        empty.setPadding(side, Ui.dp(a, 30), side, 0);
        box.addView(empty);

        grid = Ui.vlist(a, a.columns());
        grid.setPadding(Ui.dp(a, 14), Ui.dp(a, 4), Ui.dp(a, 14), Ui.dp(a, 24));
        if (App.TV) grid.setClipChildren(true);
        cards = new CardAdapter(a, 0);
        grid.setAdapter(cards);
        box.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));
        view = box;
        refresh();
    }

    private LinearLayout.LayoutParams row() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, Ui.dp(a, 38));
        p.bottomMargin = Ui.dp(a, 8);
        return p;
    }

    /** Ouvre une catégorie ou une sous-catégorie précise. */
    void select(String id) {
        for (Cat c : cats) {
            if (c.id.equals(id)) { cat = c; sub = null; }
            for (Cat s : c.subs) if (s.id.equals(id)) { cat = c; sub = s; }
        }
        apply(true);
        Ui.select(chips, Math.max(0, cats.indexOf(cat)));
        Ui.select(subs, sub == null ? 0 : cat.subs.indexOf(sub) + 1);
    }

    @Override
    void refresh() {
        String keepCat = cat == null ? null : cat.id, keepSub = sub == null ? null : sub.id;
        cats = new ArrayList<>();
        if (films) {
            Cat f = Repo.byId.get(Repo.CAT_FILMS);
            if (f != null) cats.add(f);
        } else cats.addAll(Repo.cats);
        Cat oldCat = cat;
        cat = null;
        sub = null;
        for (Cat c : cats) if (c.id.equals(keepCat)) cat = c;
        if (cat != null) for (Cat s : cat.subs) if (s.id.equals(keepSub)) sub = s;
        if (cat == null && !cats.isEmpty()) {
            cat = cats.get(0);
            if (!films) for (Cat c : cats) if (c.id.equals(Repo.CAT_AFR)) cat = c;
        }
        apply(oldCat != cat);
    }

    private void apply(boolean reset) {
        if (cat == null) return;
        ArrayList<String> t = new ArrayList<>();
        for (Cat c : cats) t.add(c.title);
        if (!films) chipA.set(t, cats.indexOf(cat));
        ArrayList<String> st = new ArrayList<>();
        if (!cat.subs.isEmpty()) {
            st.add("Tout");
            for (Cat s : cat.subs) st.add(s.title);
        }
        subs.setVisibility(st.isEmpty() ? View.GONE : View.VISIBLE);
        subA.set(st, sub == null ? 0 : cat.subs.indexOf(sub) + 1);
        Cat k = sub != null ? sub : cat;
        boolean own = k.id.equals(Repo.CAT_FAV) || k.id.equals(Repo.CAT_REC);
        List<Channel> l = own ? k.list : Repo.sorted(k.list);
        // Au retour du lecteur, on garde l'ordre affiché pour ne pas perdre sa place
        if (!reset && !own && l.size() == cards.list.size() && new java.util.HashSet<>(l).equals(new java.util.HashSet<>(cards.list))) l = cards.list;
        cards.title = k.title;
        cards.cat = k.id;
        cards.set(l);
        if (reset) grid.scrollToPosition(0);
        head.setText((films && sub == null ? "Films" : k.title) + "  ·  " + l.size());
        empty.setVisibility(l.isEmpty() ? View.VISIBLE : View.GONE);
        empty.setText(k.id.equals(Repo.CAT_FAV)
                ? "Aucun favori pour l'instant. Appuie longuement sur une chaîne pour l'ajouter ici."
                : "Rien à afficher ici pour l'instant.");
    }

    @Override
    boolean takeFocus() {
        // Le curseur se pose sur la pastille ouverte, pas sur la première
        if (cat != null) {
            Ui.select(chips, Math.max(0, cats.indexOf(cat)));
            Ui.select(subs, sub == null ? 0 : cat.subs.indexOf(sub) + 1);
        }
        return (films ? subs : chips).requestFocus() || grid.requestFocus();
    }
}
