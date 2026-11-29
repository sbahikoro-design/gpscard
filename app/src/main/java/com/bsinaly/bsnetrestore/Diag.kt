package com.bsinaly.bsnetrestore

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL

data class DnsRes(val name: String, val ip: String, val host: String, val ms: Int?)
data class Fix(val title: String, val why: String, val action: String)

class Report {
    var connected = false
    var validated = false
    var transport = "Aucune"
    var systemDnsMs: Int? = null
    var latencyMs: Int? = null
    var mbps: Double? = null
    var dns: List<DnsRes> = emptyList()
    var score = 0
    val fixes = ArrayList<Fix>()
}

/** Diagnostic complet de la connexion : réseau, DNS, latence, débit, puis remèdes classés. */
object Diag {

    val SERVERS = listOf(
        DnsRes("Cloudflare", "1.1.1.1", "one.one.one.one", null),
        DnsRes("Google", "8.8.8.8", "dns.google", null),
        DnsRes("Quad9", "9.9.9.9", "dns.quad9.net", null),
        DnsRes("AdGuard", "94.140.14.14", "dns.adguard-dns.com", null),
    )

    fun run(ctx: Context, step: (String, Int) -> Unit): Report {
        val r = Report()
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

        step("Analyse de la connexion active…", 5)
        try {
            val n = cm.activeNetwork
            val caps = if (n != null) cm.getNetworkCapabilities(n) else null
            r.connected = caps != null
            r.validated = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
            r.transport = when {
                caps == null -> "Aucune"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Données mobiles"
                else -> "Autre"
            }
        } catch (_: Exception) {}

        step("Relance de la vérification réseau…", 12)
        Engine.revalidate()

        step("Test du DNS du téléphone…", 20)
        r.systemDnsMs = timed { InetAddress.getAllByName("www.google.com"); true }

        step("Comparaison des serveurs DNS…", 32)
        val out = ArrayList<DnsRes>()
        for ((i, s) in SERVERS.withIndex()) {
            val a = dnsQuery(s.ip); val b = dnsQuery(s.ip)
            val best = listOfNotNull(a, b).minOrNull()
            out.add(s.copy(ms = best))
            step("DNS ${s.name} : ${best?.let { "$it ms" } ?: "pas de réponse"}", 32 + (i + 1) * 7)
        }
        r.dns = out.sortedBy { it.ms ?: 99999 }

        step("Mesure de la latence…", 66)
        val lats = ArrayList<Int>()
        for (k in 0 until 3) {
            timed {
                val c = URL("https://www.google.com/generate_204").openConnection() as HttpURLConnection
                c.connectTimeout = 5000; c.readTimeout = 5000; c.useCaches = false
                val code = c.responseCode; c.disconnect(); code in 200..399
            }?.let { lats.add(it) }
        }
        r.latencyMs = if (lats.isEmpty()) null else lats.sorted()[lats.size / 2]

        step("Mesure du débit (8 s max)…", 76)
        r.mbps = speed()

        step("Calcul des remèdes…", 96)
        score(r); fixes(r)
        step("Terminé", 100)
        return r
    }

    private fun timed(f: () -> Boolean): Int? = try {
        val t0 = System.nanoTime()
        if (f()) ((System.nanoTime() - t0) / 1_000_000).toInt() else null
    } catch (_: Exception) { null }

    /** Requête DNS brute (UDP 53) vers un serveur public, pour mesurer sa rapidité réelle. */
    private fun dnsQuery(ip: String): Int? {
        var sock: DatagramSocket? = null
        return try {
            val q = buildQuery("www.google.com")
            sock = DatagramSocket(); sock.soTimeout = 2000
            val addr = InetAddress.getByAddress(ip.split('.').map { it.toInt().toByte() }.toByteArray())
            val t0 = System.nanoTime()
            sock.send(DatagramPacket(q, q.size, addr, 53))
            val buf = ByteArray(512)
            val pk = DatagramPacket(buf, buf.size)
            sock.receive(pk)
            val ms = ((System.nanoTime() - t0) / 1_000_000).toInt()
            if (pk.length > 12 && buf[0] == q[0] && buf[1] == q[1]) ms else null
        } catch (_: Exception) { null } finally { try { sock?.close() } catch (_: Exception) {} }
    }

    private fun buildQuery(name: String): ByteArray {
        val id = (Math.random() * 65535).toInt()
        val out = java.io.ByteArrayOutputStream()
        out.write(id shr 8); out.write(id and 0xff)
        out.write(0x01); out.write(0x00)        // requête récursive
        out.write(0); out.write(1)              // 1 question
        repeat(6) { out.write(0) }
        for (label in name.split('.')) { out.write(label.length); out.write(label.toByteArray()) }
        out.write(0)
        out.write(0); out.write(1)              // type A
        out.write(0); out.write(1)              // classe IN
        return out.toByteArray()
    }

    private fun speed(): Double? {
        val urls = listOf("https://speed.cloudflare.com/__down?bytes=8000000", "https://proof.ovh.net/files/10Mb.dat")
        for (u in urls) {
            try {
                val c = URL(u).openConnection() as HttpURLConnection
                c.connectTimeout = 6000; c.readTimeout = 6000; c.useCaches = false
                val input = c.inputStream
                val buf = ByteArray(32 * 1024)
                var total = 0L
                val t0 = System.nanoTime()
                var t1 = t0
                while (true) {
                    val n = input.read(buf); if (n < 0) break
                    total += n; t1 = System.nanoTime()
                    if (t1 - t0 > 8_000_000_000L) break
                }
                try { input.close() } catch (_: Exception) {}
                c.disconnect()
                val sec = (t1 - t0) / 1e9
                if (total > 50_000 && sec > 0.05) return total * 8 / sec / 1e6
            } catch (_: Exception) {}
        }
        return null
    }

    private fun score(r: Report) {
        var s = 0
        if (r.connected) s += 15
        if (r.validated) s += 20
        r.systemDnsMs?.let { s += when { it < 80 -> 15; it < 250 -> 10; it < 800 -> 5; else -> 2 } }
        r.latencyMs?.let { s += when { it < 120 -> 25; it < 300 -> 18; it < 700 -> 10; else -> 4 } }
        r.mbps?.let { s += when { it > 20 -> 25; it > 5 -> 19; it > 1 -> 12; it > 0.2 -> 6; else -> 2 } }
        r.score = s.coerceIn(0, 100)
    }

    private fun fixes(r: Report) {
        val f = r.fixes
        val sigPct = if (Engine.fresh()) Engine.pct else 0
        if (!r.connected) {
            if (Engine.serviceKnown && !Engine.inService || !Engine.fresh()) {
                f.add(Fix("Trouver une zone de réseau", "Aucune antenne n'est captée ici. Ouvrez la CARTE : la flèche vous guide vers le meilleur point déjà relevé. Sinon, montez en hauteur ou approchez-vous d'une fenêtre / zone dégagée.", "map"))
                f.add(Fix("Mode avion 10 secondes", "Force le téléphone à rechercher à nouveau toutes les antennes autour de vous.", "airplane"))
                f.add(Fix("Choisir l'opérateur à la main", "Si le téléphone reste bloqué sur un réseau saturé, la recherche manuelle peut accrocher une autre antenne.", "operator"))
            } else {
                f.add(Fix("Activer les données mobiles", "Le réseau mobile est capté mais aucune connexion Internet n'est active.", "internet"))
                f.add(Fix("Mode avion 10 secondes", "Relance proprement la connexion data.", "airplane"))
            }
            f.add(Fix("Me prévenir au retour du réseau", "Activez la veille dans l'onglet SURVIE : une alarme sonne dès que le réseau revient.", "watch"))
            return
        }
        if (!r.validated || r.latencyMs == null) {
            f.add(Fix("Connexion sans Internet", if (r.transport == "Wi-Fi")
                "Le Wi-Fi est connecté mais ne donne pas accès à Internet (box sans crédit, page de connexion). Basculez sur les données mobiles."
            else "Le réseau est là mais Internet ne passe pas : vérifiez votre forfait / crédit data, puis relancez avec le mode avion.", if (r.transport == "Wi-Fi") "wifi" else "airplane"))
        }
        val fastest = r.dns.firstOrNull { it.ms != null }
        if (fastest != null && (r.systemDnsMs == null || r.systemDnsMs!! > fastest.ms!! * 2 + 40)) {
            f.add(Fix("Passer au DNS ${fastest.name}", "Le DNS de votre opérateur est lent (${r.systemDnsMs?.let { "$it ms" } ?: "en échec"}) alors que ${fastest.name} répond en ${fastest.ms} ms. Les pages s'ouvriront plus vite. Dans « DNS privé », choisissez « Nom d'hôte » et collez : ${fastest.host} (déjà copié).", "dns:${fastest.host}"))
        }
        if (r.transport == "Données mobiles" && sigPct in 1..40) {
            f.add(Fix("Améliorer la réception", "Le signal est faible ($sigPct %). Activez le CHASSEUR dans l'onglet SIGNAL et déplacez-vous lentement : le bip devient plus aigu quand le signal s'améliore.", "hunt"))
        }
        if (r.transport == "Données mobiles" && (Engine.gen == "2G" || Engine.gen == "3G")) {
            f.add(Fix("Forcer la 4G", "Vous êtes en ${Engine.gen}. Vérifiez que le « Type de réseau préféré » est sur 4G/LTE (ou 5G) dans les réglages réseau mobile.", "mobile"))
        }
        if ((r.latencyMs ?: 0) > 600 || (r.mbps ?: 99.0) < 0.5) {
            f.add(Fix("Relancer la connexion", "La connexion est très lente : un passage en mode avion de 10 s change souvent d'antenne ou de canal.", "airplane"))
            f.add(Fix("Fermer ce qui consomme", "Mises à jour automatiques, sauvegardes photos et vidéos en arrière-plan ralentissent tout. Activez l'économiseur de données.", "datasaver"))
        }
        if (f.isEmpty()) f.add(Fix("Tout va bien", "Votre connexion est saine. Gardez la veille SURVIE active en déplacement pour cartographier les zones de réseau.", "none"))
    }
}
