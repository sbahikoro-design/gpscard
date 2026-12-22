package com.bsinaly.bsiptv;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

/** Liste de zapping du lecteur. */
final class ZapAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
    interface Pick { void pick(int i); }

    List<Channel> list = new ArrayList<>();
    String playingUrl = "";
    private final Pick pick, hold;

    ZapAdapter(Pick pick, Pick hold) {
        this.pick = pick;
        this.hold = hold;
    }

    @Override public int getItemCount() { return list.size(); }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup p, int t) {
        View v = LayoutInflater.from(p.getContext()).inflate(R.layout.row_zap, p, false);
        final RecyclerView.ViewHolder h = new RecyclerView.ViewHolder(v) { };
        v.setOnClickListener(x -> { if (h.getBindingAdapterPosition() >= 0) pick.pick(h.getBindingAdapterPosition()); });
        v.setOnLongClickListener(x -> {
            if (h.getBindingAdapterPosition() >= 0) hold.pick(h.getBindingAdapterPosition());
            return true;
        });
        return h;
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder h, int i) {
        Channel c = list.get(i);
        View v = h.itemView;
        v.setActivated(c.url.equals(playingUrl));
        v.setAlpha(Repo.isDown(c) ? 0.55f : 1f);
        ((TextView) v.findViewById(R.id.num)).setText(String.valueOf(i + 1));
        ((TextView) v.findViewById(R.id.name)).setText(c.name);
        Epg.Slot s = Epg.get(c.normId);
        TextView sub = v.findViewById(R.id.sub);
        String t = Repo.isDown(c) ? "Hors ligne" : s != null && s.nowTitle != null ? s.nowTitle : "";
        sub.setText(t);
        sub.setVisibility(t.isEmpty() ? View.GONE : View.VISIBLE);
        ImageLoader.tile(c, v.findViewById(R.id.tile), (ImageView) v.findViewById(R.id.logo), (TextView) v.findViewById(R.id.mono), 7);
    }
}
