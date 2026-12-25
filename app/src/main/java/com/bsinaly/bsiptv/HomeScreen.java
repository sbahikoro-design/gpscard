package com.bsinaly.bsiptv;

import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

/** Accueil : chaîne à la une, puis des rangées à faire défiler. */
final class HomeScreen extends Screen {
    private static final int PER_ROW = 24;
    private static final Object[][] ROWS = {
            {Repo.CAT_REC, "Reprendre"}, {Repo.CAT_FAV, "Tes favoris"}, {Repo.CAT_USER, "Ma liste"},
            {"cc:ci", "Côte d'Ivoire"}, {"cc:af", "Toute l'Afrique"}, {"Sport", "Sport"}, {"Infos", "Infos en continu"},
            {Repo.CAT_FR, "En français"}, {Repo.CAT_FILMS, "Films"}, {"cc:sn", "Sénégal"}, {"cc:bj", "Bénin"},
            {"cc:gn", "Guinée"}, {"cc:cm", "Cameroun"}, {"cc:ng", "Nigeria"}, {"Musique", "Musique"},
            {"Séries", "Séries"}, {"Enfants", "Pour les enfants"}, {"Documentaires", "Documentaires"}, {"Culture", "Culture"}};

    private static final class Row {
        String id, title;
        CardAdapter cards;
    }

    private final RecyclerView list;
    private final Hero hero;
    private final RowsAdapter adapter = new RowsAdapter();
    private final RecyclerView.RecycledViewPool pool = new RecyclerView.RecycledViewPool();
    private ArrayList<Row> rows = new ArrayList<>();

    HomeScreen(MainActivity a) {
        super(a);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        list = Ui.vlist(a, 1);
        list.setItemViewCacheSize(4);
        pool.setMaxRecycledViews(0, 24);
        hero = new Hero(a, box);
        if (App.TV) {
            int h = Ui.dp(a, 214);
            hero.tv(h);
            box.addView(hero.view, new LinearLayout.LayoutParams(-1, h));
            list.setClipChildren(true);
            list.setPadding(0, Ui.dp(a, 6), 0, Ui.dp(a, 200));
        } else {
            hero.view.findViewById(R.id.hPlay).setOnClickListener(v -> {
                Channel c = hero.channel();
                if (c == null) return;
                List<Channel> l = listOf(c);
                a.open(l, Math.max(0, l.indexOf(c)), c.country != null ? Africa.label(c.country) : "Toutes les chaînes", c.country != null ? "cc:" + c.country : Repo.CAT_ALL);
            });
            hero.view.findViewById(R.id.hLuck).setOnClickListener(v -> a.lucky());
            if (!Ui.wide(a)) hero.portrait();
            list.setPadding(0, 0, 0, Ui.dp(a, 20));
        }
        box.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        list.setAdapter(adapter);
        view = box;
        refresh();
    }

    private static List<Channel> listOf(Channel c) {
        Cat k = c.country == null ? null : Repo.byId.get("cc:" + c.country);
        List<Channel> l = Repo.sorted(k == null ? Repo.all : k.list);
        return l.contains(c) ? l : new ArrayList<>(java.util.Collections.singletonList(c));
    }

    private Channel featured() {
        Channel c = Repo.last();
        if (c != null && !Repo.isDown(c)) return c;
        for (String id : new String[]{"cc:ci", "cc:af", Repo.CAT_ALL}) {
            Cat k = Repo.byId.get(id);
            if (k != null && !k.list.isEmpty()) return Repo.sorted(k.list).get(0);
        }
        return null;
    }

    @Override
    void refresh() {
        ArrayList<Row> out = new ArrayList<>();
        boolean same = true;
        ArrayList<Object[]> defs = new ArrayList<>(java.util.Arrays.asList(ROWS));
        int at = 2; // les bouquets ouverts par le code, juste après les favoris
        for (Cat c : Repo.cats) if (c.id.startsWith(Repo.BOUQUET)) defs.add(at++, new Object[]{c.id, c.title});
        for (Object[] def : defs) {
            final Cat k = Repo.byId.get(def[0]);
            if (k == null || k.list.isEmpty()) continue;
            Row r = null;
            for (Row o : rows) if (o.id.equals(k.id)) r = o;
            if (r == null) {
                r = new Row();
                r.id = k.id;
                r.title = (String) def[1];
                r.cards = new CardAdapter(a, Ui.dp(a, App.TV ? 168 : 146));
                r.cards.title = r.title;
                r.cards.cat = k.id;
            }
            List<Channel> l = k.id.equals(Repo.CAT_REC) || k.id.equals(Repo.CAT_FAV) ? k.list : Repo.sorted(k.list);
            r.cards.total = k.list.size();
            final String id = k.id;
            r.cards.more = l.size() > PER_ROW ? () -> a.showCat(id) : null;
            r.cards.set(new ArrayList<>(l.subList(0, Math.min(PER_ROW, l.size()))));
            if (out.size() >= rows.size() || rows.get(out.size()) != r) same = false;
            out.add(r);
        }
        if (out.size() != rows.size()) same = false;
        rows = out;
        if (!same) adapter.notifyDataSetChanged();
        if (hero.channel() == null || !App.TV) hero.show(featured());
        else hero.show(hero.channel());
    }

    @Override
    void focused(Channel c) { if (App.TV) hero.show(c); }

    @Override
    void top() {
        if (App.TV) Ui.select(list, 0);
        else list.smoothScrollToPosition(0);
    }

    @Override
    void onShow() { hero.active(true); }

    @Override
    void onHide() { hero.active(false); }

    @Override
    boolean takeFocus() { return list.requestFocus(); }

    private final class RowsAdapter extends RecyclerView.Adapter<RowsAdapter.RH> {
        final class RH extends RecyclerView.ViewHolder {
            BsText title;
            RecyclerView cards;
            RH(View v) { super(v); }
        }

        RowsAdapter() { setHasStableIds(true); }

        private int off() { return App.TV ? 0 : 1; }

        @Override public int getItemCount() { return rows.size() + off(); }

        @Override public int getItemViewType(int i) { return i < off() ? 0 : 1; }

        @Override public long getItemId(int i) { return i < off() ? 1 : rows.get(i - off()).id.hashCode(); }

        @NonNull
        @Override
        public RH onCreateViewHolder(@NonNull ViewGroup p, int type) {
            if (type == 0) {
                FrameLayout f = new FrameLayout(a);
                if (hero.view.getParent() != null) ((ViewGroup) hero.view.getParent()).removeView(hero.view);
                f.addView(hero.view, new FrameLayout.LayoutParams(-1, -1));
                f.setLayoutParams(new ViewGroup.MarginLayoutParams(-1, Ui.dp(a, Ui.wide(a) ? 240 : 340)));
                return new RH(f);
            }
            LinearLayout box = new LinearLayout(a);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setClipChildren(false);
            box.setClipToPadding(false);
            box.setLayoutParams(new ViewGroup.MarginLayoutParams(-1, -2));
            box.setPadding(0, Ui.dp(a, 8), 0, Ui.dp(a, 4));
            RH h = new RH(box);
            h.title = new BsText(a);
            h.title.bold();
            h.title.setTextSize(18);
            h.title.setTextColor(a.getColor(R.color.text));
            h.title.setPadding(Ui.dp(a, 20), Ui.dp(a, 6), Ui.dp(a, 20), Ui.dp(a, 6));
            box.addView(h.title);
            h.cards = Ui.hlist(a);
            h.cards.setPadding(Ui.dp(a, 14), 0, Ui.dp(a, 14), 0);
            h.cards.setRecycledViewPool(pool);
            box.addView(h.cards, new LinearLayout.LayoutParams(-1, -2));
            return h;
        }

        @Override
        public void onBindViewHolder(@NonNull RH h, int i) {
            if (i < off()) return;
            final Row r = rows.get(i - off());
            h.title.setText(r.title);
            h.title.setOnClickListener(App.TV ? null : v -> a.showCat(r.id));
            if (App.TV) h.title.setClickable(false);
            if (h.cards.getAdapter() != r.cards) h.cards.setAdapter(r.cards);
        }
    }
}
