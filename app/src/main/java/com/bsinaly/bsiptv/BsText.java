package com.bsinaly.bsiptv;

import android.content.Context;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.widget.TextView;

/** Texte dans la police de l'appli. */
@android.annotation.SuppressLint("AppCompatCustomView")
public class BsText extends TextView {
    public BsText(Context c) { this(c, null); }

    public BsText(Context c, AttributeSet a) {
        super(c, a);
        Typeface t = getTypeface();
        setTypeface(t != null && t.isBold() ? App.BOLD : App.MEDIUM);
        setIncludeFontPadding(false);
    }

    void bold() { setTypeface(App.BOLD); }
}
