package si.mojefinance.notif

import si.mojefinance.data.parseAmount

/**
 * Iz besedila obvestila (Google Wallet / Revolut) prebere znesek in trgovca.
 * Napisano je ohlapno, ker se besedilo razlikuje glede na jezik telefona in različico aplikacije.
 * Kaj je bilo prebrano, vidiš v aplikaciji pod Nastavitve → Zadnja ujeta obvestila.
 */
object PaymentParser {
    /** Paketi aplikacij, katerih obvestila beremo. */
    val SOURCES = mapOf(
        "com.google.android.apps.walletnfcrel" to "Google Wallet",
        "com.revolut.revolut" to "Revolut",
        "si.nlbpay.slovenija" to "NLB Pay",
    )

    sealed class Result {
        data class Payment(val merchant: String, val amount: Double) : Result()
        data class Ignored(val reason: String) : Result()
    }

    private const val NUM = """\d{1,3}(?:[.,\u00A0 ]\d{3})*(?:[.,]\d{1,2})?|\d+(?:[.,]\d{1,2})?"""
    private val AMOUNT_PATTERNS = listOf(
        Regex("""(?:€|EUR)\s?[-−]?\s?($NUM)"""),
        Regex("""[-−]?($NUM)\s?(?:€|EUR)"""),
    )

    /** Besede, ki pomenijo, da ne gre za plačilo (prejet denar, vračilo, zavrnjeno …). */
    private val SKIP = listOf(
        "prejel", "prejeli", "prejeto", "received", "top-up", "top up", "topped up", "napolnil", "polnitev",
        "refund", "vračilo", "povračilo", "dobili ste", "you got", "declined", "zavrnjen", "zavrnjeno",
        "failed", "neuspe", "cashback", "exchanged", "zamenjal", "obresti", "interest", "salary", "plača prejeta",
        // obvestila o stanju in promocije
        "is below", "is above", "je pod", "je nad", "add money", "dodaj denar", "low balance", "nizko stanje",
        "months of free", "free trial", "brezplačn", "we value you", "offer", "ponudba", "reward", "nagrad",
        "invite", "povabi", "limit", "reminder", "opomnik",
    )

    /** Vrstice s stanjem računa ne vsebujejo zneska plačila. */
    private val BALANCE_LINE = Regex("""(?i)^\W*(balance|stanje|razpoložljivo|available)\b.*$""", RegexOption.MULTILINE)

    private val GENERIC_TITLES = listOf(
        "google wallet", "google pay", "revolut", "plačilo", "payment", "nakup", "purchase", "transakcija",
        "transaction", "kartica", "card", "nlb pay", "nlb",
    )

    private val MERCHANT_IN_TEXT = listOf(
        Regex("""(?i)\b(?:at|pri|v|na|to|za|@)\s+(?:trgovini\s+)?([^\n,·•|]{2,40}?)(?:\s+(?:with|z|s|using|prek|via)\b|[\n,·•|]|\.(?:\s|$)|$)"""),
    )

    fun parse(title: String, text: String): Result {
        val all = "$title\n$text"
        val lower = all.lowercase()
        if (SKIP.any { lower.contains(it) }) return Result.Ignored("ni plačilo (prejet denar, vračilo ali zavrnjeno)")

        val forAmount = all.replace(BALANCE_LINE, "")
        var amount: Double? = null
        for (p in AMOUNT_PATTERNS) {
            val m = p.find(forAmount) ?: continue
            amount = parseAmount(m.groupValues[1])
            if (amount != null) break
        }
        if (amount == null || amount <= 0.0) return Result.Ignored("ni najdenega zneska v €")

        val merchant = merchantFrom(title, text) ?: "Neznan trgovec"
        return Result.Payment(merchant, amount)
    }

    private fun clean(s: String): String =
        s.replace(Regex("""(?:€|EUR)\s?[-−]?\s?(?:$NUM)|[-−]?(?:$NUM)\s?(?:€|EUR)"""), "")
            .trim { !it.isLetterOrDigit() && it != ')' && it != '&' }
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun merchantFrom(title: String, text: String): String? {
        val t = clean(title)
        val titleOk = t.length >= 2 && GENERIC_TITLES.none { t.lowercase() == it || t.lowercase().startsWith("$it ") }
        if (titleOk && t.count { it.isDigit() } <= 4) return t
        for (r in MERCHANT_IN_TEXT) {
            val m = r.find(text) ?: r.find(title) ?: continue
            val c = clean(m.groupValues[1])
            if (c.length >= 2) return c
        }
        if (titleOk) return t
        return null
    }
}
