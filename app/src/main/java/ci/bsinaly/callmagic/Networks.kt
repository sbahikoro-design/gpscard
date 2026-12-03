package ci.bsinaly.callmagic

import android.content.Context
import android.util.Base64
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.math.BigInteger
import java.nio.ByteBuffer
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECFieldFp
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPrivateKeySpec
import java.security.spec.ECPublicKeySpec
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Administrateur : son mot de passe n'est stocké nulle part. Il sert à recalculer une clé de signature
 * (PBKDF2 → clé EC P-256) dont seule la partie publique est dans l'application. Les réseaux et leurs
 * listes de membres sont signés avec cette clé : impossible de créer ou modifier un réseau sans le mot de passe.
 */
object Admin {
    private const val PUB_X = "908083b0cb40fce858725f86f639da909022909e7b6864b0373bf318346677d1"
    private const val PUB_Y = "2a237bab42b0b8a1a8cca85af19528558b09c95fb0f91e1a33d94d3c0d267a2b"
    private const val SALT = "BSCallMagic-admin-v6"
    private const val ITER = 250000

    @Volatile private var session: PrivateKey? = null
    @Volatile var failures = 0
    @Volatile var blockedUntil = 0L

    val loggedIn: Boolean get() = session != null
    fun logout() { session = null }

    private val params: ECParameterSpec by lazy {
        (KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair().public as ECPublicKey).params
    }

    val publicKey: PublicKey by lazy {
        KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(ECPoint(BigInteger(PUB_X, 16), BigInteger(PUB_Y, 16)), params))
    }

    /** Vérifie le mot de passe (calcul lourd : à appeler hors du fil principal). */
    fun login(password: String): Boolean {
        val now = System.currentTimeMillis()
        if (now < blockedUntil) return false
        val dk = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1")
            .generateSecret(PBEKeySpec(password.toCharArray(), SALT.toByteArray(), ITER, 256)).encoded
        val n = params.order
        val d = BigInteger(1, dk).mod(n.subtract(BigInteger.ONE)).add(BigInteger.ONE)
        val q = mul(d, params.generator) ?: return false
        val ok = q.affineX == BigInteger(PUB_X, 16) && q.affineY == BigInteger(PUB_Y, 16)
        if (ok) {
            session = KeyFactory.getInstance("EC").generatePrivate(ECPrivateKeySpec(d, params))
            failures = 0
        } else {
            failures++
            if (failures >= 5) blockedUntil = now + 30_000L * (failures - 4)
        }
        return ok
    }

    fun sign(data: ByteArray): ByteArray {
        val s = Signature.getInstance("SHA256withECDSA")
        s.initSign(session ?: throw IllegalStateException("administrateur non connecté")); s.update(data)
        return s.sign()
    }

    fun verify(data: ByteArray, sig: ByteArray): Boolean = try {
        val s = Signature.getInstance("SHA256withECDSA")
        s.initVerify(publicKey); s.update(data); s.verify(sig)
    } catch (e: Exception) { false }

    // Multiplication scalaire sur P-256 (seulement pour retrouver la clé à partir du mot de passe)
    private fun mul(k: BigInteger, g: ECPoint): ECPoint? {
        var r: ECPoint? = null
        var q: ECPoint? = g
        for (i in 0 until k.bitLength()) {
            if (k.testBit(i)) r = add(r, q)
            q = add(q, q)
        }
        return r
    }

    private fun add(a: ECPoint?, b: ECPoint?): ECPoint? {
        if (a == null) return b
        if (b == null) return a
        val p = (params.curve.field as ECFieldFp).p
        val x1 = a.affineX; val y1 = a.affineY; val x2 = b.affineX; val y2 = b.affineY
        val l: BigInteger = if (x1 == x2) {
            if (y1.add(y2).mod(p).signum() == 0) return null
            x1.pow(2).multiply(BigInteger.valueOf(3)).add(params.curve.a).multiply(y1.shiftLeft(1).modInverse(p)).mod(p)
        } else {
            y2.subtract(y1).multiply(x2.subtract(x1).modInverse(p)).mod(p)
        }
        val x3 = l.pow(2).subtract(x1).subtract(x2).mod(p)
        val y3 = l.multiply(x1.subtract(x3)).subtract(y1).mod(p)
        return ECPoint(x3, y3)
    }
}

/** Un membre d'un réseau d'échange. */
class Member(val code: String, val name: String, val pub: ByteArray, val role: Int) {
    val id: String get() = Identity.idOf(pub)
}

/** Certificat d'un réseau : nom + liste des membres, signé par l'administrateur. */
class NetCert(val netId: String, val name: String, val version: Long, val issued: Long, val members: List<Member>, val raw: ByteArray) {
    fun has(code: String) = members.any { it.code == code }
    fun memberById(id: String) = members.firstOrNull { it.id == id }
}

/**
 * Réseaux d'échange : groupes fermés créés par l'administrateur. Les messages du réseau voyagent
 * par tous les moyens (Wi-Fi, Bluetooth de proche en proche, facteur, passerelle Internet) ; chacun
 * est chiffré séparément pour chaque destinataire (À / Cc) : les relais et les non-destinataires ne lisent rien.
 */
object Networks {
    private const val FORMAT = 6
    private val certs = LinkedHashMap<String, NetCert>()
    private var app: Context? = null
    private val rnd = SecureRandom()

    fun init(c: Context) {
        if (app != null) return
        app = c.applicationContext
        try {
            val f = file()
            if (f.exists()) DataInputStream(f.inputStream().buffered()).use { d ->
                repeat(d.readInt()) { parse(d.getBytes())?.let { certs[it.netId] = it } }
            }
        } catch (_: Exception) {}
    }

    private fun file() = File(app!!.filesDir, "reseaux.bin")

    private fun save() {
        val list = synchronized(certs) { certs.values.map { it.raw } }
        try {
            val tmp = File(app!!.filesDir, "reseaux.tmp")
            DataOutputStream(tmp.outputStream().buffered()).use { o -> o.writeInt(list.size); for (r in list) o.putBytes(r) }
            tmp.renameTo(file())
        } catch (_: Exception) {}
    }

    fun all(): List<NetCert> = synchronized(certs) { certs.values.toList() }
    fun get(netId: String): NetCert? = synchronized(certs) { certs[netId] }
    /** Réseaux dont je suis membre. */
    fun mine(): List<NetCert> = all().filter { it.has(Hub.myCode()) }
    fun memberCodes(netId: String): List<String> = get(netId)?.members?.map { it.code } ?: emptyList()

    // ------------------------------------------------------------------ certificats

    private fun body(netId: String, name: String, version: Long, members: List<Member>) = pack {
        writeInt(FORMAT); putStr(netId); putStr(name); writeLong(version); writeLong(System.currentTimeMillis())
        writeInt(members.size)
        for (m in members) { putStr(m.code); putStr(m.name); putBytes(m.pub); writeByte(m.role) }
    }

    private fun parse(raw: ByteArray): NetCert? = try {
        val d = DataInputStream(ByteArrayInputStream(raw))
        val b = d.getBytes(); val sig = d.getBytes(1000)
        if (!Admin.verify(b, sig)) null else {
            val r = DataInputStream(ByteArrayInputStream(b))
            if (r.readInt() != FORMAT) null else {
                val id = r.getStr(); val name = r.getStr(); val v = r.readLong(); val issued = r.readLong()
                val n = r.readInt()
                val ms = ArrayList<Member>()
                repeat(n) {
                    val code = r.getStr(); val nm = r.getStr(); val pk = r.getBytes(1000); val role = r.readUnsignedByte()
                    if (Contacts.codeOf(Identity.idOf(pk)) == code) ms.add(Member(code, nm, pk, role))
                }
                NetCert(id, name, v, issued, ms, raw)
            }
        }
    } catch (e: Exception) { null }

    /** Administrateur : publie (crée ou met à jour) un réseau signé, qui se diffuse tout seul. */
    fun publish(netId: String, name: String, members: List<Member>): NetCert? {
        val v = (get(netId)?.version ?: 0L) + 1
        val b = body(netId, name, v, members)
        val raw = pack { putBytes(b); putBytes(Admin.sign(b)) }
        val cert = parse(raw) ?: return null
        apply(cert, announce = false)
        Courier.create(Envelope.NET_CERT, "#$netId", "", raw, 60)
        return cert
    }

    fun newNetId(): String = java.lang.Long.toHexString(rnd.nextLong()).padStart(16, '0')

    fun me(role: Int = 1) = Member(Hub.myCode(), Hub.myName(), Identity.publicKey, role)

    fun memberOf(c: Contact): Member? = c.pubKey()?.let { Member(Contacts.codeOf(Identity.idOf(it)), c.name, it, 0) }

    fun onCert(env: Envelope) {
        val cert = parse(env.payload) ?: return       // non signé par l'administrateur : ignoré
        apply(cert, announce = true)
    }

    private fun apply(cert: NetCert, announce: Boolean) {
        val me = Hub.myCode()
        var old: NetCert? = null
        synchronized(certs) {
            old = certs[cert.netId]
            if (old != null && old.version >= cert.version) return
            certs[cert.netId] = cert
        }
        save()
        // Tous les membres deviennent des contacts : on peut les joindre par tous les moyens
        if (cert.has(me)) for (m in cert.members) if (m.code != me) Contacts.ensureMember(m.id, m.name, m.code, m.pub)
        val wasIn = old?.has(me) == true
        val isIn = cert.has(me)
        if (announce) Hub.main.post {
            when {
                isIn && !wasIn -> {
                    Hub.addSystem("🛰 Vous avez été ajouté au réseau « ${cert.name} » (${cert.members.size} membres).", "net:${cert.netId}")
                    HubService.instance?.notifySimple("🛰 Nouveau réseau", "Vous faites partie du réseau « ${cert.name} ».")
                }
                !isIn && wasIn -> Hub.addSystem("🛰 Vous ne faites plus partie du réseau « ${cert.name} ».", "net:${cert.netId}")
                isIn -> Hub.addSystem("🛰 Réseau « ${cert.name} » mis à jour : ${cert.members.size} membres.", "net:${cert.netId}")
            }
        }
        Hub.changed()
    }

    // ------------------------------------------------------------------ messages du réseau

    /** Envoie un message (texte ou vocal) au réseau ; [to] et [cc] vides = tous les membres. */
    fun send(netId: String, to: List<String>, cc: List<String>, text: String?, voice: File?, durationMs: Int): String? {
        val cert = get(netId) ?: return "Réseau inconnu."
        val me = Hub.myCode()
        if (!cert.has(me)) return "Vous n'êtes pas membre de ce réseau."
        val wanted = (to + cc).toSet()
        val recips = cert.members.filter { it.code != me && (wanted.isEmpty() || it.code in wanted) }
        if (recips.isEmpty()) return "Aucun destinataire."
        val audio = voice?.let { try { it.readBytes() } catch (_: Exception) { null } }
        if (voice != null && (audio == null || audio.size > 600_000)) return "Message vocal trop long."
        val key = rnd.nextLong()
        val envId = Courier.newId()
        val ctx = ByteBuffer.allocate(8).putLong(envId).array()
        val bodyB = pack {
            writeByte(if (audio != null) Proto.VOICE else Proto.TEXT); writeLong(key); putStr(Hub.myName())
            putStr(to.joinToString(",")); putStr(cc.joinToString(","))
            if (audio != null) { writeInt(durationMs); putBytes(audio) } else putStr(text ?: "")
        }
        val inner = Identity.signedPack(bodyB, ctx)
        val k = ByteArray(32).also { rnd.nextBytes(it) }
        val nonce = ByteArray(12).also { rnd.nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(k, "AES"), GCMParameterSpec(128, nonce))
        c.updateAAD(ctx)
        val ct = c.doFinal(inner)
        val payload = pack {
            putStr(netId); writeInt(recips.size)
            for (r in recips) { putStr(r.code); putBytes(Identity.seal(r.pub, k, ctx)) }
            write(nonce); putBytes(ct)
        }
        Courier.create(Envelope.NET_MSG, "#$netId", "", payload, 7, envId)
        val dest = File(Hub.voiceDir(), "$key.m4a")
        if (audio != null) try { dest.writeBytes(audio); voice?.delete() } catch (_: Exception) {}
        Hub.addNetLocal(Msg(key, true, Hub.myId, Hub.myName(), "net:$netId", text ?: "", if (audio != null) Msg.K_VOICE else Msg.K_TEXT,
            fileRef = if (audio != null) dest.absolutePath else null, durationMs = durationMs, via = "Réseau",
            status = "📮 Envoyé à ${recips.size} membre(s)", extra = header(cert, to, cc)))
        return null
    }

    fun header(cert: NetCert, to: List<String>, cc: List<String>): String {
        fun names(l: List<String>) = l.mapNotNull { code -> cert.members.firstOrNull { it.code == code }?.name }.joinToString(", ")
        return when {
            to.isEmpty() && cc.isEmpty() -> "À : tout le réseau"
            cc.isEmpty() -> "À : ${names(to)}"
            to.isEmpty() -> "Cc : ${names(cc)}"
            else -> "À : ${names(to)}  ·  Cc : ${names(cc)}"
        }
    }

    fun onMsg(env: Envelope) {
        val d = DataInputStream(ByteArrayInputStream(env.payload))
        val netId = d.getStr()
        val cert = get(netId) ?: return
        val me = Hub.myCode()
        val n = d.readInt(); if (n < 0 || n > 5000) return
        var sealedK: ByteArray? = null
        repeat(n) { val code = d.getStr(); val s = d.getBytes(2000); if (code == me) sealedK = s }
        val nonce = ByteArray(12); d.readFully(nonce)
        val ct = d.getBytes()
        val sk = sealedK ?: return                      // pas destinataire : on transporte sans lire
        val ctx = env.idBytes
        val k = Identity.open(sk, ctx) ?: return
        val inner = try {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, SecretKeySpec(k, "AES"), GCMParameterSpec(128, nonce))
            c.updateAAD(ctx); c.doFinal(ct)
        } catch (e: Exception) { return }
        val (b, _) = Identity.openSigned(inner, ctx, env.origin) ?: return
        val sender = cert.memberById(env.origin) ?: return     // seul un membre peut écrire au réseau
        val r = DataInputStream(ByteArrayInputStream(b))
        val type = r.readUnsignedByte(); val key = r.readLong(); val name = r.getStr()
        val to = r.getStr().split(',').filter { it.isNotEmpty() }
        val cc = r.getStr().split(',').filter { it.isNotEmpty() }
        val head = header(cert, to, cc) + if (me in cc) "  (vous êtes en copie)" else ""
        if (type == Proto.VOICE) {
            val dur = r.readInt(); val audio = r.getBytes(6_000_000)
            val f = File(Hub.voiceDir(), "$key.m4a")
            try { f.writeBytes(audio) } catch (_: Exception) { return }
            Hub.deliverNet(Msg(key, false, env.origin, name.ifBlank { sender.name }, "net:$netId", "", Msg.K_VOICE, fileRef = f.absolutePath,
                durationMs = dur, via = "Réseau « ${cert.name} »", time = env.created, extra = head))
        } else {
            Hub.deliverNet(Msg(key, false, env.origin, name.ifBlank { sender.name }, "net:$netId", r.getStr(), Msg.K_TEXT,
                via = "Réseau « ${cert.name} »", time = env.created, extra = head))
        }
    }
}

@Suppress("unused")
private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
