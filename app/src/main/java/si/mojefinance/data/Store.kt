package si.mojefinance.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Majhna lokalna shramba na telefonu: nastavitve, vnosi, ki še niso poslani,
 * kopija kategorij in pravil trgovcev. Glavna kopija podatkov je na Google Drivu.
 */
object Store {
    private lateinit var prefs: SharedPreferences
    private val lock = Any()

    private val _changes = MutableStateFlow(0)
    /** Poveča se ob vsaki spremembi, da se zaslon osveži. */
    val changes: StateFlow<Int> = _changes

    fun init(ctx: Context) {
        prefs = ctx.getSharedPreferences("moje_finance", Context.MODE_PRIVATE)
    }

    private fun bump() { _changes.value = _changes.value + 1 }

    // ---------- osnovni ključi ----------
    private fun str(key: String): String? = prefs.getString(key, null)
    private fun putStr(key: String, v: String?) { prefs.edit().putString(key, v).apply(); bump() }
    private fun bool(key: String, def: Boolean) = prefs.getBoolean(key, def)
    private fun putBool(key: String, v: Boolean) { prefs.edit().putBoolean(key, v).apply(); bump() }

    var folderId: String?
        get() = str("folderId")
        set(v) = putStr("folderId", v)
    var fileId: String?
        get() = str("fileId")
        set(v) = putStr("fileId", v)
    var fileYear: Int
        get() = prefs.getInt("fileYear", 0)
        set(v) { prefs.edit().putInt("fileYear", v).apply(); bump() }
    var accountEmail: String?
        get() = str("accountEmail")
        set(v) = putStr("accountEmail", v)
    var lastFixedCheck: Long
        get() = prefs.getLong("lastFixedCheck", -1)
        set(v) { prefs.edit().putLong("lastFixedCheck", v).apply() }
    var lastError: String?
        get() = str("lastError")
        set(v) = putStr("lastError", v)

    val isSetUp: Boolean get() = fileId != null

    // ---------- nastavitve ----------
    var autoSaveKnown: Boolean
        get() = bool("autoSaveKnown", true)
        set(v) = putBool("autoSaveKnown", v)
    var secureScreen: Boolean
        get() = bool("secureScreen", true)
        set(v) = putBool("secureScreen", v)
    var hideAmounts: Boolean
        get() = bool("hideAmounts", true)
        set(v) = putBool("hideAmounts", v)
    /** "none", "biometric" ali "pin" */
    var lockMode: String
        get() = str("lockMode") ?: "none"
        set(v) = putStr("lockMode", v)
    var lockTimeoutSec: Int
        get() = prefs.getInt("lockTimeoutSec", 0)
        set(v) { prefs.edit().putInt("lockTimeoutSec", v).apply(); bump() }
    var pinHash: String?
        get() = str("pinHash")
        set(v) = putStr("pinHash", v)
    var pinSalt: String?
        get() = str("pinSalt")
        set(v) = putStr("pinSalt", v)

    // ---------- seznami iz tabele ----------
    private fun list(key: String): List<String> {
        val arr = JSONArray(str(key) ?: "[]")
        return (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
    }
    private fun putList(key: String, v: List<String>) = putStr(key, JSONArray(v).toString())

    var expenseCategories: List<String>
        get() = list("expenseCats").ifEmpty { DEFAULT_EXPENSE }
        set(v) = putList("expenseCats", v)
    var incomeCategories: List<String>
        get() = list("incomeCats").ifEmpty { DEFAULT_INCOME }
        set(v) = putList("incomeCats", v)
    var paymentMethods: List<String>
        get() = list("payments").ifEmpty { listOf("Kartica", "Gotovina", "Nakazilo") }
        set(v) = putList("payments", v)
    var projects: List<String>
        get() = list("projects")
        set(v) = putList("projects", v)

    // ---------- sličice in podkategorije ----------
    private fun metaKey(income: Boolean) = if (income) "metaPri" else "metaOdh"

    fun setCategoryMeta(income: Boolean, defs: List<CategoryDef>) {
        val o = JSONObject()
        defs.forEach { d -> o.put(d.name, JSONObject().put("e", d.emoji).put("s", JSONArray(d.subs))) }
        putStr(metaKey(income), o.toString())
    }

    private fun meta(income: Boolean, name: String): JSONObject? =
        JSONObject(str(metaKey(income)) ?: "{}").optJSONObject(name)

    fun emojiFor(name: String, income: Boolean): String =
        meta(income, name)?.optString("e")?.takeIf { it.isNotBlank() } ?: CategoryIcons.defaultFor(name)

    fun label(name: String, income: Boolean): String = "${emojiFor(name, income)} $name"

    fun subsFor(name: String, income: Boolean): List<String> {
        val fromSheet = meta(income, name)?.optJSONArray("s")?.let { a -> (0 until a.length()).map { a.optString(it) } }
            ?: emptyList()
        val used = JSONObject(str("usedSubs") ?: "{}").optJSONArray(name)
            ?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList()
        return (fromSheet + used).filter { it.isNotBlank() }.distinctBy { it.lowercase() }
    }

    fun rememberSub(category: String, sub: String) = synchronized(lock) {
        if (sub.isBlank() || category.isBlank()) return@synchronized
        val o = JSONObject(str("usedSubs") ?: "{}")
        val arr = o.optJSONArray(category) ?: JSONArray()
        val existing = (0 until arr.length()).map { arr.optString(it).lowercase() }
        if (sub.lowercase() !in existing) arr.put(sub.trim())
        o.put(category, arr)
        putStr("usedSubs", o.toString())
    }

    // ---------- pravila trgovcev ----------
    /** trgovec (kot je zapisan) -> kategorija */
    var rules: Map<String, String>
        get() {
            val o = JSONObject(str("rules") ?: "{}")
            return o.keys().asSequence().associateWith { o.optString(it) }
        }
        set(v) = putStr("rules", JSONObject(v).toString())

    fun ruleFor(merchant: String): String? {
        val key = normalizeMerchant(merchant)
        return rules.entries.firstOrNull { normalizeMerchant(it.key) == key }?.value
    }

    var rulesToWrite: Map<String, String>
        get() {
            val o = JSONObject(str("rulesToWrite") ?: "{}")
            return o.keys().asSequence().associateWith { o.optString(it) }
        }
        set(v) = putStr("rulesToWrite", JSONObject(v).toString())

    fun setRule(merchant: String, category: String) = synchronized(lock) {
        val clean = merchant.trim()
        rules = rules.filterKeys { normalizeMerchant(it) != normalizeMerchant(clean) } + (clean to category)
        rulesToWrite = rulesToWrite + (clean to category)
    }

    // ---------- čakalna vrsta vnosov (še ni na Drivu) ----------
    val queue: List<Entry>
        get() {
            val arr = JSONArray(str("queue") ?: "[]")
            return (0 until arr.length()).map { Entry.fromJson(arr.getJSONObject(it)) }
        }

    fun enqueue(e: Entry) = synchronized(lock) {
        val arr = JSONArray(str("queue") ?: "[]")
        arr.put(e.toJson())
        putStr("queue", arr.toString())
    }

    fun removeFromQueue(id: String) = synchronized(lock) {
        val kept = queue.filter { it.id != id }
        putStr("queue", JSONArray(kept.map { it.toJson() }).toString())
    }

    // ---------- plačila za razvrstitev ----------
    val pendingPayments: List<PendingPayment>
        get() {
            val arr = JSONArray(str("pending") ?: "[]")
            return (0 until arr.length()).map { PendingPayment.fromJson(arr.getJSONObject(it)) }
        }

    fun addPending(p: PendingPayment) = synchronized(lock) {
        val arr = JSONArray(str("pending") ?: "[]")
        arr.put(p.toJson())
        putStr("pending", arr.toString())
    }

    fun removePending(id: String) = synchronized(lock) {
        val kept = pendingPayments.filter { it.id != id }
        putStr("pending", JSONArray(kept.map { it.toJson() }).toString())
    }

    // ---------- dnevnik ujetih obvestil ----------
    val captured: List<CapturedNotif>
        get() {
            val arr = JSONArray(str("captured") ?: "[]")
            return (0 until arr.length()).map { CapturedNotif.fromJson(arr.getJSONObject(it)) }
        }

    fun logCaptured(c: CapturedNotif) = synchronized(lock) {
        val all = (listOf(c) + captured).take(50)
        putStr("captured", JSONArray(all.map { it.toJson() }).toString())
    }

    fun clearCaptured() = putStr("captured", "[]")

    // ---------- zaščita pred podvojenimi plačili ----------
    /** Vrne true, če je bilo enako plačilo zaznano v zadnjih 10 minutah. */
    fun isDuplicatePayment(amount: Double, now: Long): Boolean = synchronized(lock) {
        val arr = JSONArray(str("recentPayments") ?: "[]")
        val recent = (0 until arr.length()).map { arr.getJSONObject(it) }
            .filter { now - it.optLong("t") < 10 * 60 * 1000 }
        val dup = recent.any { kotlin.math.abs(it.optDouble("a") - amount) < 0.005 }
        val updated = JSONArray(recent)
        if (!dup) updated.put(JSONObject().put("a", amount).put("t", now))
        prefs.edit().putString("recentPayments", updated.toString()).apply()
        dup
    }

    fun signOut() = synchronized(lock) {
        val keep = listOf("secureScreen", "hideAmounts", "lockMode", "lockTimeoutSec", "pinHash", "pinSalt")
        val e = prefs.edit()
        prefs.all.keys.filter { it !in keep }.forEach { e.remove(it) }
        e.apply()
        bump()
    }

    fun normalizeMerchant(m: String) = m.trim().lowercase().replace(Regex("\\s+"), " ")

    private val DEFAULT_EXPENSE = listOf(
        "Hrana", "Prevoz", "Šport", "Zabava", "Lifestyle", "Izobraževanje in hobiji", "Naročnine",
        "Stanovanje in računi", "Zdravje", "Darila", "Ostalo", "Varčevanje in naložbe",
    )
    private val DEFAULT_INCOME = listOf("Štipendija", "Delo", "Darila", "Ostalo")
}
