package com.bsinaly.bsiptv;

import java.text.Normalizer;
import java.util.Locale;

/** Classe une chaîne ou un film par genre, d'après son groupe et son nom. */
public final class Genres {
    private Genres() {}

    public static final String OTHER = "Autres films";

    // Ordre = priorité (le premier genre trouvé l'emporte)
    private static final String[][] TABLE = {
        {"Horreur", "horreur", "horror", "scream", "666", "frisson", "terreur", "terror", "zombie", "gore", "slasher", "paranormal"},
        {"Science-fiction", "sci-fi", "scifi", "sci fi", "science fiction", "science-fiction", "fantastique", "fantasy", "space", "espace", "futur"},
        {"Western", "western", "cowboy", "far west"},
        {"Animation & Famille", "animation", "anime", "cartoon", "dessin anime", "famille", "family", "kids", "enfant", "junior", "disney", "pixar"},
        {"Comédie", "comed", "comedie", "comique", "humour", "humor", "rire", "funny", "nanar", "laugh", "sitcom"},
        {"Romance", "romance", "romantique", "romantic", "love", "amour", "emotion", "passion", "telenovela", "novela"},
        {"Thriller & Policier", "thriller", "polar", "policier", "crime", "criminal", "suspense", "mystery", "mystere", "detective", "enquete", "noir"},
        {"Action & Aventure", "action", "adrenalin", "aventure", "adventure", "martial", "kung", "karate", "catastrophe", "disaster", "war ", "guerre", "spy", "espion", "hits action", "blockbuster"},
        {"Drame", "drame", "drama", "dramas", "dramatique"},
        {"Classiques", "classic", "classique", "retro", "vintage", "culte", "cult", "rewind", "throwback", "oldies", "nostalgi", "70s", "80s", "90s", "00s", "60s", "50s", "noir et blanc"},
        {"Africain & Nollywood", "nollywood", "afri", "africa", "naija", "ivoir", "ghana", "nigeria", "senegal", "cameroun", "cameroon", "congo"},
        {"Bollywood & Asie", "bollywood", "hindi", "india", " inde ", "tamil", "telugu", "asie", "asia", "korea", "coree", "k-drama", "kdrama", "chine", "china", "japan", "japon", "turc", "turk"},
        {"Documentaires", "docu", "nature", "histoire", "history", "decouverte", "discovery"},
        {"Religieux", "bible", "faith", "gospel", "christian", "chretien", "religion", "islam", "coran"},
    };

    /** Mots qui veulent seulement dire « film » : on les retire avant de chercher le genre. */
    private static final String[] GENERIC = {"vod", "films", "film", "movies", "movie", "cinema", "cine", "fr|", "fr :", "fr:"};

    public static String of(Channel c) {
        StringBuilder sb = new StringBuilder(" ");
        if (c.groups != null) {
            for (String g : c.groups) {
                // zzfr / zzafrique = langue ou région, pas un genre
                if (g != null && !g.trim().toLowerCase(Locale.ROOT).startsWith("zz")) sb.append(g).append(' ');
            }
        }
        sb.append(c.name == null ? "" : c.name).append(' ');
        String text = simplify(sb.toString());
        for (String w : GENERIC) {
            text = text.replace(w, " ");
        }
        for (String[] row : TABLE) {
            for (int i = 1; i < row.length; i++) {
                if (text.contains(row[i])) return row[0];
            }
        }
        return OTHER;
    }

    private static final java.util.regex.Pattern MARKS = java.util.regex.Pattern.compile("\\p{M}+");

    static String simplify(String s) {
        String n = Normalizer.normalize(s.toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        return MARKS.matcher(n).replaceAll("");
    }
}
