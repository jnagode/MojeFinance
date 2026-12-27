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
