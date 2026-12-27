package com.bsinaly.bslive;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Réglages et état de l'émission, gardés sur le téléphone uniquement. */
final class Store {
    static final String[] DEST = {"Facebook", "TikTok", "YouTube", "Autre"};
    static final String[] SERVER = {"rtmps://live-api-s.facebook.com:443/rtmp/", "", "rtmps://a.rtmps.youtube.com:443/live2", ""};
    static int dest = 0, quality = 0; /* 0 = automatique */ static boolean welcome = false, intro = true; static boolean portrait = false, autoRecord = true, duo = false, duoAll = true;
    static final String[] server = SERVER.clone(), key = {"", "", "", ""};
    static String code = "";

    static String endpoint() {
        String s = server[dest].trim(), k = key[dest].trim();
        if (k.startsWith("rtmp")) return k; // adresse complète collée dans la case de la clé
        if (s.isEmpty() || k.isEmpty()) return "";
        return s.endsWith("/") ? s + k : s + "/" + k;
    }
    static String newCode() { return code = String.valueOf(1000 + new java.security.SecureRandom().nextInt(9000)); }

    static synchronized void save(Context c) {
        try {
            M m = App.m; JSONObject o = new JSONObject();
            o.put("mode", m.mode).put("topic", m.topic).put("theme", m.theme).put("q2", quality).put("welcome", welcome).put("intro", intro);
            JSONArray pe = new JSONArray(); for (M.Person x : m.people) pe.put(new JSONObject().put("n", x.name).put("r", x.role)); o.put("people", pe);
            o.put("channel", m.channel).put("logo", m.logo).put("accent", m.accent).put("corner", m.logoCorner).put("lsize", m.logoSize).put("slogo", m.showLogo).put("sname", m.showName).put("sbadge", m.showBadge);
            JSONArray ts = new JSONArray(); for (M.Team t : m.t) ts.put(new JSONObject().put("n", t.name).put("a", t.abbr).put("l", t.logo).put("c", t.color).put("s", t.score)); o.put("teams", ts);
            o.put("comp", m.comp).put("venue", m.venue).put("when", m.when).put("half", m.half).put("added", m.added).put("period", m.period).put("cb", m.clockBase).put("cs", m.clockStart).put("sscore", m.showScore).put("style", m.scoreStyle);
            JSONArray gs = new JSONArray(); for (M.Goal g : m.goals) gs.put(new JSONObject().put("t", g.team).put("p", g.player).put("m", g.minute)); o.put("goals", gs);
            o.put("ticker", m.ticker).put("tlabel", m.tickerLabel).put("sticker", m.showTicker).put("tspeed", m.tickerSpeed).put("l1", m.line1).put("l2", m.line2).put("pstyle", m.posterStyle).put("pkind", m.posterKind);
            JSONArray sp = new JSONArray(); for (M.Spot s : m.spots) sp.put(new JSONObject().put("id", s.id).put("n", s.name).put("u", s.uri).put("v", s.video).put("d", s.seconds)); o.put("spots", sp);
            o.put("dest", dest).put("portrait", portrait).put("rec", autoRecord).put("duo", duo).put("duoAll", duoAll).put("code", code);
            for (int i = 0; i < 4; i++) o.put("srv" + i, server[i]).put("key" + i, key[i]);
            c.getSharedPreferences("bslive", 0).edit().putString("etat", o.toString()).apply();
        } catch (JSONException e) { App.log("sauvegarde", e); }
    }
    static void load(Context c) {
        SharedPreferences p = c.getSharedPreferences("bslive", 0);
        try {
            JSONObject o = new JSONObject(p.getString("etat", "{}")); M m = App.m;
            m.channel = o.optString("channel"); m.logo = o.optString("logo"); m.accent = o.optInt("accent", m.accent); m.logoCorner = o.optInt("corner", 1); m.logoSize = o.optInt("lsize", 100);
            m.showLogo = o.optBoolean("slogo", true); m.showName = o.optBoolean("sname", true); m.showBadge = o.optBoolean("sbadge", true);
            m.topic = o.optString("topic"); m.theme = o.optString("theme"); quality = Math.max(0, Math.min(4, o.optInt("q2"))); welcome = o.optBoolean("welcome"); intro = o.optBoolean("intro", true);
            JSONArray pe = o.optJSONArray("people"); if (pe != null) for (int i = 0; i < pe.length(); i++) m.people.add(new M.Person(pe.getJSONObject(i).optString("n"), pe.getJSONObject(i).optString("r")));
            JSONArray ts = o.optJSONArray("teams");
            if (ts != null) for (int i = 0; i < 2; i++) { JSONObject t = ts.getJSONObject(i); m.t[i].name = t.optString("n"); m.t[i].abbr = t.optString("a"); m.t[i].logo = t.optString("l"); m.t[i].color = t.optInt("c", m.t[i].color); m.t[i].score = t.optInt("s"); }
            m.comp = o.optString("comp"); m.venue = o.optString("venue"); m.when = o.optString("when"); m.half = o.optInt("half", 45); m.added = o.optInt("added"); m.period = o.optInt("period"); m.clockBase = o.optLong("cb"); m.clockStart = o.optLong("cs");
            m.showScore = o.optBoolean("sscore", true); m.scoreStyle = o.optInt("style");
            JSONArray gs = o.optJSONArray("goals"); if (gs != null) for (int i = 0; i < gs.length(); i++) { JSONObject g = gs.getJSONObject(i); m.goals.add(new M.Goal(g.optInt("t"), g.optString("p"), g.optInt("m"))); }
            m.ticker = o.optString("ticker"); m.tickerLabel = o.optString("tlabel", "INFO"); m.showTicker = o.optBoolean("sticker"); m.tickerSpeed = o.optInt("tspeed", 1); m.line1 = o.optString("l1"); m.line2 = o.optString("l2"); m.posterStyle = o.optInt("pstyle"); m.posterKind = o.optInt("pkind");
            JSONArray sp = o.optJSONArray("spots"); if (sp != null) for (int i = 0; i < sp.length(); i++) { JSONObject s = sp.getJSONObject(i); M.Spot x = new M.Spot(); x.id = s.optString("id"); x.name = s.optString("n"); x.uri = s.optString("u"); x.video = s.optBoolean("v"); x.seconds = s.optInt("d", 10); m.spots.add(x); }
            dest = o.optInt("dest"); portrait = o.optBoolean("portrait"); autoRecord = o.optBoolean("rec", true); duo = o.optBoolean("duo"); duoAll = o.optBoolean("duoAll", true); code = o.optString("code");
            m.mode = o.has("mode") ? o.optInt("mode") : m.t[0].name.isEmpty() ? M.SHOW : M.MATCH; // anciennes versions : match si des équipes existent
            for (int i = 0; i < 4; i++) { server[i] = o.optString("srv" + i, SERVER[i]); key[i] = o.optString("key" + i); }
        } catch (JSONException e) { App.log("lecture", e); }
        if (code.length() != 4) newCode();
    }
    /** Trace d'un direct en cours : si le téléphone s'éteint ou si l'appli se ferme, on propose de reprendre. */
    static void mark(boolean live) { App.I.getSharedPreferences("bslive", 0).edit().putLong("encours", live ? System.currentTimeMillis() : 0).commit(); }
    static boolean broken() { long t = App.I.getSharedPreferences("bslive", 0).getLong("encours", 0); return t > 0 && System.currentTimeMillis() - t < 20 * 60000; }
    /** Range une clé ou une adresse complète collée, quelle que soit sa forme. Vrai si elle semble valable. */
    static boolean paste(String s) {
        s = s.trim().replaceAll("\\s+", ""); if (s.length() < 8) return false;
        if (s.startsWith("rtmp")) { int i = s.lastIndexOf('/'); String a = s.substring(0, i + 1), k = s.substring(i + 1); if (a.length() > 12 && k.length() > 8) { server[dest] = a; key[dest] = k; return true; } server[dest] = s; return false; }
        if (s.startsWith("http")) return false;
        key[dest] = s; return true;
    }
}
