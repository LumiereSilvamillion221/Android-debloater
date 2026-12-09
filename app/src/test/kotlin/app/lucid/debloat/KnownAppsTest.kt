package app.lucid.debloat

import app.lucid.debloat.data.KnownApps
import app.lucid.debloat.data.Rating
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KnownAppsTest {
    @Test fun corePackagesAreEssential() {
        for (p in listOf(
            "android", "com.android.systemui", "com.android.settings", "com.android.phone",
            "com.google.android.gms", "com.android.providers.contacts", "com.android.webview", "com.android.shell",
        )) {
            assertEquals(p, Rating.ESSENTIAL, KnownApps.lookup(p)?.rating)
        }
    }

    @Test fun exactEntryBeatsVendorPrefix() {
        assertEquals(Rating.SAFE, KnownApps.lookup("com.heytap.browser")?.rating)
        assertEquals(Rating.CAUTION, KnownApps.lookup("com.heytap.somethingnew")?.rating)
        assertEquals(Rating.ESSENTIAL, KnownApps.lookup("com.mediatek.ims")?.rating)
        assertEquals(Rating.RISKY, KnownApps.lookup("com.mediatek.somethingelse")?.rating)
    }

    @Test fun vendorDefaultsAreNotCuratedButListedBloatIs() {
        assertFalse(KnownApps.lookup("com.coloros.unknownthing")!!.curated)
        assertTrue(KnownApps.lookup("com.facebook.appmanager")!!.curated)
        assertTrue(KnownApps.lookup("com.android.egg")!!.curated)
    }

    @Test fun longestPrefixWins() {
        assertEquals(Rating.ESSENTIAL, KnownApps.lookup("com.android.providers.partnerbookmarks")?.rating)
        assertEquals(Rating.SAFE, KnownApps.lookup("com.gameloft.android.ANMP.GloftA9HM")?.rating)
    }

    @Test fun unknownPackagesHaveNoRating() {
        assertNull(KnownApps.lookup("org.example.nothing"))
    }
}
