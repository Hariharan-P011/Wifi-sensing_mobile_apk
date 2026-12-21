package com.example.wifisensemobile.mode

/**
 * How much the app shows (the 3D-slicer model): the same data in every mode, only what is visible changes.
 * Simple is the default for new installs; the choice is remembered across launches.
 */
enum class UiMode(val label: String, val summary: String) {
    SIMPLE("Simple", "The verdict, one action, and plain words."),
    ADVANCED("Advanced", "Adds signal values, all map layers and the channel and router details."),
    EXPERT("Expert", "Adds the model card, editable wall losses, raw readings and multi-phone sessions.");

    /** True when this mode shows everything that [min] shows (SIMPLE < ADVANCED < EXPERT). */
    fun atLeast(min: UiMode): Boolean = ordinal >= min.ordinal

    companion object {
        val DEFAULT = SIMPLE
        /** Reads a stored name; anything unknown (or missing) is the default, so a bad value never breaks startup. */
        fun fromName(name: String?): UiMode = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}

/** Settings search: a setting matches when every word of [query] appears in its title, summary or keywords. Blank matches all. */
object SettingsSearch {
    fun matches(query: String, vararg texts: String): Boolean {
        val words = query.lowercase().split(' ', '\t').filter { it.isNotBlank() }
        if (words.isEmpty()) return true
        val hay = texts.joinToString(" ").lowercase()
        return words.all { it in hay }
    }
}
