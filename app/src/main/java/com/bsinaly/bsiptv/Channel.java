package com.bsinaly.bsiptv;

import java.util.ArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class Channel {
    private static final Pattern QUALITY = Pattern.compile("\\((\\d{3,4})[pi]\\)");

    private static final Pattern NOISE = Pattern.compile("[⚠Ⓨ]|\\(\\d{3,4}[pi]\\)|\\[(?:not 24/7|geo-blocked)\\]", Pattern.CASE_INSENSITIVE);
    private static final Pattern SPACES = Pattern.compile("\\s+");

    /** Nom affiché, débarrassé des mentions techniques. */
    public final String name;
    public final String url;
    public final String logo;
    public final String[] groups;
    public final String normId;
    /** Code pays africain (ci, sn, ml…) ou null. */
    public final String country;
    /** Hauteur d'image annoncée (720, 1080…) ou 0. */
    public final int height;
    /** Ajoutée par l'utilisateur (lien M3U ou compte Xtream). */
    public final boolean user;
    /** Nom simplifié (sans accents) pour la recherche. */
    public final String key;
    /** En-têtes exigés par certains serveurs (#EXTVLCOPT), ou null. */
    public String userAgent;
    public String referer;
    /** Bouquets de l'administrateur où elle figure : {id du bouquet, groupe}. */
    public final ArrayList<String[]> inBouquets = new ArrayList<>(0);
    /** Autres liens de la même chaîne, essayés si celui-ci tombe en panne. */
    public final ArrayList<Channel> alts = new ArrayList<>(0);

    public Channel(String raw, String url, String logo, String[] groups, String normId, String country, boolean user) {
        this.name = clean(raw);
        this.url = url;
        this.logo = logo;
        this.groups = groups;
        this.normId = normId == null ? "" : normId;
        this.country = country;
        this.user = user;
        Matcher m = QUALITY.matcher(raw);
        this.height = m.find() ? Integer.parseInt(m.group(1)) : 0;
        this.key = Genres.simplify(name);
    }

    static String clean(String raw) {
        String n = SPACES.matcher(NOISE.matcher(raw).replaceAll("")).replaceAll(" ").trim();
        return n.isEmpty() ? "Chaîne" : n;
    }

    public String quality() {
        if (height >= 2160) return "4K";
        if (height >= 1080) return "FHD";
        if (height >= 720) return "HD";
        return "";
    }

    /** Une ou deux initiales, quand la chaîne n'a pas de logo. */
    public String initials() {
        StringBuilder sb = new StringBuilder();
        for (String w : name.split("[^\\p{L}\\p{N}]+")) {
            if (w.isEmpty()) continue;
            sb.append(sb.length() == 0 && w.length() <= 3 ? w : w.substring(0, 1));
            if (sb.length() >= 2) break;
        }
        return sb.length() == 0 ? "TV" : sb.toString().toUpperCase(java.util.Locale.ROOT);
    }
}
