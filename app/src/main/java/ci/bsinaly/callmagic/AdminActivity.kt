package ci.bsinaly.callmagic

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout

/** 👑 Mode administrateur : créer les réseaux d'échange et choisir qui en fait partie. */
class AdminActivity : BaseActivity() {

    private lateinit var body: LinearLayout
    private val observer: () -> Unit = { render() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Hub.init(this); HubService.start(this)
        val root = Ui.screen(this)
        root.addView(Ui.title(this, "👑 Administration"))
        root.addView(Ui.text(this,
            "L'administrateur crée des réseaux d'échange et choisit leurs membres. La liste est signée avec la clé " +
            "de l'administrateur et se transmet toute seule de téléphone en téléphone et par Internet : personne d'autre ne peut la modifier.", 13f, Ui.MUTED))
        body = Ui.vertical(this)
        root.addView(body)
    }

    override fun onResume() { super.onResume(); Hub.observe(observer); render() }
    override fun onPause() { super.onPause(); Hub.unobserve(observer) }

    private fun render() {
        body.removeAllViews()
        if (!Admin.loggedIn) { loginForm(); return }
        body.addView(Ui.text(this, "✅ Administrateur connecté sur ce téléphone", 15f, Ui.GOLD, true), Ui.lp(this, top = 16))
        body.addView(Ui.button(this, "➕  Créer un réseau d'échange", Ui.GREEN) { create() }, Ui.lp(this, top = 12))
        body.addView(Ui.text(this, "Réseaux", 18f, Ui.GOLD, true), Ui.lp(this, top = 20))
        val all = Networks.all()
        if (all.isEmpty()) body.addView(Ui.text(this, "Aucun réseau pour l'instant.", 14f, Ui.MUTED), Ui.lp(this, top = 6))
        for (n in all) {
            val card = Ui.card(this)
            card.addView(Ui.text(this, "🛰 ${n.name}", 17f, Ui.TEXT, true))
            card.addView(Ui.text(this, "${n.members.size} membre(s) : " + n.members.joinToString(", ") { it.name + if (it.role == 1) " 👑" else "" }, 13f, Ui.MUTED), Ui.lp(this, top = 4))
            card.addView(Ui.text(this, "Version ${n.version} · se diffuse de proche en proche et par Internet", 11f, Ui.MUTED), Ui.lp(this, top = 2))
            card.setOnClickListener { manage(n) }
            body.addView(card, Ui.lp(this, top = 8))
        }
        body.addView(Ui.button(this, "🔓  Se déconnecter du mode administrateur", Ui.GREY) { Admin.logout(); render() }, Ui.lp(this, top = 24))
    }

    private fun loginForm() {
        val pw = EditText(this).apply {
            hint = "Mot de passe administrateur"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setTextColor(Ui.TEXT); setHintTextColor(Ui.MUTED); textSize = 17f
        }
        body.addView(pw, Ui.lp(this, top = 20))
        val btn = Ui.button(this, "🔑  Se connecter", Ui.GREEN) {}
        btn.setOnClickListener {
            val wait = Admin.blockedUntil - System.currentTimeMillis()
            if (wait > 0) { Ui.toast(this, "Trop d'essais. Réessayez dans ${wait / 1000 + 1} s."); return@setOnClickListener }
            btn.isEnabled = false; btn.text = "⏳ Vérification…"
            val p = pw.text.toString()
            Thread({
                val ok = try { Admin.login(p) } catch (_: Exception) { false }
                runOnUiThread {
                    if (ok) { Ui.toast(this, "Bienvenue, administrateur."); render() }
                    else { btn.isEnabled = true; btn.text = "🔑  Se connecter"; Ui.toast(this, "Mot de passe incorrect.") }
                }
            }, "admin-login").start()
        }
        body.addView(btn, Ui.lp(this, top = 10))
        body.addView(Ui.text(this, "Le mot de passe n'est enregistré nulle part : il est redemandé à chaque ouverture.", 12f, Ui.MUTED), Ui.lp(this, top = 8))
    }

    private fun create() {
        val e = EditText(this).apply { hint = "ex. DRNO ANADER, Famille, Équipe terrain…"; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS }
        AlertDialog.Builder(this).setTitle("Nom du réseau").setView(e)
            .setPositiveButton("Créer") { _, _ ->
                val name = e.text.toString().trim()
                if (name.isEmpty()) return@setPositiveButton
                val cert = Networks.publish(Networks.newNetId(), name, listOf(Networks.me(role = 1)))
                if (cert == null) { Ui.toast(this, "Création impossible."); return@setPositiveButton }
                render(); addMembers(cert)
            }.setNegativeButton("Annuler", null).show()
    }

    private fun manage(n: NetCert) {
        val items = arrayOf("➕ Ajouter des personnes", "➖ Retirer des personnes", "✏ Renommer", "💬 Ouvrir la conversation du réseau", "📤 Rediffuser la liste")
        AlertDialog.Builder(this).setTitle("🛰 ${n.name}").setItems(items) { _, i ->
            when (i) {
                0 -> addMembers(n)
                1 -> removeMembers(n)
                2 -> rename(n)
                3 -> if (n.has(Hub.myCode())) startActivity(Intent(this, ChatActivity::class.java).putExtra(ChatActivity.EXTRA_TARGET, "net:${n.netId}"))
                     else Ui.toast(this, "Ce téléphone n'est pas membre de ce réseau.")
                4 -> { Networks.publish(n.netId, n.name, n.members); Ui.toast(this, "Liste rediffusée."); render() }
            }
        }.setNegativeButton("Fermer", null).show()
    }

    private fun addMembers(n0: NetCert) {
        val n = Networks.get(n0.netId) ?: n0
        val me = Hub.myCode()
        val cands = Contacts.directory().filter { it.pubKey() != null && !n.has(Contacts.codeOf(Identity.idOf(it.pubKey()!!))) }
        if (cands.isEmpty()) {
            AlertDialog.Builder(this).setTitle("Personne à ajouter")
                .setMessage("Pour ajouter quelqu'un, son téléphone doit avoir été rencontré au moins une fois (Wi-Fi, Bluetooth ou Internet avec son code BS) : " +
                    "c'est ce qui permet de connaître sa clé et de chiffrer les messages pour lui.").setPositiveButton("OK", null).show()
            return
        }
        val labels = cands.map { c -> "${c.name}\n      ${Contacts.access(c).firstOrNull()?.label ?: "⚫ hors de portée"}" }.toTypedArray()
        val sel = BooleanArray(cands.size)
        AlertDialog.Builder(this).setTitle("Ajouter au réseau « ${n.name} »")
            .setMultiChoiceItems(labels, sel) { _, i, v -> sel[i] = v }
            .setPositiveButton("Ajouter") { _, _ ->
                val add = cands.filterIndexed { i, _ -> sel[i] }.mapNotNull { Networks.memberOf(it) }.filter { it.code != me && !n.has(it.code) }
                if (add.isEmpty()) return@setPositiveButton
                Networks.publish(n.netId, n.name, n.members + add)
                Ui.toast(this, "${add.size} personne(s) ajoutée(s). La liste part vers tout le réseau.")
                render()
            }.setNegativeButton("Annuler", null).show()
    }

    private fun removeMembers(n0: NetCert) {
        val n = Networks.get(n0.netId) ?: n0
        val ms = n.members.filter { it.role != 1 }
        if (ms.isEmpty()) { Ui.toast(this, "Aucun membre à retirer."); return }
        val sel = BooleanArray(ms.size)
        AlertDialog.Builder(this).setTitle("Retirer du réseau « ${n.name} »")
            .setMultiChoiceItems(ms.map { it.name }.toTypedArray(), sel) { _, i, v -> sel[i] = v }
            .setPositiveButton("Retirer") { _, _ ->
                val out = ms.filterIndexed { i, _ -> sel[i] }.map { it.code }.toSet()
                if (out.isEmpty()) return@setPositiveButton
                Networks.publish(n.netId, n.name, n.members.filter { it.code !in out })
                Ui.toast(this, "${out.size} personne(s) retirée(s) : ils ne pourront plus lire les nouveaux messages.")
                render()
            }.setNegativeButton("Annuler", null).show()
    }

    private fun rename(n: NetCert) {
        val e = EditText(this).apply { setText(n.name); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS }
        AlertDialog.Builder(this).setTitle("Nouveau nom").setView(e)
            .setPositiveButton("OK") { _, _ ->
                val name = e.text.toString().trim()
                if (name.isNotEmpty()) { Networks.publish(n.netId, name, n.members); render() }
            }.setNegativeButton("Annuler", null).show()
    }
}
