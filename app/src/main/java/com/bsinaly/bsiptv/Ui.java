package com.bsinaly.bsiptv;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;

import androidx.leanback.widget.HorizontalGridView;
import androidx.leanback.widget.VerticalGridView;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

/** Listes : version télécommande sur Android TV, version tactile sur téléphone. Même contenu. */
final class Ui {
    private Ui() {}

    static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    static boolean wide(Context c) { return App.TV || c.getResources().getConfiguration().screenWidthDp >= 600; }

    private static <T extends RecyclerView> T prep(T v) {
        v.setItemAnimator(null);
        v.setClipToPadding(false);
        v.setClipChildren(false);
        v.setOverScrollMode(View.OVER_SCROLL_NEVER);
        return v;
    }

    static RecyclerView hlist(Context c) {
        if (App.TV) {
            HorizontalGridView g = prep((HorizontalGridView) android.view.LayoutInflater.from(c).inflate(R.layout.hgrid, null)); // Gauche sur la première vignette : on rejoint le menu
            g.setRowHeight(ViewGroup.LayoutParams.WRAP_CONTENT);
            // La vignette choisie reste calée à gauche, la suite est toujours visible à droite
            g.setWindowAlignment(HorizontalGridView.WINDOW_ALIGN_HIGH_EDGE);
            g.setWindowAlignmentOffsetPercent(0);
            g.setWindowAlignmentOffset(dp(c, 20));
            g.setItemAlignmentOffsetPercent(0);
            return g;
        }
        RecyclerView r = prep(new RecyclerView(c));
        r.setLayoutManager(new LinearLayoutManager(c, LinearLayoutManager.HORIZONTAL, false));
        return r;
    }

    static RecyclerView vlist(Context c, int cols) {
        if (App.TV) {
            VerticalGridView g = prep(cols == 1 ? new VerticalGridView(c)
                    : (VerticalGridView) android.view.LayoutInflater.from(c).inflate(R.layout.vgrid, null)); // grilles : Haut remonte aux pastilles
            g.setNumColumns(cols);
            if (cols == 1) {
                // La rangée active vient se placer en haut, sous la chaîne à la une
                g.setWindowAlignmentOffset(0);
                g.setWindowAlignmentOffsetPercent(0);
                g.setItemAlignmentOffsetPercent(0);
            }
            return g;
        }
        RecyclerView r = prep(new RecyclerView(c));
        r.setLayoutManager(cols == 1 ? new LinearLayoutManager(c) : new GridLayoutManager(c, cols));
        return r;
    }

    static void select(RecyclerView r, int pos) {
        if (r instanceof VerticalGridView) ((VerticalGridView) r).setSelectedPosition(pos);
        else if (r instanceof HorizontalGridView) ((HorizontalGridView) r).setSelectedPosition(pos);
        else if (r.getLayoutManager() instanceof LinearLayoutManager)
            ((LinearLayoutManager) r.getLayoutManager()).scrollToPositionWithOffset(pos, r.getHeight() / 3);
    }

    static void zoom(View v, boolean on) {
        v.animate().scaleX(on ? 1.07f : 1f).scaleY(on ? 1.07f : 1f).setDuration(140)
                .setInterpolator(new DecelerateInterpolator()).start();
        v.setTranslationZ(on ? dp(v.getContext(), 6) : 0);
    }

    static void fade(View v, boolean on) {
        v.animate().cancel();
        if (on) {
            if (v.getVisibility() != View.VISIBLE) { v.setAlpha(0f); v.setVisibility(View.VISIBLE); }
            v.animate().alpha(1f).setDuration(160).withEndAction(null).start();
        } else if (v.getVisibility() == View.VISIBLE) {
            v.animate().alpha(0f).setDuration(160).withEndAction(() -> v.setVisibility(View.GONE)).start();
        }
    }
}
