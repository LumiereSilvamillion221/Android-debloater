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

    /** True when [text] is (or clearly contains) the app's label. Short labels must match exactly. */
    fun containsLabel(text: CharSequence?, label: String): Boolean {
        val t = normalize(text)
        val l = normalize(label)
        if (t.isEmpty() || l.isEmpty()) return false
        return t == l || (l.length >= 4 && t.contains(l))
    }
}
