package com.bs.cleaner;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.*;
import android.content.res.ColorStateList;
import android.view.*;
import android.widget.*;
import java.util.Locale;

/** Couleurs, composants et vues dessinées. */
final class Ui {
    static final int BG = 0xff101827, CARD = 0xff1b2638, CARD2 = 0xff263449, MINT = 0xff34d399, TEXT = 0xfff3f6fa,
            SOFT = 0xffa3b1c6, RED = 0xfff87171, AMBER = 0xfffbbf24;
    static final int[] TYPES = {0xff60a5fa, 0xfff472b6, 0xfffbbf24, 0xff34d399, 0xffa78bfa, 0xff64748b};
    static final String[] TYPE_NAMES = {"Photos", "Vidéos", "Audio", "Documents", "Archives et APK", "Autres"};

    static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }
    static String size(long n) {
        if (n < 1024) return n + " o";
        if (n < 1048576) return String.format(Locale.FRANCE, "%.0f Ko", n / 1024.0);
        if (n < 1073741824L) return String.format(Locale.FRANCE, "%.1f Mo", n / 1048576.0);
        return String.format(Locale.FRANCE, "%.2f Go", n / 1073741824.0);
    }
    static TextView text(Context c, String s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        return t;
    }
    static Drawable round(Context c, int color, float r, boolean press) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color); g.setCornerRadius(dp(c, r));
        return press ? new RippleDrawable(ColorStateList.valueOf(0x33ffffff), g, null) : g;
    }
    static LinearLayout col(Context c) { LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.VERTICAL); return l; }
    static LinearLayout row(Context c) { LinearLayout l = new LinearLayout(c); l.setGravity(Gravity.CENTER_VERTICAL); return l; }
    static LinearLayout.LayoutParams lp(Context c, int w, int h, float weight, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h, weight);
        p.topMargin = dp(c, top);
        return p;
    }
    static TextView button(Context c, String s, int bg, int fg, Runnable r) {
        TextView b = text(c, s, 15, fg, true);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(c, 50));
        b.setPadding(dp(c, 16), dp(c, 8), dp(c, 16), dp(c, 8));
        b.setBackground(round(c, bg, 14, true));
        b.setOnClickListener(v -> r.run());
        b.setFocusable(true);
        return b;
    }

    /** Anneau d'occupation de la mémoire. */
    static final class Ring extends View {
        float used; String big = "", small = "";
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Ring(Context c) { super(c); }
        void set(float u, String b, String s) { used = u; big = b; small = s; setContentDescription(b + " " + s); invalidate(); }
        @Override protected void onDraw(Canvas c) {
            float w = dp(getContext(), 11), m = w, s = Math.min(getWidth(), getHeight());
            RectF r = new RectF(m, m, s - m, s - m);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(w); p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(CARD2); c.drawArc(r, 0, 360, false, p);
            p.setColor(used > .9f ? RED : used > .75f ? AMBER : MINT);
            c.drawArc(r, -90, 360 * used, false, p);
            p.setStyle(Paint.Style.FILL); p.setTextAlign(Paint.Align.CENTER);
            p.setColor(TEXT); p.setTypeface(Typeface.DEFAULT_BOLD); p.setTextSize(s * .2f);
            c.drawText(big, s / 2, s / 2 + s * .04f, p);
            p.setColor(SOFT); p.setTypeface(Typeface.DEFAULT); p.setTextSize(s * .1f);
            c.drawText(small, s / 2, s / 2 + s * .18f, p);
        }
    }
    /** Barre de répartition par type de fichier. */
    static final class Bar extends View {
        private final long[] v; private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Bar(Context c, long[] v) { super(c); this.v = v; }
        @Override protected void onDraw(Canvas c) {
            long sum = 0; for (long x : v) sum += x;
            if (sum == 0) return;
            Path clip = new Path(); float h = getHeight();
            clip.addRoundRect(0, 0, getWidth(), h, h / 2, h / 2, Path.Direction.CW); c.clipPath(clip);
            float x = 0, gap = dp(getContext(), 2);
            for (int i = 0; i < v.length; i++) {
                float w = getWidth() * (v[i] / (float) sum);
                p.setColor(TYPES[i]); c.drawRect(x, 0, Math.max(x, x + w - gap), h, p); x += w;
            }
        }
    }
}
