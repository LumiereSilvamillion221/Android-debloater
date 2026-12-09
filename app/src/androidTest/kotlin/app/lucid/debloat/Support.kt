package app.lucid.debloat

import android.app.Instrumentation
import android.app.UiAutomation
import android.content.Context
import android.os.ParcelFileDescriptor
import android.util.Log
import app.lucid.debloat.data.PackageScanner
import app.lucid.debloat.data.Rating

object Evidence {
    fun log(section: String, message: String) {
        message.lines().filter { it.isNotBlank() }.forEach { Log.i("LucidEvidence", "[$section] $it") }
    }
}

/** Shell access for the test harness only. This stands in for "someone pressed the toggles / ran the setup". */
object Shell {
    const val SERVICE = "app.lucid.debloat/app.lucid.debloat.automation.LucidAccessibilityService"

    fun run(inst: Instrumentation, cmd: String): String {
        // The flag keeps UiAutomation from switching off other accessibility services while it is connected.
        val ua = inst.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        val pfd = ua.executeShellCommand(cmd)
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().use { it.readText() }
    }

    fun enableAccessibilityHelper(inst: Instrumentation) {
        run(inst, "settings put secure enabled_accessibility_services $SERVICE")
        run(inst, "settings put secure accessibility_enabled 1")
    }
}

object Candidates {
    /** Harmless preinstalled apps, in the order we try them. */
    val preferred = listOf(
        "com.android.egg", "com.android.bips", "com.android.traceur", "com.android.htmlviewer",
        "com.android.dreams.basic", "com.android.wallpaperbackup", "com.android.bookmarkprovider",
        "com.android.protips", "com.android.dreams.phototable", "com.android.wallpaper.livepicker",
        "com.android.calendar", "com.android.email", "com.android.music", "com.android.gallery3d",
        "com.google.android.apps.maps", "com.google.android.videos", "com.google.android.music",
        "com.google.android.youtube", "com.google.android.apps.tachyon",
    )

    /** Installed, enabled, non-locked system apps, preferred ones first. */
    fun available(ctx: Context): List<Pair<String, String>> {
        val apps = PackageScanner.scan(ctx).filter {
            it.isSystem && it.installed && it.enabled && !it.locked &&
                (it.rating == Rating.SAFE || it.rating == Rating.CAUTION)
        }
        val byPkg = apps.associateBy { it.pkg }
        val ordered = preferred.mapNotNull { byPkg[it] } + apps.filter { it.pkg !in preferred }
        return ordered.map { it.pkg to it.label }
    }
}
