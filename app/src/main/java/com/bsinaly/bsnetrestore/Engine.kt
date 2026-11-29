package com.bsinaly.bsnetrestore

import android.annotation.SuppressLint
import android.content.Context
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.telephony.CellInfo
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoWcdma
import android.telephony.CellSignalStrengthGsm
import android.telephony.CellSignalStrengthLte
import android.telephony.CellSignalStrengthNr
import android.telephony.CellSignalStrengthTdscdma
import android.telephony.CellSignalStrengthWcdma
import android.telephony.PhoneStateListener
import android.telephony.ServiceState
import android.telephony.SignalStrength
import android.telephony.TelephonyManager
import java.io.File
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

data class Sat(val svid: Int, val const: Int, val az: Float, val el: Float, val cn0: Float, val used: Boolean)
data class Sample(val lat: Double, val lon: Double, val dbm: Int, val pct: Int, val gen: String, val at: Long)
data class Spot(val lat: Double, val lon: Double, val pct: Int, val n: Int, val distM: Float, val bearing: Float)

/**
 * Le cœur de l'appli : lit en continu le signal mobile, le Wi-Fi, l'état d'Internet,
 * la position GPS et les satellites, et construit la carte du réseau.
 * Partagé entre l'écran et le service d'arrière-plan.
 */
@Suppress("DEPRECATION")
object Engine {

    // ---------------------------------------------------------------- état public
    @Volatile var dbm: Int? = null
    @Volatile var pct = 0
    @Volatile var gen = "—"
    @Volatile var operator = ""
    @Volatile var sigAt = 0L
    @Volatile var inService = false
    @Volatile var serviceKnown = false
    @Volatile var internet = false
    @Volatile var transport = "Aucune"
    @Volatile var wifiRssi: Int? = null
    @Volatile var neighbors: List<Pair<String, Int>> = emptyList()
    @Volatile var loc: Location? = null
    @Volatile var locAt = 0L
    @Volatile var sats: List<Sat> = emptyList()
    @Volatile var satsAt = 0L
    @Volatile var bestSession = -1
    @Volatile var offlineSince = 0L
    val history = ArrayList<Int>()      // qualité, une valeur / 2 s (≈ 4 min)
    val samples = ArrayList<Sample>()
    @Volatile var samplesVersion = 0

    /** Appelé quand le réseau / Internet revient après une coupure. */
    var onBack: ((String) -> Unit)? = null

    // ---------------------------------------------------------------- interne
    private var users = 0
    private lateinit var app: Context
    private lateinit var tm: TelephonyManager
    private lateinit var lm: LocationManager
    private lateinit var cm: ConnectivityManager
    private val h = Handler(Looper.getMainLooper())
    private var psl: PhoneStateListener? = null
    private var netCb: ConnectivityManager.NetworkCallback? = null
    private var gnssCb: GnssStatus.Callback? = null
    private var loaded = false
    private var lastSample: Sample? = null
    private var pollN = 0
    private var startedAt = 0L

    private fun fireBack(msg: String) {
        if (System.currentTimeMillis() - startedAt < 6000) return
        onBack?.invoke(msg)
    }

    /** Considère qu'on est hors ligne depuis un moment (pour être prévenu dès le retour). */
    fun armFromNow() {
        if (!internet && offlineSince == 0L) offlineSince = System.currentTimeMillis() - 20000
    }

    private val locL = object : LocationListener {
        override fun onLocationChanged(l: Location) { onLoc(l) }
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    }

    private val poll = object : Runnable {
        override fun run() {
            pollN++
            readSignalNow()
            if (pollN % 5 == 0) readCells()
            readWifi()
            synchronized(history) {
                history.add(if (fresh()) pct else 0)
                while (history.size > 120) history.removeAt(0)
            }
            h.postDelayed(this, 2000)
        }
    }

    fun fresh(): Boolean = dbm != null && System.currentTimeMillis() - sigAt < 15000
    fun gpsFresh(): Boolean = loc != null && System.currentTimeMillis() - locAt < 15000

    // ---------------------------------------------------------------- démarrage

    @Synchronized
    fun acquire(ctx: Context) {
        users++
        if (users > 1) return
        app = ctx.applicationContext
        startedAt = System.currentTimeMillis()
        tm = app.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
        lm = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        if (!loaded) { load(); loaded = true }
        startPhone(); startNet(); startLocation()
        h.removeCallbacks(poll); h.post(poll)
    }

    @Synchronized
    fun release() {
        users--
        if (users > 0) return
        users = 0
        h.removeCallbacks(poll)
        try { psl?.let { tm.listen(it, PhoneStateListener.LISTEN_NONE) } } catch (_: Exception) {}
        psl = null
        try { netCb?.let { cm.unregisterNetworkCallback(it) } } catch (_: Exception) {}
        netCb = null
        try { lm.removeUpdates(locL) } catch (_: Exception) {}
        try { gnssCb?.let { lm.unregisterGnssStatusCallback(it) } } catch (_: Exception) {}
        gnssCb = null
    }

    /** À rappeler après l'octroi des autorisations. */
    fun restartSensors() {
        if (users <= 0) return
        try { psl?.let { tm.listen(it, PhoneStateListener.LISTEN_NONE) } } catch (_: Exception) {}
        try { lm.removeUpdates(locL) } catch (_: Exception) {}
        try { gnssCb?.let { lm.unregisterGnssStatusCallback(it) } } catch (_: Exception) {}
        startPhone(); startLocation()
    }

    // ---------------------------------------------------------------- réseau mobile

    private fun startPhone() {
        val l = object : PhoneStateListener() {
            override fun onSignalStrengthsChanged(s: SignalStrength?) { if (s != null) parse(s) }
            override fun onServiceStateChanged(s: ServiceState?) {
                if (s == null) return
                val now = s.state == ServiceState.STATE_IN_SERVICE
                val was = inService
                inService = now; serviceKnown = true
                if (!now && was) offlineSince = System.currentTimeMillis()
                if (now && !was && offlineSince > 0 && System.currentTimeMillis() - offlineSince > 15000) {
                    fireBack("Le réseau mobile est revenu !")
                }
                try { operator = s.operatorAlphaLong ?: operator } catch (_: Exception) {}
            }
        }
        psl = l
        try {
            tm.listen(l, PhoneStateListener.LISTEN_SIGNAL_STRENGTHS or PhoneStateListener.LISTEN_SERVICE_STATE)
        } catch (_: Exception) {
            try { tm.listen(l, PhoneStateListener.LISTEN_SIGNAL_STRENGTHS) } catch (_: Exception) {}
        }
    }

    private fun readSignalNow() {
        if (Build.VERSION.SDK_INT >= 28) {
            try { tm.signalStrength?.let { parse(it) } } catch (_: Exception) {}
        }
        try { val op = tm.networkOperatorName; if (!op.isNullOrBlank()) operator = op } catch (_: Exception) {}
    }

    private fun valid(v: Int) = v != Int.MAX_VALUE && v != Int.MIN_VALUE && v < -20 && v > -150

    private fun parse(s: SignalStrength) {
        var d: Int? = null; var g: String? = null
        if (Build.VERSION.SDK_INT >= 29) {
            for (c in s.cellSignalStrengths) {
                val v = c.dbm
                if (!valid(v)) continue
                val gg = when (c) {
                    is CellSignalStrengthNr -> "5G"
                    is CellSignalStrengthLte -> "4G"
                    is CellSignalStrengthWcdma, is CellSignalStrengthTdscdma -> "3G"
                    is CellSignalStrengthGsm -> "2G"
                    else -> "2G"
                }
                // on garde la technologie la plus récente
                if (g == null || rank(gg) > rank(g)) { g = gg; d = v }
            }
        } else {
            val asu = s.gsmSignalStrength
            if (asu in 0..31) { d = -113 + 2 * asu }
            g = genFromType()
        }
        if (d == null) return
        val gg = g ?: genFromType()
        dbm = d; gen = gg; sigAt = System.currentTimeMillis()
        pct = quality(d, gg)
        if (pct > bestSession) bestSession = pct
        if (!serviceKnown) inService = true
    }

    private fun rank(g: String) = when (g) { "5G" -> 4; "4G" -> 3; "3G" -> 2; else -> 1 }

    private fun genFromType(): String {
        val t = try { tm.dataNetworkType } catch (_: Exception) { try { tm.networkType } catch (_: Exception) { 0 } }
        return when (t) {
            TelephonyManager.NETWORK_TYPE_NR -> "5G"
            TelephonyManager.NETWORK_TYPE_LTE, 19 -> "4G"
            TelephonyManager.NETWORK_TYPE_UMTS, TelephonyManager.NETWORK_TYPE_HSDPA, TelephonyManager.NETWORK_TYPE_HSUPA,
            TelephonyManager.NETWORK_TYPE_HSPA, TelephonyManager.NETWORK_TYPE_HSPAP, TelephonyManager.NETWORK_TYPE_EVDO_0,
            TelephonyManager.NETWORK_TYPE_EVDO_A, TelephonyManager.NETWORK_TYPE_EVDO_B, TelephonyManager.NETWORK_TYPE_TD_SCDMA -> "3G"
            TelephonyManager.NETWORK_TYPE_GPRS, TelephonyManager.NETWORK_TYPE_EDGE, TelephonyManager.NETWORK_TYPE_CDMA,
            TelephonyManager.NETWORK_TYPE_1xRTT, TelephonyManager.NETWORK_TYPE_GSM -> "2G"
            else -> "2G"
        }
    }

    fun quality(d: Int, g: String): Int {
        val lo: Int; val hi: Int
        if (g == "4G" || g == "5G") { lo = -125; hi = -80 } else { lo = -113; hi = -63 }
        return ((d - lo) * 100 / (hi - lo)).coerceIn(0, 100)
    }

    fun label(p: Int): String = when {
        p >= 75 -> "EXCELLENT"
        p >= 50 -> "BON"
        p >= 25 -> "FAIBLE"
        p > 0 -> "TRÈS FAIBLE"
        else -> "AUCUN SIGNAL"
    }

    /** Antennes voisines détectées (techno, dBm). */
    @SuppressLint("MissingPermission")
    private fun readCells() {
        try {
            val list: List<CellInfo> = tm.allCellInfo ?: return
            val out = ArrayList<Pair<String, Int>>()
            for (ci in list) {
                val p: Pair<String, Int>? = when {
                    ci is CellInfoLte -> "4G" to ci.cellSignalStrength.dbm
                    Build.VERSION.SDK_INT >= 29 && ci is CellInfoNr -> "5G" to ci.cellSignalStrength.dbm
                    ci is CellInfoWcdma -> "3G" to ci.cellSignalStrength.dbm
                    ci is CellInfoGsm -> "2G" to ci.cellSignalStrength.dbm
                    else -> null
                }
                if (p != null && valid(p.second)) out.add(p)
            }
            out.sortByDescending { quality(it.second, it.first) }
            neighbors = out
        } catch (_: Exception) {}
    }

    private fun readWifi() {
        try {
            if (transport == "Wi-Fi") {
                val wm = app.getSystemService(Context.WIFI_SERVICE) as WifiManager
                val r = wm.connectionInfo?.rssi
                wifiRssi = if (r != null && r > -127 && r < 0) r else null
            } else wifiRssi = null
        } catch (_: Exception) { wifiRssi = null }
    }

    // ---------------------------------------------------------------- Internet

    private fun startNet() {
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                val ok = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                transport = when {
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Données mobiles"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Câble"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH) -> "Bluetooth"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
                    else -> "Autre"
                }
                updateInternet(ok)
            }
            override fun onLost(network: Network) { transport = "Aucune"; updateInternet(false) }
        }
        netCb = cb
        try { cm.registerDefaultNetworkCallback(cb, h) } catch (_: Exception) {}
    }

    private fun updateInternet(ok: Boolean) {
        val was = internet
        internet = ok
        if (!ok && was) offlineSince = System.currentTimeMillis()
        if (!ok && offlineSince == 0L) offlineSince = System.currentTimeMillis()
        if (ok && !was && offlineSince > 0 && System.currentTimeMillis() - offlineSince > 15000) {
            fireBack("Internet est revenu ($transport) !")
        }
        if (ok) offlineSince = 0L
    }

    /** Demande au système de revérifier la connexion (relance la validation du réseau). */
    fun revalidate() {
        try {
            val n = cm.activeNetwork
            cm.reportNetworkConnectivity(n, false)
        } catch (_: Exception) {}
    }

    // ---------------------------------------------------------------- GPS & satellites

    @SuppressLint("MissingPermission")
    private fun startLocation() {
        try { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, locL, Looper.getMainLooper()) } catch (_: Exception) {}
        try {
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER))
                lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 5000L, 0f, locL, Looper.getMainLooper())
        } catch (_: Exception) {}
        try {
            if (loc == null) {
                val last = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                    ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                if (last != null) loc = last
            }
        } catch (_: Exception) {}
        val cb = object : GnssStatus.Callback() {
            override fun onSatelliteStatusChanged(status: GnssStatus) {
                val out = ArrayList<Sat>(status.satelliteCount)
                for (i in 0 until status.satelliteCount) {
                    out.add(Sat(status.getSvid(i), status.getConstellationType(i), status.getAzimuthDegrees(i),
                        status.getElevationDegrees(i), status.getCn0DbHz(i), status.usedInFix(i)))
                }
                sats = out; satsAt = System.currentTimeMillis()
            }
        }
        gnssCb = cb
        try { lm.registerGnssStatusCallback(cb, h) } catch (_: Exception) {}
    }

    private fun onLoc(l: Location) {
        // on préfère le GPS ; la position réseau sert seulement en attendant
        val cur = loc
        if (l.provider == LocationManager.NETWORK_PROVIDER && cur != null &&
            cur.provider == LocationManager.GPS_PROVIDER && System.currentTimeMillis() - locAt < 10000) return
        loc = l; locAt = System.currentTimeMillis()
        record(l)
    }

    // ---------------------------------------------------------------- carte du réseau

    private fun file() = File(app.filesDir, "carte_signal.csv")

    private fun record(l: Location) {
        if (!l.hasAccuracy() || l.accuracy > 60f) return
        val now = System.currentTimeMillis()
        // sans réseau du tout : on enregistre aussi (zone blanche = 0)
        val d: Int; val p: Int; val g: String
        if (fresh()) { d = dbm!!; p = pct; g = gen }
        else if (serviceKnown && !inService) { d = -140; p = 0; g = "—" }
        else return
        val last = lastSample
        if (last != null) {
            val r = FloatArray(1)
            Location.distanceBetween(last.lat, last.lon, l.latitude, l.longitude, r)
            if (r[0] < 20f && now - last.at < 60000) return
        }
        val s = Sample(l.latitude, l.longitude, d, p, g, now)
        lastSample = s
        synchronized(samples) {
            samples.add(s)
            if (samples.size > 30000) samples.subList(0, 5000).clear()
        }
        samplesVersion++
        try {
            file().appendText(String.format(java.util.Locale.US, "%.6f,%.6f,%d,%d,%s,%d\n", s.lat, s.lon, s.dbm, s.pct, s.gen, s.at))
        } catch (_: Exception) {}
    }

    private fun load() {
        try {
            val f = file(); if (!f.exists()) return
            val out = ArrayList<Sample>()
            f.forEachLine { line ->
                val a = line.split(',')
                if (a.size >= 6) try {
                    out.add(Sample(a[0].toDouble(), a[1].toDouble(), a[2].toInt(), a[3].toInt(), a[4], a[5].toLong()))
                } catch (_: Exception) {}
            }
            synchronized(samples) { samples.clear(); samples.addAll(out.takeLast(30000)) }
            samplesVersion++
        } catch (_: Exception) {}
    }

    fun clearMap() {
        synchronized(samples) { samples.clear() }
        lastSample = null; samplesVersion++
        try { file().delete() } catch (_: Exception) {}
    }

    fun snapshot(): List<Sample> = synchronized(samples) { ArrayList(samples) }

    /** Meilleur point de signal connu dans le rayon donné (cases de 40 m, moyenne des relevés). */
    fun bestSpot(radiusM: Float): Spot? {
        val c = loc ?: return null
        val cosLat = cos(Math.toRadians(c.latitude))
        val agg = HashMap<Long, DoubleArray>() // somme pct, n, somme lat, somme lon
        for (s in snapshot()) {
            val dx = (s.lon - c.longitude) * 111320.0 * cosLat
            val dy = (s.lat - c.latitude) * 110540.0
            if (dx * dx + dy * dy > radiusM.toDouble() * radiusM) continue
            val key = (kotlin.math.floor(dx / 40).toLong() shl 32) or (kotlin.math.floor(dy / 40).toLong() and 0xffffffffL)
            val a = agg.getOrPut(key) { DoubleArray(4) }
            a[0] = a[0] + s.pct.toDouble(); a[1] = a[1] + 1.0; a[2] = a[2] + s.lat; a[3] = a[3] + s.lon
        }
        var best: DoubleArray? = null; var bestScore = -1.0
        for (a in agg.values) {
            val avg = a[0] / a[1]
            val score = avg + kotlin.math.min(a[1], 4.0) // léger bonus aux cases mesurées plusieurs fois
            if (score > bestScore) { bestScore = score; best = a }
        }
        val b = best ?: return null
        val lat = b[2] / b[1]; val lon = b[3] / b[1]
        val r = FloatArray(2)
        Location.distanceBetween(c.latitude, c.longitude, lat, lon, r)
        return Spot(lat, lon, (b[0] / b[1]).toInt(), b[1].toInt(), r[0], ((r[1] + 360f) % 360f))
    }

    fun bearingName(deg: Float): String {
        val names = arrayOf("Nord", "Nord-Est", "Est", "Sud-Est", "Sud", "Sud-Ouest", "Ouest", "Nord-Ouest")
        return names[(((deg + 22.5f) % 360f) / 45f).toInt().coerceIn(0, 7)]
    }

    @Suppress("unused")
    private fun bearing(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val p1 = Math.toRadians(lat1); val p2 = Math.toRadians(lat2); val dl = Math.toRadians(lon2 - lon1)
        return (Math.toDegrees(atan2(sin(dl) * cos(p2), cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl))) + 360) % 360
    }
}
