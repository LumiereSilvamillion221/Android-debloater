package app.lucid.debloat.automation

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.atomic.AtomicInteger

enum class AutoAct { DISABLE, ENABLE }

data class AutoResult(val ok: Boolean, val message: String, val needsSecondPass: Boolean = false)

class AutoJob(
    val pkg: String,
    val label: String,
    val act: AutoAct,
    val result: CompletableDeferred<AutoResult> = CompletableDeferred(),
    val startedAt: Long = android.os.SystemClock.elapsedRealtime(),
)

/** Shared state between the app (which queues work) and the accessibility service (which does the tapping). */
object AutomationHub {
    /** The packages whose windows the service is allowed to act on. */
    val allowedPackages = setOf(
        "com.android.settings",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
    )

    val connected = MutableStateFlow(false)
    val status = MutableStateFlow("")

    @Volatile var job: AutoJob? = null
    @Volatile var service: LucidAccessibilityService? = null

    private val resumed = AtomicInteger(0)
    val lucidVisible: Boolean get() = resumed.get() > 0
    fun lucidResumed() { resumed.incrementAndGet() }
    fun lucidPaused() { resumed.updateAndGet { if (it > 0) it - 1 else 0 } }

    fun submit(j: AutoJob) {
        job = j
        status.value = "Opening Settings…"
        service?.kick()
    }

    fun finish(j: AutoJob, r: AutoResult) {
        if (job === j) job = null
        status.value = ""
        j.result.complete(r)
    }

    fun cancel() {
        val j = job ?: return
        job = null
        status.value = ""
        j.result.complete(AutoResult(false, "Stopped"))
    }
}
