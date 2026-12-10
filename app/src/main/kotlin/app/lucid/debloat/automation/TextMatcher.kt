package app.lucid.debloat.automation

import java.util.Locale

object TextMatcher {
    fun normalize(s: CharSequence?): String {
        if (s == null) return ""
        return s.toString()
            .replace('\u00A0', ' ')
            .replace("\u2026", "")
            .trim()
            .lowercase(Locale.ROOT)
            .replace(Regex("\\s+"), " ")
    }

    fun normalizedSet(items: List<String?>): Set<String> =
        items.map { normalize(it) }.filter { it.isNotEmpty() }.toSet()

    fun matchesAny(text: CharSequence?, candidates: Set<String>): Boolean = normalize(text) in candidates

    /**
     * True when [text] is the app's label, or contains it as whole words ("App info: Maps" matches "Maps",
     * but "Email settings" does not match "Mail"). A wrong match could mean tapping the wrong app's page.
     */
    fun containsLabel(text: CharSequence?, label: String): Boolean {
        val t = normalize(text)
        val l = normalize(label)
        if (t.isEmpty() || l.isEmpty()) return false
        if (t == l) return true
        val pattern = Regex("(^|[^\\p{L}\\p{N}])" + Regex.escape(l) + "($|[^\\p{L}\\p{N}])")
        return pattern.containsMatchIn(t)
    }
}
