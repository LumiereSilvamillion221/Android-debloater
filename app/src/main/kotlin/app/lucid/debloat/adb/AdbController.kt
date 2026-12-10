package app.lucid.debloat.adb

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.SystemClock
import android.util.Log
import app.lucid.debloat.data.Act
import io.github.muntashirakon.adb.AdbPairingRequiredException
import io.github.muntashirakon.adb.android.AdbMdns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

sealed interface ConnState {
    data object Disconnected : ConnState
    data class Working(val message: String) : ConnState
    data class Connected(val via: String) : ConnState
    data class Failed(val message: String, val needsPairing: Boolean = false) : ConnState
}

data class CmdResult(val ok: Boolean, val message: String)

/**
 * Runs `pm` commands through this phone's own ADB daemon.
 *  - Android 11+: Wireless debugging (pair once, then connect over TLS).
 *  - Android 10 and older: classic ADB over TCP, enabled once from a computer with `adb tcpip 5555`.
 */
class AdbController(private val app: Application) {
    private val prefs: SharedPreferences = app.getSharedPreferences("lucid", Context.MODE_PRIVATE)
    private val manager: LucidAdbManager by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        LucidAdbManager(app).also { it.setTimeout(30, TimeUnit.SECONDS) }
    }
    private val connectLock = Mutex()
    @Volatile private var lastVia: String = "ADB"

    val state = MutableStateFlow<ConnState>(ConnState.Disconnected)

    var classicPort: Int
        get() = prefs.getInt("classic_port", 5555)
        set(value) { prefs.edit().putInt("classic_port", value).apply() }

    val hasPaired: Boolean get() = prefs.getBoolean("paired", false)

    val supportsWirelessDebugging: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    /** [silent] is for the automatic attempt at launch: failing quietly is normal and shouldn't show an error. */
    suspend fun connect(silent: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        connectLock.withLock {
            if (manager.isConnected) {
                state.value = ConnState.Connected(lastVia)
                return@withLock true
            }
            state.value = ConnState.Working("Looking for this phone's ADB service…")
            var lastError: Throwable? = null

            if (supportsWirelessDebugging) {
                try {
                    if (manager.connectTls(app, 8_000) && manager.isConnected) {
                        return@withLock markConnected("Wireless debugging")
                    }
                } catch (e: AdbPairingRequiredException) {
                    state.value = ConnState.Failed("This phone isn't paired with Lucid yet.", needsPairing = true)
                    return@withLock false
                } catch (e: Throwable) {
                    Log.w(TAG, "wireless connect failed", e)
                    lastError = e
                }
            }

            try {
                val port = classicPort
                val t0 = SystemClock.elapsedRealtime()
                val connectedNow = manager.connect("127.0.0.1", port)
                Log.i(TAG, "tcp connect(127.0.0.1:$port) returned $connectedNow isConnected=${manager.isConnected} after ${SystemClock.elapsedRealtime() - t0}ms")
                if (connectedNow && manager.isConnected) {
                    return@withLock markConnected("ADB over TCP, port $port")
                }
                if (lastError == null) lastError = java.io.IOException("No reply from adbd on port $port within the timeout")
            } catch (e: AdbPairingRequiredException) {
                state.value = ConnState.Failed("This phone isn't paired with Lucid yet.", needsPairing = true)
                return@withLock false
            } catch (e: Throwable) {
                Log.w(TAG, "tcp connect failed", e)
                if (lastError == null) lastError = e
            }

            state.value = if (silent) ConnState.Disconnected else ConnState.Failed(friendly(lastError))
            false
        }
    }

    private fun markConnected(via: String): Boolean {
        lastVia = via
        state.value = ConnState.Connected(via)
        return true
    }

    private fun friendly(e: Throwable?): String {
        val msg = e?.message.orEmpty()
        return when {
            supportsWirelessDebugging && (msg.contains("valid host", true) || msg.contains("Timed out", true) ||
                msg.contains("refused", true) || msg.isEmpty()) ->
                "Couldn't reach Wireless debugging. Turn it on in Developer options and make sure Wi-Fi is connected."
            !supportsWirelessDebugging && (msg.contains("refused", true) || msg.contains("failed to connect", true)) ->
                "Nothing is listening on port $classicPort. Run `adb tcpip $classicPort` from a computer first."
            msg.isNotEmpty() -> msg
            e != null -> "Couldn't connect (${e.javaClass.simpleName})."
            else -> "Couldn't connect."
        }
    }

    suspend fun disconnect() = withContext(Dispatchers.IO) {
        runCatching { manager.disconnect() }
        state.value = ConnState.Disconnected
    }

    /**
     * Test hook. When set, commands run through this instead of the ADB transport. It lets the exact `pm`
     * commands and result parsing be checked with shell privileges on an emulator, whose adbd has no TCP socket.
     */
    @Volatile var shellOverride: (suspend (String) -> String)? = null

    private suspend fun exec(command: String): String = withContext(Dispatchers.IO) {
        shellOverride?.let { return@withContext it(command) }
        if (!manager.isConnected && !connect()) error("Not connected to ADB")
        val stream = manager.openStream("shell:$command")
        try {
            withTimeoutOrNull(30_000) {
                runInterruptible { stream.openInputStream().bufferedReader().readText() }
            } ?: "Timed out waiting for the phone"
        } catch (e: Exception) {
            runCatching { manager.disconnect() }
            state.value = ConnState.Failed("Connection lost. Connect again.")
            throw e
        } finally {
            runCatching { stream.close() }
        }
    }

    suspend fun perform(act: Act, pkg: String): CmdResult {
        if (!PKG_RE.matches(pkg)) return CmdResult(false, "Not a valid package name")
        val command = when (act) {
            Act.REMOVE -> "pm uninstall -k --user 0 $pkg"
            Act.DISABLE -> "pm disable-user --user 0 $pkg"
            Act.RESTORE -> "pm install-existing --user 0 $pkg"
            Act.ENABLE -> "pm enable --user 0 $pkg"
        }
        return try {
            val out = exec(command).trim()
            val ok = when (act) {
                Act.REMOVE -> out.contains("Success", ignoreCase = true)
                Act.DISABLE -> out.contains("disabled", ignoreCase = true) && !out.contains("exception", ignoreCase = true)
                Act.RESTORE -> out.contains("installed for user", ignoreCase = true)
                Act.ENABLE -> out.contains("enabled", ignoreCase = true) && !out.contains("exception", ignoreCase = true)
            }
            CmdResult(ok, out.lineSequence().firstOrNull { it.isNotBlank() } ?: "No reply from the phone")
        } catch (e: Exception) {
            CmdResult(false, e.message ?: "Command failed")
        }
    }

    // ---- Wireless debugging pairing (Android 11+) ----

    suspend fun discoverPairingEndpoint(timeoutMs: Long): Pair<String, Int>? = withContext(Dispatchers.IO) {
        val latch = CountDownLatch(1)
        var foundHost: String? = null
        var foundPort = -1
        val mdns = AdbMdns(app, AdbMdns.SERVICE_TYPE_TLS_PAIRING) { host, port ->
            if (host != null && port > 0) {
                foundHost = host.hostAddress
                foundPort = port
                latch.countDown()
            }
        }
        mdns.start()
        try {
            latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        } finally {
            mdns.stop()
        }
        val h = foundHost
        if (h != null && foundPort > 0) Pair(h, foundPort) else null
    }

    /** Pairs using the 6-digit code. Without host/port, finds the pairing dialog's port automatically. */
    suspend fun pair(code: String, host: String? = null, port: Int? = null): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            state.value = ConnState.Working("Pairing…")
            val endpoint: Pair<String, Int> = if (host != null && port != null) {
                Pair(host, port)
            } else {
                discoverPairingEndpoint(8_000)
                    ?: error("Couldn't find the pairing dialog. Open “Pair device with pairing code” first, then try again.")
            }
            manager.pair(endpoint.first, endpoint.second, code)
            prefs.edit().putBoolean("paired", true).apply()
            Unit
        }.onFailure {
            state.value = ConnState.Failed(it.message ?: "Pairing failed. Check the code and try again.")
        }
    }

    companion object {
        private const val TAG = "LucidAdb"
        private val PKG_RE = Regex("^[A-Za-z0-9._]+$")
    }
}
