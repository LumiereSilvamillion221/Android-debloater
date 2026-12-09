package app.lucid.debloat

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.lucid.debloat.adb.ConnState
import app.lucid.debloat.data.Act
import app.lucid.debloat.data.AppItem
import app.lucid.debloat.data.PackageScanner
import app.lucid.debloat.data.Rating
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Tab { APPS, RESTORE, CONNECT }
enum class Filter { BLOAT, SYSTEM, USER }

data class Pending(val act: Act, val items: List<AppItem>)

data class OpState(
    val act: Act,
    val total: Int,
    val done: Int,
    val current: String,
    val finished: Boolean = false,
    val succeeded: Int = 0,
    val failures: List<String> = emptyList(),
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
    val needConnect = MutableStateFlow(false)
    val animatedBackground = MutableStateFlow(prefs.getBoolean("animated_bg", true))

    val conn: StateFlow<ConnState> get() = adb.state

    /** Apps shown on the Apps tab: present and enabled. */
    val visible: StateFlow<List<AppItem>> = combine(allApps, filter, query, tab) { apps, f, q, t ->
        val base = if (t == Tab.RESTORE) apps.filter { !it.installed || !it.enabled } else apps.filter { it.installed && it.enabled }
        val byFilter = if (t == Tab.RESTORE) base else when (f) {
            Filter.BLOAT -> base.filter { it.curated && it.rating != Rating.ESSENTIAL }
            Filter.SYSTEM -> base.filter { it.isSystem }
            Filter.USER -> base.filter { !it.isSystem }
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
    val counts: StateFlow<Triple<Int, Int, Int>> = allApps.combine(tab) { apps, _ ->
        val live = apps.filter { it.installed && it.enabled }
        Triple(
            live.count { it.curated && it.rating != Rating.ESSENTIAL },
            live.count { it.isSystem },
            live.count { !it.isSystem },
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, Triple(0, 0, 0))

    init {
        refresh()
        // Quietly reconnect on launch if this phone is already set up
        if (adb.hasPaired || !adb.supportsWirelessDebugging) {
            viewModelScope.launch { adb.connect() }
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
        }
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
        if (conn.value !is ConnState.Connected) {
            needConnect.value = true
            return
        }
        pending.value = Pending(act, usable)
    }

    fun requestSelected(act: Act) {
        val chosen = allApps.value.filter { it.pkg in selected.value }
        request(act, chosen)
    }

    fun confirm() {
        val p = pending.value ?: return
        pending.value = null
        detail.value = null
        viewModelScope.launch {
            var ok = 0
            val failures = ArrayList<String>()
            op.value = OpState(p.act, p.items.size, 0, p.items.first().label)
            p.items.forEachIndexed { index, item ->
                op.value = OpState(p.act, p.items.size, index, item.label, succeeded = ok, failures = failures.toList())
                val itemAct = if (p.act == Act.RESTORE || p.act == Act.ENABLE) {
                    if (!item.installed) Act.RESTORE else Act.ENABLE
                } else {
                    p.act
                }
                var result = adb.perform(itemAct, item.pkg)
                // An updated system app first loses its update; a second pass hides the factory copy.
                if (result.ok && p.act == Act.REMOVE &&
                    withContext(Dispatchers.Default) { PackageScanner.isStillInstalled(app, item.pkg) }
                ) {
                    result = adb.perform(Act.REMOVE, item.pkg)
                }
                if (result.ok) ok++ else failures += "${item.label}: ${result.message}"
            }
            op.value = OpState(p.act, p.items.size, p.items.size, "", finished = true, succeeded = ok, failures = failures)
            selected.value = emptySet()
            refresh()
        }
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
