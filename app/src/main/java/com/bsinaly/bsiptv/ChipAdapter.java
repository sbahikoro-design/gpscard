package com.bsinaly.bsiptv;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

/** Pastilles de choix : catégories, pays, genres, idées de recherche. */
final class ChipAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
    interface Pick { void pick(int i); }

    private final Pick pick;
    private final boolean onFocus;
    List<String> items = new ArrayList<>();
    int selected = -1;

    ChipAdapter(Pick pick, boolean onFocus) {
        this.pick = pick;
        this.onFocus = onFocus;
        setHasStableIds(true);
    }

    void set(List<String> l, int sel) {
        boolean same = l.equals(items);
        selected = sel;
        items = l;
        if (same) notifyItemRangeChanged(0, l.size(), "maj");
        else notifyDataSetChanged();
    }

    private void choose(int i) {
        if (i < 0 || i == selected && onFocus) return;
        int old = selected;
        selected = i;
        if (old >= 0) notifyItemChanged(old, "maj");
        notifyItemChanged(i, "maj");
        pick.pick(i);
    }

    @Override public int getItemCount() { return items.size(); }

    @Override public long getItemId(int i) { return items.get(i).hashCode(); }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup p, int t) {
        View v = LayoutInflater.from(p.getContext()).inflate(R.layout.chip, p, false);
        final RecyclerView.ViewHolder h = new RecyclerView.ViewHolder(v) { };
        v.setOnClickListener(x -> choose(h.getBindingAdapterPosition()));
        if (onFocus) {
            // Télécommande : se poser sur une pastille suffit pour voir son contenu
            final Runnable go = () -> { if (v.isFocused()) choose(h.getBindingAdapterPosition()); };
            v.setOnFocusChangeListener((x, on) -> {
                v.removeCallbacks(go);
                if (on) v.postDelayed(go, 220);
            });
        }
        return h;
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder h, int i) {
        ((TextView) h.itemView).setText(items.get(i));
        h.itemView.setActivated(i == selected);
    }
}
