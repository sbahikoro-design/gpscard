package com.bsinaly.bsbtremote

import java.text.Normalizer

/** Comprend une phrase en français et l'exécute. Renvoie ce qui a été compris, ou null. */
object Voice {
    private val nums = mapOf("un" to 1, "une" to 1, "deux" to 2, "trois" to 3, "quatre" to 4, "cinq" to 5, "six" to 6, "sept" to 7, "huit" to 8, "neuf" to 9, "dix" to 10)
    fun flat(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").replace('’', '\'').trim()

    fun run(phrase: String): String? {
        val s = flat(phrase)
        val w = s.split(Regex("[\\s']+"))
        fun has(vararg x: String) = x.any { w.contains(it) }
        val n = w.firstNotNullOfOrNull { it.toIntOrNull() ?: nums[it]?.takeIf { _ -> it != "un" && it != "une" } }
        fun rep(a: String, d: Int, label: String): String { repeat((n ?: d).coerceIn(1, 20)) { Hid.act(a) }; return label }

        Regex("^(?:ecris|ecrire|tape|taper)\\s+(.+)").find(s)?.let {
            val t = phrase.trim().split(Regex("\\s+"), 2).getOrElse(1) { "" }
            Hid.text(t); return "J'écris : $t"
        }
        Regex("^(?:cherche|recherche|chercher|ouvre|ouvrir|lance|mets)\\s+(?!pause|le son|plus|moins|fin)(.+)").find(s)?.let {
            val t = phrase.trim().split(Regex("\\s+"), 2).getOrElse(1) { "" }
            if (Hid.isPc) { Hid.act("home"); Hid.delay(900) } else { Hid.act("search"); Hid.delay(1800) }
            Hid.text(t, true); return "Je cherche : $t"
        }
        val sound = has("son", "volume")
        val up = has("monte", "augmente", "plus", "fort", "hausse"); val down = has("baisse", "diminue", "moins", "doucement", "reduis")
        return when {
            has("muet", "silence") || (sound && has("coupe", "remets", "retablis")) -> { Hid.act("mute"); "Son coupé / rétabli" }
            has("chaine") && has("suivante") -> rep("ch+", 1, "Chaîne suivante")
            has("chaine") && has("precedente") -> rep("ch-", 1, "Chaîne précédente")
            has("chaine") && n != null -> { n.toString().forEach { Hid.act(it.toString()) }; "Chaîne $n" }
            (sound || w.size <= 2) && up && !has("monter") -> rep("vol+", 3, "Volume +")
            (sound || w.size <= 2) && down -> rep("vol-", 3, "Volume −")
            has("accueil", "bureau") -> rep("home", 1, "Accueil")
            has("retour") -> rep("back", 1, "Retour")
            has("menu") -> rep("menu", 1, "Menu")
            has("pause", "lecture", "play", "reprends") -> { Hid.act("play"); "Lecture / pause" }
            has("stop", "arrete") -> { Hid.act("stop"); "Stop" }
            has("suivant", "suivante") -> rep("next", 1, "Suivant")
            has("precedent", "precedente") -> rep("prev", 1, "Précédent")
            has("eteins", "eteindre", "allume", "allumer", "veille") -> { Hid.act("power"); "Marche / veille" }
            has("haut") -> rep("up", 1, "Haut")
            has("bas") -> rep("down", 1, "Bas")
            has("gauche") -> rep("left", 1, "Gauche")
            has("droite") -> rep("right", 1, "Droite")
            has("ok", "valide", "valider", "entree", "okay") -> { Hid.act("ok"); "OK" }
            else -> null
        }
    }
}
