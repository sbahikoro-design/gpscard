package com.bsinaly.bslive;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.function.Consumer;

/** Composants visuels de l'application. */
final class Ui {
    static final int INK = 0xFF10141B, BG = 0xFFE9EDF1, SOFT = 0xFF3B4552, RED = 0xFFD8210D, YEL = 0xFFFFC400, WHITE = Color.WHITE, DARK2 = 0xFF222A35, LINE = 0xFFB9C3CF;
    static final int[] COLORS = {0xFFE8331C, 0xFFF07F13, 0xFFFFC400, 0xFF1F8A47, 0xFF0FA3A3, 0xFF1769C2, 0xFF1B2A6B, 0xFF7A2E9E, 0xFFD6246E, 0xFF7B1E22, 0xFF10141B, 0xFFFFFFFF};
    static final String[] CNAMES = {"Rouge", "Orange", "Jaune", "Vert", "Turquoise", "Bleu", "Bleu nuit", "Violet", "Rose", "Bordeaux", "Noir", "Blanc"};

    static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }
    static GradientDrawable box(Context c, int color, float r) { GradientDrawable g = new GradientDrawable(); g.setColor(color); g.setCornerRadius(dp(c, r)); return g; }
    static LinearLayout col(Context c) { LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.VERTICAL); return l; }
    static LinearLayout row(Context c) { LinearLayout l = new LinearLayout(c); l.setGravity(Gravity.CENTER_VERTICAL); l.setBaselineAligned(false); return l; }
    static LinearLayout.LayoutParams lp(int w, int h, float k) { return new LinearLayout.LayoutParams(w, h, k); }
    static LinearLayout.LayoutParams wide(Context c, int top) { LinearLayout.LayoutParams p = lp(-1, -2, 0); p.topMargin = dp(c, top); return p; }
    static LinearLayout.LayoutParams part(Context c, int left) { LinearLayout.LayoutParams p = lp(0, -2, 1); p.leftMargin = dp(c, left); return p; }
    static TextView text(Context c, String s, float size, Typeface f, int color) {
        TextView t = new TextView(c); t.setText(s); t.setTextSize(size); t.setTypeface(f); t.setTextColor(color); t.setIncludeFontPadding(f != Draw.C8 && f != Draw.C9); return t;
    }
    static TextView body(Context c, String s) { TextView t = text(c, s, 15, Draw.B5, SOFT); t.setLineSpacing(0, 1.12f); return t; }
    static TextView head(Context c, String s) { return text(c, s, 24, Draw.C8, INK); }
    static void paint(View b, int bg, int fg, float r) {
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(Draw.lum(bg) > .5f ? 0x33000000 : 0x55FFFFFF), box(b.getContext(), bg, r), null));
        if (b instanceof TextView) ((TextView) b).setTextColor(fg);
    }
    static Button button(Context c, String s, int bg, int fg, View.OnClickListener l) {
        Button b = new Button(c); b.setText(s); b.setAllCaps(false); b.setTypeface(Draw.B7); b.setTextSize(15); b.setStateListAnimator(null);
        b.setMinHeight(dp(c, 48)); b.setMinimumHeight(dp(c, 48)); b.setMinWidth(0); b.setMinimumWidth(0); b.setPadding(dp(c, 12), dp(c, 6), dp(c, 12), dp(c, 6));
        paint(b, bg, fg, 10); b.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); if (l != null) l.onClick(v); }); return b;
    }
    static EditText field(Context c, String label, String val, boolean multi, Consumer<String> on) {
        EditText e = new EditText(c); e.setHint(label); e.setText(val); e.setTypeface(Draw.B5); e.setTextSize(17); e.setTextColor(INK); e.setHintTextColor(0xFF687586);
        GradientDrawable g = box(c, WHITE, 10); g.setStroke(dp(c, 1.5f), LINE); e.setBackground(g); int p = dp(c, 14); e.setPadding(p, dp(c, 12), p, dp(c, 12)); e.setMinHeight(dp(c, 50));
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | (multi ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0)); if (multi) { e.setMinLines(3); e.setGravity(Gravity.TOP); }
        e.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI | android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        e.setOnFocusChangeListener((v, f) -> g.setStroke(dp(c, f ? 2.5f : 1.5f), f ? 0xFF1769C2 : LINE));
        if (on != null) e.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int d) { } public void onTextChanged(CharSequence s, int a, int b, int d) { }
            public void afterTextChanged(Editable s) { on.accept(s.toString().trim()); }
        });
        return e;
    }
    static View labeled(Context c, String label, View v) { LinearLayout l = col(c); l.addView(text(c, label, 14, Draw.B7, SOFT)); l.addView(v, wide(c, 5)); return l; }
    /** Ligne de choix exclusifs. */
    static LinearLayout choice(Context c, String[] names, int cur, boolean dark, Consumer<Integer> on) {
        LinearLayout r = row(c); r.setBackground(box(c, dark ? DARK2 : 0xFFD3DAE2, 12)); int p = dp(c, 3); r.setPadding(p, p, p, p);
        for (int i = 0; i < names.length; i++) {
            int k = i; Button b = button(c, names[i], 0, 0, null); b.setTextSize(names.length > 3 ? 13.5f : 15); b.setPadding(dp(c, 3), 0, dp(c, 3), 0); b.setMaxLines(2); r.addView(b, lp(0, -1, 1));
            b.setOnClickListener(v -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); mark(r, k, dark); on.accept(k); });
        }
        mark(r, cur, dark); return r;
    }
    static void mark(LinearLayout r, int cur, boolean dark) {
        for (int i = 0; i < r.getChildCount(); i++) { boolean o = i == cur; r.getChildAt(i).setSelected(o); paint(r.getChildAt(i), dark ? (o ? WHITE : DARK2) : (o ? INK : 0xFFD3DAE2), dark ? (o ? INK : 0xFFD5DCE4) : (o ? WHITE : INK), 9); }
    }
    static View toggle(Context c, String s, boolean val, Consumer<Boolean> on) {
        android.widget.Switch w = new android.widget.Switch(c); w.setText(s); w.setTextSize(16); w.setTypeface(Draw.B5); w.setTextColor(INK); w.setChecked(val); w.setMinHeight(dp(c, 50));
        int[][] st = {{android.R.attr.state_checked}, {}}; w.setThumbTintList(new ColorStateList(st, new int[]{RED, WHITE})); w.setTrackTintList(new ColorStateList(st, new int[]{0xFFE59A90, 0xFF9AA6B3}));
        w.setOnCheckedChangeListener((v, b) -> on.accept(b)); return w;
    }
    static View colors(Context c, int cur, Consumer<Integer> on) {
        LinearLayout all = col(c); View[] sel = {null}; int s = dp(c, 44);
        for (int r = 0; r < 2; r++) { LinearLayout l = row(c); all.addView(l, wide(c, r * 8));
            for (int i = 0; i < 6; i++) { int col = COLORS[r * 6 + i]; android.widget.FrameLayout h = new android.widget.FrameLayout(c); View v = new View(c); GradientDrawable g = box(c, col, 10); g.setStroke(dp(c, 1), LINE); v.setBackground(g); v.setContentDescription(CNAMES[r * 6 + i]);
                TextView ck = text(c, "✓", 20, Draw.B7, Draw.on(col)); ck.setGravity(Gravity.CENTER); ck.setVisibility(col == cur ? View.VISIBLE : View.GONE); if (col == cur) sel[0] = ck;
                h.addView(v, -1, s); h.addView(ck, -1, s); v.setOnClickListener(z -> { if (sel[0] != null) sel[0].setVisibility(View.GONE); ck.setVisibility(View.VISIBLE); sel[0] = ck; on.accept(col); });
                LinearLayout.LayoutParams p = lp(0, s, 1); p.leftMargin = i == 0 ? 0 : dp(c, 8); l.addView(h, p); } }
        return all;
    }
    static void ask(Activity a, String title, String msg, String yes, Runnable ok) { new AlertDialog.Builder(a).setTitle(title).setMessage(msg).setPositiveButton(yes, (d, w) -> ok.run()).setNegativeButton("Annuler", null).show(); }
    /** Demande une ou deux lignes de texte. */
    static void prompt(Activity a, String title, String[] hints, String[] vals, boolean multi, String yes, String no, Consumer<String[]> ok) {
        LinearLayout l = col(a); int p = dp(a, 20); l.setPadding(p, dp(a, 10), p, 0); EditText[] e = new EditText[hints.length];
        for (int i = 0; i < hints.length; i++) { e[i] = field(a, hints[i], vals[i], multi, null); l.addView(e[i], wide(a, i * 8)); }
        AlertDialog d = new AlertDialog.Builder(a).setTitle(title).setView(l).setPositiveButton(yes, (x, w) -> { String[] r = new String[e.length]; for (int i = 0; i < r.length; i++) r[i] = e[i].getText().toString().trim(); ok.accept(r); }).setNegativeButton(no, null).create();
        d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE); d.show(); e[0].requestFocus(); e[0].setSelection(e[0].length());
    }
    static void bars(Activity a, int color, boolean lightIcons) { a.getWindow().setStatusBarColor(color); a.getWindow().setNavigationBarColor(color); a.getWindow().getDecorView().setSystemUiVisibility(lightIcons ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR); }
    static void clear(ViewGroup g) { g.removeAllViews(); }
}
