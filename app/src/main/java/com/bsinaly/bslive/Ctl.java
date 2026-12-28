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
            case "goal": case "minus": case "scorer": case "card": case "clock": case "add": case "next": case "added": case "score": return App.m.match();
            case "ticker": case "title": case "poster": case "kind": case "count": case "spot": case "stop": case "scene": case "person": case "subject": case "cam": case "cam2": case "plan": case "mic": case "auto": return Store.duoAll || !App.m.match();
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
            case "title": if (o.has("l1")) { m.line1 = cut(o.optString("l1"), 60); m.line2 = cut(o.optString("l2"), 90); } m.titleUntil = 0; m.showTitle = o.optBoolean("on"); break;
            case "kind": m.posterKind = Math.max(0, Math.min(m.kinds().length - 1, o.optInt("n"))); break;
            case "poster": if (o.has("n")) m.posterStyle = Math.max(0, Math.min(5, o.optInt("n"))); m.showPoster = o.optBoolean("on"); if (m.showPoster && !m.playing.isEmpty() && Engine.I != null) Engine.I.stopSpot(); break;
            case "scene": { // 0 bientôt, 1 caméra, 2 pause, 3 fin
                int k = o.optInt("n"); if (Engine.I != null && !m.playing.isEmpty()) Engine.I.stopSpot(); m.countdownTo = 0;
                if (k == 1) m.showPoster = false; else { m.showTitle = false; m.posterKind = k == 0 ? 0 : k == 2 ? (m.match() ? 3 : 1) : 2; m.showPoster = true; } break;
            }
            case "person": { int k = o.optInt("n"); if (k >= 0 && k < m.people.size()) { M.Person x = m.people.get(k); if (m.showTitle && m.line1.equals(x.name)) m.showTitle = false; else { m.showPoster = false; m.present(x.name, x.role, 8000, now); } } break; }
            case "subject": if (m.showTitle && m.line1.equals(m.title())) m.showTitle = false; else { m.showPoster = false; m.present(m.title(), m.theme, 0, now); } break;
            case "count": int mn = o.optInt("n"); if (mn > 0 && !m.match() && !m.showPoster) { m.posterKind = 0; m.showPoster = true; } m.countdownTo = mn <= 0 ? 0 : now + Math.min(120, mn) * 60000L; break;
            case "spot": if (Engine.I != null) { if (o.has("id")) Engine.I.play(o.optString("id"), false); else Engine.I.playAll(); } break;
            case "cam": if (Engine.I != null && !m.playing.isEmpty()) Engine.I.stopSpot(); m.showPoster = false; Cams.air(o.optString("id")); break;
            case "cam2": Cams.second(o.optString("id")); break;
            case "plan": Cams.arrange(Math.max(0, Math.min(2, o.optInt("n")))); break;
            case "mic": Cams.mic = o.optString("id"); break;
            case "auto": Cams.auto = Math.max(0, Math.min(120, o.optInt("n"))); Cams.since = android.os.SystemClock.elapsedRealtime(); break;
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
            .put("goals", m.goals.size()).put("playing", m.playing).put("all", Store.duoAll || !m.match()).put("posters", new JSONArray(m.posters())).put("kinds", new JSONArray(m.kinds())).put("match", m.match()).put("title", m.title()).put("ch", m.channel).put("tall", Store.portrait);
        JSONArray pe = new JSONArray(); for (M.Person x : m.people) pe.put(x.name); o.put("people", pe);
        JSONArray s = new JSONArray(); if (Store.duoAll || !m.match()) for (M.Spot x : m.spots) s.put(new JSONObject().put("id", x.id).put("n", x.name)); o.put("spots", s);
        JSONArray cs = new JSONArray(); cs.put(new JSONObject().put("id", "").put("n", "Studio")); for (Cams.Cam c : Cams.list) cs.put(new JSONObject().put("id", c.id).put("n", c.name));
        o.put("cams", cs).put("main", Cams.main).put("two", Cams.two).put("mic", Cams.mic).put("plan", Cams.layout).put("auto", Cams.auto);
        Engine e = Engine.I; o.put("live", e == null ? 0 : e.status);
        return o;
    }
}
