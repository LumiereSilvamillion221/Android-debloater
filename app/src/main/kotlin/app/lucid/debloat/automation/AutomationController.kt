package app.lucid.debloat.automation

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import app.lucid.debloat.MainActivity
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

object AutomationController {
    private val lock = Mutex()

    fun openAppInfo(ctx: Context, pkg: String) {
        ctx.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    /** Opens the app's info page and lets the accessibility service tap through it. One app at a time. */
    suspend fun perform(ctx: Context, pkg: String, label: String, act: AutoAct): AutoResult {
        if (!AutomationHub.connected.value) return AutoResult(false, "The accessibility helper isn't running.")
        return lock.withLock {
            // Android 10 only lets the foreground app open another screen, so make sure Lucid is in front first.
            if (!AutomationHub.lucidVisible) {
                AutomationHub.service?.let { svc ->
                    runCatching {
                        svc.startActivity(
                            Intent(ctx, MainActivity::class.java).addFlags(
                                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP,
                            ),
                        )
                    }
                }
                withTimeoutOrNull(2_500) { while (!AutomationHub.lucidVisible) delay(100) }
            }
            val job = AutoJob(pkg, label, act)
            AutomationHub.submit(job)
            try {
                openAppInfo(ctx, pkg)
            } catch (e: Exception) {
                AutomationHub.finish(job, AutoResult(false, "Couldn't open the app's info page."))
            }
            withTimeoutOrNull(55_000) { job.result.await() }
                ?: AutoResult(false, "Timed out.").also { AutomationHub.finish(job, it) }
        }
    }
}
