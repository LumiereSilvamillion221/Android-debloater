package app.lucid.debloat

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.lucid.debloat.adb.CmdResult
import app.lucid.debloat.adb.ConnState
import app.lucid.debloat.automation.AutoAct
import app.lucid.debloat.automation.AutomationController
import app.lucid.debloat.automation.AutomationHub
import app.lucid.debloat.data.Act
import app.lucid.debloat.data.AppItem
import app.lucid.debloat.data.Backend
import app.lucid.debloat.data.BackendPlanner
import app.lucid.debloat.data.PackageScanner
import app.lucid.debloat.data.Rating
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Tab { APPS, RESTORE, CONNECT }
enum class Filter { BLOAT, SYSTEM }

data class Pending(val act: Act, val items: List<AppItem>, val backend: Backend)

/** Shown when the work needs the ADB link. [assistReady] means disabling instead is possible right now. */
data class NeedConnect(val items: List<AppItem>, val assistReady: Boolean)

data class OpState(
    val act: Act,
    val total: Int,
    val done: Int,
    val current: String,
    val finished: Boolean = false,
    val succeeded: Int = 0,
    val failures: List<String> = emptyList(),
    val backend: Backend = Backend.ADB,
)

class MainViewModel(private val app: Application) : AndroidViewModel(app) {
    private val lucid = app as LucidApp
    private val prefs = app.getSharedPreferences("lucid", Context.MODE_PRIVATE)
    val adb get() = lucid.adb

    val allApps = MutableStateFlow<List<AppItem>>(emptyList())
    val loading = MutableStateFlow(true)
    val tab = MutableStateFlow(Tab.APPS)
    val filter = MutableStateFlow(Filter.BLOAT)
    val query = MutableStateFlow("")
    val selected = MutableStateFlow<Set<String>>(emptySet())
    val detail = MutableStateFlow<AppItem?>(null)
    val pending = MutableStateFlow<Pending?>(null)
    val op = MutableStateFlow<OpState?>(null)
    val needConnect = MutableStateFlow<NeedConnect?>(null)
    val needAssist = MutableStateFlow(false)
    val animatedBackground = MutableStateFlow(prefs.getBoolean("animated_bg", true))

    val conn: StateFlow<ConnState> get() = adb.state
    val assistConnected: StateFlow<Boolean> get() = AutomationHub.connected
    val assistStatus: StateFlow<String> get() = AutomationHub.status

    private var opJob: Job? = null
    private var lastRefresh = 0L

    /** Apps shown on the Apps tab: present and enabled. */
    val visible: StateFlow<List<AppItem>> = combine(allApps, filter, query, tab) { apps, f, q, t ->
        val base = if (t == Tab.RESTORE) {
            apps.filter { it.isSystem && (!it.installed || it.userDisabled) }
        } else {
            apps.filter { it.isSystem && it.installed && it.enabled }
        }
        val byFilter = if (t == Tab.RESTORE) base else when (f) {
            Filter.BLOAT -> base.filter { it.curated && it.rating != Rating.ESSENTIAL }
            Filter.SYSTEM -> base
        }
        val needle = q.trim()
        val searched = if (needle.isEmpty()) byFilter else byFilter.filter {
            it.label.contains(needle, ignoreCase = true) || it.pkg.contains(needle, ignoreCase = true)
        }
        searched.sortedWith(
            compareBy<AppItem> { if (t == Tab.APPS && f == Filter.BLOAT) it.rating.ordinal else 0 }
                .thenBy { it.label.lowercase() },
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Counts for the filter chips. */
    val counts: StateFlow<Pair<Int, Int>> = allApps.combine(tab) { apps, _ ->
        val live = apps.filter { it.isSystem && it.installed && it.enabled }
        Pair(live.count { it.curated && it.rating != Rating.ESSENTIAL }, live.size)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, Pair(0, 0))

    init {
        refresh()
        // Quietly reconnect on launch if this phone is already set up
        if (adb.hasPaired || !adb.supportsWirelessDebugging) {
            viewModelScope.launch { adb.connect(silent = true) }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            loading.value = true
            val list = withContext(Dispatchers.Default) { PackageScanner.scan(app) }
            allApps.value = list
            val valid = list.filter { !it.locked }.map { it.pkg }.toSet()
            selected.value = selected.value.intersect(valid)
            loading.value = false
            lastRefresh = System.currentTimeMillis()
        }
    }

    /** Coming back from Settings (or anywhere): pick up changes made outside Lucid, e.g. a manual disable. */
    fun onResume() {
        val running = op.value?.finished == false
        if (!running && System.currentTimeMillis() - lastRefresh > 1_500) refresh()
    }

    fun setTab(t: Tab) { tab.value = t; selected.value = emptySet() }
    fun setFilter(f: Filter) { filter.value = f; selected.value = emptySet() }

    fun toggle(pkg: String) {
        selected.value = if (pkg in selected.value) selected.value - pkg else selected.value + pkg
    }

    fun selectAllSafe() {
        selected.value = visible.value.filter { it.rating == Rating.SAFE && !it.locked }.map { it.pkg }.toSet()
    }

    fun clearSelection() { selected.value = emptySet() }

    fun setAnimatedBackground(on: Boolean) {
        animatedBackground.value = on
        prefs.edit().putBoolean("animated_bg", on).apply()
    }

    /** Ask for confirmation first; nothing runs until the person agrees. */
    fun request(act: Act, items: List<AppItem>) {
        val usable = items.filter { !it.locked }
        if (usable.isEmpty()) return
        val plan = BackendPlanner.plan(
            act = act,
            installedFlags = usable.map { it.installed },
            adbConnected = conn.value is ConnState.Connected,
            assistConnected = AutomationHub.connected.value,
        )
        when {
            plan.backend != null -> pending.value = Pending(act, usable, plan.backend)
            plan.need == BackendPlanner.Need.ASSIST -> needAssist.value = true
            else -> needConnect.value = NeedConnect(usable, AutomationHub.connected.value)
        }
    }

    fun requestSelected(act: Act) {
        val chosen = allApps.value.filter { it.pkg in selected.value }
        request(act, chosen)
    }

    fun confirm() {
        val p = pending.value ?: return
        pending.value = null
        detail.value = null
        opJob = viewModelScope.launch {
            var ok = 0
            val failures = ArrayList<String>()
            op.value = OpState(p.act, p.items.size, 0, p.items.first().label, backend = p.backend)
            try {
                p.items.forEachIndexed { index, item ->
                    ensureActive()
                    op.value = OpState(
                        p.act, p.items.size, index, item.label,
                        succeeded = ok, failures = failures.toList(), backend = p.backend,
                    )
                    val itemAct = BackendPlanner.itemAction(p.act, item.installed)
                    val result = when (p.backend) {
                        Backend.ADB -> runAdb(itemAct, item)
                        Backend.ASSIST -> runAssist(itemAct, item)
                    }
                    if (result.ok) ok++ else failures += "${item.label}: ${result.message}"
                }
            } catch (e: CancellationException) {
                failures += "Stopped before finishing."
                throw e
            } finally {
                withContext(NonCancellable) {
                    op.value = OpState(
                        p.act, p.items.size, p.items.size, "",
                        finished = true, succeeded = ok, failures = failures, backend = p.backend,
                    )
                    selected.value = emptySet()
                    refresh()
                }
            }
        }
    }

    fun cancelOp() {
        AutomationHub.cancel()
        opJob?.cancel()
    }

    private suspend fun runAdb(act: Act, item: AppItem): CmdResult {
        var result = adb.perform(act, item.pkg)
        // An updated system app first loses its update; a second pass hides the factory copy.
        if (result.ok && act == Act.REMOVE &&
            withContext(Dispatchers.Default) { PackageScanner.isStillInstalled(app, item.pkg) }
        ) {
            result = adb.perform(Act.REMOVE, item.pkg)
        }
        return result
    }

    /** Tap through Settings, then trust PackageManager rather than the tapping. */
    private suspend fun runAssist(act: Act, item: AppItem): CmdResult {
        val auto = if (act == Act.DISABLE) AutoAct.DISABLE else AutoAct.ENABLE
        suspend fun reached(): Boolean = withContext(Dispatchers.Default) {
            val (_, enabled) = PackageScanner.stateOf(app, item.pkg)
            if (auto == AutoAct.DISABLE) !enabled else enabled
        }
        var r = AutomationController.perform(app, item.pkg, item.label, auto)
        if (!reached() && r.needsSecondPass) {
            r = AutomationController.perform(app, item.pkg, item.label, auto)
        }
        return if (reached()) CmdResult(true, "Done") else CmdResult(false, r.message)
    }

    fun connect() { viewModelScope.launch { adb.connect() } }
    fun disconnect() { viewModelScope.launch { adb.disconnect() } }

    fun pairManually(code: String, port: String) {
        viewModelScope.launch {
            val portNumber = port.trim().toIntOrNull()
            val result = if (portNumber != null) adb.pair(code.trim(), "127.0.0.1", portNumber) else adb.pair(code.trim())
            if (result.isSuccess) adb.connect()
        }
    }
}
