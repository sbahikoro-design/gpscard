package com.bsinaly.bslive;

import android.app.Activity;
import android.os.Bundle;
import android.view.WindowManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.LinearLayout;
import java.util.Map;

/** Écran du deuxième téléphone : trouve le studio puis ouvre la télécommande. */
public class RemoteActivity extends Activity {
    private LinearLayout in; private WebView web; private volatile boolean gone;
    @Override protected void onCreate(Bundle b) { super.onCreate(b); Ui.bars(this, Ui.BG, false); getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); in = Ui.col(this); in.setBackgroundColor(Ui.BG); int p = Ui.dp(this, 20); in.setPadding(p, p, p, p); android.widget.FrameLayout f = new android.widget.FrameLayout(this); f.setFitsSystemWindows(true); f.setBackgroundColor(Ui.BG); f.addView(in, -1, -1); setContentView(f); roles(); }
    private int role; private String code = "", name = "";
    private void roles() {
        base("Que fait ce téléphone ?"); String[] t = {"Filmer", "Commander", "Envoyer un fichier"}, d = {"Une caméra de plus pour le studio", "Changer de plan, score, textes, affiches", "Une vidéo ou une image à diffuser"};
        for (int i = 0; i < 3; i++) { int k = i; LinearLayout c = Ui.col(this); int p = Ui.dp(this, 18); c.setPadding(p, p, p, p); Ui.paint(c, i == 0 ? Ui.INK : Ui.WHITE, 0, 14); c.addView(Ui.text(this, t[i], 28, Draw.C8, i == 0 ? Ui.YEL : Ui.INK)); c.addView(Ui.text(this, d[i], 16, Draw.B5, i == 0 ? Ui.WHITE : Ui.SOFT), Ui.wide(this, 3)); c.setOnClickListener(v -> { role = k; search(); }); in.addView(c, Ui.wide(this, i == 0 ? 18 : 12)); }
    }
    /** Code du studio, et nom de la caméra ; retenus pour la prochaine fois. */
    private void ask(String ip) {
        android.content.SharedPreferences p = getSharedPreferences("rejoindre", 0); base("Code du studio"); in.addView(Ui.body(this, "Les 4 chiffres affichés sur le téléphone du studio, dans Équipe et caméras."), Ui.wide(this, 10));
        EditText e = Ui.field(this, "4 chiffres", p.getString("code", ""), false, null); e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER); e.setTypeface(Draw.C8); e.setTextSize(36); e.setGravity(android.view.Gravity.CENTER); in.addView(e, Ui.wide(this, 14)); EditText n = Ui.field(this, "Exemple : Côté public", p.getString("nom", ""), false, null); if (role == 0) in.addView(Ui.labeled(this, "Nom de cette caméra", n), Ui.wide(this, 14));
        android.widget.Button b = Ui.button(this, "Entrer", Ui.RED, Ui.WHITE, v -> { code = e.getText().toString().trim(); name = n.getText().toString().trim(); if (code.length() != 4) { App.toast("Le code a 4 chiffres"); return; } p.edit().putString("code", code).putString("nom", name).apply(); enter(ip); }); b.setTypeface(Draw.C8); b.setTextSize(24); b.setMinHeight(Ui.dp(this, 62)); in.addView(b, Ui.wide(this, 18));
    }
    private void enter(String ip) {
        new Thread(() -> { int r = 0; boolean tall = false; try { java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL("http://" + ip + ":" + Relay.PORT + "/etat").openConnection(); c.setConnectTimeout(4000); c.setReadTimeout(4000); c.setRequestProperty("X-Code", code); r = c.getResponseCode(); if (r == 200) try (java.util.Scanner s = new java.util.Scanner(c.getInputStream(), "UTF-8").useDelimiter("\\A")) { tall = new org.json.JSONObject(s.next()).optBoolean("tall"); } } catch (Exception x) { App.log("rejoindre", x); }
            int k = r; boolean v = tall; runOnUiThread(() -> { if (gone) return; if (k == 403) App.toast("Ce code ne correspond pas"); else if (k == 429) App.toast("Trop d'essais. Attendez deux minutes."); else if (k != 200) App.toast("Studio injoignable. Vérifiez le Wi-Fi."); else if (role == 0) startActivity(new android.content.Intent(this, CamActivity.class).putExtra("ip", ip).putExtra("code", code).putExtra("nom", name).putExtra("tall", v)); else open(ip); }); }).start();
    }
    private void base(String t) { in.removeAllViews(); LinearLayout h = Ui.row(this); android.widget.Button k = Ui.button(this, "‹  Retour", Ui.BG, Ui.INK, v -> finish()); k.setPadding(0, 0, 0, 0); h.addView(k); in.addView(h); in.addView(Ui.text(this, t, 36, Draw.C8, Ui.INK), Ui.wide(this, 6)); }
    private void search() {
        base("Recherche du studio…"); in.addView(Ui.body(this, "Les téléphones doivent être sur le même Wi-Fi, ou sur le partage de connexion du studio."), Ui.wide(this, 12));
        new Thread(() -> { Map<String, String> r = Relay.find(); runOnUiThread(() -> { if (!gone) found(r); }); }).start();
    }
    private void found(Map<String, String> r) {
        base(r.isEmpty() ? "Studio introuvable" : "Studio trouvé");
        for (Map.Entry<String, String> e : r.entrySet()) { android.widget.Button b = Ui.button(this, e.getValue(), Ui.RED, Ui.WHITE, v -> ask(e.getKey())); b.setTypeface(Draw.C8); b.setTextSize(24); b.setMinHeight(Ui.dp(this, 64)); in.addView(b, Ui.wide(this, 16)); }
        if (r.isEmpty()) in.addView(Ui.body(this, "Sur le téléphone du studio, choisissez « À plusieurs » dans Équipe et caméras. Les téléphones doivent être sur le même réseau. Vous pouvez aussi taper l'adresse affichée sous son code."), Ui.wide(this, 12));
        in.addView(Ui.button(this, "Chercher encore", Ui.INK, Ui.WHITE, v -> search()), Ui.wide(this, 16)); EditText a = Ui.field(this, "Exemple : 192.168.43.1", "", false, null); in.addView(Ui.labeled(this, "Adresse", a), Ui.wide(this, 24));
        in.addView(Ui.button(this, "Ouvrir cette adresse", Ui.WHITE, Ui.INK, v -> { String s = a.getText().toString().trim().replaceAll("^https?://|[:/].*$", ""); if (s.matches("\\d{1,3}(\\.\\d{1,3}){3}")) ask(s); else App.toast("Adresse incomplète"); }), Ui.wide(this, 8));
    }
    @android.annotation.SuppressLint("SetJavaScriptEnabled") private void open(String ip) {
        String home = "http://" + ip + ":" + Relay.PORT + "/"; web = new WebView(this); web.getSettings().setJavaScriptEnabled(true); web.getSettings().setAllowFileAccess(false);
        web.setWebChromeClient(new android.webkit.WebChromeClient() { @Override public boolean onShowFileChooser(WebView v, android.webkit.ValueCallback<android.net.Uri[]> cb, FileChooserParams fp) { if (file != null) file.onReceiveValue(null); file = cb; try { startActivityForResult(new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).addCategory(android.content.Intent.CATEGORY_OPENABLE).setType("*/*").putExtra(android.content.Intent.EXTRA_MIME_TYPES, new String[]{"video/*", "image/*"}), 9); } catch (RuntimeException e) { file = null; return false; } return true; } }); web.setWebViewClient(new WebViewClient() { @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest q) { return !q.getUrl().toString().startsWith(home); } });
        in.removeAllViews(); in.setPadding(0, 0, 0, 0); in.addView(web, -1, -1); web.loadUrl(home + (role == 2 ? "?envoi" : "") + "#" + code);
    }
    private android.webkit.ValueCallback<android.net.Uri[]> file;
    @Override protected void onActivityResult(int a, int r, android.content.Intent d) { if (a == 9 && file != null) { file.onReceiveValue(r == RESULT_OK && d != null && d.getData() != null ? new android.net.Uri[]{d.getData()} : null); file = null; } }
    @Override protected void onDestroy() { super.onDestroy(); gone = true; if (web != null) web.destroy(); }
}
