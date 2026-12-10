package app.lucid.debloat

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.lucid.debloat.data.Act
import app.lucid.debloat.data.PackageScanner
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The ADB backend's commands and result parsing on Android 10, run with real shell privileges.
 * Only the TCP transport is replaced (see AdbController.shellOverride); everything Lucid sends and reads is real.
 */
@RunWith(AndroidJUnit4::class)
class AdbCommandsTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext

    @Test fun disableEnableRemoveRestoreCommandsOnAndroid10() = runBlocking {
        val adb = (ctx.applicationContext as LucidApp).adb
        adb.shellOverride = { cmd ->
            val out = Shell.run(inst, cmd)
            Evidence.log("adb-cmd", "> $cmd")
            Evidence.log("adb-cmd", "< ${out.trim().take(200)}")
            out
        }
        val pkg = Candidates.available(ctx).firstOrNull()?.first
        assertNotNull(pkg)
        pkg!!
        try {
            val d = adb.perform(Act.DISABLE, pkg)
            Evidence.log("adb-cmd", "DISABLE $pkg -> ok=${d.ok} '${d.message}' state=${PackageScanner.stateOf(ctx, pkg)}")
            assertTrue(d.ok); assertFalse(PackageScanner.stateOf(ctx, pkg).second)

            val e = adb.perform(Act.ENABLE, pkg)
            Evidence.log("adb-cmd", "ENABLE $pkg -> ok=${e.ok} '${e.message}' state=${PackageScanner.stateOf(ctx, pkg)}")
            assertTrue(e.ok); assertTrue(PackageScanner.stateOf(ctx, pkg).second)

            val r = adb.perform(Act.REMOVE, pkg)
            Evidence.log("adb-cmd", "REMOVE $pkg -> ok=${r.ok} '${r.message}' state=${PackageScanner.stateOf(ctx, pkg)}")
            assertTrue(r.ok); assertFalse("must be gone for the user", PackageScanner.stateOf(ctx, pkg).first)

            val b = adb.perform(Act.RESTORE, pkg)
            Evidence.log("adb-cmd", "RESTORE $pkg -> ok=${b.ok} '${b.message}' state=${PackageScanner.stateOf(ctx, pkg)}")
            assertTrue(b.ok); assertTrue(PackageScanner.stateOf(ctx, pkg).first)

            val bad = adb.perform(Act.REMOVE, "no.such.package.at.all")
            Evidence.log("adb-cmd", "REMOVE of a missing package -> ok=${bad.ok} '${bad.message}'")
            assertFalse("a missing package must not look like success", bad.ok)
            val injection = adb.perform(Act.REMOVE, "x; rm -rf /")
            assertFalse("a malformed name must be refused before any command runs", injection.ok)
        } finally {
            adb.perform(Act.RESTORE, pkg)
            adb.perform(Act.ENABLE, pkg)
            adb.shellOverride = null
        }
    }
}
