package app.lucid.debloat

import app.lucid.debloat.automation.TextMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextMatcherTest {
    @Test fun normalizeIgnoresCaseSpacingAndEllipsis() {
        assertEquals("disable app", TextMatcher.normalize("  Disable\u00A0 APP… "))
        assertEquals("", TextMatcher.normalize(null))
    }

    @Test fun matchesCandidatesOnlyExactly() {
        val set = TextMatcher.normalizedSet(listOf("Disable", "Turn off", null))
        assertTrue(TextMatcher.matchesAny("DISABLE", set))
        assertTrue(TextMatcher.matchesAny("Turn off", set))
        assertFalse(TextMatcher.matchesAny("Disabled", set))
        assertFalse(TextMatcher.matchesAny("Disable app", set))
    }

    @Test fun labelCheckProtectsAgainstStalePages() {
        assertTrue(TextMatcher.containsLabel("Android Easter Egg", "Android Easter Egg"))
        assertTrue(TextMatcher.containsLabel("App info: Maps", "Maps"))
        assertFalse(TextMatcher.containsLabel("Maps", "Gmail"))
        // whole words only, so "Mail" doesn't match inside "Email settings"
        assertFalse(TextMatcher.containsLabel("Email settings", "Mail"))
        assertFalse(TextMatcher.containsLabel("", "Maps"))
        assertTrue(TextMatcher.containsLabel("Photos (system app)", "Photos"))
    }
}
