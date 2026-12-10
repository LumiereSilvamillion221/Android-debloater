package app.lucid.debloat

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.lucid.debloat.data.PackageScanner
import app.lucid.debloat.data.Rating
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScannerTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun enumeratesSystemAppsOnAndroid10() {
        assertEquals(29, android.os.Build.VERSION.SDK_INT)
        val apps = PackageScanner.scan(ctx)
        val system = apps.filter { it.isSystem }
        Evidence.log("scan", "total=${apps.size} system=${system.size} removedOrDisabled=${system.count { !it.installed || !it.enabled }}")
        Evidence.log("scan", "known bloat present: " + system.filter { it.curated && it.rating != Rating.ESSENTIAL }.joinToString { "${it.pkg}(${it.rating})" })
        Evidence.log("scan", "locked: " + system.filter { it.locked }.take(12).joinToString { "${it.pkg}[${it.lockReason}]" })
        Evidence.log("scan", "restore candidates (removed or user-disabled): " + system.filter { !it.installed || it.userDisabled }.joinToString { it.pkg } + " | default-disabled stubs hidden from Restore: " + system.count { it.installed && !it.enabled && !it.userDisabled })
        assertTrue("expected plenty of system apps", system.size > 30)
    }

    @Test fun protectsCoreAndOwnPackages() {
        val apps = PackageScanner.scan(ctx).associateBy { it.pkg }
        assertTrue(apps.getValue("com.android.settings").locked)
        assertTrue(apps.getValue("com.android.systemui").locked)
        assertTrue(apps.getValue(ctx.packageName).locked)
    }

    @Test fun reportsTheRealStateOfAPackage() {
        val (pkg, _) = Candidates.available(ctx).firstOrNull() ?: return
        val (installed, enabled) = PackageScanner.stateOf(ctx, pkg)
        Evidence.log("scan", "stateOf($pkg) installed=$installed enabled=$enabled")
        assertTrue(installed && enabled)
    }
}
