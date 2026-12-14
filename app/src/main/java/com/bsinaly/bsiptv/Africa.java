package com.bsinaly.bsiptv;

import java.util.HashMap;
import java.util.Locale;

/** Pays africains : nom français, drapeau, et ordre d'affichage (Afrique de l'Ouest d'abord). */
public final class Africa {
    private Africa() {}

    /** Afrique de l'Ouest, dans l'ordre d'affichage voulu. */
    public static final String[] WEST = {"ci", "sn", "ml", "bf", "gn", "bj", "tg", "ne", "gh", "ng",
            "lr", "sl", "gm", "gw", "mr", "cv"};

    private static final String[][] NAMES = {
            {"ci", "Côte d'Ivoire"}, {"sn", "Sénégal"}, {"ml", "Mali"}, {"bf", "Burkina Faso"},
            {"gn", "Guinée"}, {"bj", "Bénin"}, {"tg", "Togo"}, {"ne", "Niger"}, {"gh", "Ghana"},
            {"ng", "Nigeria"}, {"lr", "Liberia"}, {"sl", "Sierra Leone"}, {"gm", "Gambie"},
            {"gw", "Guinée-Bissau"}, {"mr", "Mauritanie"}, {"cv", "Cap-Vert"},
            {"cm", "Cameroun"}, {"ga", "Gabon"}, {"cg", "Congo"}, {"cd", "RD Congo"},
            {"cf", "Centrafrique"}, {"td", "Tchad"}, {"gq", "Guinée équatoriale"}, {"st", "Sao Tomé-et-Principe"},
            {"bi", "Burundi"}, {"rw", "Rwanda"}, {"ke", "Kenya"}, {"ug", "Ouganda"}, {"tz", "Tanzanie"},
            {"et", "Éthiopie"}, {"so", "Somalie"}, {"dj", "Djibouti"}, {"er", "Érythrée"},
            {"ss", "Soudan du Sud"}, {"sd", "Soudan"}, {"ao", "Angola"}, {"mz", "Mozambique"},
            {"zm", "Zambie"}, {"zw", "Zimbabwe"}, {"mw", "Malawi"}, {"bw", "Botswana"}, {"na", "Namibie"},
            {"za", "Afrique du Sud"}, {"ls", "Lesotho"}, {"sz", "Eswatini"}, {"mg", "Madagascar"},
            {"mu", "Maurice"}, {"sc", "Seychelles"}, {"km", "Comores"}, {"re", "La Réunion"},
            {"yt", "Mayotte"}, {"ma", "Maroc"}, {"dz", "Algérie"}, {"tn", "Tunisie"}, {"ly", "Libye"},
            {"eg", "Égypte"}};

    private static final HashMap<String, String> MAP = new HashMap<>();

    static {
        for (String[] r : NAMES) MAP.put(r[0], r[1]);
    }

    /** Pseudo-pays des chaînes panafricaines (Africa 24, Africanews, Trace Africa…). */
    public static final String PAN = "af";

    public static boolean isAfrican(String cc) {
        if (PAN.equals(cc)) return true;
        return cc != null && MAP.containsKey(cc);
    }

    /** Code pays d'après l'identifiant tvg-id (ex. « RTI1.ci@SD » → « ci »). */
    public static String fromTvgId(String id) {
        if (id == null) return null;
        int at = id.indexOf('@');
        if (at >= 0) id = id.substring(0, at);
        int dot = id.lastIndexOf('.');
        if (dot < 0 || dot == id.length() - 1) return null;
        String cc = id.substring(dot + 1).toLowerCase(Locale.ROOT);
        return isAfrican(cc) && !PAN.equals(cc) ? cc : null;
    }

    public static String label(String cc) {
        if (PAN.equals(cc)) return "🌍 Panafricaines";
        return flag(cc) + " " + MAP.get(cc);
    }

    private static String flag(String cc) {
        int a = Character.codePointAt(cc.toUpperCase(Locale.ROOT), 0) - 'A' + 0x1F1E6;
        int b = Character.codePointAt(cc.toUpperCase(Locale.ROOT), 1) - 'A' + 0x1F1E6;
        return new String(Character.toChars(a)) + new String(Character.toChars(b));
    }
}
