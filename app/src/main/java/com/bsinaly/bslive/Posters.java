package com.bsinaly.bslive;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;

/** Les six modèles d'affiches plein écran. Chacun gère avant-match, mi-temps, score final et pause. */
final class Posters {
    private final Draw d; private final Paint p;
    private Canvas c; private M m; private float W, H, u; private boolean tall; private long now;
    private M.Team A, B; private int kind;
    Posters(Draw d) { this.d = d; p = d.p; }

    void draw(Canvas cv, float w, float h, M model, int style, long t) {
        c = cv; W = w; H = h; u = Math.min(w, h) / 720f; tall = h > w; m = model; now = t;
        A = m.t[0]; B = m.t[1]; kind = m.posterKind;
        c.save(); c.clipRect(0, 0, W, H);
        if (!m.match()) show(style); else switch (style) {
            case 1: stade(); break;
            case 2: manchette(); break;
            case 3: pagne(); break;
            case 4: billet(); break;
            case 5: gala(); break;
            default: duel();
        }
        c.restore();
    }
    private String comp() { return m.comp.isEmpty() ? "MATCH DU JOUR" : m.comp.toUpperCase(); }
    private boolean scored() { return kind == 1 || kind == 2; }
    private String mid() { return scored() ? A.score + " – " + B.score : "VS"; }
    private String head() {
        if (m.countdownTo > now && !scored()) return (kind == 3 ? "REPRISE DANS " : "COUP D'ENVOI DANS ") + M.mmss(m.countdownTo - now + 999);
        switch (kind) { case 1: return "MI-TEMPS"; case 2: return "SCORE FINAL"; case 3: return "LE DIRECT REPREND BIENTÔT"; default: return "À SUIVRE EN DIRECT"; }
    }
    private String info() {
        String a = m.when, b = m.venue;
        return a.isEmpty() ? b : b.isEmpty() ? a : a + "  ·  " + b;
    }
    private void logo(float x, float y, float s) { d.image(c, m.logo, x, y, s, s, 1); }
    private void scorers(float ax, float bx, float y, float size, float max, int alA, int alB, int col) {
        if (!scored()) return;
        d.text(c, m.scorers(0), ax, y, size, max, alA, Draw.C6, col);
        d.text(c, m.scorers(1), bx, y, size, max, alB, Draw.C6, col);
    }

    // ————— affiches d'émission et d'événement —————
    private String say() {
        if (m.countdownTo > now && kind < 2) return (kind == 1 ? "REPRISE DANS " : "DÉBUT DANS ") + M.mmss(m.countdownTo - now + 999);
        return kind == 1 ? "NOUS REVENONS TOUT DE SUITE" : kind == 2 ? "MERCI DE NOUS AVOIR SUIVIS" : "LE DIRECT COMMENCE BIENTÔT";
    }
    private String guests() {
        StringBuilder b = new StringBuilder(); int n = 0;
        for (M.Person x : m.people) { if (n == 3) { b.append("…"); break; } if (n++ > 0) b.append("  ·  "); b.append(x.name); }
        return b.toString();
    }
    private boolean pic() { return Draw.images != null && !m.logo.isEmpty() && Draw.images.get(m.logo) != null; }
    /** Grand titre sur une à trois lignes, à la plus grande taille qui tient. Renvoie le bas du bloc. */
    private float big(String s, float x, float top, float w, float h, int al, android.graphics.Typeface f, int col, boolean center) {
        String[] best = {s}; float size = 0;
        for (int n = 1; n <= 3; n++) {
            String[] l = lines(s, n); if (l == null) break; float z = h / n / .98f;
            for (String t : l) z = Math.min(z, d.fit(t, f, w, z)); if (z > size * 1.08f) { size = z; best = l; }
        }
        float used = size * .98f * best.length, y = top + (center ? (h - used) / 2 : 0);
        for (int i = 0; i < best.length; i++) d.text(c, best[i], x, y + size * (.82f + .98f * i), size, w, al, f, col);
        return y + used;
    }
    private static String[] lines(String s, int n) {
        String[] w = s.trim().split("\\s+"); if (w.length < n) return null; if (n == 1) return new String[]{s.trim()};
        String[] best = null; int len = 9999;
        for (int i = 1; i < w.length; i++) { // coupe la plus équilibrée
            String a = String.join(" ", java.util.Arrays.copyOfRange(w, 0, i)), r = String.join(" ", java.util.Arrays.copyOfRange(w, i, w.length));
            String[] q = n == 2 ? new String[]{r} : lines(r, 2); if (q == null) continue; int k = a.length(); for (String t : q) k = Math.max(k, t.length());
            if (k < len) { len = k; best = new String[n]; best[0] = a; System.arraycopy(q, 0, best, 1, q.length); }
        }
        return best;
    }
    private void tag(String s, float x, float y, float size, float max, int al, int bg, int fg) {
        float w = Math.min(max, d.width(s, Draw.C8, size) + size * .9f), x0 = al == Draw.C ? x - w / 2 : x;
        d.rect(c, x0, y, w, size * 1.42f, bg); d.text(c, s, x0 + w / 2, y + size * 1.06f, size, w - size * .6f, Draw.C, Draw.C8, fg);
    }
    /** Thème, invités et rendez-vous, l'un sous l'autre. */
    private void under(float x, float y, float w, int al, int c1, int c2) {
        String[] t = {m.theme, guests(), kind == 0 ? info() : ""}; float[] z = {42, 34, 30}; float k = tall ? 1.05f : 1;
        for (int i = 0; i < 3; i++) if (!t[i].isEmpty()) { y += z[i] * k * u; d.text(c, t[i], x, y, z[i] * k * u, w, al, i == 1 ? Draw.C8 : Draw.C6, i == 1 ? c2 : c1); y += 16 * u; }
    }
    private float need() { return (m.theme.isEmpty() ? 0 : 60) * u + (guests().isEmpty() ? 0 : 52) * u + (kind != 0 || info().isEmpty() ? 0 : 48) * u; }
    private void show(int style) {
        int ac = m.accent | 0xFF000000, on = Draw.on(ac), ink = Draw.INK; String t = m.title(); boolean lg = pic(); float nd = need() * (tall ? 1.05f : 1);
        if (style == 1) { // Scène
            d.grad(c, 0, 0, W, H, 0, 0, 0, H, 0xFF0B0F1A, Draw.mix(0xFF0B0F1A, ac, .28f));
            float fl = H * .86f; for (int i = 0; i < 4; i++) { float x = W * (.1f + .267f * i), to = W * (.5f + (i - 1.5f) * -.16f), b = W * (tall ? .2f : .1f);
                c.save(); d.path.reset(); d.path.moveTo(x - 8 * u, 0); d.path.lineTo(x + 8 * u, 0); d.path.lineTo(to + b, fl); d.path.lineTo(to - b, fl); d.path.close(); c.clipPath(d.path);
                d.grad(c, 0, 0, W, fl, 0, 0, 0, fl, Draw.a(i % 2 == 0 ? Draw.mix(ac, Draw.WHITE, .55f) : Draw.WHITE, .5f), 0x05FFFFFF); c.restore(); d.round(c, x - 22 * u, -8 * u, 44 * u, 26 * u, 8 * u, 0xFF2A3140); }
            d.fill(Draw.a(Draw.WHITE, .12f)); d.rf.set(W * .14f, fl - H * .045f, W * .86f, fl + H * .045f); c.drawOval(d.rf, p);
            float top = (tall ? 150 : 70) * u; if (lg) { float z = (tall ? 220 : 130) * u; d.image(c, m.logo, W / 2 - z / 2, top, z, z, 1); top += z + 20 * u; }
            float bot = H - (tall ? 260 : 130) * u - nd; float y = big(t.toUpperCase(), W / 2, top, W * .84f, bot - top, Draw.C, Draw.C9, Draw.WHITE, true);
            under(W / 2, y + 14 * u, W * .84f, Draw.C, 0xFFDCE4EC, Draw.WHITE); tag(say(), W / 2, H - (tall ? 190 : 104) * u, 40 * u, W * .86f, Draw.C, ac, on); return;
        }
        if (style == 2) { // Manchette
            float mg = 54 * u; d.rect(c, 0, 0, W, H, 0xFFF3F5F7); float hy = tall ? 150 * u : 66 * u;
            d.text(c, m.channel.isEmpty() ? "EN DIRECT" : m.channel.toUpperCase(), mg, hy, 38 * u, W * (lg ? .6f : .8f), Draw.L, Draw.C8, ink);
            if (lg) { float z = (tall ? 120 : 76) * u; d.image(c, m.logo, W - mg - z, hy - z + 10 * u, z, z, 1); }
            d.rect(c, mg, hy + 22 * u, W - 2 * mg, 7 * u, ink); float fb = 104 * u, top = hy + 60 * u, y = big(t.toUpperCase(), mg + 44 * u, top, W - 2 * mg - 44 * u, H - fb - top - nd - 50 * u, Draw.L, Draw.C9, ink, !tall || nd == 0);
            d.rect(c, mg, top, 20 * u, H - fb - top - 34 * u, ac); under(mg + 44 * u, y + 14 * u, W - 2 * mg - 44 * u, Draw.L, 0xFF3B4552, ink);
            d.rect(c, 0, H - fb, W, fb, ac); d.text(c, say(), mg, H - 34 * u, 54 * u, W - 2 * mg, Draw.L, Draw.C8, on); return;
        }
        if (style == 3) { // Pagne
            int cream = 0xFFFFF3DC, dark = 0xFF1C1430, k2 = Draw.mix(ac, dark, .55f); d.rect(c, 0, 0, W, H, dark); float s = 150 * u; int row = 0;
            for (float y = 0; y < H + s; y += s * .5f, row++) { int q = 0; for (float x = (row % 2) * s / 2; x < W + s; x += s, q++) { int k = (row / 2 + q) % 2 == 0 ? ac : k2; float r = s * .5f;
                d.fill(cream); c.drawCircle(x, y, r, p); d.fill(k); c.drawCircle(x, y, r * .88f, p); d.fill(cream); for (int i = 0; i < 8; i++) { double g = i * Math.PI / 4; c.drawCircle(x + (float) Math.cos(g) * r * .62f, y + (float) Math.sin(g) * r * .62f, r * .13f, p); } c.drawCircle(x, y, r * .36f, p); d.fill(dark); c.drawCircle(x, y, r * .24f, p); } }
            float mx = (tall ? 54 : 120) * u, my = (tall ? 170 : 78) * u, w = W - 2 * mx, h = H - 2 * my; d.rect(c, mx - 12 * u, my - 12 * u, w + 24 * u, h + 24 * u, dark); d.rect(c, mx, my, w, h, cream);
            float top = my + 40 * u; if (lg) { float z = (tall ? 190 : 112) * u; d.image(c, m.logo, W / 2 - z / 2, top - 12 * u, z, z, 1); top += z + 4 * u; }
            float bot = my + h - 110 * u - nd, y = big(t.toUpperCase(), W / 2, top, w - 90 * u, bot - top, Draw.C, Draw.C8, dark, true); under(W / 2, y + 12 * u, w - 80 * u, Draw.C, dark, dark);
            d.rect(c, mx, my + h - 80 * u, w, 80 * u, dark); d.text(c, say(), W / 2, my + h - 25 * u, 42 * u, w - 50 * u, Draw.C, Draw.C8, cream); return;
        }
        if (style == 4) { // Billet
            int pap = 0xFFFDFEFF, gr = 0xFF4A5361; d.rect(c, 0, 0, W, H, ac); for (int i = 0; i < 40; i++) d.rect(c, 0, i * 72 * u, W, 36 * u, 0x0F000000);
            float mx = (tall ? 56 : 84) * u, my = (tall ? 170 : 92) * u, w = W - 2 * mx, h = H - 2 * my; d.round(c, mx + 10 * u, my + 14 * u, w, h, 26 * u, 0x40000000); d.round(c, mx, my, w, h, 26 * u, pap);
            float cut = tall ? my + h * .74f : mx + w * .74f; d.fill(ac);
            if (tall) { c.drawCircle(mx, cut, 30 * u, p); c.drawCircle(mx + w, cut, 30 * u, p); for (float x = mx + 50 * u; x < mx + w - 40 * u; x += 26 * u) d.rect(c, x, cut - 2 * u, 14 * u, 4 * u, 0xFFB4BDC8); }
            else { c.drawCircle(cut, my, 30 * u, p); c.drawCircle(cut, my + h, 30 * u, p); for (float y = my + 50 * u; y < my + h - 40 * u; y += 26 * u) d.rect(c, cut - 2 * u, y, 4 * u, 14 * u, 0xFFB4BDC8); }
            float mw = tall ? w : cut - mx, mh = tall ? cut - my : h, x0 = mx + 48 * u; d.text(c, "VOUS ÊTES INVITÉS", x0, my + 72 * u, 36 * u, mw - 96 * u, Draw.L, Draw.C8, gr); d.rect(c, x0, my + 92 * u, mw - 96 * u, 3 * u, 0xFFD5DBE2);
            float top = my + 112 * u, y = big(t.toUpperCase(), x0, top, mw - 100 * u, mh - 142 * u - nd - 16 * u, Draw.L, Draw.C9, ink, nd == 0); under(x0, y + 12 * u, mw - 96 * u, Draw.L, gr, ink);
            float sx = tall ? W / 2 : (cut + mx + w) / 2, sw = (tall ? w : mx + w - cut) - 50 * u, sy = tall ? cut + 24 * u : my + 40 * u, sh = tall ? my + h - cut - 48 * u : h - 80 * u;
            if (lg) { float z = Math.min(sw, sh * .5f); d.image(c, m.logo, sx - z / 2, sy, z, z, 1); sy += z + 10 * u; sh -= z + 10 * u; }
            big(say(), sx, sy, sw, sh, Draw.C, Draw.C8, ink, true); return;
        }
        if (style == 5) { // Gala
            int g0 = 0xFFF6E3A1, g1 = 0xFFC2963A, bk = 0xFF0C0B0D; d.rect(c, 0, 0, W, H, bk); float far = (float) Math.hypot(W, H);
            for (int i = 0; i <= 28; i++) { double q = Math.PI * (1 + i / 28f); d.line(c, W / 2, H * 1.02f, W / 2 + (float) Math.cos(q) * far, H * 1.02f + (float) Math.sin(q) * far, (i % 2 == 0 ? 3 : 1.2f) * u, Draw.a(g1, i % 2 == 0 ? .26f : .16f)); }
            d.fill(g1); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(4 * u); float e = 26 * u; c.drawRect(e, e, W - e, H - e, p); p.setStrokeWidth(1.5f * u); c.drawRect(e + 11 * u, e + 11 * u, W - e - 11 * u, H - e - 11 * u, p); p.setStyle(Paint.Style.FILL);
            float top = (tall ? 170 : 76) * u; if (lg) { float z = (tall ? 220 : 130) * u; d.image(c, m.logo, W / 2 - z / 2, top - 10 * u, z, z, 1); top += z + 10 * u; }
            float bot = H - (tall ? 250 : 150) * u - nd, y = big(t.toUpperCase(), W / 2, top, W * .8f, bot - top, Draw.C, Draw.C8, g0, true); under(W / 2, y + 12 * u, W * .8f, Draw.C, 0xFFE9E2D0, Draw.WHITE);
            tag(say(), W / 2, H - (tall ? 190 : 122) * u, 40 * u, W * .8f, Draw.C, g0, bk); return;
        }
        // Élan
        d.rect(c, 0, 0, W, H, ac); d.grad(c, 0, 0, W, H, 0, 0, W, H, 0, 0x59000000); float k = .22f; int hi = Draw.mix(ac, Draw.WHITE, .1f), lo = Draw.mix(ac, ink, .35f);
        if (tall) { float y = H * .7f; d.poly(c, lo, 0, y + W * k, W, y, W, H, 0, H); d.poly(c, Draw.WHITE, 0, y + W * k - 16 * u, W, y - 16 * u, W, y, 0, y + W * k); d.poly(c, hi, 0, 0, W * .5f, 0, 0, W * .5f * k * 2); }
        else { float x = W * .72f; d.poly(c, lo, x + H * k, 0, W, 0, W, H, x, H); d.poly(c, Draw.WHITE, x + H * k - 16 * u, 0, x + H * k, 0, x, H, x - 16 * u, H); d.poly(c, hi, 0, 0, W * .16f, 0, W * .16f - H * k * .6f, H * .6f, 0, H * .6f); }
        float mg = (tall ? 56 : 64) * u, w = tall ? W - 2 * mg : W * .72f - mg - 30 * u, top = (tall ? 200 : 78) * u; tag(say(), mg, top, 40 * u, w, Draw.L, Draw.WHITE, ink);
        float bot = tall ? H * .68f : H - 60 * u, y = big(t.toUpperCase(), mg, top + 80 * u, w, bot - top - 80 * u - nd, Draw.L, Draw.C9, on, true); under(mg, y + 12 * u, w, Draw.L, Draw.a(on, .85f), on);
        float z = (tall ? 230 : 214) * u, cx = tall ? W - mg - z / 2 : W * .893f, cy = tall ? H * .88f : H / 2;
        if (lg) d.image(c, m.logo, cx - z / 2, cy - z / 2, z, z, 1); else big(m.channel.isEmpty() || m.topic.isEmpty() ? "EN DIRECT" : m.channel.toUpperCase(), cx, cy - z / 2, z, z, Draw.C, Draw.C8, Draw.on(lo), true);
    }

    // 1 — deux camps séparés par une diagonale
    private void duel() {
        int ca = A.color | 0xFF000000, cb = B.color | 0xFF000000;
        d.rect(c, 0, 0, W, H, ca);
        d.grad(c, 0, 0, W, H, 0, 0, tall ? 0 : W * .55f, tall ? H * .5f : H, Draw.a(0xFF000000, .42f), 0);
        float s = tall ? H * .07f : W * .07f;
        c.save();
        d.path.reset();
        if (tall) { d.path.moveTo(0, H / 2 + s); d.path.lineTo(W, H / 2 - s); d.path.lineTo(W, H); d.path.lineTo(0, H); }
        else { d.path.moveTo(W / 2 + s, 0); d.path.lineTo(W, 0); d.path.lineTo(W, H); d.path.lineTo(W / 2 - s, H); }
        d.path.close(); c.clipPath(d.path);
        d.rect(c, 0, 0, W, H, cb);
        d.grad(c, 0, 0, W, H, W, H, tall ? W : W * .45f, tall ? H * .5f : 0, Draw.a(0xFF000000, .42f), 0);
        c.restore();
        float g = 9 * u;
        if (tall) d.poly(c, Draw.WHITE, 0, H / 2 + s - g, W, H / 2 - s - g, W, H / 2 - s + g, 0, H / 2 + s + g);
        else d.poly(c, Draw.WHITE, W / 2 + s - g, 0, W / 2 + s + g, 0, W / 2 - s + g, H, W / 2 - s - g, H);
        float ax = tall ? W / 2 : W * .235f, bx = tall ? W / 2 : W * .765f, r = (tall ? 128 : 126) * u;
        float ay = tall ? H * .225f : H * .42f, by = tall ? H * .68f : H * .42f, nm = tall ? W * .86f : W * .36f;
        int fa = Draw.on(ca), fb = Draw.on(cb);
        d.crest(c, A, ax, ay, r); d.crest(c, B, bx, by, r);
        d.text(c, A.full().toUpperCase(), ax, ay + r + 82 * u, 72 * u, nm, Draw.C, Draw.C9, fa);
        d.text(c, B.full().toUpperCase(), bx, by + r + 82 * u, 72 * u, nm, Draw.C, Draw.C9, fb);
        scorersAt(ax, ay + r + 122 * u, bx, by + r + 122 * u, 28 * u, nm, fa, fb);
        // pastille centrale
        String t = mid(); float ts = scored() ? 104 * u : 92 * u, w = Math.max(d.width(t, Draw.C9, ts) + 70 * u, 170 * u), h = 138 * u;
        float cy = tall ? H / 2 : H * .42f;
        d.poly(c, Draw.INK, W / 2 - w / 2 + 14 * u, cy - h / 2, W / 2 + w / 2 + 14 * u, cy - h / 2, W / 2 + w / 2 - 14 * u, cy + h / 2, W / 2 - w / 2 - 14 * u, cy + h / 2);
        d.text(c, t, W / 2, cy + ts * .35f, ts, 0, Draw.C, Draw.C9, Draw.WHITE);
        // bandeaux
        float hw = Math.min(W * .86f, d.width(comp(), Draw.C8, 38 * u) + 76 * u);
        d.rect(c, W / 2 - hw / 2, 0, hw, 66 * u, Draw.WHITE);
        d.text(c, comp(), W / 2, 47 * u, 38 * u, hw - 40 * u, Draw.C, Draw.C8, Draw.INK);
        foot(Draw.INK, Draw.WHITE);
    }
    private void scorersAt(float ax, float ay, float bx, float by, float size, float max, int ca, int cb) {
        if (!scored()) return;
        d.text(c, m.scorers(0), ax, ay, size, max, Draw.C, Draw.C6, ca);
        d.text(c, m.scorers(1), bx, by, size, max, Draw.C, Draw.C6, cb);
    }
    private void foot(int bg, int fg) {
        String i = info(); float h = (i.isEmpty() ? 72 : 112) * u;
        d.rect(c, 0, H - h, W, h, bg);
        logo(28 * u, H - h + 10 * u, h - 20 * u);
        boolean lg = Draw.images != null && !m.logo.isEmpty();
        float mx = W - 2 * (lg ? h + 28 * u : 30 * u);
        d.text(c, head(), W / 2, H - h + 51 * u, 44 * u, mx, Draw.C, Draw.C8, fg);
        d.text(c, i, W / 2, H - 25 * u, 30 * u, mx, Draw.C, Draw.C6, Draw.a(fg, .78f));
    }

    // 2 — pelouse de nuit sous les projecteurs
    private void stade() {
        d.grad(c, 0, 0, W, H, 0, 0, 0, H * .55f, 0xFF06121F, 0xFF10324A);
        float hz = H * (tall ? .56f : .5f);
        d.grad(c, 0, hz, W, H - hz, 0, hz, 0, H, 0xFF0B4A2C, 0xFF1F8A47);
        c.save(); c.clipRect(0, hz, W, H);
        for (int i = -9; i < 9; i += 2) { // bandes de tonte en perspective
            float x0 = W / 2 + i * W * .07f, x1 = W / 2 + (i + 1) * W * .07f, k = 4.2f;
            d.poly(c, 0x16FFFFFF, x0, hz, x1, hz, W / 2 + (x1 - W / 2) * k, H, W / 2 + (x0 - W / 2) * k, H);
        }
        int ln = 0x8CFFFFFF; p.setStrokeWidth(5 * u); p.setStyle(Paint.Style.STROKE); p.setColor(ln);
        float cy = hz + (H - hz) * .42f, rx = Math.min(W * .24f, 300 * u);
        d.rf.set(W / 2 - rx, cy - rx * .34f, W / 2 + rx, cy + rx * .34f); c.drawOval(d.rf, p);
        c.drawLine(0, cy, W, cy, p); p.setStyle(Paint.Style.FILL); c.restore();
        for (int i = 0; i < 2; i++) { // projecteurs
            float x = i == 0 ? W * .08f : W * .92f, y = H * .07f, r = Math.max(W, H) * .55f;
            p.setShader(new RadialGradient(x, y, r, new int[]{0xD9EAF6FF, 0x3CBFE3FF, 0x00BFE3FF}, new float[]{0, .16f, 1}, Shader.TileMode.CLAMP));
            p.setColor(Draw.WHITE); c.drawRect(0, 0, W, H, p); p.setShader(null);
            for (int a = 0; a < 3; a++) for (int b = 0; b < 2; b++) { d.fill(Draw.WHITE); c.drawCircle(x + (a - 1) * 24 * u, y + (b - .5f) * 24 * u, 9 * u, p); }
        }
        float ax = tall ? W * .235f : W * .22f, bx = W - ax, cyT = tall ? H * .37f : H * .41f, r = (tall ? 104 : 124) * u, nm = tall ? W * .44f : W * .36f;
        d.text(c, comp(), W / 2, (tall ? H * .17f : 92 * u), 46 * u, W * (tall ? .84f : .62f), Draw.C, Draw.C8, Draw.WHITE);
        d.text(c, head(), W / 2, (tall ? H * .17f : 92 * u) + 46 * u, 32 * u, W * (tall ? .84f : .62f), Draw.C, Draw.C6, 0xFFFFD84A);
        d.crest(c, A, ax, cyT, r); d.crest(c, B, bx, cyT, r);
        float ts = (scored() ? (tall ? 104 : 168) : (tall ? 84 : 120)) * u;
        d.text(c, mid(), W / 2, cyT + ts * .35f, ts, tall ? W * .23f : W * .27f, Draw.C, Draw.C9, Draw.WHITE);
        float ny = cyT + r + 78 * u;
        for (int i = 0; i < 2; i++) {
            M.Team t = m.t[i]; float x = i == 0 ? ax : bx;
            d.rect(c, x - nm / 2, ny - 52 * u, nm, 72 * u, 0xE6FFFFFF); d.rect(c, x - nm / 2, ny + 20 * u, nm, 8 * u, t.color | 0xFF000000);
            d.text(c, t.full().toUpperCase(), x, ny + 2 * u, 52 * u, nm - 28 * u, Draw.C, Draw.C8, Draw.INK);
        }
        scorers(ax, bx, ny + 66 * u, 28 * u, nm, Draw.C, Draw.C, Draw.WHITE);
        d.text(c, info(), W / 2, H - 44 * u, 38 * u, W * .8f, Draw.C, Draw.C8, Draw.WHITE);
        logo(tall ? W / 2 - 60 * u : 36 * u, tall ? H * .74f : H - 126 * u, (tall ? 120 : 96) * u);
    }

    // 3 — une de journal, tout en lettres
    private void manchette() {
        int ca = A.color | 0xFF000000, cb = B.color | 0xFF000000;
        d.rect(c, 0, 0, W, H, 0xFFF3F5F7);
        float mg = 52 * u, y = 62 * u;
        d.text(c, comp(), mg, y, 36 * u, W * .52f, Draw.L, Draw.C8, Draw.INK);
        d.text(c, head(), W - mg, y, 36 * u, W * .36f, Draw.R, Draw.C8, 0xFFC4220F);
        d.rect(c, mg, y + 20 * u, W - 2 * mg, 7 * u, Draw.INK);
        boolean s = scored(); float top = y + 27 * u, bot = H - 104 * u, rh = (bot - top) / 2;
        for (int i = 0; i < 2; i++) {
            M.Team t = m.t[i]; float ry = top + i * rh; int col = i == 0 ? ca : cb;
            float nw = W - 2 * mg - 44 * u - (s ? 210 * u : 0);
            d.rect(c, mg, ry + 26 * u, 20 * u, rh - 52 * u, col);
            String n = t.full().toUpperCase();
            float cap = Math.min(rh * .86f, 300 * u), fs = d.fit(n, Draw.C9, nw, cap);
            if ((tall || fs < 90 * u) && n.contains(" ")) { // nom long : deux lignes
                int k = split(n); String a = n.substring(0, k), b = n.substring(k + 1);
                fs = Math.min(Math.min(d.fit(a, Draw.C9, nw, cap), d.fit(b, Draw.C9, nw, cap)), rh * .44f);
                d.text(c, a, mg + 44 * u, ry + rh / 2 - fs * .08f, fs, nw, Draw.L, Draw.C9, Draw.INK);
                d.text(c, b, mg + 44 * u, ry + rh / 2 + fs * .8f, fs, nw, Draw.L, Draw.C9, Draw.INK);
            } else d.text(c, n, mg + 44 * u, ry + rh / 2 + fs * .35f, fs, nw, Draw.L, Draw.C9, Draw.INK);
            if (s) {
                float ss = Math.min(rh * .95f, 270 * u);
                d.text(c, "" + t.score, W - mg, ry + rh / 2 + ss * .35f, ss, 200 * u, Draw.R, Draw.C9, Draw.lum(col) > .8f ? Draw.INK : col);
                d.text(c, m.scorers(i), mg + 44 * u, ry + rh - 14 * u, 28 * u, nw, Draw.L, Draw.C6, 0xFF4A5361);
            }
            if (i == 0) d.rect(c, mg, ry + rh - 1.5f * u, W - 2 * mg, 3 * u, Draw.INK);
        }
        d.rect(c, 0, H - 92 * u, W, 92 * u, Draw.INK);
        boolean lg = d.image(c, m.logo, mg, H - 84 * u, 76 * u, 76 * u, 1);
        String i = info(); if (i.isEmpty()) i = m.channel;
        d.text(c, i, lg ? mg + 100 * u : mg, H - 32 * u, 42 * u, W - 2 * mg - (lg ? 100 * u : 0), Draw.L, Draw.C8, Draw.WHITE);
    }
    private static int split(String n) {
        int best = -1;
        for (int i = 0; i < n.length(); i++) if (n.charAt(i) == ' ' && (best < 0 || Math.abs(i - n.length() / 2) < Math.abs(best - n.length() / 2))) best = i;
        return best;
    }

    // 4 — motif de pagne aux couleurs des deux équipes
    private void pagne() {
        int ca = A.color | 0xFF000000, cb = B.color | 0xFF000000, cream = 0xFFFFF3DC, dark = 0xFF1C1430;
        d.rect(c, 0, 0, W, H, dark);
        float s = 144 * u; int row = 0;
        for (float y = 0; y < H + s; y += s * .5f, row++) for (float x = (row % 2) * s / 2; x < W + s; x += s) {
            boolean first = tall ? y < H / 2 : x < W / 2; int k = first ? ca : cb;
            float r = s * .5f;
            d.fill(cream); c.drawCircle(x, y, r, p); d.fill(k); c.drawCircle(x, y, r * .88f, p);
            d.fill(dark); c.drawCircle(x, y, r * .62f, p); d.fill(cream); c.drawCircle(x, y, r * .5f, p);
            d.fill(k); c.drawCircle(x, y, r * .3f, p);
            for (int i = 0; i < 12; i++) { double g = i * Math.PI / 6; d.fill(cream); c.drawCircle(x + (float) Math.cos(g) * r * .75f, y + (float) Math.sin(g) * r * .75f, r * .055f, p); }
        }
        float mx = (tall ? 54 : 130) * u, my = (tall ? 150 : 92) * u, w = W - 2 * mx, h = H - 2 * my;
        d.rect(c, mx - 12 * u, my - 12 * u, w + 24 * u, h + 24 * u, dark); d.rect(c, mx, my, w, h, cream);
        d.text(c, comp(), W / 2, my + 64 * u, 46 * u, w - 80 * u, Draw.C, Draw.C8, dark);
        d.rect(c, W / 2 - 60 * u, my + 80 * u, 60 * u, 8 * u, ca); d.rect(c, W / 2, my + 80 * u, 60 * u, 8 * u, cb);
        float ax = tall ? W / 2 : mx + w * .22f, bx = tall ? W / 2 : mx + w * .78f, r = (tall ? 112 : 104) * u;
        float ay = tall ? my + h * .245f : my + h * (scored() ? .42f : .46f), by = tall ? my + h * .665f : ay, nm = tall ? w - 70 * u : w * .39f;
        if (tall) r = 98 * u;
        d.crest(c, A, ax, ay, r); d.crest(c, B, bx, by, r);
        d.text(c, A.full().toUpperCase(), ax, ay + r + 66 * u, 58 * u, nm, Draw.C, Draw.C8, dark);
        d.text(c, B.full().toUpperCase(), bx, by + r + 66 * u, 58 * u, nm, Draw.C, Draw.C8, dark);
        scorersAt(ax, ay + r + 100 * u, bx, by + r + 100 * u, 27 * u, nm, dark, dark);
        float ts = (tall ? 88 : scored() ? 140 : 110) * u, my2 = tall ? (ay + by) / 2 + (scored() ? 54 : 38) * u : ay;
        d.text(c, mid(), W / 2, my2 + ts * .35f, ts, tall ? 0 : w * .28f, Draw.C, Draw.C9, dark);
        float fy = my + h - 74 * u;
        d.rect(c, mx, fy, w, 74 * u, dark);
        String t = head() + (info().isEmpty() || tall ? "" : "  ·  " + info());
        d.text(c, t, W / 2, fy + 50 * u, 36 * u, w - 50 * u, Draw.C, Draw.C8, cream);
        if (tall) d.text(c, info(), W / 2, fy - 26 * u, 32 * u, w - 50 * u, Draw.C, Draw.C6, dark);
        logo(W / 2 - 40 * u, tall ? 30 * u : 4 * u, 80 * u);
    }

    // 5 — billet d'entrée
    private void billet() {
        int bg = m.accent | 0xFF000000, ink = 0xFF14202E, pap = 0xFFFDFEFF;
        d.rect(c, 0, 0, W, H, bg);
        for (int i = 0; i < 40; i++) d.rect(c, 0, i * 36 * u * 2, W, 36 * u, Draw.a(0xFF000000, .06f));
        float mx = (tall ? 56 : 84) * u, my = (tall ? 170 : 108) * u, w = W - 2 * mx, h = H - 2 * my;
        d.round(c, mx + 10 * u, my + 14 * u, w, h, 26 * u, Draw.a(0xFF000000, .25f));
        d.round(c, mx, my, w, h, 26 * u, pap);
        float cut = tall ? my + h * .79f : mx + w * .79f; // ligne de découpe
        float n = 30 * u; d.fill(bg);
        if (tall) { c.drawCircle(mx, cut, n, p); c.drawCircle(mx + w, cut, n, p); for (float x = mx + 50 * u; x < mx + w - 40 * u; x += 26 * u) d.rect(c, x, cut - 2 * u, 14 * u, 4 * u, 0xFFB4BDC8); }
        else { c.drawCircle(cut, my, n, p); c.drawCircle(cut, my + h, n, p); for (float y = my + 50 * u; y < my + h - 40 * u; y += 26 * u) d.rect(c, cut - 2 * u, y, 4 * u, 14 * u, 0xFFB4BDC8); }
        float mw = tall ? w : cut - mx, mh = tall ? cut - my : h, cx = mx + mw / 2;
        d.text(c, comp(), mx + 44 * u, my + 70 * u, 40 * u, tall ? mw - 88 * u : mw * .55f, Draw.L, Draw.C8, ink);
        d.text(c, head(), tall ? mx + 44 * u : mx + mw - 44 * u, my + (tall ? 146 : 70) * u, 34 * u, tall ? mw - 88 * u : mw * .34f, tall ? Draw.L : Draw.R, Draw.C8, Draw.lum(bg) > .7f ? ink : bg);
        d.rect(c, mx + 44 * u, my + 94 * u, mw - 88 * u, 3 * u, 0xFFD5DBE2);
        float r = (tall ? 92 : 88) * u, ax = tall ? cx - mw * .25f : mx + mw * .21f, bx = 2 * cx - ax, cy = my + mh * (tall ? .4f : .47f), nm = mw * (tall ? .43f : .37f);
        d.crest(c, A, ax, cy, r); d.crest(c, B, bx, cy, r);
        d.text(c, A.full().toUpperCase(), ax, cy + r + 58 * u, 48 * u, nm, Draw.C, Draw.C8, ink);
        d.text(c, B.full().toUpperCase(), bx, cy + r + 58 * u, 48 * u, nm, Draw.C, Draw.C8, ink);
        scorers(ax, bx, cy + r + 92 * u, 25 * u, nm, Draw.C, Draw.C, 0xFF4A5361);
        float ts = (scored() ? (tall ? 86 : 118) : 80) * u;
        d.text(c, mid(), cx, cy + ts * .35f, ts, mw * .23f, Draw.C, Draw.C9, ink);
        if (tall) {
            d.text(c, m.when, mx + 44 * u, my + mh - 86 * u, 40 * u, mw - 88 * u, Draw.L, Draw.C8, ink);
            d.text(c, m.venue, mx + 44 * u, my + mh - 42 * u, 32 * u, mw - 88 * u, Draw.L, Draw.C6, 0xFF4A5361);
        } else {
            d.text(c, m.when, mx + 44 * u, my + h - 36 * u, 36 * u, mw * .43f, Draw.L, Draw.C8, ink);
            d.text(c, m.venue, mx + mw - 44 * u, my + h - 36 * u, 36 * u, mw * .43f, Draw.R, Draw.C6, 0xFF4A5361);
        }
        float sx = tall ? W / 2 : (cut + mx + w) / 2, sy = tall ? (cut + my + h) / 2 : my + h / 2;
        c.save(); c.translate(sx, sy); if (!tall) c.rotate(-90);
        float sl = tall ? w - 90 * u : h - 70 * u;
        boolean lg = Draw.images != null && !m.logo.isEmpty();
        String ch = m.channel.isEmpty() ? "EN DIRECT" : m.channel.toUpperCase();
        if (lg) { float z = 88 * u; c.save(); c.translate(-sl / 2 + z / 2, 0); if (!tall) c.rotate(90); d.image(c, m.logo, -z / 2, -z / 2, z, z, 1); c.restore(); }
        float off = lg ? 54 * u : 0;
        d.text(c, ch, off, 6 * u, 54 * u, sl - (lg ? 118 * u : 0), Draw.C, Draw.C9, ink);
        d.text(c, "ENTRÉE LIBRE SUR LE DIRECT", off, 44 * u, 25 * u, sl - (lg ? 118 * u : 0), Draw.C, Draw.C6, 0xFF4A5361);
        c.restore();
    }

    // 6 — noir et or
    private void gala() {
        int g0 = 0xFFF6E3A1, g1 = 0xFFC2963A, bk = 0xFF0C0B0D;
        d.rect(c, 0, 0, W, H, bk);
        float cy = tall ? H * .47f : H * .43f, R = (tall ? 136 : 168) * u, far = (float) Math.hypot(W, H);
        for (int i = 0; i < 48; i++) {
            double q = i * Math.PI / 24; float x = (float) Math.cos(q), y = (float) Math.sin(q);
            d.line(c, W / 2 + x * (R + 22 * u), cy + y * (R + 22 * u), W / 2 + x * far, cy + y * far, (i % 2 == 0 ? 3 : 1.2f) * u, Draw.a(g1, i % 2 == 0 ? .3f : .2f));
        }
        d.fill(g1); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(4 * u);
        float e = 26 * u; c.drawRect(e, e, W - e, H - e, p); p.setStrokeWidth(1.5f * u); c.drawRect(e + 11 * u, e + 11 * u, W - e - 11 * u, H - e - 11 * u, p);
        d.fill(bk); c.drawCircle(W / 2, cy, R, p);
        p.setStyle(Paint.Style.STROKE); p.setColor(g1); p.setStrokeWidth(6 * u); c.drawCircle(W / 2, cy, R, p); p.setStrokeWidth(1.5f * u); c.drawCircle(W / 2, cy, R - 16 * u, p); p.setStyle(Paint.Style.FILL);
        float ts = (tall ? 104 : 130) * u;
        d.text(c, mid(), W / 2, cy + ts * .35f, ts, 2 * R - 64 * u, Draw.C, Draw.C9, g0);
        float ax = tall ? W / 2 : W * .2f, bx = tall ? W / 2 : W * .8f, r = (tall ? 88 : 112) * u, ay = tall ? H * .2f : cy, by = tall ? H * .668f : cy, nm = tall ? W * .8f : W * .31f;
        d.crest(c, A, ax, ay, r); d.crest(c, B, bx, by, r);
        plate(A.full(), ax, ay + r + 62 * u, nm, g0, bk); plate(B.full(), bx, by + r + 62 * u, nm, g0, bk);
        scorersAt(ax, ay + r + 98 * u, bx, by + r + 98 * u, 26 * u, nm, 0xFFE9E2D0, 0xFFE9E2D0);
        float ty = tall ? H * .085f : 96 * u;
        float cw = Math.min(W * .8f, d.width(comp(), Draw.C8, 44 * u)) + 50 * u;
        d.rect(c, W / 2 - cw / 2, ty - 44 * u, cw, 60 * u, bk);
        d.text(c, comp(), W / 2, ty, 44 * u, cw - 50 * u, Draw.C, Draw.C8, g0);
        float by2 = H - 76 * u; String in = info();
        d.rect(c, W * .16f, by2 - (in.isEmpty() ? 40 : 84) * u, W * .68f, (in.isEmpty() ? 60 : 108) * u, bk);
        d.text(c, head(), W / 2, by2 - (in.isEmpty() ? 0 : 44) * u, 42 * u, W * .66f, Draw.C, Draw.C8, g0);
        d.text(c, in, W / 2, by2, 31 * u, W * .66f, Draw.C, Draw.C6, 0xFFE9E2D0);
        logo(tall ? W - 156 * u : 54 * u, tall ? 54 * u : 54 * u, 96 * u);
    }
    private void plate(String n, float x, float y, float max, int col, int bg) {
        n = n.toUpperCase(); float w = Math.min(max, d.width(n, Draw.C8, 54 * u));
        d.rect(c, x - w / 2 - 12 * u, y - 46 * u, w + 24 * u, 60 * u, bg);
        d.text(c, n, x, y, 54 * u, max, Draw.C, Draw.C8, col);
    }
}
