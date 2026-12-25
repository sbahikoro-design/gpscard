package com.bsinaly.bsiptv;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;

/** Écran de code : un pavé de chiffres, au doigt comme à la télécommande. */
final class GateView extends ScrollView {
    private static final int LEN = 10;
    private final MainActivity a;
    private final BsText shown, info;
    private final BsText go;
    private final ProgressBar spin;
    private View five;
    private String digits = "";
    private boolean sending = false, refused = false;

    GateView(MainActivity a) {
        super(a);
        this.a = a;
        setFillViewport(true);
        setBackgroundColor(a.getColor(R.color.bg));
        setClickable(true);
        boolean wide = Ui.wide(a);
        boolean small = !wide && a.getResources().getConfiguration().screenHeightDp < 700; // tout tient sans défiler
        LinearLayout root = box(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        int s = Ui.dp(a, wide ? 36 : 24);
        root.setPadding(s, Ui.dp(a, small ? 6 : 18), s, Ui.dp(a, small ? 6 : 18));
        addView(root, new LayoutParams(-1, -1));

        LinearLayout left = box(LinearLayout.VERTICAL);
        left.setGravity(wide ? Gravity.CENTER_VERTICAL : Gravity.CENTER_HORIZONTAL);
        ImageView logo = new ImageView(a);
        logo.setImageResource(R.drawable.ic_launcher);
        logo.setClipToOutline(true);
        ImageLoader.bg(logo, 0xFF111A2E, 0xFF111A2E, 20);
        int ls = Ui.dp(a, App.TV ? 110 : wide ? 72 : small ? 46 : 88);
        left.addView(logo, new LinearLayout.LayoutParams(ls, ls));
        BsText t = text(wide ? 28 : 26, R.color.text, true);
        t.setText("Entre ton code");
        t.setPadding(0, Ui.dp(a, small ? 6 : 16), 0, 0);
        t.setGravity(wide ? Gravity.START : Gravity.CENTER);
        left.addView(t, new LinearLayout.LayoutParams(-1, -2));
        info = text(15, R.color.text2, false);
        info.setGravity(wide ? Gravity.START : Gravity.CENTER);
        info.setLineSpacing(0, 1.25f);
        info.setPadding(0, Ui.dp(a, small ? 2 : 8), 0, Ui.dp(a, small ? 6 : 12));
        left.addView(info, new LinearLayout.LayoutParams(-1, -2));
        final LinearLayout links = box(LinearLayout.HORIZONTAL);
        links.addView(chip("Adresse du serveur", this::askServer));
        if (!App.TV) links.addView(chip("Coller", this::paste));

        LinearLayout right = box(LinearLayout.VERTICAL);
        right.setGravity(Gravity.CENTER_HORIZONTAL);
        shown = text(30, R.color.text, true);
        shown.setGravity(Gravity.CENTER);
        shown.setLetterSpacing(0.06f);
        shown.setSingleLine(true);
        shown.setBackgroundResource(R.drawable.field_bg);
        int pad = Ui.dp(a, 292);
        right.addView(shown, new LinearLayout.LayoutParams(pad, Ui.dp(a, small ? 48 : 60)));
        String[] keys = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "⌫", "0", "C"};
        for (int r = 0; r < 4; r++) {
            LinearLayout row = box(LinearLayout.HORIZONTAL);
            row.setBaselineAligned(false);
            for (int c = 0; c < 3; c++) {
                final String k = keys[r * 3 + c];
                BsText b = text(k.equals("C") ? 15 : 23, R.color.text, true);
                b.setTextColor(a.getColorStateList(R.color.btn_soft_text));
                b.setText(k.equals("C") ? "Effacer" : k);
                b.setContentDescription(k.equals("⌫") ? "Effacer le dernier chiffre" : k.equals("C") ? "Tout effacer" : k);
                b.setGravity(Gravity.CENTER);
                b.setBackgroundResource(R.drawable.set_bg);
                b.setFocusable(true);
                b.setClickable(true);
                b.setOnClickListener(v -> press(k));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(a, 92), Ui.dp(a, small ? 44 : App.TV || wide ? 50 : 58));
                lp.setMargins(Ui.dp(a, 4), Ui.dp(a, 4), Ui.dp(a, 4), Ui.dp(a, 4));
                if (k.equals("5")) five = b;
                row.addView(b, lp);
            }
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-2, -2);
            if (r == 0) rp.topMargin = Ui.dp(a, small ? 4 : 10);
            right.addView(row, rp);
        }
        FrameLayout foot = new FrameLayout(a);
        go = text(16, R.color.onAccent, true);
        go.setText("Ouvrir BSIPTV");
        go.setGravity(Gravity.CENTER);
        go.setBackgroundResource(R.drawable.btn_main);
        go.setFocusable(true);
        go.setClickable(true);
        go.setOnClickListener(v -> send());
        foot.addView(go, new FrameLayout.LayoutParams(-1, Ui.dp(a, small ? 44 : 48)));
        spin = new ProgressBar(a);
        spin.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(a.getColor(R.color.accent)));
        spin.setVisibility(GONE);
        foot.addView(spin, new FrameLayout.LayoutParams(Ui.dp(a, 40), Ui.dp(a, 40), Gravity.CENTER));
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(pad - Ui.dp(a, 8), -2);
        fp.topMargin = Ui.dp(a, 8);
        right.addView(foot, fp);

        if (wide) {
            left.addView(links);
            root.addView(left, new LinearLayout.LayoutParams(0, -2, 1));
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-2, -2);
            rp.leftMargin = Ui.dp(a, 30);
            root.addView(right, rp);
        } else {
            root.addView(left, new LinearLayout.LayoutParams(-1, -2));
            root.addView(right, new LinearLayout.LayoutParams(-1, -2));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.topMargin = Ui.dp(a, small ? 8 : 16);
            root.addView(links, lp);
        }
        if (Access.hasCode()) digits = Access.code();
        update();
        refresh();
    }

    private LinearLayout box(int o) {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(o);
        return l;
    }

    private BsText text(int sp, int color, boolean bold) {
        BsText t = new BsText(a);
        if (bold) t.bold();
        t.setTextSize(sp);
        t.setTextColor(a.getColor(color));
        return t;
    }

    private View chip(String s, Runnable r) {
        BsText c = (BsText) a.getLayoutInflater().inflate(R.layout.chip, null);
        c.setText(s);
        c.setOnClickListener(v -> r.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, Ui.dp(a, 38));
        lp.rightMargin = Ui.dp(a, 8);
        c.setLayoutParams(lp);
        return c;
    }

    /** Raison de la fermeture, ou mode d'emploi. */
    void refresh() {
        if (sending) return;
        String r = Access.reason;
        say(r == null || r.isEmpty() ? "Le code à 10 chiffres que tu as reçu ouvre tes chaînes.\nPas de code ? " + Access.contact()
                : r + "\nBesoin d'aide ? " + Access.contact(), r != null && !r.isEmpty());
        if (Access.checking() && Access.hasCode()) say("Vérification de ton accès…", false);
    }

    private void say(String s, boolean bad) {
        info.setText(s);
        info.setTextColor(bad ? 0xFFFFB27A : a.getColor(R.color.text2));
    }

    void focus() { if (App.TV || !isInTouchMode()) five.requestFocus(); }

    private void update() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < LEN; i++) {
            if (i == 3 || i == 6) sb.append(' ');
            sb.append(i < digits.length() ? digits.charAt(i) : '·');
        }
        shown.setText(sb);
        shown.setContentDescription("Code : " + digits);
        go.setAlpha(digits.length() == LEN ? 1f : 0.45f);
    }

    private void press(String k) {
        if (sending) return;
        if (refused && digits.length() == LEN && !k.equals("⌫")) digits = ""; // un nouveau chiffre recommence le code
        refused = false;
        if (k.equals("⌫")) digits = digits.isEmpty() ? "" : digits.substring(0, digits.length() - 1);
        else if (k.equals("C")) digits = "";
        else if (digits.length() < LEN) digits += k;
        update();
        if (digits.length() == LEN && k.length() == 1 && Character.isDigit(k.charAt(0))) send();
    }

    private void send() {
        if (sending) return;
        if (digits.length() < LEN) {
            say("Il manque " + (LEN - digits.length()) + (LEN - digits.length() > 1 ? " chiffres." : " chiffre."), true);
            return;
        }
        sending = true;
        say("Vérification du code…", false);
        spin.setVisibility(VISIBLE);
        go.setVisibility(INVISIBLE);
        Access.activate(digits, (ok, text) -> {
            sending = false;
            refused = !ok;
            spin.setVisibility(GONE);
            go.setVisibility(VISIBLE);
            if (!text.isEmpty()) say(text, true);
            if (ok && !text.isEmpty()) a.toast(text);
        });
    }

    /** Chiffres de la télécommande ou d'un clavier. */
    boolean key(KeyEvent e) {
        int k = e.getKeyCode(), d = k >= KeyEvent.KEYCODE_0 && k <= KeyEvent.KEYCODE_9 ? k - KeyEvent.KEYCODE_0
                : k >= KeyEvent.KEYCODE_NUMPAD_0 && k <= KeyEvent.KEYCODE_NUMPAD_9 ? k - KeyEvent.KEYCODE_NUMPAD_0 : -1;
        if (d < 0 && k != KeyEvent.KEYCODE_DEL) return false;
        if (e.getAction() == KeyEvent.ACTION_DOWN) press(d < 0 ? "⌫" : String.valueOf(d));
        return true;
    }

    private void paste() {
        ClipboardManager m = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
        ClipData c = m == null ? null : m.getPrimaryClip();
        String s = c == null || c.getItemCount() == 0 ? "" : String.valueOf(c.getItemAt(0).coerceToText(a));
        // Le message WhatsApp entier convient : on y cherche les 10 chiffres
        java.util.regex.Matcher x = java.util.regex.Pattern.compile("(?<!\\d)(\\d{3}) ?(\\d{3}) ?(\\d{4})(?!\\d)").matcher(s);
        if (!x.find()) {
            say("Aucun code à 10 chiffres dans ce que tu as copié.", true);
            return;
        }
        digits = x.group(1) + x.group(2) + x.group(3);
        update();
        send();
    }

    void askServer() {
        final EditText e = new EditText(a);
        e.setHint("https://script.google.com/macros/s/…/exec");
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        e.setSingleLine(true);
        e.setText(Access.server());
        e.setSelectAllOnFocus(true);
        FrameLayout f = new FrameLayout(a);
        f.setPadding(Ui.dp(a, 22), Ui.dp(a, 10), Ui.dp(a, 22), 0);
        f.addView(e);
        AlertDialog box = new AlertDialog.Builder(a).setTitle("Adresse du serveur")
                .setMessage("Donnée par l'administrateur. Laisse vide pour l'adresse habituelle.").setView(f)
                .setPositiveButton("Enregistrer", (d, i) -> {
                    Access.setServer(e.getText().toString());
                    say("Adresse enregistrée. Entre ton code.", false);
                }).setNegativeButton("Annuler", null).show();
        box.setOnDismissListener(d -> postDelayed(() -> { // sur la télé, le clavier resterait devant le pavé
            android.view.inputmethod.InputMethodManager m = (android.view.inputmethod.InputMethodManager) a.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (m != null) m.hideSoftInputFromWindow(getWindowToken(), 0);
            focus();
        }, 150));
    }
}
