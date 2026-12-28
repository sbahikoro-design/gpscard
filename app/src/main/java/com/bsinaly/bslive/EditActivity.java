package com.bsinaly.bslive;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.UUID;

/** Une page de préparation à la fois : chaîne, match, style, textes, spots, diffusion, équipe. */
public class EditActivity extends Activity {
    private static final String[] TITLES = {"Logo et nom", "Le match", "Score et affiches", "Bandeau et textes", "Spots", "Où diffuser", "Équipe et caméras"};
    private LinearLayout in; private int sec; private int pick; private final M m = App.m;
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b); Ui.bars(this, Ui.BG, false); sec = getIntent().getIntExtra("s", 0); if (b != null) pick = b.getInt("pick");
        ScrollView s = new ScrollView(this); s.setBackgroundColor(Ui.BG); s.setFitsSystemWindows(true); in = Ui.col(this); int p = Ui.dp(this, 18); in.setPadding(p, Ui.dp(this, 6), p, Ui.dp(this, 40)); in.setFocusableInTouchMode(true); s.addView(in); setContentView(s); build();
    }
    @Override protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); b.putInt("pick", pick); }
    private void add(View v, int top) { in.addView(v, Ui.wide(this, top)); }
    private void build() {
        in.removeAllViews(); LinearLayout h = Ui.row(this); Button back = Ui.button(this, "‹  Retour", Ui.BG, Ui.INK, v -> finish()); back.setPadding(0, 0, Ui.dp(this, 16), 0); h.addView(back); in.addView(h);
        boolean mt = m.match(); String ti = sec == 1 && !mt ? (m.mode == M.EVENT ? "L'événement" : "Mon émission") : sec == 2 && !mt ? "Affiches" : TITLES[sec]; add(Ui.text(this, ti, 36, Draw.C8, Ui.INK), 4);
        switch (sec) { case 0: chaine(); break; case 1: if (mt) match(); else show(); break; case 2: style(); break; case 3: textes(); break; case 4: spots(); break; case 5: diffuser(); break; default: equipe(); }
    }
    private void picture(String path, String empty, int code, Runnable del) {
        LinearLayout r = Ui.row(this); ImageView v = new ImageView(this); v.setScaleType(ImageView.ScaleType.FIT_CENTER); int s = Ui.dp(this, 96), q = Ui.dp(this, 8); v.setPadding(q, q, q, q); v.setContentDescription(empty);
        android.graphics.drawable.GradientDrawable g = Ui.box(this, path.isEmpty() ? 0 : Ui.WHITE, 12); g.setStroke(Ui.dp(this, 2), Ui.LINE, path.isEmpty() ? Ui.dp(this, 7) : 0, Ui.dp(this, 5)); v.setBackground(g); if (!path.isEmpty()) v.setImageBitmap(App.pic(path)); v.setOnClickListener(x -> choose(code, "image/*")); r.addView(v, s, s);
        LinearLayout c = Ui.col(this); c.addView(Ui.button(this, path.isEmpty() ? empty : "Changer l'image", Ui.INK, Ui.WHITE, x -> choose(code, "image/*")), Ui.lp(-1, -2, 0)); if (!path.isEmpty()) c.addView(Ui.button(this, "Retirer", Ui.BG, Ui.SOFT, x -> { del.run(); App.changed(); build(); }), Ui.lp(-1, -2, 0)); r.addView(c, Ui.part(this, 14)); add(r, 10);
    }
    private void choose(int code, String type) {
        pick = code; Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try { startActivityForResult(i, 1); } catch (RuntimeException e) { App.toast("Aucune application pour choisir un fichier"); }
    }
    @Override protected void onActivityResult(int rq, int rs, Intent d) {
        if (rs != RESULT_OK || d == null || d.getData() == null) return; Uri u = d.getData(); int k = pick;
        if (k == 10) { // spot vidéo : lu depuis son emplacement, sans copie
            try { getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (SecurityException e) { App.log("droit", e); }
            M.Spot s = new M.Spot(); s.id = UUID.randomUUID().toString(); s.video = true; s.uri = u.toString(); s.name = name(u); m.spots.add(s); App.changed(); build(); return;
        }
        App.toast("Chargement de l'image…");
        new Thread(() -> {
            String f = App.importImage(u, k == 11 ? 1920 : 640);
            runOnUiThread(() -> {
                if (f == null) { App.toast("Cette image ne s'ouvre pas. Essayez un fichier PNG ou JPG."); return; }
                if (k == 0) { App.drop(m.logo); m.logo = f; } else if (k == 1 || k == 2) { App.drop(m.t[k - 1].logo); m.t[k - 1].logo = f; }
                else { M.Spot s = new M.Spot(); s.id = UUID.randomUUID().toString(); s.uri = f; s.name = name(u); m.spots.add(s); }
                App.changed(); if (!isDestroyed()) build();
            });
        }).start();
    }
    private String name(Uri u) {
        String n = null; try (android.database.Cursor c = getContentResolver().query(u, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) { if (c != null && c.moveToFirst()) n = c.getString(0); } catch (RuntimeException ignored) { }
        if (n == null) return "Spot " + (m.spots.size() + 1); int i = n.lastIndexOf('.'); return i > 0 ? n.substring(0, i) : n;
    }

    private void chaine() {
        picture(m.logo, "Charger mon logo (PNG)", 0, () -> { App.drop(m.logo); m.logo = ""; });
        add(Ui.body(this, "Un PNG à fond transparent donne le meilleur résultat."), 8);
        add(Ui.labeled(this, "Nom de la chaîne ou de la page", Ui.field(this, "Exemple : Odienné Sport TV", m.channel, false, s -> { m.channel = s; App.changed(); })), 18);
        add(new StageView(this, null, Store.portrait, 1), 18);
        add(Ui.labeled(this, "Place du logo", Ui.choice(this, new String[]{"Haut gauche", "Haut droite", "Bas gauche", "Bas droite"}, m.logoCorner, false, i -> { m.logoCorner = i; App.changed(); })), 18);
        SeekBar sb = new SeekBar(this); sb.setMax(120); sb.setProgress(m.logoSize - 60); sb.setMinimumHeight(Ui.dp(this, 48)); sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() { public void onProgressChanged(SeekBar s, int v, boolean f) { m.logoSize = 60 + v; App.changed(); } public void onStartTrackingTouch(SeekBar s) { } public void onStopTrackingTouch(SeekBar s) { } });
        add(Ui.labeled(this, "Taille du logo", sb), 18);
        add(Ui.toggle(this, "Montrer le logo et le nom", m.showLogo, b -> { m.showLogo = b; App.changed(); }), 8); add(Ui.toggle(this, "Montrer le nom de la chaîne", m.showName, b -> { m.showName = b; App.changed(); }), 0); add(Ui.toggle(this, "Montrer « EN DIRECT »", m.showBadge, b -> { m.showBadge = b; App.changed(); }), 0);
        add(Ui.labeled(this, "Couleur de la chaîne", Ui.colors(this, m.accent, c -> { m.accent = c; App.changed(); })), 14);
    }
    private void show() {
        boolean ev = m.mode == M.EVENT;
        add(Ui.labeled(this, ev ? "Nom de l'événement" : "Titre de l'émission", Ui.field(this, ev ? "Exemple : Mariage de Awa et Moussa" : "Exemple : Le grand débat", m.topic, false, s -> { m.topic = s; App.changed(); })), 14);
        add(Ui.labeled(this, ev ? "Une phrase de présentation" : "Sujet du jour", Ui.field(this, "Facultatif", m.theme, false, s -> { m.theme = s; App.changed(); })), 12);
        add(Ui.head(this, "Personnes à présenter"), 26); add(Ui.body(this, "Pendant le direct, touchez un nom : il s'affiche 8 secondes puis se retire tout seul."), 6);
        for (M.Person x : m.people) { LinearLayout l = Ui.row(this); int p = Ui.dp(this, 14); l.setPadding(p, Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 8)); l.setBackground(Ui.box(this, Ui.WHITE, 12)); LinearLayout c = Ui.col(this); c.addView(Ui.text(this, x.name, 18, Draw.B7, Ui.INK)); if (!x.role.isEmpty()) c.addView(Ui.text(this, x.role, 15, Draw.B5, Ui.SOFT)); l.addView(c, Ui.lp(0, -2, 1));
            l.addView(Ui.button(this, "Modifier", Ui.WHITE, Ui.INK, v -> Ui.prompt(this, "Modifier", new String[]{"Nom", "Fonction"}, new String[]{x.name, x.role}, false, "Garder", "Annuler", a -> { if (!a[0].isEmpty()) { x.name = a[0]; x.role = a[1]; App.changed(); build(); } }))); l.addView(Ui.button(this, "Retirer", Ui.WHITE, 0xFFB01A08, v -> { m.people.remove(x); App.changed(); build(); })); add(l, 8); }
        add(Ui.button(this, "Ajouter une personne", Ui.INK, Ui.WHITE, v -> Ui.prompt(this, "Ajouter une personne", new String[]{"Nom", "Fonction"}, new String[]{"", ""}, false, "Ajouter", "Annuler", a -> { if (!a[0].isEmpty()) { m.people.add(new M.Person(a[0], a[1])); App.changed(); build(); } })), 10);
        add(Ui.head(this, "Rendez-vous"), 26); add(Ui.labeled(this, "Date et heure", Ui.field(this, "Exemple : Dimanche 20h00", m.when, false, s -> { m.when = s; App.changed(); })), 8); add(Ui.labeled(this, "Lieu", Ui.field(this, "Facultatif", m.venue, false, s -> { m.venue = s; App.changed(); })), 12);
    }
    private void match() {
        add(Ui.labeled(this, "Compétition", Ui.field(this, "Exemple : Tournoi de l'amitié, finale", m.comp, false, s -> { m.comp = s; App.changed(); })), 12);
        for (int i = 0; i < 2; i++) {
            M.Team t = m.t[i]; add(Ui.head(this, i == 0 ? "Première équipe" : "Deuxième équipe"), 28);
            LinearLayout r = Ui.row(this); r.addView(Ui.labeled(this, "Nom", Ui.field(this, "Nom complet", t.name, false, s -> { t.name = s; App.changed(); })), Ui.lp(0, -2, 2.4f));
            EditText a = Ui.field(this, "ABC", t.abbr, false, s -> { t.abbr = s.toUpperCase(); App.changed(); }); a.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS); a.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(4)}); r.addView(Ui.labeled(this, "Sigle", a), Ui.part(this, 10)); add(r, 8);
            picture(t.logo, "Charger son logo", i + 1, () -> { App.drop(t.logo); t.logo = ""; });
            add(Ui.labeled(this, "Couleur du maillot", Ui.colors(this, t.color, c -> { t.color = c; App.changed(); })), 12);
        }
        add(Ui.head(this, "Rendez-vous"), 28);
        add(Ui.labeled(this, "Date et heure", Ui.field(this, "Exemple : Dimanche 16h00", m.when, false, s -> { m.when = s; App.changed(); })), 8);
        add(Ui.labeled(this, "Lieu", Ui.field(this, "Exemple : Stade municipal", m.venue, false, s -> { m.venue = s; App.changed(); })), 12);
        EditText d = Ui.field(this, "45", "" + m.half, false, s -> { try { m.half = Math.max(1, Math.min(90, Integer.parseInt(s))); App.changed(); } catch (NumberFormatException ignored) { } }); d.setInputType(InputType.TYPE_CLASS_NUMBER);
        add(Ui.labeled(this, "Durée d'une mi-temps, en minutes", d), 12);
        add(Ui.button(this, "Remettre le score et le chrono à zéro", Ui.WHITE, 0xFFB01A08, v -> Ui.ask(this, "Nouveau match", "Le score, les buteurs et le chrono repartent de zéro.", "Remettre à zéro", () -> { m.resetMatch(); App.changed(); App.toast("Prêt pour un nouveau match"); })), 28);
    }
    private M sample() { // les vignettes montrent un score, même avant le match
        M x = m.copy(); x.showTicker = false; x.showTitle = false; if (x.period == 0) { x.period = 3; x.clockBase = 4032000; x.clockStart = 0; x.t[0].score = 2; x.t[1].score = 1; } return x;
    }
    private void style() {
        if (m.match()) { add(Ui.head(this, "Tableau de score"), 16); View[] cards = new View[4];
        for (int r = 0; r < 2; r++) { LinearLayout l = Ui.row(this); for (int i = 0; i < 2; i++) { int k = r * 2 + i; M x = sample(); x.scoreStyle = k; x.showPoster = false; x.showScore = true; x.showLogo = false; cards[k] = thumb(x, false, M.SCORES[k], k == m.scoreStyle, () -> { m.scoreStyle = k; App.changed(); for (int j = 0; j < 4; j++) mark(cards[j], j == k); }); l.addView(cards[k], Ui.part(this, i * 10)); } add(l, 10); }
        }
        add(Ui.head(this, "Choisissez un modèle"), 22); LinearLayout box = Ui.col(this); View[] ps = new View[6];
        Runnable fill = () -> { box.removeAllViews(); int n = Store.portrait ? 3 : 2; for (int r = 0; r < 6 / n; r++) { LinearLayout l = Ui.row(this); for (int i = 0; i < n; i++) { int k = r * n + i; M x = sample(); x.showPoster = true; x.posterStyle = k; ps[k] = thumb(x, Store.portrait, m.posters()[k], k == m.posterStyle, () -> { m.posterStyle = k; App.changed(); for (int j = 0; j < 6; j++) mark(ps[j], j == k); }); l.addView(ps[k], Ui.part(this, i == 0 ? 0 : 10)); } box.addView(l, Ui.wide(this, 10)); } };
        add(Ui.choice(this, m.kinds(), m.posterKind, false, i -> { m.posterKind = i; App.changed(); fill.run(); }), 10); fill.run(); add(box, 2);
    }
    private View thumb(M x, boolean tall, String name, boolean on, Runnable tap) {
        LinearLayout c = Ui.col(this); int p = Ui.dp(this, 5); c.setPadding(p, p, p, p); c.addView(new StageView(this, x, tall, 1), -1, -2); TextView t = Ui.text(this, name, 18, Draw.C8, Ui.INK); t.setPadding(Ui.dp(this, 4), Ui.dp(this, 7), 0, Ui.dp(this, 4)); c.addView(t); mark(c, on); c.setOnClickListener(v -> tap.run()); return c;
    }
    private void mark(View v, boolean on) { android.graphics.drawable.GradientDrawable g = Ui.box(this, Ui.WHITE, 13); g.setStroke(Ui.dp(this, on ? 4 : 1), on ? Ui.RED : Ui.LINE); v.setBackground(g); v.setSelected(on); }
    private void textes() {
        add(new StageView(this, null, false, 1), 12); add(Ui.head(this, "Bandeau défilant"), 22);
        add(Ui.field(this, "Écrivez votre message. Une ligne par information.", m.ticker, true, s -> { m.ticker = s; App.changed(); }), 8);
        add(Ui.labeled(this, "Étiquette à gauche", Ui.field(this, "INFO", m.tickerLabel, false, s -> { m.tickerLabel = s; App.changed(); })), 12);
        add(Ui.labeled(this, "Vitesse", Ui.choice(this, new String[]{"Lente", "Normale", "Rapide"}, m.tickerSpeed, false, i -> { m.tickerSpeed = i; App.changed(); })), 12);
        add(Ui.toggle(this, "Afficher le bandeau", m.showTicker, b -> { m.showTicker = b; App.changed(); }), 8);
        add(Ui.head(this, "Nom à l'écran"), 24); add(Ui.body(this, "Pour présenter une personne : son nom, puis sa fonction."), 6);
        add(Ui.field(this, "Nom", m.line1, false, s -> { m.line1 = s; App.changed(); }), 10); add(Ui.field(this, "Fonction", m.line2, false, s -> { m.line2 = s; App.changed(); }), 8);
        add(Ui.toggle(this, "Afficher le nom", m.showTitle, b -> { m.showTitle = b; App.changed(); }), 8);
    }
    private void spots() {
        add(Ui.body(this, "Pendant un spot vidéo, son propre son remplace votre micro. La caméra revient toute seule à la fin."), 8);
        LinearLayout r = Ui.row(this); r.addView(Ui.button(this, "Ajouter une vidéo", Ui.INK, Ui.WHITE, v -> choose(10, "video/*")), Ui.part(this, 0)); r.addView(Ui.button(this, "Ajouter une image", Ui.INK, Ui.WHITE, v -> choose(11, "image/*")), Ui.part(this, 10)); add(r, 16);
        if (m.spots.isEmpty()) add(Ui.body(this, "Aucun spot pour l'instant."), 24);
        for (M.Spot s : m.spots) {
            LinearLayout c = Ui.col(this); int p = Ui.dp(this, 14); c.setPadding(p, p, p, p); c.setBackground(Ui.box(this, Ui.WHITE, 12));
            c.addView(Ui.field(this, "Nom du spot", s.name, false, t -> { s.name = t.isEmpty() ? "Spot" : t; App.changed(); })); LinearLayout l = Ui.row(this); TextView k = Ui.body(this, s.video ? "Vidéo" : "Image, " + s.seconds + " s"); l.addView(k, Ui.lp(0, -2, 1));
            if (!s.video) { l.addView(Ui.button(this, "− 5 s", Ui.BG, Ui.INK, v -> { s.seconds = Math.max(5, s.seconds - 5); k.setText("Image, " + s.seconds + " s"); App.changed(); })); LinearLayout.LayoutParams q = Ui.lp(-2, -2, 0); q.leftMargin = q.rightMargin = Ui.dp(this, 6); l.addView(Ui.button(this, "+ 5 s", Ui.BG, Ui.INK, v -> { s.seconds = Math.min(120, s.seconds + 5); k.setText("Image, " + s.seconds + " s"); App.changed(); }), q); }
            l.addView(Ui.button(this, "Retirer", Ui.WHITE, 0xFFB01A08, v -> { if (s.id.equals(m.playing) && Engine.I != null) Engine.I.stopSpot(); m.spots.remove(s); App.drop(s.uri); App.changed(); build(); })); c.addView(l, Ui.wide(this, 8)); add(c, 12);
        }
    }
    private void diffuser() {
        add(Ui.choice(this, Store.DEST, Store.dest, false, i -> { Store.dest = i; App.changed(); build(); }), 12); int d = Store.dest;
        String how = d == 0 ? "1. Ouvrez Meta Live Producer avec le bouton ci-dessous et choisissez votre page.\n2. Prenez « Logiciel de streaming ».\n3. Copiez la clé de stream, revenez ici et touchez « Coller ».\n4. Démarrez le direct dans BS LIVE, puis validez la mise en ligne sur Facebook.\n\nActivez la clé permanente si Facebook la propose : vous ne la collerez qu'une fois. Il faut une page ou un profil professionnel d'au moins 100 abonnés et un compte de plus de 60 jours."
            : d == 1 ? "TikTok ne donne une clé qu'à certains comptes. Si le vôtre y a droit, copiez l'adresse du serveur et la clé depuis TikTok, puis collez-les ici. Sinon, le direct TikTok ne peut pas passer par BS LIVE."
            : d == 2 ? "Dans YouTube Studio, choisissez « Créer », puis « Passer au direct », onglet « Stream ». Copiez la clé de flux, puis revenez ici."
            : "Collez l'adresse RTMP ou RTMPS et la clé données par votre service.";
        add(Ui.body(this, how), 14);
        if (d == 0 || d == 2) add(Ui.button(this, d == 0 ? "Ouvrir Meta Live Producer" : "Ouvrir YouTube Studio", Ui.INK, Ui.WHITE, v -> { try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(d == 0 ? "https://www.facebook.com/live/producer" : "https://studio.youtube.com"))); } catch (RuntimeException e) { App.toast("Aucun navigateur trouvé"); } }), 14);
        boolean has = !Store.endpoint().isEmpty(); add(Ui.button(this, has ? "Remplacer par la clé copiée" : "Coller la clé copiée", has ? Ui.WHITE : Ui.RED, has ? Ui.INK : Ui.WHITE, v -> {
            android.content.ClipData cd = getSystemService(android.content.ClipboardManager.class).getPrimaryClip(); String t = cd == null || cd.getItemCount() == 0 ? "" : String.valueOf(cd.getItemAt(0).coerceToText(this));
            if (Store.paste(t)) { App.changed(); App.toast(Store.endpoint().isEmpty() ? "Clé gardée. Ajoutez l'adresse du serveur." : "Clé enregistrée, vous êtes prêt"); build(); } else App.toast("Aucune clé trouvée. Copiez d'abord la clé de stream.");
        }), 12);
        TextView ok = Ui.text(this, has ? "✓ Clé enregistrée sur ce téléphone" : "Aucune clé pour l'instant", 15, Draw.B7, has ? 0xFF1B7A3D : 0xFFB01A08); add(ok, 10);
        add(Ui.body(this, "Gardez cette clé secrète : elle permet de diffuser sur votre page."), 4);
        LinearLayout adv = Ui.col(this); EditText k = Ui.field(this, "Clé", Store.key[d], false, s -> { Store.key[d] = s; App.changed(); }); k.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD); k.setTypeface(Draw.B5); adv.addView(Ui.labeled(this, "Clé de diffusion", k));
        EditText u = Ui.field(this, "rtmps://…", Store.server[d], false, s -> { Store.server[d] = s; App.changed(); }); u.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI); adv.addView(Ui.labeled(this, "Adresse du serveur", u), Ui.wide(this, 12));
        boolean need = d == 1 || d == 3; adv.setVisibility(need ? View.VISIBLE : View.GONE); if (!need) { Button sh = Ui.button(this, "Saisir à la main", Ui.BG, Ui.INK, null); sh.setOnClickListener(v -> { adv.setVisibility(View.VISIBLE); sh.setVisibility(View.GONE); }); add(sh, 4); } add(adv, 12);
        add(Ui.head(this, "Image"), 26); add(Ui.choice(this, new String[]{"Horizontal", "Vertical"}, Store.portrait ? 1 : 0, false, i -> { Store.portrait = i == 1; App.changed(); }), 10);
        TextView q = Ui.body(this, Engine.QHINT[Store.quality]); add(Ui.labeled(this, "Qualité", Ui.choice(this, Engine.QUALITY, Store.quality, false, i -> { Store.quality = i; q.setText(Engine.QHINT[i]); App.changed(); })), 14); add(q, 8);
        add(Ui.toggle(this, "Enregistrer aussi la vidéo sur ce téléphone", Store.autoRecord, b -> { Store.autoRecord = b; App.changed(); }), 14);
    }
    private void equipe() {
        add(Ui.choice(this, new String[]{"Je suis seul", "À plusieurs"}, Store.duo ? 1 : 0, false, i -> { Store.duo = i == 1; if (Store.duo) Relay.start(); else Relay.stop(); App.changed(); build(); }), 12);
        if (!Store.duo) { add(Ui.body(this, "Vous filmez et vous commandez tout sur ce téléphone. Les boutons sont à côté de l'image."), 16); return; }
        add(Ui.body(this, "Ce téléphone est le studio. Les autres peuvent filmer sous un autre angle (3 au plus), commander l'habillage, ou envoyer une vidéo ou une image."), 16);
        pair(this, in);
        if (m.match()) add(Ui.toggle(this, "Confier aussi les plans, textes, affiches et spots", Store.duoAll, b -> { Store.duoAll = b; App.changed(); }), 16);
        add(Ui.button(this, "Changer le code", Ui.WHITE, Ui.INK, v -> { Store.newCode(); App.changed(); build(); }), 8);
    }
    /** Marche à suivre pour relier le deuxième téléphone, avec code et QR. */
    static void pair(Activity a, LinearLayout in) {
        Relay.start(); String ad = Relay.address(); LinearLayout c = Ui.col(a); int p = Ui.dp(a, 18); c.setPadding(p, p, p, p); c.setBackground(Ui.box(a, Ui.WHITE, 14)); c.setGravity(Gravity.CENTER_HORIZONTAL);
        if (ad.isEmpty()) { c.addView(Ui.body(a, "Activez d'abord le partage de connexion de ce téléphone, ou connectez les deux téléphones au même Wi-Fi. Puis revenez ici.")); c.addView(Ui.button(a, "Ouvrir les réglages", Ui.INK, Ui.WHITE, v -> { try { a.startActivity(new Intent(android.provider.Settings.ACTION_WIRELESS_SETTINGS)); } catch (RuntimeException e) { App.toast("Ouvrez les réglages du téléphone"); } }), Ui.wide(a, 12)); }
        else {
            ImageView q = new ImageView(a); q.setImageBitmap(qr(ad + "/#" + Store.code)); q.setContentDescription("QR code de liaison"); c.addView(q, Ui.dp(a, 190), Ui.dp(a, 190));
            TextView k = Ui.text(a, Store.code, 48, Draw.C8, Ui.INK); k.setLetterSpacing(.12f); c.addView(k, Ui.lp(-2, -2, 0)); TextView t = Ui.text(a, ad.substring(7), 15, Draw.B7, Ui.SOFT); t.setTextIsSelectable(true); c.addView(t);
            TextView h = Ui.body(a, "Mettez l'autre téléphone sur le même Wi-Fi, ou sur le partage de connexion de celui-ci. Pour filmer : ouvrir BS LIVE, toucher « Rejoindre », puis taper le code. Aucune licence n'est demandée. Pour commander ou envoyer un fichier : scanner ce QR code suffit, sans rien installer."); c.addView(h, Ui.wide(a, 12));
        }
        in.addView(c, Ui.wide(a, 16));
    }
    static android.graphics.Bitmap qr(String s) {
        try {
            com.google.zxing.common.BitMatrix x = new com.google.zxing.qrcode.QRCodeWriter().encode(s, com.google.zxing.BarcodeFormat.QR_CODE, 420, 420); int n = x.getWidth(); int[] px = new int[n * n];
            for (int i = 0; i < px.length; i++) px[i] = x.get(i % n, i / n) ? Ui.INK : Ui.WHITE; return android.graphics.Bitmap.createBitmap(px, n, n, android.graphics.Bitmap.Config.ARGB_8888);
        } catch (com.google.zxing.WriterException e) { return null; }
    }
}
