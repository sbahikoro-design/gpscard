package com.bsinaly.bsiptv;

import java.util.ArrayList;
import java.util.List;

/**
 * Liste de chaînes partagée en mémoire entre l'écran principal et le lecteur.
 * (Passer des milliers de chaînes dans l'Intent dépasse la limite Binder
 * d'Android et fait planter l'appli : TransactionTooLargeException.)
 */
public final class Playlist {
    private static List<Channel> channels = new ArrayList<>();
    private static String title = "";

    private Playlist() {}

    public static void set(List<Channel> list, String label) {
        channels = new ArrayList<>(list);
        title = label == null ? "" : label;
    }

    public static List<Channel> get() {
        return channels;
    }

    public static String title() {
        return title;
    }
}
