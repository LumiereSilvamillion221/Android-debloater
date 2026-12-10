package app.lucid.debloat

import android.os.SystemClock
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.lucid.debloat.automation.AutomationHub
import app.lucid.debloat.data.Act
import app.lucid.debloat.data.Backend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** A batch driven exactly like the UI drives it: request, confirm, progress, result, then restore. No ADB involved. */
@RunWith(AndroidJUnit4::class)
class BatchViaViewModelTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext

    private fun waitUntil(timeoutMs: Long, what: String, cond: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + timeoutMs
        while (!cond()) {
            if (SystemClock.elapsedRealtime() > end) throw AssertionError("timed out waiting for $what")
            Thread.sleep(250)
        }
    }

    @Test fun disableThenBringBackABatchWithoutAdb() {
        Shell.enableAccessibilityHelper(inst)
        waitUntil(60_000, "accessibility helper") { AutomationHub.connected.value }

        val scenario = ActivityScenario.launch(MainActivity::class.java)
        lateinit var vm: MainViewModel
        scenario.onActivity { vm = ViewModelProvider(it)[MainViewModel::class.java] }
        waitUntil(30_000, "app list") { !vm.loading.value && vm.allApps.value.isNotEmpty() }

        val pkgs = Candidates.available(ctx).map { it.first }.take(4)
        val items = vm.allApps.value.filter { it.pkg in pkgs }
        Evidence.log("batch", "selected ${items.size}: ${items.joinToString { it.pkg }}")

        vm.request(Act.DISABLE, items)
        val pending = vm.pending.value
        assertNotNull("a confirmation must be requested", pending)
        assertEquals("with no ADB the plan must use the accessibility helper", Backend.ASSIST, pending!!.backend)
        vm.confirm()
        waitUntil(240_000, "batch to finish") { vm.op.value?.finished == true }
        val op = vm.op.value!!
        Evidence.log("batch", "DISABLE batch finished: succeeded=${op.succeeded} of ${op.total}; failures=${op.failures}")
        assertTrue("at least one app must have been disabled", op.succeeded >= 1)

        vm.op.value = null
        waitUntil(30_000, "refresh") { !vm.loading.value }
        val disabled = vm.allApps.value.filter { it.pkg in pkgs && !it.enabled }
        Evidence.log("batch", "disabled according to the refreshed list: ${disabled.joinToString { it.pkg }}")
        assertEquals("the list must reflect what really happened", op.succeeded, disabled.size)

        vm.request(Act.RESTORE, disabled)
        assertEquals(Backend.ASSIST, vm.pending.value!!.backend)
        vm.confirm()
        waitUntil(240_000, "restore to finish") { vm.op.value?.finished == true }
        val back = vm.op.value!!
        Evidence.log("batch", "RESTORE batch finished: succeeded=${back.succeeded} of ${back.total}; failures=${back.failures}")
        vm.op.value = null
        waitUntil(30_000, "refresh") { !vm.loading.value }
        val stillOff = vm.allApps.value.filter { it.pkg in pkgs && !it.enabled }
        assertTrue("everything must be back on: $stillOff", stillOff.isEmpty())

        disabled.forEach { Shell.run(inst, "pm enable --user 0 ${it.pkg}") }
        scenario.close()
    }
}
