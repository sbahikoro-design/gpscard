package com.bsinaly.bsbtremote

import android.annotation.SuppressLint
import android.bluetooth.*
import android.content.Context
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/**
 * Le téléphone se présente comme un vrai périphérique Bluetooth (profil HID, Android 9+) :
 * clavier + souris + touches télé + manette. Rien à installer sur la télé ou le PC.
 */
@SuppressLint("MissingPermission")
object Hid {
    private const val KB = 1
    private const val MOUSE = 2
    private const val CONS = 3
    private const val PAD = 4

    private val D_REMOTE = intArrayOf(
        // Clavier
        0x05, 0x01, 0x09, 0x06, 0xA1, 0x01, 0x85, KB,
        0x05, 0x07, 0x19, 0xE0, 0x29, 0xE7, 0x15, 0x00, 0x25, 0x01, 0x75, 0x01, 0x95, 0x08, 0x81, 0x02,
        0x75, 0x08, 0x95, 0x01, 0x81, 0x01,
        0x05, 0x08, 0x19, 0x01, 0x29, 0x05, 0x75, 0x01, 0x95, 0x05, 0x91, 0x02, 0x75, 0x03, 0x95, 0x01, 0x91, 0x01,
        0x05, 0x07, 0x19, 0x00, 0x2A, 0xFF, 0x00, 0x15, 0x00, 0x26, 0xFF, 0x00, 0x75, 0x08, 0x95, 0x06, 0x81, 0x00, 0xC0,
        // Souris
        0x05, 0x01, 0x09, 0x02, 0xA1, 0x01, 0x85, MOUSE, 0x09, 0x01, 0xA1, 0x00,
        0x05, 0x09, 0x19, 0x01, 0x29, 0x05, 0x15, 0x00, 0x25, 0x01, 0x95, 0x05, 0x75, 0x01, 0x81, 0x02,
        0x95, 0x01, 0x75, 0x03, 0x81, 0x01,
        0x05, 0x01, 0x09, 0x30, 0x09, 0x31, 0x09, 0x38, 0x15, 0x81, 0x25, 0x7F, 0x75, 0x08, 0x95, 0x03, 0x81, 0x06,
        0xC0, 0xC0,
        // Touches télé / multimédia
        0x05, 0x0C, 0x09, 0x01, 0xA1, 0x01, 0x85, CONS,
        0x15, 0x00, 0x26, 0xFF, 0x03, 0x19, 0x00, 0x2A, 0xFF, 0x03, 0x75, 0x10, 0x95, 0x01, 0x81, 0x00, 0xC0
    )
    private val D_PAD = intArrayOf(
        // Manette : 16 boutons, croix, 2 sticks, 2 gâchettes
        0x05, 0x01, 0x09, 0x05, 0xA1, 0x01, 0x85, PAD,
        0x05, 0x09, 0x19, 0x01, 0x29, 0x10, 0x15, 0x00, 0x25, 0x01, 0x75, 0x01, 0x95, 0x10, 0x81, 0x02,
        0x05, 0x01, 0x09, 0x39, 0x15, 0x00, 0x25, 0x07, 0x35, 0x00, 0x46, 0x3B, 0x01, 0x65, 0x14,
        0x75, 0x04, 0x95, 0x01, 0x81, 0x42, 0x45, 0x00, 0x65, 0x00, 0x75, 0x04, 0x95, 0x01, 0x81, 0x01,
        0x09, 0x30, 0x09, 0x31, 0x09, 0x32, 0x09, 0x35, 0x15, 0x00, 0x26, 0xFF, 0x00, 0x75, 0x08, 0x95, 0x04, 0x81, 0x02,
        0x05, 0x02, 0x09, 0xC5, 0x09, 0xC4, 0x95, 0x02, 0x81, 0x02, 0xC0
    )

    @Volatile private var hid: BluetoothHidDevice? = null
    @Volatile var host: BluetoothDevice? = null
    @Volatile var registered = false
    @Volatile var state = "Bluetooth non démarré"
    @Volatile private var starting = false
    @Volatile private var rereg = false
    @Volatile private var wanted: BluetoothDevice? = null
    @Volatile private var profilePad = false
    private lateinit var ctx: Context
    private val cbExec = Executors.newSingleThreadExecutor()
    private val tx = Executors.newSingleThreadExecutor()
    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    fun listen(l: () -> Unit) { listeners.add(l) }
    fun unlisten(l: () -> Unit) { listeners.remove(l) }
    private fun say(s: String) { state = s; listeners.forEach { it() } }

    fun init(c: Context) { ctx = c.applicationContext }
    val prefs by lazy { ctx.getSharedPreferences("bsbt", Context.MODE_PRIVATE) }
    val adapter: BluetoothAdapter? get() = (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
    val ready get() = registered && host != null

    fun name(d: BluetoothDevice?): String = try { d?.name ?: d?.address ?: "appareil" } catch (_: Exception) { "appareil" }
    private fun looksPc(d: BluetoothDevice) = try {
        d.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.COMPUTER
    } catch (_: Exception) { false }

    /** Vrai si l'appareil connecté est un PC (reconnu tout seul, modifiable à la main). */
    var isPc: Boolean
        get() = host?.let { prefs.getBoolean("pc_" + it.address, looksPc(it)) } ?: prefs.getBoolean("pc", false)
        set(v) { prefs.edit().putBoolean("pc", v).also { e -> host?.let { e.putBoolean("pc_" + it.address, v) } }.apply() }
    var azerty: Boolean
        get() = prefs.getBoolean(if (isPc) "az_pc" else "az_tv", isPc)
        set(v) = prefs.edit().putBoolean(if (isPc) "az_pc" else "az_tv", v).apply()
    var padOnly: Boolean
        get() = prefs.getBoolean("padOnly", false)
        set(v) { prefs.edit().putBoolean("padOnly", v).apply(); rereg = true
            try { if (registered) hid?.unregisterApp() else register() } catch (_: Exception) {} }

    fun start() {
        val a = adapter ?: return say("Ce téléphone n'a pas de Bluetooth")
        val on = try { a.isEnabled } catch (_: Exception) { false }
        if (!on) return say("Bluetooth désactivé")
        if (hid != null) { if (!registered) register(); return }
        if (starting) return
        starting = true
        say("Démarrage…")
        val ok = try { a.getProfileProxy(ctx, svc, BluetoothProfile.HID_DEVICE) } catch (_: Exception) { false }
        if (!ok) { starting = false; say("Ce téléphone bloque le mode télécommande Bluetooth (HID)") }
    }

    private val svc = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(p: Int, proxy: BluetoothProfile) { starting = false; hid = proxy as BluetoothHidDevice; register() }
        override fun onServiceDisconnected(p: Int) { lost() }
    }

    /** Bluetooth coupé ou service arrêté. */
    fun lost() { starting = false; hid = null; registered = false; host = null; say("Bluetooth arrêté") }

    private fun register() {
        val h = hid ?: return
        val only = padOnly
        val d = (if (only) D_PAD else D_REMOTE + D_PAD).map { it.toByte() }.toByteArray()
        val sub = if (only) BluetoothHidDevice.SUBCLASS2_GAMEPAD
        else (BluetoothHidDevice.SUBCLASS1_COMBO.toInt() or BluetoothHidDevice.SUBCLASS2_GAMEPAD.toInt()).toByte()
        val sdp = BluetoothHidDeviceAppSdpSettings("BS BT REMOTE", "Telecommande et manette", "BSINALY", sub, d)
        val qos = BluetoothHidDeviceAppQosSettings(BluetoothHidDeviceAppQosSettings.SERVICE_BEST_EFFORT, 800, 9, 0, 11250, -1)
        profilePad = only
        try {
            if (!h.registerApp(sdp, null, qos, cbExec, cb))
                say("Bluetooth occupé : fermez les autres applis télécommande/clavier (ex. BS MAGIC KEYBOARD)")
        } catch (e: Exception) { say("Erreur Bluetooth : ${e.message}") }
    }

    private val cb = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(dev: BluetoothDevice?, reg: Boolean) {
            registered = reg
            if (!reg) { host = null; if (rereg) { rereg = false; register() } else say("Télécommande arrêtée"); return }
            rereg = false
            say("Prêt à se connecter")
            val d = wanted ?: dev ?: prefs.getString("last", null)?.let { try { adapter?.getRemoteDevice(it) } catch (_: Exception) { null } }
            wanted = null
            if (d != null) try { if (d.bondState == BluetoothDevice.BOND_BONDED) hid?.connect(d) } catch (_: Exception) {}
        }
        private var trying: String? = null
        override fun onConnectionStateChanged(d: BluetoothDevice?, s: Int) {
            when (s) {
                BluetoothProfile.STATE_CONNECTED -> {
                    host = d; trying = null; lastKeys = emptyList(); lastMask = 0
                    prefs.edit().putString("last", d?.address).apply()
                    say("Connecté : ${name(d)}")
                }
                BluetoothProfile.STATE_CONNECTING -> { trying = d?.address; say("Connexion à ${name(d)}…") }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    if (host != null && host?.address != d?.address) return
                    val failed = trying != null && host == null
                    host = null; trying = null
                    say(if (failed) "${name(d)} ne répond pas" else "Déconnecté")
                }
            }
        }
        override fun onVirtualCableUnplug(d: BluetoothDevice?) { host = null; say("Déconnecté") }
        override fun onGetReport(d: BluetoothDevice?, type: Byte, id: Byte, size: Int) {
            val data = when (id.toInt()) { MOUSE -> ByteArray(4); CONS -> ByteArray(2); PAD -> idlePad(); else -> ByteArray(8) }
            try { hid?.replyReport(d, type, id, data) } catch (_: Exception) {}
        }
        override fun onSetReport(d: BluetoothDevice?, type: Byte, id: Byte, data: ByteArray?) {
            try { hid?.reportError(d, BluetoothHidDevice.ERROR_RSP_SUCCESS) } catch (_: Exception) {}
        }
    }

    fun bonded(): List<BluetoothDevice> = try {
        adapter?.bondedDevices.orEmpty().filter {
            val m = it.bluetoothClass?.majorDeviceClass
            m != BluetoothClass.Device.Major.WEARABLE && m != BluetoothClass.Device.Major.PERIPHERAL
        }.sortedWith(compareBy<BluetoothDevice>({ it.address != prefs.getString("last", "") }, { name(it) }))
    } catch (_: Exception) { emptyList() }

    fun connect(d: BluetoothDevice) {
        try {
            adapter?.cancelDiscovery()
            if (d.bondState != BluetoothDevice.BOND_BONDED) {
                say("Association avec ${name(d)} : acceptez des deux côtés")
                wantBond = d.address
                d.createBond()
                return
            }
            val h = hid
            if (h == null || !registered) { wanted = d; start(); return }
            say("Connexion à ${name(d)}…")
            host?.let { if (it.address != d.address) { h.disconnect(it); host = null } }
            h.connect(d)
        } catch (e: Exception) { say("Échec : ${e.message}") }
    }
    @Volatile private var wantBond: String? = null
    fun onBond(d: BluetoothDevice, s: Int) {
        if (d.address != wantBond) return
        if (s == BluetoothDevice.BOND_BONDED) { wantBond = null; if (host == null) connect(d) }
        else if (s == BluetoothDevice.BOND_NONE) { wantBond = null; say("Association refusée par ${name(d)}") }
    }
    fun disconnect() { try { host?.let { hid?.disconnect(it) } } catch (_: Exception) {} }
    fun stop() {
        try { hid?.unregisterApp() } catch (_: Exception) {}
        try { hid?.let { adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, it) } } catch (_: Exception) {}
        lost()
    }

    // ------------------------------------------------------------ envoi
    private fun send(id: Int, b: ByteArray) {
        if (profilePad && id != PAD) return
        val h = hid ?: return
        val d = host ?: return
        try { h.sendReport(d, id, b) } catch (_: Exception) {}
    }
    private fun pause(ms: Long) = Thread.sleep(ms)
    private fun kb(mod: Int, codes: List<Int>) {
        val b = ByteArray(8); b[0] = mod.toByte()
        codes.take(6).forEachIndexed { i, c -> b[2 + i] = c.toByte() }
        send(KB, b)
    }
    private fun tapNow(code: Int, mod: Int, hold: Long = 12) { kb(mod, if (code == 0) emptyList() else listOf(code)); pause(hold); kb(0, emptyList()); pause(8) }
    fun tap(code: Int, mod: Int = 0) = tx.execute { tapNow(code, mod, 25) }
    private fun consNow(c: Int) { send(CONS, byteArrayOf(c.toByte(), (c shr 8).toByte())); pause(40); send(CONS, byteArrayOf(0, 0)); pause(10) }
    fun cons(c: Int) = tx.execute { consNow(c) }
    fun text(s: String, enter: Boolean = false) { val az = azerty; tx.execute {
        for (k in Keys.strokes(s, az)) tapNow(k.code, k.mod)
        if (enter) { pause(250); tapNow(0x28, 0) }
    } }
    /** Attend avant les commandes suivantes (menus qui s'ouvrent). */
    fun delay(ms: Long) = tx.execute { pause(ms) }

    private var lastKeys: List<Int> = emptyList()
    private var lastMask = 0
    /** Touches maintenues (mode jeu clavier). Codes >= 0xE0 : Ctrl, Maj, Alt… */
    fun hold(codes: Set<Int>, mouse: Int) {
        val l = codes.sorted()
        if (l != lastKeys) {
            lastKeys = l
            tx.execute { kb(l.filter { it >= 0xE0 }.fold(0) { m, c -> m or (1 shl (c - 0xE0)) }, l.filter { it in 1 until 0xE0 }) }
        }
        if (mouse != lastMask) buttons(mouse)
    }
    fun buttons(m: Int) { lastMask = m; tx.execute { send(MOUSE, byteArrayOf(m.toByte(), 0, 0, 0)) } }
    fun click(m: Int) { tx.execute { send(MOUSE, byteArrayOf(m.toByte(), 0, 0, 0)); pause(25); send(MOUSE, ByteArray(4)) } }
    private val mvLock = Any()
    private var mx = 0; private var my = 0; private var mw = 0; private var mvQueued = false
    /** Les déplacements en attente sont regroupés : le pointeur ne prend jamais de retard. */
    fun move(dx: Int, dy: Int, wheel: Int = 0) {
        synchronized(mvLock) { mx += dx; my += dy; mw += wheel; if (mvQueued) return; mvQueued = true }
        tx.execute {
            var x: Int; var y: Int; var w: Int
            synchronized(mvLock) { x = mx; y = my; w = mw; mx = 0; my = 0; mw = 0; mvQueued = false }
            while (x != 0 || y != 0 || w != 0) {
                val a = x.coerceIn(-127, 127); val b = y.coerceIn(-127, 127); val c = w.coerceIn(-127, 127)
                send(MOUSE, byteArrayOf(lastMask.toByte(), a.toByte(), b.toByte(), c.toByte()))
                x -= a; y -= b; w -= c
            }
        }
    }

    private fun idlePad() = byteArrayOf(0, 0, 8, -128, -128, -128, -128, 0, 0)
    private var lastPad = idlePad()
    @Volatile private var latest = idlePad()
    @Volatile private var axisQueued = false
    /** hat : 0-7 (haut, sens horaire) ou 8 = relâché ; axes -1..1 ; gâchettes 0..1 */
    fun pad(btn: Int, hat: Int, lx: Float, ly: Float, rx: Float, ry: Float, l2: Float, r2: Float) {
        fun ax(v: Float) = (128 + v * 127.5f).toInt().coerceIn(0, 255).toByte()
        fun tr(v: Float) = (v * 255).toInt().coerceIn(0, 255).toByte()
        val b = byteArrayOf(btn.toByte(), (btn shr 8).toByte(), hat.toByte(), ax(lx), ax(ly), ax(rx), ax(ry), tr(l2), tr(r2))
        if (b.contentEquals(lastPad)) return
        val urgent = b[0] != lastPad[0] || b[1] != lastPad[1] || b[2] != lastPad[2]
        lastPad = b; latest = b
        if (urgent) tx.execute { send(PAD, b) }
        else if (!axisQueued) { axisQueued = true; tx.execute { axisQueued = false; send(PAD, latest) } }
    }
    fun releaseAll() {
        lastPad = idlePad(); latest = lastPad; lastKeys = emptyList(); lastMask = 0
        tx.execute { send(PAD, idlePad()); kb(0, emptyList()); send(MOUSE, ByteArray(4)) }
    }

    // ------------------------------------------------------------ commandes de télécommande
    fun act(a: String) {
        val pc = isPc
        when (a) {
            "up" -> tap(0x52); "down" -> tap(0x51); "left" -> tap(0x50); "right" -> tap(0x4F); "ok" -> tap(0x28)
            "back" -> if (pc) tap(0x29) else cons(0x224)
            "home" -> if (pc) tap(0, Mod.WIN) else cons(0x223)
            "menu" -> if (pc) tap(0x65) else cons(0x40)
            "power" -> cons(if (pc) 0x32 else 0x30)
            "vol+" -> cons(0xE9); "vol-" -> cons(0xEA); "mute" -> cons(0xE2)
            "ch+" -> cons(0x9C); "ch-" -> cons(0x9D)
            "play" -> cons(0xCD); "next" -> cons(0xB5); "prev" -> cons(0xB6); "ff" -> cons(0xB3); "rw" -> cons(0xB4); "stop" -> cons(0xB7)
            "search" -> if (pc) tap(0x16, Mod.WIN) else cons(0x221)
            "guide" -> cons(0x8D); "info" -> cons(0x60); "recent" -> if (pc) tap(0x2B, Mod.WIN) else cons(0x1A2); "cc" -> cons(0x61)
            "assist" -> cons(0xCF)
            "red" -> cons(0x69); "green" -> cons(0x6A); "blue" -> cons(0x6B); "yellow" -> cons(0x6C)
            else -> if (a.length == 1 && a[0].isDigit()) tap(if (a == "0") 0x27 else 0x1D + a.toInt())
        }
    }
    fun combo(k: String, mod: Int) { Keys.stroke(k, azerty)?.let { tap(it.code, it.mod or mod) } }
}
