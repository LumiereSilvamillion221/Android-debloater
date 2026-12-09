package app.lucid.debloat

import android.app.PendingIntent
import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.lucid.debloat.data.PackageScanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.lang.reflect.InvocationTargetException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Evidence about what an ordinary (unprivileged) app can and cannot do on real Android 10.
 * Every probe also asserts the target app's state is unchanged.
 */
@RunWith(AndroidJUnit4::class)
class Android10ProbeTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context = inst.targetContext

    private fun exec(vararg cmd: String): String {
        val p = ProcessBuilder(*cmd).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        p.waitFor(20, TimeUnit.SECONDS)
        return out.trim()
    }

    private fun target(): String {
        val t = Candidates.available(ctx).firstOrNull()?.first
        assertNotNull("need a harmless system app to probe with", t)
        return t!!
    }

    @Test fun environment() {
        Evidence.log("env", "sdk=${Build.VERSION.SDK_INT} release=${Build.VERSION.RELEASE} model=${Build.MODEL} type=${Build.TYPE} tags=${Build.TAGS}")
        for (p in listOf("ro.debuggable", "ro.secure", "ro.adb.secure", "service.adb.tcp.port", "persist.adb.tcp.port", "init.svc.adbd")) {
            Evidence.log("env", "$p='${exec("getprop", p)}'")
        }
        assertEquals(29, Build.VERSION.SDK_INT)
    }

    @Test fun noWirelessDebuggingSettingOnAndroid10() {
        val wifi = Settings.Global.getString(ctx.contentResolver, "adb_wifi_enabled")
        val usb = Settings.Global.getString(ctx.contentResolver, "adb_enabled")
        Evidence.log("settings", "adb_wifi_enabled=$wifi adb_enabled=$usb")
        assertNull(wifi)
    }

    @Test fun loopbackAdbIsClosedOnAStockDevice() {
        val open = (5555..5585).filter { port ->
            runCatching { Socket().use { it.connect(InetSocketAddress("127.0.0.1", port), 400); true } }.getOrDefault(false)
        }
        Evidence.log("adb-loopback", "open ports on 127.0.0.1 within 5555..5585: $open")
        assertTrue(open.isEmpty())
    }

    @Test fun packageManagerApiRefusesAnotherAppsState() {
        val pkg = target()
        val err = runCatching {
            ctx.packageManager.setApplicationEnabledSetting(pkg, PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER, 0)
        }.exceptionOrNull()
        Evidence.log("pm-api", "setApplicationEnabledSetting($pkg) -> ${err?.javaClass?.simpleName}: ${err?.message?.take(180)}")
        try {
            assertTrue("expected SecurityException", err is SecurityException)
            assertTrue(PackageScanner.stateOf(ctx, pkg).second)
        } finally {
            Shell.run(inst, "pm enable --user 0 $pkg")
        }
    }

    @Test fun packageInstallerCannotSilentlyUninstallASystemApp() {
        val pkg = target()
        val action = "app.lucid.debloat.PROBE_UNINSTALL"
        val latch = CountDownLatch(1)
        var status = Int.MIN_VALUE
        var message: String? = null
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, -999)
                message = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                latch.countDown()
            }
        }
        ctx.registerReceiver(receiver, IntentFilter(action))
        try {
            val pi = PendingIntent.getBroadcast(ctx, 7, Intent(action).setPackage(ctx.packageName), PendingIntent.FLAG_UPDATE_CURRENT)
            val thrown = runCatching { ctx.packageManager.packageInstaller.uninstall(pkg, pi.intentSender) }.exceptionOrNull()
            latch.await(10, TimeUnit.SECONDS)
            Evidence.log(
                "pkg-installer",
                "uninstall($pkg) thrown=${thrown?.javaClass?.simpleName}:${thrown?.message?.take(120)} status=$status " +
                    "(STATUS_PENDING_USER_ACTION=${PackageInstaller.STATUS_PENDING_USER_ACTION}) message=$message",
            )
            assertTrue("package must still be present", PackageScanner.stateOf(ctx, pkg).first)
        } finally {
            runCatching { ctx.unregisterReceiver(receiver) }
        }
    }

    @Test fun directBinderCallIsDenied() {
        val pkg = target()
        val outcome = runCatching {
            val sm = Class.forName("android.os.ServiceManager")
            val binder = sm.getMethod("getService", String::class.java).invoke(null, "package") as IBinder
            val ipm = Class.forName("android.content.pm.IPackageManager\$Stub")
                .getMethod("asInterface", IBinder::class.java).invoke(null, binder)!!
            val m = ipm.javaClass.methods.first { it.name == "setApplicationEnabledSetting" }
            m.invoke(ipm, pkg, PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER, 0, 0, ctx.packageName)
        }
        val cause = outcome.exceptionOrNull()?.let { (it as? InvocationTargetException)?.targetException ?: it }
        Evidence.log("binder", "IPackageManager.setApplicationEnabledSetting($pkg) -> ${cause?.javaClass?.simpleName}: ${cause?.message?.take(200)}")
        try {
            assertNotNull("the call must not succeed", cause)
            assertTrue(PackageScanner.stateOf(ctx, pkg).second)
        } finally {
            Shell.run(inst, "pm enable --user 0 $pkg")
        }
    }

    @Test fun shellCommandsRunAsTheAppUidAreRefused() {
        val pkg = target()
        val out = exec("pm", "disable-user", "--user", "0", pkg)
        Evidence.log("exec-pm", "pm disable-user as app uid -> ${out.take(240).replace('\n', ' ')}")
        val before = exec("getprop", "service.adb.tcp.port")
        exec("setprop", "service.adb.tcp.port", "5555")
        val after = exec("getprop", "service.adb.tcp.port")
        Evidence.log("exec-setprop", "service.adb.tcp.port before='$before' after setprop='$after'")
        try {
            assertFalse(out.contains("new state"))
            assertTrue(PackageScanner.stateOf(ctx, pkg).second)
            assertTrue("an app must not be able to switch adbd to TCP", after != "5555")
        } finally {
            Shell.run(inst, "pm enable --user 0 $pkg")
        }
    }

    @Test fun deviceOwnerRouteNeedsProvisioning() {
        val pkg = target()
        val dpm = ctx.getSystemService(DevicePolicyManager::class.java)
        Evidence.log("dpm", "isDeviceOwnerApp=${dpm.isDeviceOwnerApp(ctx.packageName)} isProfileOwnerApp=${dpm.isProfileOwnerApp(ctx.packageName)}")
        val err = runCatching {
            dpm.setApplicationHidden(ComponentName(ctx.packageName, "app.lucid.debloat.NoSuchAdmin"), pkg, true)
        }.exceptionOrNull()
        Evidence.log("dpm", "setApplicationHidden without owner -> ${err?.javaClass?.simpleName}: ${err?.message?.take(160)}")
        assertFalse(dpm.isDeviceOwnerApp(ctx.packageName))
        assertNotNull(err)
        assertTrue(PackageScanner.stateOf(ctx, pkg).second)
    }
}
