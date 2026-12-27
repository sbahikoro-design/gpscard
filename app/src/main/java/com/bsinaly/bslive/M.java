package com.bsinaly.bslive;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Tout l'état de l'émission : chaîne, match, textes, affiches, spots. Lu par le moteur d'habillage. */
public class M {
    public static final class Team {
        public volatile String name = "", abbr = "", logo = "";
        public volatile int color;
        public volatile int score;
        private final String def; Team(String d, int c) { def = d; color = c; }
        public String full() { return name.isEmpty() ? "Équipe " + def : name; }
        public String tag() {
            if (!abbr.isEmpty()) return abbr; if (name.isEmpty()) return def;
            String s = full().replaceAll("[^\\p{L}\\p{N}]", "");
            return (s.length() > 3 ? s.substring(0, 3) : s).toUpperCase();
        }
    }
    /** Personne à présenter à l'écran : animateur, invité, témoin… */
    public static final class Person { public volatile String name = "", role = ""; public Person(String n, String r) { name = n; role = r; } }
    public static final int SHOW = 0, MATCH = 1, EVENT = 2;
    public static final String[] MODES = {"Ma chaîne", "Match", "Événement"};
    public static final String[] SHOWS = {"Élan", "Scène", "Manchette", "Pagne", "Billet", "Gala"};
    public static final String[] SHOWKINDS = {"Bientôt", "Pause", "Fin"};
    public volatile int mode = SHOW;
    public volatile String topic = "", theme = "";
    public final List<Person> people = new CopyOnWriteArrayList<>();
    /** Heure à laquelle le nom à l'écran se retire seul ; 0 = il reste. */
    public volatile long titleUntil = 0;
    public boolean match() { return mode == MATCH; }
    public String[] posters() { return match() ? POSTERS : SHOWS; }
    public String[] kinds() { return match() ? KINDS : SHOWKINDS; }
    public String title() { return !topic.isEmpty() ? topic : !channel.isEmpty() ? channel : "Notre direct"; }
    public void setMode(int k) { if (k == mode) return; mode = k; showPoster = false; posterKind = 0; countdownTo = 0; event = null; }
    /** Montre un nom et sa fonction ; ms = 0 pour le laisser à l'écran. */
    public void present(String a, String b, long ms, long now) { line1 = a; line2 = b; titleUntil = ms > 0 ? now + ms : 0; showTitle = true; }
    /** Gère ce qui doit finir tout seul : nom affiché, compte à rebours. Vrai si quelque chose a changé. */
    public boolean expire(long now) {
        boolean c = false;
        if (showTitle && titleUntil > 0 && now >= titleUntil) { showTitle = false; titleUntil = 0; c = true; }
        if (countdownTo > 0 && now >= countdownTo) { countdownTo = 0; if (showPoster) showPoster = false; c = true; }
        return c;
    }

    public static final class Goal {
        public final int team; public final String player; public final int minute;
        public Goal(int t, String p, int m) { team = t; player = p; minute = m; }
    }
    public static final class Spot {
        public String id = "", name = "", uri = ""; public boolean video; public int seconds = 10;
    }
    public static final class Event {
        /** 0 = but, 1 = carton jaune, 2 = carton rouge */
        public final int kind, team; public final String player; public final int minute; public final long at;
        public Event(int k, int t, String p, int m, long a) { kind = k; team = t; player = p; minute = m; at = a; }
    }

    public static final String[] SCORES = {"Antenne", "Tableau", "Plateau", "Galet"};
    public static final String[] POSTERS = {"Duel", "Stade", "Manchette", "Pagne", "Billet", "Gala"};
    public static final String[] KINDS = {"Avant-match", "Mi-temps", "Score final", "Pause"};
    public static final String[] PERIODS = {"À SUIVRE", "1RE MI-TEMPS", "MI-TEMPS", "2E MI-TEMPS", "TERMINÉ"};
    public static final String[] NEXT = {"Coup d'envoi", "Siffler la mi-temps", "Lancer la 2e mi-temps", "Siffler la fin", "Nouveau match"};

    // chaîne
    public volatile String channel = "", logo = "";
    public volatile int accent = 0xFFE8331C;
    public volatile int logoCorner = 1; // 0 haut gauche, 1 haut droite, 2 bas gauche, 3 bas droite
    public volatile int logoSize = 100;
    public volatile boolean showLogo = true, showName = true, showBadge = true;
    // match
    public final Team[] t = {new Team("A", 0xFFF07F13), new Team("B", 0xFF1769C2)};
    public volatile String comp = "", venue = "", when = "";
    public volatile int half = 45, added = 0, period = 0;
    public volatile long clockBase = 0, clockStart = 0; // clockStart = 0 : chrono arrêté
    public volatile boolean showScore = true;
    public volatile int scoreStyle = 0;
    public final List<Goal> goals = new CopyOnWriteArrayList<>();
    // textes
    public volatile String ticker = "", tickerLabel = "INFO";
    public volatile boolean showTicker = false;
    public volatile int tickerSpeed = 1;
    public volatile String line1 = "", line2 = "";
    public volatile boolean showTitle = false;
    // affiche
    public volatile boolean showPoster = false;
    public volatile int posterStyle = 0, posterKind = 0;
    public volatile long countdownTo = 0;
    // spots
    public final List<Spot> spots = new CopyOnWriteArrayList<>();
    // éphémère
    public volatile Event event = null;
    public volatile String playing = "";

    public long clockMs(long now) { return Math.max(0, clockBase + (clockStart > 0 ? now - clockStart : 0)); }
    public int minute(long now) { return (int) (clockMs(now) / 60000) + 1; }
    public static String mmss(long ms) {
        long s = Math.max(0, ms) / 1000;
        long m = s / 60; s %= 60;
        return (m < 10 ? "0" : "") + m + ":" + (s < 10 ? "0" : "") + s;
    }
    public String clock(long now) { return mmss(clockMs(now)); }

    public void toggleClock(long now) {
        if (clockStart > 0) { clockBase = clockMs(now); clockStart = 0; }
        else clockStart = now;
    }
    public void addClock(long ms, long now) {
        clockBase = Math.max(0, clockMs(now) + ms);
        if (clockStart > 0) clockStart = now;
    }
    /** Fait passer le match à l'étape suivante. */
    public void nextPeriod(long now) {
        switch (period) {
            case 0: clockBase = 0; clockStart = now; period = 1; break;
            case 1: clockBase = clockMs(now); clockStart = 0; period = 2; break;
            case 2: clockBase = half * 60000L; clockStart = now; period = 3; break;
            case 3: clockBase = clockMs(now); clockStart = 0; period = 4; break;
            default: resetMatch();
        }
        added = 0;
    }
    public void resetMatch() {
        clockBase = 0; clockStart = 0; period = 0; added = 0;
        t[0].score = 0; t[1].score = 0; goals.clear(); event = null;
    }
    public void goal(int team, String player, long now) {
        t[team].score++;
        int min = period == 0 ? 0 : minute(now);
        String p = player == null ? "" : player.trim();
        goals.add(new Goal(team, p, min));
        event = new Event(0, team, p, min, now);
    }
    /** Ajoute le nom du buteur au dernier but, et réaffiche son carton. */
    public void nameLast(String player, long now) {
        int i = goals.size() - 1; if (i < 0 || player == null || player.trim().isEmpty()) return;
        Goal g = goals.get(i); g = new Goal(g.team, player.trim(), g.minute); goals.set(i, g);
        Event e = event; long at = e != null && e.kind == 0 && now - e.at < 2200 ? e.at : now - 2200;
        event = new Event(0, g.team, g.player, g.minute, at);
    }
    /** Annule un but de cette équipe (le dernier inscrit). */
    public void minus(int team) {
        if (t[team].score > 0) t[team].score--;
        for (int i = goals.size() - 1; i >= 0; i--) if (goals.get(i).team == team) { goals.remove(i); break; }
        Event e = event;
        if (e != null && e.kind == 0 && e.team == team) event = null;
    }
    public void card(int team, boolean red, String player, long now) {
        event = new Event(red ? 2 : 1, team, player == null ? "" : player.trim(), period == 0 ? 0 : minute(now), now);
    }
    public String scorers(int team) {
        List<String> names = new ArrayList<>(); List<String> mins = new ArrayList<>();
        for (Goal g : goals) if (g.team == team && !g.player.isEmpty()) {
            int i = names.indexOf(g.player);
            String mn = g.minute > 0 ? " " + g.minute + "'" : "";
            if (i < 0) { names.add(g.player); mins.add(mn); } else mins.set(i, mins.get(i) + mn);
        }
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < names.size(); i++) { if (i > 0) b.append("  ·  "); b.append(names.get(i)).append(mins.get(i)); }
        return b.toString();
    }
    /** Copie figée, pour dessiner des vignettes sans toucher au direct. */
    public M copy() {
        M o = new M(); o.mode = mode; o.topic = topic; o.theme = theme; o.people.addAll(people);
        o.channel = channel; o.logo = logo; o.accent = accent; o.logoCorner = logoCorner; o.logoSize = logoSize; o.showLogo = showLogo; o.showName = showName; o.showBadge = showBadge;
        for (int i = 0; i < 2; i++) { o.t[i].name = t[i].name; o.t[i].abbr = t[i].abbr; o.t[i].logo = t[i].logo; o.t[i].color = t[i].color; o.t[i].score = t[i].score; }
        o.comp = comp; o.venue = venue; o.when = when; o.half = half; o.added = added; o.period = period; o.clockBase = clockBase; o.clockStart = clockStart;
        o.showScore = showScore; o.scoreStyle = scoreStyle; o.goals.addAll(goals); o.ticker = ticker; o.tickerLabel = tickerLabel; o.showTicker = showTicker; o.tickerSpeed = tickerSpeed;
        o.line1 = line1; o.line2 = line2; o.showTitle = showTitle; o.showPoster = showPoster; o.posterStyle = posterStyle; o.posterKind = posterKind; o.countdownTo = countdownTo;
        return o;
    }
    public Spot spot(String id) { for (Spot s : spots) if (s.id.equals(id)) return s; return null; }
}
