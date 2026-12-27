package com.bsinaly.bslive;

import android.graphics.Canvas;
import android.graphics.PorterDuff;

/** Compose tout l'habillage du direct sur fond transparent : logo, score, textes, affiches, animations. */
public final class Stage {
    private final Draw d = new Draw();
    private final Posters posters = new Posters(d);
    private Canvas c; private M m; private float W, H, u; private boolean tall; private long now, last;
    private float kScore, kTick, kTitle, kPost, kLogo; private boolean first = true;
    private int shownStyle = -1; private float tickX; private String sig = ""; private float bottom; private boolean edit;

    /** ed : aperçu dans l'application, où l'emplacement vide du logo est montré. */
    public void draw(Canvas cv, int w, int h, long t, M model, boolean ed, boolean clear) {
        c = cv; edit = ed; W = w; H = h; u = Math.min(w, h) / 720f; tall = h > w; m = model; now = t;
        float dt = first ? 9 : Math.min(.1f, (t - last) / 1000f); last = t; first = false;
        if (clear) c.drawColor(0, PorterDuff.Mode.CLEAR);
        boolean post = m.showPoster, spot = !m.playing.isEmpty();
        kPost = to(kPost, post, dt / .55f);
        kScore = to(kScore, m.match() && m.showScore && !post && !spot && m.scoreStyle == shownStyle, dt / .35f);
        if (kScore == 0) shownStyle = m.scoreStyle;
        if (dt >= 9 && m.match() && m.showScore && !post) kScore = 1;
        kTick = to(kTick, m.showTicker && !post && !m.ticker.trim().isEmpty(), dt / .4f);
        kTitle = to(kTitle, m.showTitle && !post && !spot && !(m.line1 + m.line2).trim().isEmpty(), dt / .45f);
        kLogo = to(kLogo, m.showLogo && !post, dt / .3f);
        bottom = H - 40 * u;

        M.Spot sp = spot ? m.spot(m.playing) : null;
        if (sp != null && !sp.video) { d.rect(c, 0, 0, W, H, 0xFF000000); d.image(c, sp.uri, 0, 0, W, H, 1); }
        if (kPost > 0) poster();
        if (kTick > 0) ticker(dt);
        if (kLogo > 0) logo(ed);
        if (kScore > 0) score();
        if (kTitle > 0) title();
        M.Event e = m.event;
        if (e != null) { if (now - e.at > (e.kind == 0 ? 7200 : 5200)) m.event = null; else if (!spot) event(e); }
    }
    /** Vrai tant que quelque chose bouge à l'écran. */
    public boolean moving() {
        return m == null || m.event != null || kTick > 0 || part(kPost) || part(kScore) || part(kTitle) || part(kLogo) || (m.showPoster && m.countdownTo > now) || shownStyle != m.scoreStyle;
    }
    private static boolean part(float k) { return k > 0 && k < 1; }
    private static float to(float v, boolean on, float step) { return Draw.clamp(on ? v + step : v - step); }

    private void poster() {
        float k = Draw.io(kPost), edge = W * 1.12f * k;
        c.save(); c.clipRect(0, 0, edge, H); posters.draw(c, W, H, m, m.posterStyle, now); c.restore();
        if (k < 1) {
            d.rect(c, edge, 0, W * .05f, H, (m.match() ? m.t[0].color : m.accent) | 0xFF000000); d.rect(c, edge + W * .05f, 0, W * .05f, H, m.match() ? m.t[1].color | 0xFF000000 : Draw.INK);
        }
    }

    private void ticker(float dt) {
        float k = Draw.out(kTick), h = 58 * u, y = H - h * k; int ac = m.accent | 0xFF000000;
        bottom = H - h * k - 30 * u;
        d.rect(c, 0, y, W, h, 0xF010141B); d.rect(c, 0, y, W, 4 * u, ac);
        String s = m.ticker.trim().replaceAll("\\s*\\n+\\s*", "     •     "), lab = m.tickerLabel.trim().toUpperCase();
        float size = 34 * u, gap = 120 * u, tw = d.width(s, Draw.B5, size) + gap;
        if (!sig.equals(s)) { sig = s; tickX = 0; }
        tickX += (dt >= 9 ? 0 : dt) * (new float[]{90, 140, 210}[Math.max(0, Math.min(2, m.tickerSpeed))]) * u;
        float lw = lab.isEmpty() ? 0 : Math.min(W * .3f, d.width(lab, Draw.C8, 36 * u)) + 56 * u;
        c.save(); c.clipRect(lw, y, W, H);
        float start = W * .5f - tickX; // entre par la moitié droite, puis boucle
        if (start < -tw) { tickX -= tw; start += tw; }
        d.p.setShader(null); d.p.setTypeface(Draw.B5); d.p.setTextSize(size); d.p.setColor(Draw.WHITE);
        for (float x = start; x < W; x += tw) c.drawText(s, x, y + 42 * u, d.p);
        c.restore();
        if (lw > 0) { d.poly(c, ac, 0, y, lw, y, lw - 16 * u, H, 0, H); d.text(c, lab, 22 * u, y + 43 * u, 36 * u, lw - 52 * u, Draw.L, Draw.C8, Draw.on(ac)); }
    }

    private void logo(boolean ed) {
        float a = Draw.out(kLogo), s = 1.3f * m.logoSize * u, mg = 34 * u;
        boolean right = m.logoCorner % 2 == 1, low = m.logoCorner > 1;
        float x = right ? W - mg - s : mg, y = low ? bottom - s + 6 * u : mg;
        boolean has = d.image(c, m.logo, x, y, s, s, a);
        if (!has && ed) {
            d.round(c, x, y, s, s, 12 * u, 0x66FFFFFF);
            d.text(c, "VOTRE", x + s / 2, y + s * .48f, 30 * u, s * .85f, Draw.C, Draw.C8, Draw.INK); d.text(c, "LOGO", x + s / 2, y + s * .72f, 30 * u, s * .85f, Draw.C, Draw.C8, Draw.INK);
        }
        float ty = low ? y - 12 * u : y + (has || ed ? s + 10 * u : 0); int al = right ? Draw.R : Draw.L; float ax = right ? W - mg : mg;
        String n = m.showName ? m.channel.trim() : "";
        float bw = m.showBadge ? 104 * u : 0, bh = 34 * u;
        float nw = n.isEmpty() ? 0 : Math.min(d.width(n, Draw.C8, 27 * u), 260 * u) + 24 * u, tw = bw + nw;
        if (tw == 0) return;
        float bx = right ? W - mg - tw : mg, by = low ? ty - bh : ty;
        if (nw > 0) { d.rect(c, bx, by, nw, bh, Draw.a(0xFFFFFFFF, a)); d.text(c, n, bx + 12 * u, by + 26.5f * u, 27 * u, nw - 22 * u, Draw.L, Draw.C8, Draw.a(Draw.INK, a)); }
        if (bw > 0) { d.rect(c, bx + nw, by, bw, bh, Draw.a(0xFFD8210D, a)); d.text(c, "EN DIRECT", bx + nw + bw / 2, by + 26 * u, 25 * u, bw - 14 * u, Draw.C, Draw.C8, Draw.a(Draw.WHITE, a)); }
    }

    private float scoreTop() { // en vertical, le score descend sous le logo s'il occupe le haut
        if (!tall || !m.showLogo || m.logoCorner > 1) return 34 * u;
        boolean pic = edit || !m.logo.isEmpty(), tag = m.showBadge || (m.showName && !m.channel.trim().isEmpty());
        return 34 * u + (pic ? 1.3f * m.logoSize * u + 10 * u : 0) + (tag ? 52 * u : 0);
    }
    private String extra() { return m.added > 0 ? "+" + m.added : ""; }
    private String clk() {
        if (m.period == 2) return "MT"; if (m.period == 4) return "FIN"; return m.clock(now);
    }
    private void score() {
        float k = Draw.out(kScore); M.Team A = m.t[0], B = m.t[1]; int ca = A.color | 0xFF000000, cb = B.color | 0xFF000000;
        float y = scoreTop(), x = 34 * u; String ex = extra(); int ac = m.accent | 0xFF000000;
        c.save();
        switch (shownStyle) {
            case 1: { // Tableau : deux lignes empilées
                c.translate(-(x + 300 * u) * (1 - k), 0);
                float w = 252 * u, rh = 50 * u, hh = 40 * u;
                d.rect(c, x, y, w, hh, Draw.INK); d.text(c, clk(), x + 14 * u, y + 30 * u, 31 * u, 0, Draw.L, Draw.C8, Draw.WHITE);
                d.text(c, ex.isEmpty() ? m.comp.toUpperCase() : ex, x + w - 12 * u, y + 29 * u, ex.isEmpty() ? 23 * u : 31 * u, w - 118 * u, Draw.R, Draw.C8, ex.isEmpty() ? 0xFFB9C3CF : 0xFFFFC400);
                for (int i = 0; i < 2; i++) {
                    M.Team t = m.t[i]; float ry = y + hh + i * rh; int col = t.color | 0xFF000000;
                    d.rect(c, x, ry, w, rh - 2 * u, 0xF7FFFFFF); d.rect(c, x, ry, 12 * u, rh - 2 * u, col);
                    d.crest(c, t, x + 40 * u, ry + 24 * u, 18 * u);
                    d.text(c, t.tag(), x + 68 * u, ry + 37 * u, 38 * u, 110 * u, Draw.L, Draw.C8, Draw.INK);
                    d.rect(c, x + w - 62 * u, ry, 62 * u, rh - 2 * u, col); d.text(c, "" + t.score, x + w - 31 * u, ry + 39 * u, 42 * u, 54 * u, Draw.C, Draw.C8, Draw.on(col));
                }
                break;
            }
            case 2: { // Plateau : large, au centre en bas
                float w = Math.min(W - 60 * u, 1000 * u), h = 74 * u, x0 = (W - w) / 2, y0 = bottom - h; c.translate(0, (H - y0 + 60 * u) * (1 - k));
                float sw = 176 * u, side = (w - sw) / 2;
                d.rect(c, x0, y0, side, h, ca); d.rect(c, x0 + side + sw, y0, side, h, cb); d.rect(c, x0 + side, y0, sw, h, Draw.WHITE);
                d.crest(c, A, x0 + 46 * u, y0 + h / 2, 30 * u); d.crest(c, B, x0 + w - 46 * u, y0 + h / 2, 30 * u);
                d.text(c, A.full().toUpperCase(), x0 + side - 20 * u, y0 + 51 * u, 42 * u, side - 112 * u, Draw.R, Draw.C8, Draw.on(ca));
                d.text(c, B.full().toUpperCase(), x0 + side + sw + 20 * u, y0 + 51 * u, 42 * u, side - 112 * u, Draw.L, Draw.C8, Draw.on(cb));
                d.text(c, A.score + " – " + B.score, W / 2, y0 + 57 * u, 60 * u, sw - 16 * u, Draw.C, Draw.C8, Draw.INK);
                String t = clk() + (ex.isEmpty() ? "" : "  " + ex); float tw = Math.max(sw, d.width(t, Draw.C8, 32 * u) + 40 * u);
                d.rect(c, W / 2 - tw / 2, y0 - 42 * u, tw, 42 * u, Draw.INK); d.text(c, t, W / 2, y0 - 10 * u, 32 * u, 0, Draw.C, Draw.C8, ex.isEmpty() ? Draw.WHITE : 0xFFFFC400);
                break;
            }
            case 3: { // Galet : pastille claire en haut au centre
                float h = 60 * u, w = 430 * u, x0 = (W - w) / 2; c.translate(0, -(y + h + 20 * u) * (1 - k));
                d.round(c, x0, y, w, h, h / 2, 0xF2FFFFFF);
                d.fill(ca); c.drawCircle(x0 + 30 * u, y + h / 2, 14 * u, d.p); d.fill(cb); c.drawCircle(x0 + w - 30 * u, y + h / 2, 14 * u, d.p);
                d.text(c, A.tag(), x0 + 54 * u, y + 43 * u, 38 * u, 84 * u, Draw.L, Draw.C8, Draw.INK); d.text(c, B.tag(), x0 + w - 54 * u, y + 43 * u, 38 * u, 84 * u, Draw.R, Draw.C8, Draw.INK);
                d.round(c, W / 2 - 66 * u, y + 6 * u, 132 * u, h - 12 * u, (h - 12 * u) / 2, Draw.INK); d.text(c, A.score + " – " + B.score, W / 2, y + 44 * u, 42 * u, 116 * u, Draw.C, Draw.C8, Draw.WHITE);
                String t = clk() + (ex.isEmpty() ? "" : " " + ex); float tw = d.width(t, Draw.C8, 28 * u) + 36 * u;
                d.round(c, W / 2 - tw / 2, y + h + 6 * u, tw, 36 * u, 18 * u, 0xE610141B); d.text(c, t, W / 2, y + h + 33.5f * u, 28 * u, 0, Draw.C, Draw.C8, ex.isEmpty() ? Draw.WHITE : 0xFFFFC400);
                break;
            }
            default: { // Antenne : barre en haut à gauche
                c.translate(-(x + 560 * u) * (1 - k), 0);
                float h = 56 * u, cw = 118 * u, tw = 112 * u, sw = 54 * u, X = x;
                d.rect(c, X, y, cw, h, Draw.INK); d.text(c, clk(), X + cw / 2, y + 41 * u, 38 * u, cw - 14 * u, Draw.C, Draw.C8, Draw.WHITE); X += cw;
                d.rect(c, X, y, tw, h, 0xF7FFFFFF); d.rect(c, X, y, 10 * u, h, ca); d.text(c, A.tag(), X + 10 * u + (tw - 10 * u) / 2, y + 42 * u, 40 * u, tw - 24 * u, Draw.C, Draw.C8, Draw.INK); X += tw;
                d.rect(c, X, y, sw * 2, h, ac); d.text(c, "" + A.score, X + sw * .52f, y + 44 * u, 46 * u, sw - 6 * u, Draw.C, Draw.C8, Draw.on(ac)); d.rect(c, X + sw - 1.5f * u, y + 12 * u, 3 * u, h - 24 * u, Draw.a(Draw.on(ac), .55f));
                d.text(c, "" + B.score, X + sw * 1.48f, y + 44 * u, 46 * u, sw - 6 * u, Draw.C, Draw.C8, Draw.on(ac)); X += 2 * sw;
                d.rect(c, X, y, tw, h, 0xF7FFFFFF); d.rect(c, X + tw - 10 * u, y, 10 * u, h, cb); d.text(c, B.tag(), X + (tw - 10 * u) / 2, y + 42 * u, 40 * u, tw - 24 * u, Draw.C, Draw.C8, Draw.INK); X += tw;
                if (!ex.isEmpty()) { d.rect(c, X + 6 * u, y, 62 * u, h, 0xFFFFC400); d.text(c, ex, X + 37 * u, y + 41 * u, 38 * u, 54 * u, Draw.C, Draw.C8, Draw.INK); }
                if (!m.comp.isEmpty()) { String t = m.comp.toUpperCase(); float w = Math.min(X - x, d.width(t, Draw.C8, 23 * u) + 28 * u); d.rect(c, x, y + h, w, 32 * u, 0xD910141B); d.text(c, t, x + 14 * u, y + h + 24 * u, 23 * u, w - 26 * u, Draw.L, Draw.C8, Draw.WHITE); }
            }
        }
        c.restore();
    }
    private float cardBase() { return bottom - (m.match() && m.scoreStyle == 2 && kScore > 0 ? 134 * u : 0) - (m.showLogo && m.logoCorner == 2 && !m.showPoster ? 1.3f * m.logoSize * u + 50 * u : 0); }

    private void title() {
        float k = Draw.out(kTitle), k2 = Draw.out(kTitle * 1.6f - .6f), x = 34 * u, max = Math.min(W - 80 * u, 860 * u); int ac = m.accent | 0xFF000000;
        String a = m.line1.trim(), b = m.line2.trim(); float y = cardBase() - (b.isEmpty() ? 74 : 118) * u;
        float w1 = Math.min(max, d.width(a, Draw.C8, 52 * u) + 60 * u), w2 = Math.min(max, d.width(b, Draw.B7, 28 * u) + 52 * u);
        c.save(); c.clipRect(x, y, x + (max + 20 * u) * k, y + 140 * u);
        if (!a.isEmpty()) { d.rect(c, x, y, w1, 72 * u, 0xF7FFFFFF); d.rect(c, x, y, 12 * u, 72 * u, ac); d.text(c, a, x + 32 * u, y + 54 * u, 52 * u, max - 60 * u, Draw.L, Draw.C8, Draw.INK); }
        if (!b.isEmpty() && k2 > 0) { float yy = y + (a.isEmpty() ? 0 : 72 * u); d.rect(c, x, yy, w2 * k2, 46 * u, ac); c.clipRect(x, yy, x + w2 * k2, yy + 46 * u); d.text(c, b, x + 24 * u, yy + 33 * u, 28 * u, max - 50 * u, Draw.L, Draw.B7, Draw.on(ac)); }
        c.restore();
    }

    private void event(M.Event e) {
        float t = (now - e.at) / 1000f; M.Team tm = m.t[e.team]; int col = tm.color | 0xFF000000, fg = Draw.on(col);
        if (e.kind == 0) {
            if (t < 2.7f) curtain(t, col, fg);
            if (t > 2.2f) card(e, tm, col, fg, Draw.out((t - 2.2f) / .5f) * (1 - Draw.io((t - 6.7f) / .45f)));
        } else card(e, tm, col, fg, Draw.out(t / .5f) * (1 - Draw.io((t - 4.7f) / .45f)));
    }
    /** Plein écran « BUT » : rangées de mots qui défilent, balayées à l'entrée et à la sortie. */
    private void curtain(float t, int col, int fg) {
        float in = Draw.io(t / .45f), of = Draw.io((t - 2.2f) / .45f), sk = H * .22f;
        float x0 = (W + sk) * of - sk, x1 = (W + sk) * in;
        c.save(); d.path.reset(); d.path.moveTo(x0 + (of > 0 ? sk : 0), 0); d.path.lineTo(x1, 0); d.path.lineTo(x1 - sk, H); d.path.lineTo(of > 0 ? x0 : -1, H); if (of == 0) d.path.lineTo(-1, 0); d.path.close();
        c.clipPath(d.path); d.rect(c, 0, 0, W, H, col);
        int rows = tall ? 7 : 3; float rh = H / rows, size = rh * 1.12f; int hot = rows / 2;
        for (int i = 0; i < rows; i++) {
            float w = d.width("BUT ", Draw.C9, size), sp = (i % 2 == 0 ? -1 : 1) * (260 + 60 * (i % 3)) * u, off = ((t * sp) % w + w) % w - w; boolean h = i == hot;
            if (h) d.rect(c, 0, i * rh, W, rh, fg);
            d.p.setShader(null); d.p.setTypeface(Draw.C9); d.p.setTextSize(size); d.p.setColor(h ? col : Draw.a(fg, .2f));
            for (float x = off; x < W; x += w) c.drawText("BUT ", x, (i + .5f) * rh + size * .35f, d.p);
        }
        c.restore();
    }
    private void card(M.Event e, M.Team tm, int col, int fg, float k) {
        if (k <= 0) return;
        float w = Math.min(W - 68 * u, 820 * u), h = 128 * u, x = (W - w) / 2, y = cardBase() - h;
        c.save(); c.translate(0, (H - y + 40 * u) * (1 - k));
        d.rect(c, x, y, w, h, 0xF7FFFFFF); d.rect(c, x, y, 148 * u, h, col);
        if (e.kind == 0) d.crest(c, tm, x + 74 * u, y + h / 2, 48 * u);
        else { c.save(); c.rotate(10, x + 74 * u, y + h / 2); d.round(c, x + 42 * u, y + 20 * u, 66 * u, 88 * u, 8 * u, Draw.WHITE); d.round(c, x + 46 * u, y + 24 * u, 58 * u, 80 * u, 6 * u, e.kind == 1 ? 0xFFFFC400 : 0xFFD8210D); c.restore(); }
        String what = e.kind == 0 ? "BUT" : e.kind == 1 ? "CARTON JAUNE" : "CARTON ROUGE"; if (e.minute > 0) what += "  " + e.minute + "'";
        String big = e.player.isEmpty() ? tm.full() : e.player, sub = e.player.isEmpty() ? what : what + "  ·  " + tm.full();
        float sw = e.kind == 0 ? 170 * u : 0, mx = w - 148 * u - 30 * u - sw - 20 * u;
        d.text(c, big.toUpperCase(), x + 174 * u, y + 66 * u, 58 * u, mx, Draw.L, Draw.C8, Draw.INK); d.text(c, sub, x + 174 * u, y + 105 * u, 31 * u, mx, Draw.L, Draw.C6, 0xFF3B4552);
        if (sw > 0) { d.rect(c, x + w - sw, y, sw, h, Draw.INK); d.text(c, m.t[0].score + " – " + m.t[1].score, x + w - sw / 2, y + 86 * u, 68 * u, sw - 20 * u, Draw.C, Draw.C8, Draw.WHITE); }
        c.restore();
    }
}
