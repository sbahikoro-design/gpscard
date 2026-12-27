package com.bsinaly.bslive;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Les mêmes commandes servent au téléphone qui filme et au deuxième téléphone. À appeler sur le fil principal. */
final class Ctl {
    static void run(String a, Object... kv) {
        JSONObject o = new JSONObject();
        try { o.put("a", a); for (int i = 0; i < kv.length; i += 2) o.put((String) kv[i], kv[i + 1]); } catch (JSONException e) { return; }
        exec(o);
    }
    /** Commandes ouvertes au deuxième téléphone, selon le réglage choisi. */
    static boolean allowed(String a) {
        switch (a) {
            case "goal": case "minus": case "scorer": case "card": case "clock": case "add": case "next": case "added": case "score": return true;
            case "ticker": case "title": case "poster": case "kind": case "count": case "spot": case "stop": return Store.duoAll;
            default: return false;
        }
    }
    private static String cut(String s, int n) { s = s.replaceAll("\\p{Cntrl}+", " ").trim(); return s.length() > n ? s.substring(0, n) : s; }
    static void exec(JSONObject o) {
        M m = App.m; long now = System.currentTimeMillis(); int t = o.optInt("t") == 1 ? 1 : 0;
        switch (o.optString("a")) {
            case "goal": if (m.showPoster) m.showPoster = false; m.goal(t, cut(o.optString("p"), 40), now); break;
            case "scorer": m.nameLast(cut(o.optString("p"), 40), now); break;
            case "minus": m.minus(t); break;
            case "card": m.card(t, o.optBoolean("red"), cut(o.optString("p"), 40), now); break;
            case "clock": m.toggleClock(now); break;
            case "add": m.addClock(Math.max(-600000, Math.min(600000, o.optLong("ms"))), now); break;
            case "next": m.nextPeriod(now); if (m.period == 1 || m.period == 3) { m.showPoster = false; m.countdownTo = 0; } break;
            case "added": m.added = Math.max(0, Math.min(20, o.optInt("n"))); break;
            case "score": m.showScore = o.optBoolean("on"); break;
            case "ticker": if (o.has("text")) m.ticker = cut(o.optString("text"), 600); m.showTicker = o.optBoolean("on") && !m.ticker.isEmpty(); break;
            case "title": if (o.has("l1")) { m.line1 = cut(o.optString("l1"), 60); m.line2 = cut(o.optString("l2"), 90); } m.showTitle = o.optBoolean("on"); break;
            case "kind": m.posterKind = Math.max(0, Math.min(3, o.optInt("n"))); break;
            case "poster": if (o.has("n")) m.posterStyle = Math.max(0, Math.min(5, o.optInt("n"))); m.showPoster = o.optBoolean("on"); if (m.showPoster && !m.playing.isEmpty() && Engine.I != null) Engine.I.stopSpot(); break;
            case "count": int mn = o.optInt("n"); m.countdownTo = mn <= 0 ? 0 : now + Math.min(120, mn) * 60000L; break;
            case "spot": if (Engine.I != null) { if (o.has("id")) Engine.I.play(o.optString("id"), false); else Engine.I.playAll(); } break;
            case "stop": if (Engine.I != null) Engine.I.stopSpot(); break;
            default: return;
        }
        App.changed();
    }
    static String hex(int c) { return String.format("#%06X", c & 0xFFFFFF); }
    /** État envoyé au deuxième téléphone. Ne contient jamais la clé de diffusion. */
    static JSONObject state() throws JSONException {
        M m = App.m; long now = System.currentTimeMillis(); JSONObject o = new JSONObject(); JSONArray t = new JSONArray();
        for (M.Team x : m.t) t.put(new JSONObject().put("n", x.full()).put("g", x.tag()).put("c", hex(x.color)).put("k", hex(Draw.on(x.color | 0xFF000000))).put("s", x.score));
        o.put("t", t).put("clk", m.clockMs(now)).put("run", m.clockStart > 0).put("per", M.PERIODS[m.period]).put("next", M.NEXT[m.period]).put("pi", m.period).put("added", m.added).put("score", m.showScore)
            .put("ticker", m.ticker).put("ton", m.showTicker).put("l1", m.line1).put("l2", m.line2).put("tion", m.showTitle).put("pon", m.showPoster).put("ps", m.posterStyle).put("pk", m.posterKind).put("cnt", m.countdownTo > now ? m.countdownTo - now : 0)
            .put("goals", m.goals.size()).put("playing", m.playing).put("all", Store.duoAll).put("posters", new JSONArray(M.POSTERS)).put("kinds", new JSONArray(M.KINDS)).put("ch", m.channel);
        JSONArray s = new JSONArray(); if (Store.duoAll) for (M.Spot x : m.spots) s.put(new JSONObject().put("id", x.id).put("n", x.name)); o.put("spots", s);
        Engine e = Engine.I; o.put("live", e == null ? 0 : e.status);
        return o;
    }
}
