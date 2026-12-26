package com.bsinaly.bsiptvges;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Arrays;
import java.util.HashSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** L'administration BSIPTV (page Apps Script) dans une vraie appli. */
public class MainActivity extends Activity {
    /** Même fichier que BSIPTV : si l'administration change d'adresse, les deux applis suivent. */
    private static final String DIRECTORY = "https://raw.githubusercontent.com/sbahikoro-design/gpscard/bsiptv/serveur.txt";
    private static final String HOME = "https://script.google.com/macros/s/AKfycbwLsjrUasEm13fz5IX9YVvrTOxv229jDGh0bSrowbWQ05W09KCyqInFt7ZzaLL2tqwD7Q/exec";
    private static final long SESSION = 6 * 3600000L; // durée d'une connexion côté serveur
    private static final String TEST = "http://10.0.2.2:"; // l'ordinateur hôte, vu d'un téléphone virtuel

    private final Handler main = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private FrameLayout root;
    private WebView web;
    private LinearLayout cover;
    private ProgressBar spin;
    private TextView title, text, button;
    private boolean loading, failed, retried;
    private long lastBack;
    private ConnectivityManager.NetworkCallback net;

    /** Ajouté à la page : retour Android, liens externes, connexion gardée, fin du chargement. */
    private static final String SCRIPT = "(function(){if(window.__ges||!window.BSGES)return;window.__ges=1;var B=window.BSGES;"
            + "try{var s=B.session();if(s&&!sessionStorage.getItem('j'))sessionStorage.setItem('j',s);"
            + "var P=Storage.prototype,a=P.setItem,r=P.removeItem;"
            + "P.setItem=function(k,v){if(k==='j')B.keep(String(v));return a.call(this,k,v)};"
            + "P.removeItem=function(k){if(k==='j')B.keep('');return r.call(this,k)}}catch(e){}"
            + "var q=function(x){return document.querySelector(x)},vis=function(e){return !!e&&!e.hidden};"
            + "addEventListener('click',function(e){var l=e.target.closest&&e.target.closest('a[href]');if(l&&/^https?:/.test(l.href)){e.preventDefault();B.open(l.href)}},true);"
            + "addEventListener('message',function(e){if(e.data!=='bsges-retour'||!q('#app')||!q('#lf'))return;var d=q('dialog[open]'),c=q('[data-o=codes]');if(d)d.close();else if(vis(q('#app'))&&c&&!c.classList.contains('on'))c.click();else{B.back(false);return}B.back(true)});"
            + "var t=setInterval(function(){if(!q('#app')||!q('#lf'))return;"
            + "if(vis(q('#app'))||(vis(q('#log'))&&vis(q('#lf')))||(q('#le')&&q('#le').textContent)){clearInterval(t);B.ready()}},150)})();";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(null);
        prefs = getSharedPreferences("ges", MODE_PRIVATE);
        String test = getIntent().getStringExtra("essai");
        if (test != null && (test.isEmpty() || test.startsWith(TEST))) prefs.edit().putString("essai", test).apply();
        root = new FrameLayout(this);
        root.setBackgroundColor(getColor(R.color.bg));
        root.addView(cover = cover(), new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        start();
        net = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(Network n) {
                main.postDelayed(() -> { if (failed && !isFinishing()) start(); }, 1200);
            }
        };
        try {
            getSystemService(ConnectivityManager.class).registerNetworkCallback(
                    new NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(), net);
        } catch (RuntimeException e) {
            net = null;
        }
    }

    @Override
    protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        if (net != null) getSystemService(ConnectivityManager.class).unregisterNetworkCallback(net);
        dropWeb();
        super.onDestroy();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (web != null) CookieManager.getInstance().flush();
    }

    // ---------- Écran d'attente et de panne ----------

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private TextView label(int sp, int color, String font) {
        TextView t = new TextView(this);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        t.setTypeface(Typeface.createFromAsset(getAssets(), font));
        return t;
    }

    private LinearLayout cover() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER);
        l.setPadding(dp(28), dp(20), dp(28), dp(20));
        l.setBackgroundColor(getColor(R.color.bg));
        l.setClickable(true);
        ImageView i = new ImageView(this);
        i.setImageResource(R.drawable.logo);
        l.addView(i, new LinearLayout.LayoutParams(dp(112), dp(112)));
        title = label(26, 0xFFF4F6FB, "bold.ttf");
        title.setPadding(0, dp(18), 0, 0);
        l.addView(title);
        text = label(16, 0xFF9DA9C3, "medium.ttf");
        text.setLineSpacing(0, 1.25f);
        text.setPadding(0, dp(6), 0, dp(20));
        text.setMaxWidth(dp(420));
        l.addView(text);
        spin = new ProgressBar(this);
        l.addView(spin, new LinearLayout.LayoutParams(dp(40), dp(40)));
        button = label(16, 0xFF1A0E00, "bold.ttf");
        button.setBackgroundResource(R.drawable.bouton);
        button.setFocusable(true);
        button.setClickable(true);
        l.addView(button, new LinearLayout.LayoutParams(dp(220), dp(52)));
        return l;
    }

    private void waiting() {
        title.setText(R.string.app_name);
        text.setText("Ouverture de l'administration…");
        spin.setVisibility(View.VISIBLE);
        button.setVisibility(View.GONE);
        cover.animate().cancel();
        cover.setAlpha(1);
        cover.setVisibility(View.VISIBLE);
        cover.bringToFront();
    }

    private void stop(String t, String s, String b, Runnable r) {
        failed = true;
        loading = false;
        main.removeCallbacks(late);
        waiting();
        title.setText(t);
        text.setText(s);
        spin.setVisibility(View.GONE);
        button.setText(b);
        button.setVisibility(View.VISIBLE);
        button.setOnClickListener(v -> r.run());
        button.requestFocus();
    }

    private void reveal() {
        if (failed || !loading) return;
        loading = retried = false;
        main.removeCallbacks(late);
        cover.animate().alpha(0).setDuration(220).withEndAction(() -> cover.setVisibility(View.GONE)).start();
        if (web != null) web.requestFocus();
    }

    /** La page n'est pas apparue (Google renvoie parfois une page d'erreur) : un nouvel essai tout seul, puis un message clair. */
    private final Runnable late = () -> {
        if (!loading || failed) return;
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            reveal();
        } else if (!retried) {
            retried = true;
            loading = false;
            start();
        } else {
            retried = false;
            dropWeb();
            stop("Google ne répond pas", "La page d'administration n'arrive pas à s'ouvrir. Attends un instant, puis réessaie.", "Réessayer", this::start);
        }
    };

    // ---------- Adresse ----------

    private void start() {
        if (loading) return;
        failed = false;
        loading = true;
        waiting();
        new Thread(() -> {
            String a = prefs.getString("essai", "");
            if (a.isEmpty()) {
                a = prefs.getString("adresse", HOME);
                try {
                    HttpURLConnection c = (HttpURLConnection) new URL(DIRECTORY).openConnection();
                    c.setConnectTimeout(4000);
                    c.setReadTimeout(4000);
                    c.setUseCaches(false);
                    if (c.getResponseCode() == 200) try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"))) {
                        for (String l; (l = r.readLine()) != null; ) if (l.trim().startsWith("https://script.google.com/")) {
                            a = l.trim();
                            prefs.edit().putString("adresse", a).apply();
                            break;
                        }
                    }
                    c.disconnect();
                } catch (Exception ignored) {
                }
            }
            final String go = a;
            main.post(() -> { if (!isFinishing() && !isDestroyed()) load(go); });
        }, "adresse").start();
    }

    private void load(String address) {
        dropWeb();
        try {
            web = web(address.startsWith(TEST));
        } catch (RuntimeException e) { // composant WebView absent ou en cours de mise à jour
            stop("Composant manquant", "Installe ou mets à jour « Android System WebView », puis réessaie.", "Réessayer", this::start);
            return;
        }
        Matcher m = Pattern.compile("Chrome/(\\d+)").matcher(web.getSettings().getUserAgentString());
        if (m.find() && Integer.parseInt(m.group(1)) < 80) {
            dropWeb();
            stop("Mise à jour nécessaire", "Mets à jour « Android System WebView » et Chrome dans le Play Store, puis rouvre l'appli.", "Ouvrir le Play Store",
                    () -> external("https://play.google.com/store/apps/details?id=com.google.android.webview"));
            return;
        }
        root.addView(web, 0, new FrameLayout.LayoutParams(-1, -1));
        main.removeCallbacks(late);
        main.postDelayed(late, 60000); // connexion lente : on patiente
        web.loadUrl(address);
    }

    private void dropWeb() {
        if (web == null) return;
        root.removeView(web);
        web.destroy();
        web = null;
    }

    // ---------- Page ----------

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    private WebView web(boolean test) {
        WebView w = new WebView(this);
        w.setBackgroundColor(getColor(R.color.bg));
        w.setOverScrollMode(View.OVER_SCROLL_NEVER);
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(w, true); // la page vit dans un cadre googleusercontent
        w.addJavascriptInterface(new Bridge(), "BSGES");
        if (test) WebView.setWebContentsDebuggingEnabled(true); // banc d'essai seulement
        final boolean script = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT);
        if (script) WebViewCompat.addDocumentStartJavaScript(w, SCRIPT, new HashSet<>(Arrays.asList(
                test ? new String[]{TEST + "8080", TEST + "8081"} : new String[]{"https://*.googleusercontent.com"})));
        w.setWebChromeClient(new WebChromeClient());
        w.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                String h = u.getHost() == null ? "" : u.getHost(), c = u.getScheme();
                if (h.equals("script.google.com") || h.endsWith(".googleusercontent.com") || h.equals("accounts.google.com") || h.equals("10.0.2.2")
                        || "about".equals(c) || "blob".equals(c) || "data".equals(c)) return false;
                external(u.toString());
                return true;
            }

            /** La police est dans l'appli : plus rapide, et rien ne dépend des Services Google Play (Android ferme l'appli quand ils redémarrent). */
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                String h = r.getUrl().getHost(), f = r.getUrl().getLastPathSegment();
                try {
                    if ("fonts.googleapis.com".equals(h)) return local("text/css", new java.io.ByteArrayInputStream((
                            "@font-face{font-family:Figtree;font-weight:300 500;src:url(https://fonts.gstatic.com/bsges/medium.ttf)}"
                            + "@font-face{font-family:Figtree;font-weight:600 900;src:url(https://fonts.gstatic.com/bsges/bold.ttf)}").getBytes("UTF-8")));
                    if ("fonts.gstatic.com".equals(h) && ("medium.ttf".equals(f) || "bold.ttf".equals(f))) return local("font/ttf", getAssets().open(f));
                } catch (java.io.IOException ignored) {
                }
                return null;
            }

            private WebResourceResponse local(String type, java.io.InputStream in) {
                java.util.HashMap<String, String> head = new java.util.HashMap<>();
                head.put("Access-Control-Allow-Origin", "*");
                head.put("Cache-Control", "max-age=31536000");
                return new WebResourceResponse(type, "UTF-8", 200, "OK", head, in);
            }

            @Override
            public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
                if (r.isForMainFrame()) stop("Pas de connexion", "L'administration a besoin d'Internet. Elle se rouvrira seule dès que la connexion revient.", "Réessayer", MainActivity.this::start);
            }

            @Override
            public void onReceivedHttpError(WebView v, WebResourceRequest r, WebResourceResponse e) {
                if (r.isForMainFrame()) stop("Administration introuvable", "Google ne répond pas à cette adresse. Vérifie que le déploiement est toujours actif, puis réessaie.", "Réessayer", MainActivity.this::start);
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                if (!loading || failed || v != web) return;
                main.removeCallbacks(late);
                main.postDelayed(late, script ? 20000 : 2500);
            }

            @Override
            public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
                if (v == web) {
                    dropWeb();
                    loading = false;
                    start();
                }
                return true;
            }
        });
        return w;
    }

    private void external(String url) {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return;
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (ActivityNotFoundException e) {
            getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("lien", url));
            Toast.makeText(this, "Aucune appli pour ouvrir ce lien. Il est copié.", Toast.LENGTH_LONG).show();
        }
    }

    private final class Bridge {
        @JavascriptInterface
        public String session() {
            return System.currentTimeMillis() < prefs.getLong("fin", 0) ? prefs.getString("session", "") : "";
        }

        @JavascriptInterface
        public void keep(String s) {
            prefs.edit().putString("session", s).putLong("fin", s.isEmpty() ? 0 : System.currentTimeMillis() + SESSION).apply();
        }

        @JavascriptInterface
        public void ready() { main.post(MainActivity.this::reveal); }

        @JavascriptInterface
        public void back(boolean done) {
            main.post(() -> {
                main.removeCallbacks(quit);
                if (!done) quit.run();
            });
        }

        @JavascriptInterface
        public void open(String url) { main.post(() -> external(url)); }
    }

    /** Retour : la page ferme sa fiche ou revient aux codes ; sinon, deux appuis quittent. */
    @Override
    public void onBackPressed() {
        main.removeCallbacks(quit);
        if (web == null || cover.getVisibility() == View.VISIBLE) {
            quit.run();
            return;
        }
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            // Moteur web ancien : la touche Échap ferme la fiche ouverte
            web.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ESCAPE));
            web.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ESCAPE));
            quit.run();
            return;
        }
        main.postDelayed(quit, 700); // si la page ne répond pas
        // La page est dans plusieurs cadres emboîtés : le message les parcourt tous
        web.evaluateJavascript("(function f(w){try{w.postMessage('bsges-retour','*')}catch(e){}for(var i=0;i<w.length;i++)f(w[i])})(window)", null);
    }

    private final Runnable quit = () -> {
        long now = SystemClock.elapsedRealtime();
        if (now - lastBack < 2500) {
            finish();
            return;
        }
        lastBack = now;
        Toast.makeText(this, "Appuie encore pour quitter", Toast.LENGTH_SHORT).show();
    };
}
