package com.bsinaly.bsiptv;

import android.view.View;

/** Un onglet de l'appli. */
abstract class Screen {
    final MainActivity a;
    View view;

    Screen(MainActivity a) { this.a = a; }

    /** Données changées (favoris, guide, liste) ou retour du lecteur. */
    void refresh() {}

    void focused(Channel c) {}

    void onShow() {}

    void onHide() {}

    /** Onglet déjà ouvert touché une seconde fois : retour en haut. */
    void top() {}

    boolean takeFocus() { return view.requestFocus(); }

    /** Retour : vrai si l'onglet l'a traité. */
    boolean back() { return false; }
}
