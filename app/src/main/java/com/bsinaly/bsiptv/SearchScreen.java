package com.bsinaly.bsiptv;

import android.content.Context;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;

import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;

/** Recherche instantanée : les résultats changent à chaque lettre. */
final class SearchScreen extends Screen {
    private static final String[] IDEAS = {"7 info", "Africa 24", "Nollywood", "Trace", "Sport", "France 24", "Musique", "Cartoon", "Western"};
    private final EditText field;
    private final BsText count;
    private final RecyclerView ideas, grid;
    private final ChipAdapter ideaA;
    private final CardAdapter cards;
    private final Runnable run = this::search;

    SearchScreen(MainActivity a) {
        super(a);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int side = Ui.dp(a, 20);
        field = new EditText(a);
        field.setBackgroundResource(R.drawable.field_bg);
        field.setHint("Chaîne, film, pays…");
        field.setHintTextColor(a.getColor(R.color.text2));
        field.setTextColor(a.getColor(R.color.text));
        field.setTypeface(App.MEDIUM);
        field.setTextSize(17);
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN);
        field.setPadding(side, 0, side, 0);
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(-1, Ui.dp(a, 48));
        fp.setMargins(side, Ui.dp(a, 16), side, Ui.dp(a, 10));
        box.addView(field, fp);
        ideaA = new ChipAdapter(this::pick, false);
        ideas = Ui.hlist(a);
        ideas.setPadding(side, 0, side, 0);
        ideas.setAdapter(ideaA);
        box.addView(ideas, new LinearLayout.LayoutParams(-1, Ui.dp(a, 38)));
        count = new BsText(a);
        count.setTextSize(14);
        count.setTextColor(a.getColor(R.color.text2));
        count.setPadding(side, Ui.dp(a, 12), side, Ui.dp(a, 4));
        box.addView(count);
        grid = Ui.vlist(a, a.columns());
        grid.setPadding(Ui.dp(a, 14), Ui.dp(a, 4), Ui.dp(a, 14), Ui.dp(a, 24));
        if (App.TV) grid.setClipChildren(true);
        cards = new CardAdapter(a, 0);
        cards.title = "Recherche";
        cards.cat = Repo.CAT_ALL;
        grid.setAdapter(cards);
        box.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));
        view = box;
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int x, int y, int z) { }
            @Override public void onTextChanged(CharSequence s, int x, int y, int z) { }
            @Override public void afterTextChanged(Editable e) {
                field.removeCallbacks(run);
                field.postDelayed(run, 180);
            }
        });
        field.setOnEditorActionListener((v, act, e) -> {
            if (act != EditorInfo.IME_ACTION_SEARCH && act != EditorInfo.IME_ACTION_DONE && act != EditorInfo.IME_ACTION_UNSPECIFIED) return false;
            search();
            remember();
            keyboard(false);
            grid.requestFocus();
            return true;
        });
        showIdeas();
        search();
    }

    private void showIdeas() {
        LinkedHashSet<String> s = new LinkedHashSet<>();
        for (String q : Repo.prefs.getString("searches", "").split("\n")) if (!q.isEmpty()) s.add(q);
        s.addAll(Arrays.asList(IDEAS));
        ideaA.set(new ArrayList<>(s), -1);
    }

    private void pick(int i) {
        field.setText(ideaA.items.get(i));
        field.setSelection(field.length());
        field.removeCallbacks(run);
        search();
        keyboard(false);
    }

    void remember() {
        String q = field.getText().toString().trim();
        if (q.length() < 2 || cards.list.isEmpty()) return;
        LinkedHashSet<String> s = new LinkedHashSet<>();
        s.add(q);
        for (String o : Repo.prefs.getString("searches", "").split("\n")) if (!o.isEmpty() && s.size() < 6) s.add(o);
        Repo.prefs.edit().putString("searches", android.text.TextUtils.join("\n", s)).apply();
    }

    private void search() {
        String q = field.getText().toString().trim();
        if (q.isEmpty()) {
            cards.set(new ArrayList<>());
            count.setText("Tape un nom, même incomplet et sans accents.");
            return;
        }
        cards.set(Repo.search(q));
        int n = cards.list.size();
        count.setText(n == 0 ? "Aucun résultat pour « " + q + " »" : n + (n > 1 ? " résultats" : " résultat"));
        grid.scrollToPosition(0);
    }

    private void keyboard(boolean on) {
        InputMethodManager m = (InputMethodManager) a.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (m == null) return;
        if (on) m.showSoftInput(field, 0);
        else m.hideSoftInputFromWindow(field.getWindowToken(), 0);
    }

    @Override void refresh() { if (field.length() > 0) cards.set(cards.list); }

    @Override void onHide() { remember(); keyboard(false); }

    @Override
    boolean takeFocus() {
        boolean r = field.requestFocus();
        if (!App.TV) field.postDelayed(() -> { if (field.isShown() && field.length() == 0) keyboard(true); }, 200);
        return r;
    }

    @Override
    boolean back() {
        if (field.length() == 0) return false;
        field.setText("");
        field.requestFocus();
        return true;
    }
}
