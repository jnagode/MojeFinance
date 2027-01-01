package si.mojefinance.data

import org.json.JSONObject
import java.time.LocalDate
import java.util.UUID

enum class EntryType { ODHODEK, PRIHODEK }

/** En vnos (strošek ali prihodek), ki gre v mesečni list tabele. */
data class Entry(
    val id: String = UUID.randomUUID().toString(),
    val type: EntryType,
    val name: String,
    val amount: Double,
    val dateEpochDay: Long,
    val category: String,
    val subcategory: String = "",
    val payment: String = "",
    val comment: String = "",
    val project: String = "",
    val status: String = "Prejeto",
) {
    val date: LocalDate get() = LocalDate.ofEpochDay(dateEpochDay)

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("type", type.name).put("name", name).put("amount", amount)
        .put("date", dateEpochDay).put("category", category).put("subcategory", subcategory)
        .put("payment", payment).put("comment", comment).put("project", project).put("status", status)

    companion object {
        fun fromJson(o: JSONObject) = Entry(
            id = o.optString("id", UUID.randomUUID().toString()),
            type = EntryType.valueOf(o.optString("type", EntryType.ODHODEK.name)),
            name = o.optString("name"),
            amount = o.optDouble("amount", 0.0),
            dateEpochDay = o.optLong("date", LocalDate.now().toEpochDay()),
            category = o.optString("category"),
            subcategory = o.optString("subcategory"),
            payment = o.optString("payment"),
            comment = o.optString("comment"),
            project = o.optString("project"),
            status = o.optString("status", "Prejeto"),
        )
    }
}

/** Plačilo, prebrano iz obvestila, ki čaka, da mu izbereš kategorijo. */
data class PendingPayment(
    val id: String = UUID.randomUUID().toString(),
    val merchant: String,
    val amount: Double,
    val dateEpochDay: Long,
    val source: String,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("merchant", merchant).put("amount", amount)
        .put("date", dateEpochDay).put("source", source)

    companion object {
        fun fromJson(o: JSONObject) = PendingPayment(
            id = o.optString("id", UUID.randomUUID().toString()),
            merchant = o.optString("merchant"),
            amount = o.optDouble("amount", 0.0),
            dateEpochDay = o.optLong("date", LocalDate.now().toEpochDay()),
            source = o.optString("source"),
        )
    }
}

/** Zapis ujetega obvestila za zaslon "Zadnja ujeta obvestila". */
data class CapturedNotif(
    val time: Long,
    val source: String,
    val title: String,
    val text: String,
    val result: String,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("time", time).put("source", source).put("title", title).put("text", text).put("result", result)

    companion object {
        fun fromJson(o: JSONObject) = CapturedNotif(
            o.optLong("time"), o.optString("source"), o.optString("title"),
            o.optString("text"), o.optString("result"),
        )
    }
}

val MONTHS = listOf(
    "Januar", "Februar", "Marec", "April", "Maj", "Junij", "Julij",
    "Avgust", "September", "Oktober", "November", "December",
)

fun formatEur(v: Double): String = String.format(java.util.Locale.GERMANY, "%,.2f €", v)

fun formatDate(d: LocalDate): String = "${d.dayOfMonth}. ${d.monthValue}. ${d.year}"

/** Sprejme "23,40", "23.40", "1.234,56" ali "1,234.56". */
fun parseAmount(raw: String): Double? {
    var s = raw.trim().replace(" ", "").replace("\u00A0", "").replace("€", "").replace("EUR", "")
        .removePrefix("-").removePrefix("+")
    if (s.isEmpty()) return null
    val lastDot = s.lastIndexOf('.')
    val lastComma = s.lastIndexOf(',')
    s = when {
        lastDot >= 0 && lastComma >= 0 -> {
            if (lastComma > lastDot) s.replace(".", "").replace(',', '.') else s.replace(",", "")
        }
        lastComma >= 0 -> {
            val decimals = s.length - lastComma - 1
            if (decimals in 1..2 && s.count { it == ',' } == 1) s.replace(',', '.') else s.replace(",", "")
        }
        lastDot >= 0 -> {
            val decimals = s.length - lastDot - 1
            if (decimals in 1..2 && s.count { it == '.' } == 1) s else s.replace(".", "")
        }
        else -> s
    }
    return s.toDoubleOrNull()
}

// ---------------- nastavitve, ki jih urejaš v aplikaciji ----------------

data class CategoryDef(val name: String, val subs: List<String> = emptyList(), val emoji: String = "")

data class ProjectDef(
    val name: String,
    val description: String = "",
    val period: String = "",
    val separate: Boolean = true,
    val budget: Double? = null,
)

data class FixedDef(
    val name: String,
    val isIncome: Boolean,
    val amount: Double,
    val category: String,
    val subcategory: String = "",
    val day: Int = 1,
    val payment: String = "",
    val active: Boolean = true,
    val from: String = "",
    val to: String = "",
    val note: String = "",
) {
    /** Ali vnos velja v danem mesecu (1–12). Od/Do sta imeni mesecev; Oktober–Junij gre čez novo leto. */
    fun appliesIn(month: Int): Boolean {
        val f = MONTHS.indexOfFirst { it.equals(from.trim(), true) } + 1
        val t = MONTHS.indexOfFirst { it.equals(to.trim(), true) } + 1
        return when {
            f == 0 && t == 0 -> true
            f == 0 -> month <= t
            t == 0 -> month >= f
            f <= t -> month in f..t
            else -> month >= f || month <= t
        }
    }
}

data class RuleDef(val merchant: String, val category: String)

data class SettingsData(
    val expense: List<CategoryDef>,
    val income: List<CategoryDef>,
    val payments: List<String>,
    val projects: List<ProjectDef>,
    val fixed: List<FixedDef>,
    val rules: List<RuleDef>,
)

fun splitSubs(s: String): List<String> =
    s.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
