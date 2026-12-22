package com.bsinaly.bsiptv;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

/** Vignettes de chaînes, pour les rangées de l'accueil et les grilles. */
final class CardAdapter extends RecyclerView.Adapter<CardAdapter.H> {
    interface Host {
        void open(List<Channel> list, int pos, CardAdapter from);
        void menu(Channel c);
        void focused(Channel c);
    }

    static final class H extends RecyclerView.ViewHolder {
        final View tile;
        final TextView mono, tag, name, sub;
        final ImageView logo, fav;
        final ProgressBar prog;
        Channel c;

        H(View v) {
            super(v);
            tile = v.findViewById(R.id.tile);
            mono = v.findViewById(R.id.mono);
            tag = v.findViewById(R.id.tag);
            name = v.findViewById(R.id.name);
            sub = v.findViewById(R.id.sub);
            logo = v.findViewById(R.id.logo);
            fav = v.findViewById(R.id.fav);
            prog = v.findViewById(R.id.prog);
        }
    }

    private final Host host;
    private final int widthPx;
    List<Channel> list = new ArrayList<>();
    String title = "", cat = "";
    /** Action de la dernière vignette « Tout voir », ou null. */
    Runnable more;
    int total;

    CardAdapter(Host host, int widthPx) {
        this.host = host;
        this.widthPx = widthPx;
        setHasStableIds(true);
    }

    void set(List<Channel> l) {
        if (l.equals(list)) {
            notifyItemRangeChanged(0, getItemCount(), "maj");
        } else {
            list = l;
            notifyDataSetChanged();
        }
    }

    @Override
    public int getItemCount() { return list.size() + (more != null && !list.isEmpty() ? 1 : 0); }

    @Override
    public long getItemId(int i) {
        return i >= list.size() ? -2 : ((long) list.get(i).url.hashCode() << 20) ^ list.get(i).name.hashCode();
    }

    @NonNull
    @Override
    public H onCreateViewHolder(@NonNull ViewGroup p, int t) {
        View v = LayoutInflater.from(p.getContext()).inflate(R.layout.card, p, false);
        v.getLayoutParams().width = widthPx > 0 ? widthPx : ViewGroup.LayoutParams.MATCH_PARENT;
        final H h = new H(v);
        v.setOnClickListener(x -> {
            int i = h.getBindingAdapterPosition();
            if (i < 0) return;
            if (i >= list.size()) { if (more != null) more.run(); }
            else host.open(list, i, this);
        });
        v.setOnLongClickListener(x -> {
            if (h.c != null) host.menu(h.c);
            return true;
        });
        v.setOnFocusChangeListener((x, on) -> {
            h.tile.setActivated(on);
            if (App.TV) Ui.zoom(x, on);
            if (on && h.c != null) host.focused(h.c);
        });
        return h;
    }

    @Override
    public void onBindViewHolder(@NonNull H h, int i) {
        h.tile.setActivated(h.itemView.isFocused());
        if (i >= list.size()) {
            h.c = null;
            h.logo.setTag(null);
            h.logo.setImageDrawable(null);
            h.mono.setVisibility(View.VISIBLE);
            h.mono.setText("Tout voir");
            h.mono.setTextSize(17);
            ImageLoader.bg(h.tile, 0xFF22304F, 0xFF141D33, 12);
            h.tag.setVisibility(View.GONE);
            h.fav.setVisibility(View.GONE);
            h.prog.setVisibility(View.GONE);
            h.name.setText(total + " chaînes");
            h.sub.setText("");
            h.itemView.setAlpha(1f);
            return;
        }
        Channel c = list.get(i);
        h.c = c;
        h.mono.setTextSize(28);
        ImageLoader.tile(c, h.tile, h.logo, h.mono, 12);
        details(h, c);
    }

    @Override
    public void onBindViewHolder(@NonNull H h, int i, @NonNull List<Object> payloads) {
        if (payloads.isEmpty() || i >= list.size()) onBindViewHolder(h, i);
        else {
            h.c = list.get(i);
            details(h, h.c);
        }
    }

    private static void details(H h, Channel c) {
        boolean down = Repo.isDown(c);
        h.itemView.setAlpha(down ? 0.55f : 1f);
        h.name.setText(c.name);
        h.fav.setVisibility(Repo.isFav(c) ? View.VISIBLE : View.GONE);
        String q = down ? "HORS LIGNE" : c.quality();
        h.tag.setText(q);
        h.tag.setVisibility(q.isEmpty() ? View.GONE : View.VISIBLE);
        Epg.Slot s = Epg.get(c.normId);
        int p = Epg.progress(s);
        h.prog.setVisibility(p >= 0 ? View.VISIBLE : View.GONE);
        h.prog.setProgress(Math.max(0, p));
        h.sub.setText(p >= 0 ? s.nowTitle : c.country != null ? Africa.label(c.country) : c.groups.length > 0 ? Repo.mapGroup(c.groups[0]) : "");
        h.itemView.setContentDescription(c.name + (down ? ", hors ligne" : ""));
    }
}
