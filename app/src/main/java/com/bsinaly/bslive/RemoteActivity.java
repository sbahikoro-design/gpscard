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
    @Override protected void onCreate(Bundle b) { super.onCreate(b); Ui.bars(this, Ui.BG, false); getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); in = Ui.col(this); in.setBackgroundColor(Ui.BG); int p = Ui.dp(this, 20); in.setPadding(p, p, p, p); android.widget.FrameLayout f = new android.widget.FrameLayout(this); f.setFitsSystemWindows(true); f.setBackgroundColor(Ui.BG); f.addView(in, -1, -1); setContentView(f); search(); }
    private void base(String t) { in.removeAllViews(); LinearLayout h = Ui.row(this); android.widget.Button k = Ui.button(this, "‹  Retour", Ui.BG, Ui.INK, v -> finish()); k.setPadding(0, 0, 0, 0); h.addView(k); in.addView(h); in.addView(Ui.text(this, t, 36, Draw.C8, Ui.INK), Ui.wide(this, 6)); }
    private void search() {
        base("Recherche du studio…"); in.addView(Ui.body(this, "Les deux téléphones doivent être sur le même Wi-Fi ou sur le partage de connexion de celui qui filme."), Ui.wide(this, 12));
        new Thread(() -> { Map<String, String> r = Relay.find(); runOnUiThread(() -> { if (!gone) found(r); }); }).start();
    }
    private void found(Map<String, String> r) {
        base(r.isEmpty() ? "Studio introuvable" : "Studio trouvé");
        for (Map.Entry<String, String> e : r.entrySet()) { android.widget.Button b = Ui.button(this, e.getValue(), Ui.RED, Ui.WHITE, v -> open(e.getKey())); b.setTypeface(Draw.C8); b.setTextSize(24); b.setMinHeight(Ui.dp(this, 64)); in.addView(b, Ui.wide(this, 16)); }
        if (r.isEmpty()) in.addView(Ui.body(this, "Vérifiez que « On est deux » est choisi sur le téléphone qui filme, et que les deux téléphones sont sur le même réseau. Vous pouvez aussi taper l'adresse affichée sous son code."), Ui.wide(this, 12));
        in.addView(Ui.button(this, "Chercher encore", Ui.INK, Ui.WHITE, v -> search()), Ui.wide(this, 16)); EditText a = Ui.field(this, "Exemple : 192.168.43.1", "", false, null); in.addView(Ui.labeled(this, "Adresse", a), Ui.wide(this, 24));
        in.addView(Ui.button(this, "Ouvrir cette adresse", Ui.WHITE, Ui.INK, v -> { String s = a.getText().toString().trim().replaceAll("^https?://|[:/].*$", ""); if (s.matches("\\d{1,3}(\\.\\d{1,3}){3}")) open(s); else App.toast("Adresse incomplète"); }), Ui.wide(this, 8));
    }
    @android.annotation.SuppressLint("SetJavaScriptEnabled") private void open(String ip) {
        String home = "http://" + ip + ":" + Relay.PORT + "/"; web = new WebView(this); web.getSettings().setJavaScriptEnabled(true); web.getSettings().setAllowFileAccess(false);
        web.setWebChromeClient(new android.webkit.WebChromeClient()); web.setWebViewClient(new WebViewClient() { @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest q) { return !q.getUrl().toString().startsWith(home); } });
        in.removeAllViews(); in.setPadding(0, 0, 0, 0); in.addView(web, -1, -1); web.loadUrl(home);
    }
    @Override protected void onDestroy() { super.onDestroy(); gone = true; if (web != null) web.destroy(); }
}
