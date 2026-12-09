package app.lucid.debloat.automation

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import app.lucid.debloat.MainActivity

/**
 * Drives one job at a time: wait for the app's info page in Settings, tap Disable/Enable, confirm the
 * dialog, then go back to Lucid. Lucid re-checks the real package state afterwards, so a mis-tap can
 * never be reported as success.
 */
class LucidAccessibilityService : AccessibilityService() {
    private enum class Phase { PAGE, DIALOG, SETTLE, LEAVING }

    private val handler = Handler(Looper.getMainLooper())
    private var phase = Phase.PAGE
    private var phaseSince = 0L
    private var active: AutoJob? = null
    private var labels: Labels? = null
    private var pageWindowId = -1
    private var clicks = 0
    private var scrolls = 0
    private var revertingUpdates = false

    private val ticker = object : Runnable {
        override fun run() {
            try {
                step()
            } catch (t: Throwable) {
                Log.e(TAG, "step failed", t)
                AutomationHub.job?.let { finish(it, false, "Automation error: ${t.javaClass.simpleName}") }
            }
            if (AutomationHub.job != null) handler.postDelayed(this, TICK_MS)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        AutomationHub.service = this
        AutomationHub.connected.value = true
        Log.i(TAG, "connected")
        if (AutomationHub.job != null) kick()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        AutomationHub.connected.value = false
        if (AutomationHub.service === this) AutomationHub.service = null
        AutomationHub.cancel()
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (AutomationHub.job != null) kick()
    }

    override fun onInterrupt() {}

    fun kick() {
        handler.removeCallbacks(ticker)
        handler.post(ticker)
    }

    private fun now() = SystemClock.elapsedRealtime()

    private fun go(next: Phase) {
        phase = next
        phaseSince = now()
    }

    private fun step() {
        val job = AutomationHub.job ?: return
        if (job !== active) {
            active = job
            labels = Labels.load(this)
            clicks = 0; scrolls = 0; revertingUpdates = false; pageWindowId = -1
            go(Phase.PAGE)
        }
        if (phase == Phase.LEAVING) return
        if (now() - job.startedAt > JOB_TIMEOUT_MS) {
            finish(job, false, "Timed out waiting for Settings.")
            return
        }
        val root = rootInActiveWindow ?: return
        val pkg = root.packageName?.toString() ?: return
        if (pkg !in AutomationHub.allowedPackages) return
        when (phase) {
            Phase.PAGE -> onPage(job, root)
            Phase.DIALOG -> onDialog(job, root)
            Phase.SETTLE -> onSettle(job, root)
            Phase.LEAVING -> {}
        }
    }

    private fun wanted(job: AutoJob) = if (job.act == AutoAct.DISABLE) labels!!.disable else labels!!.enable
    private fun opposite(job: AutoJob) = if (job.act == AutoAct.DISABLE) labels!!.enable else labels!!.disable
    private fun verb(job: AutoJob) = if (job.act == AutoAct.DISABLE) "disable" else "enable"

    private fun onPage(job: AutoJob, root: AccessibilityNodeInfo) {
        // Only act on the page for this exact app. A stale page from the previous app must never be tapped.
        if (!Tree.hasLabel(root, job.label)) {
            AutomationHub.status.value = "Waiting for ${job.label}…"
            return
        }
        AutomationHub.status.value = "Looking at ${job.label}…"
        val want = Tree.findAction(root, wanted(job))
        val other = Tree.findAction(root, opposite(job))
        when {
            want != null -> {
                if (!want.isEnabled) {
                    finish(job, false, "Android doesn't let you ${verb(job)} this app.")
                    return
                }
                pageWindowId = root.windowId
                if (want.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    clicks++
                    AutomationHub.status.value = "Tapped ${verb(job)} for ${job.label}"
                    go(Phase.DIALOG)
                }
            }
            other != null -> finish(job, true, if (job.act == AutoAct.DISABLE) "Already disabled" else "Already enabled")
            job.act == AutoAct.DISABLE && !revertingUpdates && Tree.findAction(root, labels!!.uninstallUpdates) != null -> {
                // An updated system app can't be disabled until its updates are removed.
                val btn = Tree.findAction(root, labels!!.uninstallUpdates)!!
                pageWindowId = root.windowId
                if (btn.isEnabled && btn.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    revertingUpdates = true
                    AutomationHub.status.value = "Removing updates for ${job.label}…"
                    go(Phase.DIALOG)
                }
            }
            now() - phaseSince > FIND_TIMEOUT_MS ->
                finish(job, false, "Couldn't find a ${verb(job).replaceFirstChar { it.uppercase() }} button on this app's info page.")
            else -> maybeScroll(root)
        }
    }

    private fun onDialog(job: AutoJob, root: AccessibilityNodeInfo) {
        val inDialog = root.windowId != pageWindowId
        if (inDialog) {
            val confirm = Tree.findDialogConfirm(root, labels!!.confirm)
            if (confirm != null && confirm.isEnabled && confirm.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                AutomationHub.status.value = "Confirmed for ${job.label}"
                go(Phase.SETTLE)
            }
            return
        }
        // Still on the app info page: either no dialog is needed, or it hasn't appeared yet.
        if (now() - phaseSince > NO_DIALOG_MS) {
            val done = Tree.findAction(root, opposite(job)) != null
            when {
                done -> finish(job, true, "Done")
                clicks < 2 -> go(Phase.PAGE)
                else -> finish(job, false, "No confirmation appeared.")
            }
        }
    }

    private fun onSettle(job: AutoJob, root: AccessibilityNodeInfo) {
        val since = now() - phaseSince
        if (revertingUpdates) {
            if (since > 1500) finish(job, false, "Removed the app's updates. Lucid will try again.", second = true)
            return
        }
        val done = since > 400 && Tree.findAction(root, opposite(job)) != null
        when {
            done -> finish(job, true, "Done")
            since > SETTLE_TIMEOUT_MS -> finish(job, false, "Settings didn't confirm the change.")
        }
    }

    private fun maybeScroll(root: AccessibilityNodeInfo) {
        if (scrolls >= 4 || now() - phaseSince < 2500) return
        val scrollable = Tree.findScrollable(root) ?: return
        if (scrollable.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) scrolls++
    }

    private fun finish(job: AutoJob, ok: Boolean, message: String, second: Boolean = false) {
        if (phase == Phase.LEAVING) return
        phase = Phase.LEAVING
        Log.i(TAG, "finish ${job.pkg} ok=$ok msg=$message")
        handler.postDelayed({
            performGlobalAction(GLOBAL_ACTION_BACK)
            handler.postDelayed({
                if (!AutomationHub.lucidVisible) bringLucidFront()
                handler.postDelayed({ AutomationHub.finish(job, AutoResult(ok, message, second)) }, 400)
            }, 800)
        }, 250)
    }

    private fun bringLucidFront() {
        runCatching {
            startActivity(
                Intent(this, MainActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP,
                ),
            )
        }.onFailure { Log.w(TAG, "couldn't bring Lucid to front", it) }
    }

    companion object {
        private const val TAG = "LucidA11y"
        private const val TICK_MS = 350L
        private const val JOB_TIMEOUT_MS = 45_000L
        private const val FIND_TIMEOUT_MS = 9_000L
        private const val NO_DIALOG_MS = 2_500L
        private const val SETTLE_TIMEOUT_MS = 7_000L
    }
}
