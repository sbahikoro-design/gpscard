package com.bsinaly.bslive;

import android.Manifest;
import android.app.Activity;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.graphics.SurfaceTexture;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.TextureView;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

/** Le studio : image en direct, bouton de diffusion, et panneau de commande (score, textes, affiches, spots). */
public class StudioActivity extends Activity {
    private Engine en; private boolean tall; private TextureView tv; private FrameLayout stageBox; private LinearLayout panel, body; private ScrollView scroll; private TextView chip, note; private Button liveB, recB, muteB, wideB;
    private int tab = 0; private boolean mine; private final M m = App.m; private TextView clk; private String key = ""; private boolean permAsked;
    private final Runnable watch = this::sync, tick = new Runnable() { @Override public void run() { beat(); App.ui.postDelayed(this, 250); } };
    private final DisplayManager.DisplayListener turned = new DisplayManager.DisplayListener() { public void onDisplayAdded(int i) { } public void onDisplayRemoved(int i) { } public void onDisplayChanged(int i) { look(); } };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b); en = Engine.get(this); tall = en.busy() ? en.portrait : Store.portrait;
        setRequestedOrientation(tall ? ActivityInfo.SCREEN_ORIENTATION_PORTRAIT : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
        if (Build.VERSION.SDK_INT >= 28) getWindow().getAttributes().layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_NEVER;
        build(); immerse();
    }
    private void immerse() { getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE); }
    @Override public void onWindowFocusChanged(boolean f) { super.onWindowFocusChanged(f); if (f) immerse(); }

    private void build() {
        LinearLayout root = new LinearLayout(this); root.setOrientation(tall ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL); root.setBackgroundColor(Ui.INK);
        LinearLayout left = Ui.col(this); int p = Ui.dp(this, 8); left.setPadding(p, p, p, p);
        stageBox = new FrameLayout(this); tv = new TextureView(this); FrameLayout.LayoutParams c = new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER); stageBox.addView(tv, c);
        stageBox.addOnLayoutChangeListener((v, a, t, r, bt, x0, x1, x2, x3) -> { int w = r - a, h = bt - t; float k = tall ? 9 / 16f : 16 / 9f; int vw = Math.min(w, Math.round(h * k)), vh = Math.round(vw / k); if (w > 0 && (c.width != vw || c.height != vh)) { c.width = vw; c.height = vh; v.post(() -> tv.setLayoutParams(c)); } });
        tv.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            public void onSurfaceTextureAvailable(SurfaceTexture s, int w, int h) { open(); }
            public void onSurfaceTextureSizeChanged(SurfaceTexture s, int w, int h) { en.previewSize(w, h); }
            public boolean onSurfaceTextureDestroyed(SurfaceTexture s) { if (en.owned(StudioActivity.this)) en.previewOff(); return true; } public void onSurfaceTextureUpdated(SurfaceTexture s) { }
        });
        tv.setOnTouchListener((v, e) -> { if (en.cam() == null) return true; try { if (e.getPointerCount() > 1) en.cam().setZoom(e, .1f); else if (e.getAction() == MotionEvent.ACTION_UP) { v.performClick(); en.cam().tapToFocus(v, e); } } catch (RuntimeException x) { App.log("zoom", x); } return true; });
        chip = Ui.text(this, "", 14, Draw.B7, Ui.WHITE); chip.setPadding(Ui.dp(this, 10), Ui.dp(this, 5), Ui.dp(this, 10), Ui.dp(this, 5)); chip.setSingleLine();
        note = Ui.text(this, "", 15, Draw.B7, Ui.INK); note.setBackground(Ui.box(this, Ui.YEL, 10)); note.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10)); note.setVisibility(View.GONE); note.setOnClickListener(v -> { en.error = ""; sync(); }); stageBox.addView(note, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        left.addView(stageBox, Ui.lp(-1, 0, 1)); LinearLayout.LayoutParams cl = Ui.lp(-2, -2, 0); cl.topMargin = Ui.dp(this, 5); left.addView(chip, cl);
        LinearLayout bar = Ui.row(this); liveB = Ui.button(this, "", Ui.RED, Ui.WHITE, v -> live()); liveB.setTypeface(Draw.C8); liveB.setTextSize(18); liveB.setSingleLine(); liveB.setPadding(0, 0, 0, 0); bar.addView(liveB, Ui.lp(0, -2, 2.7f));
        recB = small("Filmer", v -> { if (en.recording()) en.unrecord(); else if (!en.record()) App.toast("L'enregistrement n'a pas démarré"); }); bar.addView(recB, Ui.part(this, 6));
        muteB = small("Micro", v -> { if (en.mic != null) { en.mic.muted = !en.mic.muted; sync(); } }); bar.addView(muteB, Ui.part(this, 6));
        bar.addView(small("Caméra", v -> en.flip()), Ui.part(this, 6)); bar.addView(small("Lampe", v -> en.torch()), Ui.part(this, 6));
        if (!tall) { wideB = small("Grand", v -> { boolean o = panel.getVisibility() == View.VISIBLE; panel.setVisibility(o ? View.GONE : View.VISIBLE); wideB.setText(o ? "Réduire" : "Grand"); }); bar.addView(wideB, Ui.part(this, 6)); }
        left.addView(bar, Ui.wide(this, 5));
        panel = Ui.col(this); panel.setPadding(tall ? p : 0, tall ? 0 : p, p, p); LinearLayout tabs = Ui.choice(this, new String[]{"Score", "Textes", "Affiches", "Spots"}, 0, true, i -> { tab = i; key = ""; sync(); scroll.scrollTo(0, 0); }); panel.addView(tabs, Ui.lp(-1, -2, 0));
        scroll = new ScrollView(this); scroll.setVerticalFadingEdgeEnabled(true); body = Ui.col(this); scroll.addView(body); LinearLayout.LayoutParams q = Ui.lp(-1, 0, 1); q.topMargin = p; panel.addView(scroll, q);
        root.addView(left, tall ? Ui.lp(-1, 0, 1.12f) : Ui.lp(0, -1, 1)); int pw = Math.min(Ui.dp(this, 330), Math.round(Math.max(getResources().getDisplayMetrics().widthPixels, getResources().getDisplayMetrics().heightPixels) * .4f)); root.addView(panel, tall ? Ui.lp(-1, 0, 1) : Ui.lp(pw, -1, 0)); setContentView(root);
    }
    private Button small(String s, View.OnClickListener l) { Button b = Ui.button(this, s, Ui.DARK2, Ui.WHITE, l); b.setTextSize(13.5f); b.setPadding(0, 0, 0, 0); b.setSingleLine(); return b; }

    @Override protected void onStart() { super.onStart(); App.watchers.add(watch); App.ui.post(tick); getSystemService(DisplayManager.class).registerDisplayListener(turned, App.ui); if (Store.duo) Relay.start(); key = ""; sync(); open(); }
    @Override protected void onStop() { super.onStop(); App.watchers.remove(watch); App.ui.removeCallbacks(tick); getSystemService(DisplayManager.class).unregisterDisplayListener(turned); if (en.owned(this)) en.previewOff(); }
    @Override protected void onDestroy() { super.onDestroy(); if (isFinishing() && en.owned(this) && !en.busy()) en.close(); }
    @Override public void onBackPressed() {
        if (en.busy()) Ui.ask(this, "Quitter le studio ?", "Le direct ou l'enregistrement en cours sera arrêté.", "Arrêter et quitter", () -> { en.unrecord(); en.unlive(); finish(); }); else super.onBackPressed();
    }
    private void open() {
        if (!tv.isAvailable() || !getLifecycleReady()) return;
        List<String> need = new ArrayList<>(); for (String s : new String[]{Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO}) if (checkSelfPermission(s) != PackageManager.PERMISSION_GRANTED) need.add(s);
        if (!need.isEmpty()) {
            if (Build.VERSION.SDK_INT >= 33) need.add(Manifest.permission.POST_NOTIFICATIONS);
            if (!permAsked) { permAsked = true; requestPermissions(need.toArray(new String[0]), 5); } else { en.error = "BS LIVE a besoin de la caméra et du micro. Autorisez-les dans les réglages du téléphone."; sync(); } return;
        }
        en.claim(this); if (!en.ready() || (!en.busy() && (en.portrait != tall || en.prepared != Store.quality))) { String e = en.prepare(tall, Store.quality); if (e != null) { en.error = e; sync(); return; } }
        look(); en.preview(tv); sync();
    }
    private boolean started; private boolean getLifecycleReady() { return started; }
    @Override protected void onResume() { super.onResume(); if (!en.busy() && tall != Store.portrait) { recreate(); return; } started = true; open(); }
    @Override protected void onPause() { super.onPause(); started = false; if (isFinishing() && en.owned(this) && !en.busy()) en.close(); }
    @Override public void onRequestPermissionsResult(int c, String[] p, int[] r) { open(); }

    private void live() {
        if (en.status != Engine.IDLE) { Ui.ask(this, "Arrêter le direct ?", "Les spectateurs verront la fin de la vidéo.", "Arrêter le direct", () -> { en.unlive(); if (en.recording()) en.unrecord(); }); return; }
        String u = Store.endpoint(); if (u.isEmpty()) { startActivity(new android.content.Intent(this, EditActivity.class).putExtra("s", 5)); App.toast("Collez d'abord votre clé de diffusion"); return; }
        if (!en.ready()) { open(); return; }
        Ui.ask(this, "Passer en direct ?", "Votre image part vers " + Store.DEST[Store.dest] + (Store.autoRecord ? ", et la vidéo est gardée sur ce téléphone." : "."), "Démarrer le direct", () -> { if (en.live(u) && Store.autoRecord && !en.recording()) en.record(); });
    }

    // — rafraîchissement —
    private static String dur(long from) { long s = (SystemClock.elapsedRealtime() - from) / 1000; return s >= 3600 ? s / 3600 + " h " + String.format("%02d", s / 60 % 60) : M.mmss(s * 1000); }
    @SuppressWarnings("deprecation") private void look() { if (en != null && en.owned(this)) en.side(getWindowManager().getDefaultDisplay().getRotation()); }
    private void beat() {
        look();
        if (clk != null) clk.setText(m.clock(System.currentTimeMillis()));
        String t; int bg = 0xCC10141B; int st = en.status;
        if (st == Engine.LIVE) { t = "EN DIRECT  " + dur(en.since) + (en.kbps > 0 ? "   " + String.format(java.util.Locale.FRANCE, "%.1f Mb/s", en.kbps / 1000f) : ""); bg = Ui.RED; } else if (st == Engine.RETRY) { t = "Réseau coupé, reconnexion…"; bg = 0xFFB26A00; } else if (st == Engine.CONNECTING) t = "Connexion…"; else t = "Hors direct";
        if (en.recording()) t += "   Film " + dur(en.recSince);
        if (en.mic != null && en.mic.muted) t += "   Micro coupé"; else if (en.mic != null && en.busy() && en.mic.broken) t += "   Micro occupé";
        if (Store.duo) t += Relay.paired() ? "   2e téléphone relié" : "   2e téléphone absent";
        chip.setText(t); chip.setBackground(Ui.box(this, bg, 8)); if (tab == 0 && !key.equals(sign())) sync();
    }
    private String sign() {
        StringBuilder b = new StringBuilder().append(tab).append(mine).append(Store.duo).append(Relay.paired()).append(m.t[0].score).append('-').append(m.t[1].score).append(m.period).append(m.clockStart > 0).append(m.added).append(m.showScore).append(m.showTicker).append(m.ticker).append(m.showTitle).append(m.line1).append(m.line2).append(m.showPoster).append(m.posterStyle).append(m.posterKind).append(m.countdownTo > System.currentTimeMillis()).append(m.playing).append(m.spots.size());
        for (M.Team t : m.t) b.append(t.name).append(t.abbr).append(t.color); return b.toString();
    }
    private void sync() {
        if (body == null) return;
        boolean on = en.status != Engine.IDLE; liveB.setText(on ? "Arrêter le direct" : "Démarrer le direct"); Ui.paint(liveB, on ? Ui.WHITE : Ui.RED, on ? Ui.RED : Ui.WHITE, 10);
        boolean r = en.recording(); recB.setText(r ? "Stop film" : "Filmer"); Ui.paint(recB, r ? Ui.YEL : Ui.DARK2, r ? Ui.INK : Ui.WHITE, 10); boolean mu = en.mic != null && en.mic.muted; muteB.setText(mu ? "Muet" : "Micro"); Ui.paint(muteB, mu ? Ui.YEL : Ui.DARK2, mu ? Ui.INK : Ui.WHITE, 10);
        note.setText(en.error); note.setVisibility(en.error.isEmpty() ? View.GONE : View.VISIBLE);
        String s = sign(); if (s.equals(key)) return; key = s; int y = scroll.getScrollY(); body.removeAllViews(); clk = null;
        if (tab == 0) score(); else if (tab == 1) texts(); else if (tab == 2) posters(); else spots();
        scroll.post(() -> scroll.scrollTo(0, y));
    }
    private void add(View v, int top) { body.addView(v, Ui.wide(this, top)); }
    private TextView label(String s) { return Ui.text(this, s, 14, Draw.B7, 0xFFB9C3CF); }
    private Button b(String s, View.OnClickListener l) { Button x = Ui.button(this, s, Ui.DARK2, Ui.WHITE, l); x.setTextSize(14.5f); x.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0); return x; }
    private Button sw(String on, String off, boolean v, View.OnClickListener l) { Button x = b(v ? on : off, l); if (v) Ui.paint(x, Ui.WHITE, Ui.INK, 10); return x; }

    private void score() {
        if (Store.duo && !mine) {
            TextView t = Ui.text(this, Relay.paired() ? "Le 2e téléphone tient le score" : "En attente du 2e téléphone", 22, Draw.C8, Ui.WHITE); add(t, 6);
            TextView s = Ui.text(this, m.t[0].tag() + " " + m.t[0].score + " – " + m.t[1].score + " " + m.t[1].tag(), 40, Draw.C8, Ui.YEL); add(s, 6); clk = Ui.text(this, "", 28, Draw.C8, Ui.WHITE); add(clk, 2);
            add(b("Je reprends la main", v -> { mine = true; sync(); }), 12); if (!Relay.paired()) EditActivity.pair(this, body); return;
        }
        LinearLayout r = Ui.row(this);
        for (int i = 0; i < 2; i++) {
            int k = i; M.Team t = m.t[i]; int c = t.color | 0xFF000000; LinearLayout l = Ui.col(this); l.setGravity(Gravity.CENTER_HORIZONTAL); l.setBackground(Ui.box(this, Ui.DARK2, 12)); int p = Ui.dp(this, 6); l.setPadding(p, p, p, p);
            TextView n = Ui.text(this, t.name.isEmpty() ? "Équipe " + (i + 1) : t.name, 15, Draw.B7, Ui.WHITE); n.setSingleLine(); n.setEllipsize(android.text.TextUtils.TruncateAt.END); l.addView(n, Ui.lp(-2, -2, 0));
            LinearLayout h = Ui.row(this); Button mn = b("−", v -> Ctl.run("minus", "t", k)); mn.setTextSize(24); mn.setContentDescription("Annuler un but"); mn.setEnabled(t.score > 0); mn.setAlpha(t.score > 0 ? 1 : .35f); TextView s = Ui.text(this, "" + t.score, 46, Draw.C8, Ui.WHITE); s.setGravity(Gravity.CENTER); h.addView(mn, Ui.dp(this, 48), Ui.dp(this, 48)); h.addView(s, Ui.lp(0, -2, 1)); h.addView(new View(this), Ui.dp(this, 18), 1); l.addView(h, Ui.lp(-1, -2, 0));
            Button g = Ui.button(this, "BUT", c, Draw.on(c), v -> { Ctl.run("goal", "t", k); Ui.prompt(this, "Qui a marqué ?", new String[]{"Nom du buteur"}, new String[]{""}, false, "Afficher le nom", "Sans nom", a -> Ctl.run("scorer", "p", a[0])); }); g.setTypeface(Draw.C9); g.setTextSize(30); g.setMinHeight(Ui.dp(this, 64)); if (Draw.lum(c) < .12f) { GradientDrawable d = Ui.box(this, c, 10); d.setStroke(Ui.dp(this, 2), Ui.WHITE); g.setBackground(d); } l.addView(g, Ui.lp(-1, -2, 0)); r.addView(l, Ui.part(this, i * 8));
        }
        add(r, 0);
        Button nx = Ui.button(this, M.NEXT[m.period], Ui.YEL, Ui.INK, v -> { if (m.period == 4) Ui.ask(this, "Nouveau match", "Le score et le chrono repartent de zéro.", "Remettre à zéro", () -> Ctl.run("next")); else Ctl.run("next"); }); nx.setTypeface(Draw.C8); nx.setTextSize(20); add(nx, 8);
        LinearLayout ck = Ui.row(this); clk = Ui.text(this, m.clock(System.currentTimeMillis()), 34, Draw.C8, Ui.WHITE); ck.addView(clk, Ui.lp(0, -2, 1.5f)); ck.addView(b("−10 s", v -> Ctl.run("add", "ms", -10000)), Ui.part(this, 4)); ck.addView(b(m.clockStart > 0 ? "Pause" : "Lancer", v -> Ctl.run("clock")), Ui.part(this, 4)); ck.addView(b("+10 s", v -> Ctl.run("add", "ms", 10000)), Ui.part(this, 4)); add(ck, 8);
        LinearLayout mi = Ui.row(this); mi.addView(b("−1 min", v -> Ctl.run("add", "ms", -60000)), Ui.part(this, 0)); mi.addView(b("+1 min", v -> Ctl.run("add", "ms", 60000)), Ui.part(this, 4)); add(mi, 4);
        add(label("Temps additionnel"), 14); LinearLayout ad = Ui.row(this); for (int i = 0; i <= 5; i++) { int k = i; Button x = b(i == 0 ? "0" : "+" + i, v -> Ctl.run("added", "n", k)); if (m.added == i) Ui.paint(x, Ui.WHITE, Ui.INK, 10); ad.addView(x, Ui.part(this, i == 0 ? 0 : 4)); } add(ad, 6);
        add(label("Cartons"), 14); for (int i = 0; i < 2; i++) { int k = i; LinearLayout l = Ui.row(this); for (int q = 0; q < 2; q++) { boolean red = q == 1; Button x = Ui.button(this, (red ? "Rouge " : "Jaune ") + m.t[i].tag(), red ? Ui.RED : Ui.YEL, red ? Ui.WHITE : Ui.INK, v -> Ui.prompt(this, "Quel joueur ?", new String[]{"Nom du joueur (facultatif)"}, new String[]{""}, false, "Afficher le carton", "Annuler", a -> Ctl.run("card", "t", k, "red", red, "p", a[0]))); l.addView(x, Ui.part(this, q * 6)); } add(l, 6); }
        add(sw("Masquer le score", "Afficher le score", m.showScore, v -> Ctl.run("score", "on", !m.showScore)), 14);
        if (Store.duo) add(b("Rendre la main au 2e téléphone", v -> { mine = false; sync(); }), 8);
    }
    private void texts() {
        add(label("Bandeau défilant"), 4); TextView t = Ui.text(this, m.ticker.isEmpty() ? "Aucun texte" : m.ticker, 16, Draw.B5, Ui.WHITE); t.setMaxLines(3); t.setEllipsize(android.text.TextUtils.TruncateAt.END); add(t, 4);
        LinearLayout r = Ui.row(this); r.addView(b("Écrire", v -> Ui.prompt(this, "Bandeau défilant", new String[]{"Votre message"}, new String[]{m.ticker}, true, "Afficher", "Annuler", a -> Ctl.run("ticker", "text", a[0], "on", true))), Ui.part(this, 0)); r.addView(sw("Masquer", "Afficher", m.showTicker, v -> { if (m.ticker.isEmpty()) App.toast("Écrivez d'abord un message"); Ctl.run("ticker", "on", !m.showTicker); }), Ui.part(this, 6)); add(r, 8);
        add(label("Nom à l'écran"), 20); String n = (m.line1 + (m.line2.isEmpty() ? "" : "\n" + m.line2)).trim(); add(Ui.text(this, n.isEmpty() ? "Aucun nom" : n, 16, Draw.B5, Ui.WHITE), 4);
        LinearLayout q = Ui.row(this); q.addView(b("Écrire", v -> Ui.prompt(this, "Nom à l'écran", new String[]{"Nom", "Fonction"}, new String[]{m.line1, m.line2}, false, "Afficher", "Annuler", a -> Ctl.run("title", "l1", a[0], "l2", a[1], "on", true))), Ui.part(this, 0)); q.addView(sw("Masquer", "Afficher", m.showTitle, v -> Ctl.run("title", "on", !m.showTitle)), Ui.part(this, 6)); add(q, 8);
        add(label("Logo de la chaîne"), 20); add(sw("Masquer le logo", "Afficher le logo", m.showLogo, v -> { m.showLogo = !m.showLogo; App.changed(); key = ""; }), 8);
    }
    private void posters() {
        if (m.showPoster) { Button x = Ui.button(this, "Retirer l'affiche", Ui.YEL, Ui.INK, v -> Ctl.run("poster", "on", false)); add(x, 0); }
        add(Ui.choice(this, M.KINDS, m.posterKind, true, i -> Ctl.run("kind", "n", i)), 6);
        int n = tall ? 3 : 2; LinearLayout l = null;
        for (int i = 0; i < 6; i++) { int k = i; if (i % n == 0) { l = Ui.row(this); add(l, 8); } M x = m.copy(); x.showPoster = true; x.posterStyle = i; x.showTicker = false; boolean on = m.showPoster && m.posterStyle == i; LinearLayout c = Ui.col(this); int p = Ui.dp(this, 4); c.setPadding(p, p, p, p); c.setBackground(Ui.box(this, on ? Ui.YEL : Ui.DARK2, 12)); c.addView(new StageView(this, x, false, 1), -1, -2); TextView t = Ui.text(this, M.POSTERS[i], 16, Draw.C8, on ? Ui.INK : Ui.WHITE); t.setPadding(p, p, p, p); c.addView(t); c.setContentDescription("Affiche " + M.POSTERS[i]); c.setOnClickListener(v -> Ctl.run("poster", "n", k, "on", !(m.showPoster && m.posterStyle == k))); l.addView(c, Ui.part(this, i % n == 0 ? 0 : 6)); }
        boolean cd = m.countdownTo > System.currentTimeMillis(); add(label("Compte à rebours sur l'affiche"), 16); LinearLayout r = Ui.row(this); int[] mn = {5, 10, 15}; for (int i = 0; i < 3; i++) { int k = mn[i]; r.addView(b(k + " min", v -> Ctl.run("count", "n", k)), Ui.part(this, i == 0 ? 0 : 5)); } if (cd) r.addView(b("Arrêter", v -> Ctl.run("count", "n", 0)), Ui.part(this, 5)); add(r, 6);
    }
    private void spots() {
        if (!m.playing.isEmpty()) add(Ui.button(this, "Arrêter le spot", Ui.YEL, Ui.INK, v -> Ctl.run("stop")), 0);
        if (m.spots.isEmpty()) add(Ui.text(this, "Aucun spot. Ajoutez vos vidéos et images depuis l'accueil, rubrique Spots.", 16, Draw.B5, Ui.WHITE), 8);
        for (M.Spot s : m.spots) { boolean on = s.id.equals(m.playing); Button x = b((on ? "À l'antenne : " : "") + s.name, v -> Ctl.run("spot", "id", s.id)); if (on) Ui.paint(x, Ui.WHITE, Ui.INK, 10); x.setMinHeight(Ui.dp(this, 56)); add(x, 6); }
        if (m.spots.size() > 1) add(b("Tout passer à la suite", v -> Ctl.run("spot")), 14);
    }
}
