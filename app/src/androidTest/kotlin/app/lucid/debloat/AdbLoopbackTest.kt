package app.lucid.debloat

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.lucid.debloat.data.Act
import app.lucid.debloat.data.PackageScanner
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Lucid's original ADB backend on Android 10, after the one-time `adb tcpip 5555` that the CI host performs
 * (standing in for "a computer, once"). Proves removal and restore work when ADB over TCP is available.
 */
@RunWith(AndroidJUnit4::class)
class AdbLoopbackTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun disableEnableRemoveRestoreOverLoopbackAdb() = runBlocking {
        // Android 10's adbd listens on a QEMU pipe, not TCP, inside an emulator. This only makes sense on a real phone.
        assumeFalse("emulator adbd has no TCP socket", android.os.Build.HARDWARE in setOf("goldfish", "ranchu"))
        val adb = (ctx.applicationContext as LucidApp).adb
        val connected = adb.connect()
        Evidence.log("adb", "connect=$connected state=${adb.state.value}")
        assertTrue("ADB over localhost must connect", connected)

        val pkg = Candidates.available(ctx).firstOrNull()?.first
        assertNotNull(pkg)
        pkg!!
        try {
            val d = adb.perform(Act.DISABLE, pkg)
            Evidence.log("adb", "DISABLE $pkg -> ok=${d.ok} '${d.message}' state=${PackageScanner.stateOf(ctx, pkg)}")
            assertTrue(d.ok); assertFalse(PackageScanner.stateOf(ctx, pkg).second)

            val e = adb.perform(Act.ENABLE, pkg)
            Evidence.log("adb", "ENABLE $pkg -> ok=${e.ok} '${e.message}' state=${PackageScanner.stateOf(ctx, pkg)}")
            assertTrue(e.ok); assertTrue(PackageScanner.stateOf(ctx, pkg).second)

            val r = adb.perform(Act.REMOVE, pkg)
            Evidence.log("adb", "REMOVE $pkg -> ok=${r.ok} '${r.message}' state=${PackageScanner.stateOf(ctx, pkg)}")
            assertTrue(r.ok); assertFalse("must be gone for the user", PackageScanner.stateOf(ctx, pkg).first)

            val b = adb.perform(Act.RESTORE, pkg)
            Evidence.log("adb", "RESTORE $pkg -> ok=${b.ok} '${b.message}' state=${PackageScanner.stateOf(ctx, pkg)}")
            assertTrue(b.ok); assertTrue(PackageScanner.stateOf(ctx, pkg).first)
        } finally {
            adb.perform(Act.RESTORE, pkg)
            adb.perform(Act.ENABLE, pkg)
        }
    }
}
