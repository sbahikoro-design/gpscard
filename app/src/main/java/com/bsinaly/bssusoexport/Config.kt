package com.bsinaly.bssusoexport

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONObject

/** Réglages. Le login et le mot de passe sont chiffrés (EncryptedSharedPreferences), jamais écrits ailleurs. */
data class Config(
    val server: String,
    val workspace: String,
    val login: String,
    val password: String,
    val from: Int,
    val to: Int,
    val versions: String,      // toutes | derniere | liste
    val versionList: String,   // ex. « 3, 5, 7 »
    val format: String,        // SPSS | STATA | Tabular
    val folder: String,
    val auto: Boolean,
    val hour: Int,
    val minute: Int,
    val overrides: Map<String, Boolean>,
) {
    val ready get() = server.isNotBlank() && workspace.isNotBlank() && login.isNotBlank() && password.isNotBlank()

    fun checked(q: Questionnaire): Boolean = overrides[q.id] ?: autoChecked(q)
    fun autoChecked(q: Questionnaire): Boolean = q.number?.let { it in from..to } ?: false

    fun wantedVersions(): Set<Long> = versionList.split(',', ';', ' ').mapNotNull { it.trim().toLongOrNull() }.toSet()

    /** Questionnaires cochés, puis versions retenues selon le réglage. */
    fun select(all: List<Questionnaire>): List<Questionnaire> {
        val picked = all.filter { checked(it) }
        val byForm = picked.groupBy { it.id }
        val keep = when (versions) {
            "derniere" -> byForm.values.map { l -> l.maxBy { it.version } }
            "liste" -> { val w = wantedVersions(); picked.filter { it.version in w } }
            else -> picked
        }
        return keep.sortedWith(compareBy<Questionnaire>({ it.number ?: 999 }, { it.label.lowercase() }, { it.version }))
    }

    fun versionsLabel() = when (versions) {
        "derniere" -> "dernière version"
        "liste" -> "versions ${versionList.ifBlank { "(aucune)" }}"
        else -> "toutes les versions"
    }

    companion object {
        const val DEFAULT_SERVER = "http://197.159.217.218:9700"

        fun plain(ctx: Context): SharedPreferences = ctx.getSharedPreferences("bs", Context.MODE_PRIVATE)

        @Volatile private var secureCache: SharedPreferences? = null
        fun secure(ctx: Context): SharedPreferences {
            secureCache?.let { return it }
            val app = ctx.applicationContext
            fun make(): SharedPreferences {
                val key = MasterKey.Builder(app).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
                return EncryptedSharedPreferences.create(app, "bs_secret", key,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
            }
            val p = try { make() } catch (e: Exception) {
                // Coffre abîmé (rare, après restauration) : on repart à zéro, il faudra retaper le compte.
                app.deleteSharedPreferences("bs_secret"); make()
            }
            secureCache = p
            return p
        }

        fun load(ctx: Context): Config {
            val p = plain(ctx)
            val s = secure(ctx)
            val ov = mutableMapOf<String, Boolean>()
            try { val o = JSONObject(p.getString("overrides", "{}") ?: "{}"); o.keys().forEach { ov[it] = o.getBoolean(it) } } catch (_: Exception) {}
            return Config(
                p.getString("server", DEFAULT_SERVER) ?: DEFAULT_SERVER,
                p.getString("workspace", "2026") ?: "2026",
                s.getString("login", "") ?: "",
                s.getString("password", "") ?: "",
                p.getInt("from", 1), p.getInt("to", 38),
                p.getString("versions", "toutes") ?: "toutes",
                p.getString("versionList", "") ?: "",
                p.getString("format", "SPSS") ?: "SPSS",
                p.getString("folder", "ANACARDE DEC") ?: "ANACARDE DEC",
                p.getBoolean("auto", true),
                p.getInt("hour", 18), p.getInt("minute", 0),
                ov,
            )
        }

        fun save(ctx: Context, c: Config) {
            plain(ctx).edit()
                .putString("server", c.server.trim()).putString("workspace", c.workspace.trim())
                .putInt("from", c.from).putInt("to", c.to)
                .putString("versions", c.versions).putString("versionList", c.versionList.trim())
                .putString("format", c.format).putString("folder", c.folder.trim().ifBlank { "ANACARDE DEC" })
                .putBoolean("auto", c.auto).putInt("hour", c.hour).putInt("minute", c.minute)
                .putString("overrides", JSONObject(c.overrides as Map<*, *>).toString())
                .apply()
            secure(ctx).edit().putString("login", c.login.trim()).putString("password", c.password).apply()
        }

        fun setOverride(ctx: Context, id: String, value: Boolean?) {
            val c = load(ctx)
            val m = c.overrides.toMutableMap()
            if (value == null) m.remove(id) else m[id] = value
            plain(ctx).edit().putString("overrides", JSONObject(m as Map<*, *>).toString()).apply()
        }

        fun clearOverrides(ctx: Context) = plain(ctx).edit().putString("overrides", "{}").apply()
    }
}
