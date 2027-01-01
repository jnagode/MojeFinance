package si.mojefinance.data

/** Privzete sličice (emoji) za kategorije, če v tabeli ni izbrane. */
object CategoryIcons {
    private val DEFAULTS = listOf(
        "hran" to "🛒", "trgov" to "🛒", "prevoz" to "🚗", "avto" to "🚗", "gorivo" to "⛽", "šport" to "⚽",
        "sport" to "⚽", "zabav" to "🎉", "potov" to "🌴", "dopust" to "🌴", "lifestyle" to "👕", "oblač" to "👕",
        "izobra" to "🎓", "študij" to "🎓", "naroč" to "📱", "stanov" to "🏠", "račun" to "🧾", "zdrav" to "💊",
        "daril" to "🎁", "varčev" to "🐷", "naložb" to "📈", "štipend" to "🎓", "delo" to "💼", "plač" to "💼",
        "hobi" to "🎨", "žival" to "🐾", "otro" to "🧸", "ostalo" to "📦",
    )

    /** Izbor za hitro izbiro v aplikaciji. */
    val PICKER = listOf(
        "🛒", "🍔", "☕", "🍕", "🚗", "⛽", "🚌", "🚲", "✈️", "🌴", "🏖️", "⛰️", "⚽", "🏀", "🎿", "🏃",
        "🎉", "🎬", "🎵", "🎮", "👕", "👟", "💄", "🎓", "📚", "🎨", "📱", "💻", "🏠", "💡", "🧾", "🔧",
        "💊", "🏥", "🎁", "🐾", "🧸", "💼", "💰", "🐷", "📈", "🏦", "💳", "💵", "📦", "❤️",
    )

    fun defaultFor(name: String): String {
        val n = name.lowercase()
        return DEFAULTS.firstOrNull { n.contains(it.first) }?.second ?: "🏷️"
    }

    fun label(name: String, emoji: String): String = "${emoji.ifBlank { defaultFor(name) }} $name"
}
