package app.lucid.debloat

import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.lucid.debloat.automation.AutoAct
import app.lucid.debloat.automation.AutomationController
import app.lucid.debloat.automation.AutomationHub
import app.lucid.debloat.data.PackageScanner
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The no-computer path on Android 10: the accessibility helper taps Disable / Enable in Settings.
 * The only thing the harness does for the "user" is switch the helper on (the toggle in Accessibility settings).
 * Success is judged by PackageManager and by an independent `pm list packages -d`.
 */
@RunWith(AndroidJUnit4::class)
class NoPcDisableTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext

    private fun disabledByShell(): Set<String> =
        Shell.run(inst, "pm list packages -d").lines().map { it.removePrefix("package:").trim() }.filter { it.isNotEmpty() }.toSet()

    @Test fun disableAndReEnableTwoAppsThroughSettings() {
        Shell.enableAccessibilityHelper(inst)
        val up = SystemClock.elapsedRealtime() + 60_000
        while (!AutomationHub.connected.value && SystemClock.elapsedRealtime() < up) Thread.sleep(500)
        Evidence.log("assist", "accessibility helper connected=${AutomationHub.connected.value}")
        assertTrue("accessibility helper must connect", AutomationHub.connected.value)

        val scenario = ActivityScenario.launch(MainActivity::class.java)
        val vis = SystemClock.elapsedRealtime() + 15_000
        while (!AutomationHub.lucidVisible && SystemClock.elapsedRealtime() < vis) Thread.sleep(200)
        Evidence.log("assist", "Lucid visible=${AutomationHub.lucidVisible}")

        val disabled = mutableListOf<Pair<String, String>>()
        val candidates = Candidates.available(ctx).take(6)
        Evidence.log("assist", "candidates: ${candidates.joinToString { it.first }}")
        try {
            for ((pkg, label) in candidates) {
                if (disabled.size >= 2) break
                val t0 = SystemClock.elapsedRealtime()
                val r = runBlocking { AutomationController.perform(ctx, pkg, label, AutoAct.DISABLE) }
                val (_, enabled) = PackageScanner.stateOf(ctx, pkg)
                val took = SystemClock.elapsedRealtime() - t0
                Evidence.log("assist", "DISABLE $pkg ('$label') -> ok=${r.ok} msg='${r.message}' enabledNow=$enabled took=${took}ms lucidVisibleAfter=${AutomationHub.lucidVisible}")
                if (!enabled) disabled += pkg to label
            }

            assertTrue("at least one app must have been disabled through Settings", disabled.isNotEmpty())
            val oracle = disabledByShell()
            for ((pkg, _) in disabled) {
                Evidence.log("assist", "oracle: pm list packages -d contains $pkg = ${pkg in oracle}")
                assertTrue("shell must agree that $pkg is disabled", pkg in oracle)
            }
            Evidence.log("assist", "disabled ${disabled.size} app(s) in one run: ${disabled.joinToString { it.first }}")

            for ((pkg, label) in disabled) {
                val r = runBlocking { AutomationController.perform(ctx, pkg, label, AutoAct.ENABLE) }
                val (_, enabled) = PackageScanner.stateOf(ctx, pkg)
                Evidence.log("assist", "ENABLE $pkg -> ok=${r.ok} msg='${r.message}' enabledNow=$enabled")
                assertTrue("$pkg must be enabled again", enabled)
            }
            val after = disabledByShell()
            for ((pkg, _) in disabled) assertFalse("$pkg must not remain disabled", pkg in after)
        } finally {
            disabled.forEach { Shell.run(inst, "pm enable --user 0 ${it.first}") }
            scenario.close()
        }
    }
}
