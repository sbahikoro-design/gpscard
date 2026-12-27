package com.bsinaly.bslive;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

/** Petits outils de dessin partagés par l'habillage et les affiches. */
public class Draw {
    public interface Images { Bitmap get(String path); }
    public static Typeface C6, C8, C9, B5, B7;
    public static Images images;
    static final int INK = 0xFF10141B, WHITE = 0xFFFFFFFF;
    static final int L = 0, C = 1, R = 2;

    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    final Path path = new Path();
    final RectF rf = new RectF();

    static int a(int color, float k) {
        int al = Math.round(((color >>> 24)) * Math.max(0, Math.min(1, k)));
        return (al << 24) | (color & 0xFFFFFF);
    }
    static int mix(int x, int y, float k) {
        int r = 0;
        for (int s = 0; s < 32; s += 8) {
            int i = (x >>> s) & 255, j = (y >>> s) & 255;
            r |= (Math.round(i + (j - i) * k) & 255) << s;
        }
        return r;
    }
    static float lum(int c) { return (0.299f * ((c >> 16) & 255) + 0.587f * ((c >> 8) & 255) + 0.114f * (c & 255)) / 255f; }
    static int on(int c) { return lum(c) > 0.62f ? INK : WHITE; }
    static float clamp(float v) { return v < 0 ? 0 : v > 1 ? 1 : v; }
    static float out(float v) { v = 1 - clamp(v); return 1 - v * v * v; }
    static float io(float v) { v = clamp(v); return v < .5f ? 4 * v * v * v : 1 - (float) Math.pow(-2 * v + 2, 3) / 2; }

    void fill(int color) { p.setShader(null); p.setStyle(Paint.Style.FILL); p.setColor(color); }
    void rect(Canvas c, float x, float y, float w, float h, int color) { fill(color); c.drawRect(x, y, x + w, y + h, p); }
    void round(Canvas c, float x, float y, float w, float h, float r, int color) {
        fill(color); rf.set(x, y, x + w, y + h); c.drawRoundRect(rf, r, r, p);
    }
    void grad(Canvas c, float x, float y, float w, float h, float x0, float y0, float x1, float y1, int c0, int c1) {
        p.setStyle(Paint.Style.FILL); p.setColor(WHITE);
        p.setShader(new LinearGradient(x0, y0, x1, y1, c0, c1, Shader.TileMode.CLAMP));
        c.drawRect(x, y, x + w, y + h, p); p.setShader(null);
    }
    void line(Canvas c, float x0, float y0, float x1, float y1, float w, int color) {
        p.setShader(null); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(w); p.setColor(color);
        c.drawLine(x0, y0, x1, y1, p); p.setStyle(Paint.Style.FILL);
    }
    void poly(Canvas c, int color, float... v) {
        path.reset(); path.moveTo(v[0], v[1]);
        for (int i = 2; i < v.length; i += 2) path.lineTo(v[i], v[i + 1]);
        path.close(); fill(color); c.drawPath(path, p);
    }
    float width(String s, Typeface f, float size) { p.setTypeface(f); p.setTextSize(size); p.setTextScaleX(1); return p.measureText(s); }

    /** Texte sur une ligne, resserré puis réduit pour tenir dans max. y = ligne de base. Renvoie la largeur dessinée. */
    float text(Canvas c, String s, float x, float y, float size, float max, int align, Typeface f, int color) {
        if (s == null || s.isEmpty()) return 0;
        p.setShader(null); p.setStyle(Paint.Style.FILL); p.setTypeface(f); p.setTextScaleX(1); p.setTextSize(size); p.setColor(color);
        float w = p.measureText(s);
        if (max > 0 && w > max) {
            float k = max / w;
            if (k >= .8f) p.setTextScaleX(k);
            else {
                p.setTextScaleX(.8f);
                float ns = Math.max(size * .45f, size * k / .8f);
                p.setTextSize(ns);
                if (p.measureText(s) > max) {
                    int n = s.length();
                    while (n > 1 && p.measureText(s.substring(0, n) + "…") > max) n--;
                    s = s.substring(0, n).trim() + "…";
                }
                y -= (size - ns) * .35f;
            }
            w = p.measureText(s);
        }
        c.drawText(s, align == L ? x : align == C ? x - w / 2 : x - w, y, p);
        p.setTextScaleX(1);
        return w;
    }
    /** Grand titre : taille maximale pour remplir max. Renvoie la taille retenue. */
    float fit(String s, Typeface f, float max, float cap) {
        float w = width(s, f, 100);
        return w <= 0 ? cap : Math.min(cap, max / w * 100);
    }
    boolean image(Canvas c, String path, float x, float y, float w, float h, float alpha) {
        Bitmap b = path == null || path.isEmpty() || images == null ? null : images.get(path);
        if (b == null) return false;
        float k = Math.min(w / b.getWidth(), h / b.getHeight()), bw = b.getWidth() * k, bh = b.getHeight() * k;
        rf.set(x + (w - bw) / 2, y + (h - bh) / 2, x + (w + bw) / 2, y + (h + bh) / 2);
        p.setShader(null); p.setColor(WHITE); p.setAlpha(Math.round(255 * clamp(alpha)));
        c.drawBitmap(b, null, rf, p); p.setAlpha(255);
        return true;
    }
    void shield(float cx, float cy, float r) {
        path.reset();
        path.moveTo(cx - r * .82f, cy - r * .86f);
        path.quadTo(cx, cy - r * 1.12f, cx + r * .82f, cy - r * .86f);
        path.lineTo(cx + r * .82f, cy + r * .1f);
        path.quadTo(cx + r * .78f, cy + r * .72f, cx, cy + r * 1.08f);
        path.quadTo(cx - r * .78f, cy + r * .72f, cx - r * .82f, cy + r * .1f);
        path.close();
    }
    /** Logo de l'équipe, ou blason à ses initiales quand elle n'en a pas. */
    void crest(Canvas c, M.Team t, float cx, float cy, float r) {
        if (image(c, t.logo, cx - r, cy - r, 2 * r, 2 * r, 1)) return;
        int col = t.color | 0xFF000000, fg = on(col);
        shield(cx, cy, r); fill(fg); c.drawPath(path, p);
        shield(cx, cy, r * .91f); fill(col); c.drawPath(path, p);
        c.save(); shield(cx, cy, r * .91f); c.clipPath(path);
        rect(c, cx, cy - r * 1.2f, r, r * 2.4f, a(fg, .14f)); c.restore();
        String s = t.tag(); if (s.length() > 4) s = s.substring(0, 4);
        float size = fit(s, C8, r * 1.3f, r * .82f);
        text(c, s, cx, cy + size * .33f, size, 0, C, C8, fg);
    }
}
