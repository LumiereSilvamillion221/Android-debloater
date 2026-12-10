package app.lucid.debloat.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.util.LruCache
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import app.lucid.debloat.Filter
import app.lucid.debloat.MainViewModel
import app.lucid.debloat.Tab
import app.lucid.debloat.adb.ConnState
import app.lucid.debloat.adb.PairingNotifier
import app.lucid.debloat.data.AppItem
import app.lucid.debloat.data.Rating
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// ---------- Icons ----------

object IconCache {
    private val cache = LruCache<String, ImageBitmap>(160)
    fun peek(pkg: String): ImageBitmap? = cache.get(pkg)
    fun load(ctx: Context, item: AppItem): ImageBitmap? = runCatching {
        val bmp = ctx.packageManager.getApplicationIcon(item.info).toBitmap(96, 96).asImageBitmap()
        cache.put(item.pkg, bmp)
        bmp
    }.getOrNull()
}

@Composable
fun AppIcon(item: AppItem, size: Dp) {
    val ctx = LocalContext.current
    val bmp by produceState<ImageBitmap?>(initialValue = IconCache.peek(item.pkg), item.pkg) {
        if (value == null) value = withContext(Dispatchers.IO) { IconCache.load(ctx, item) }
    }
    val shape = RoundedCornerShape(size * 0.3f)
    val b = bmp
    if (b != null) {
        Image(bitmap = b, contentDescription = null, modifier = Modifier.size(size).clip(shape))
    } else {
        Box(Modifier.size(size).clip(shape).background(Color.White.copy(alpha = 0.08f)))
    }
}

// ---------- Shared bits ----------

@Composable
fun ConnPill(conn: ConnState, helperOn: Boolean, onClick: () -> Unit) {
    val (color, text) = when {
        conn is ConnState.Connected -> Palette.Mint to "Connected"
        conn is ConnState.Working -> Palette.Citrine to "Connecting"
        helperOn -> Palette.Mint to "Helper on"
        conn is ConnState.Failed -> Palette.Bloom to "Not connected"
        else -> Palette.IceFaint to "Not connected"
    }
    Row(
        Modifier
            .pressable(onClick = onClick)
            .glass(RoundedCornerShape(50), fill = 0.10f)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Dot(color)
        Text(text, style = Type.Small.copy(color = Palette.Ice))
    }
}

@Composable
fun RatingTag(item: AppItem) {
    if (!item.isSystem) return
    val (c, t) = if (item.locked) {
        Palette.IceFaint to "Locked"
    } else {
        when (item.rating) {
            Rating.SAFE -> Palette.Mint to "Safe"
            Rating.CAUTION -> Palette.Citrine to "Caution"
            Rating.RISKY -> Palette.Bloom to "Risky"
            Rating.ESSENTIAL -> Palette.IceFaint to "Locked"
            Rating.UNKNOWN -> Palette.IceFaint to "Unrated"
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Dot(c, 6.dp)
        Text(t, style = Type.Tiny.copy(color = c))
    }
}

@Composable
fun SelectMark(selected: Boolean, locked: Boolean) {
    if (locked) {
        Icon(Icons.Filled.Lock, contentDescription = "Locked", tint = Palette.IceFaint, modifier = Modifier.size(18.dp))
        return
    }
    Box(
        Modifier
            .size(26.dp)
            .glass(
                CircleShape,
                fill = if (selected) 0.55f else 0.06f,
                tint = if (selected) Palette.Mint else Color.White,
                glow = if (selected) Palette.Mint else Palette.Lagoon,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Icon(Icons.Filled.Check, contentDescription = "Selected", tint = Palette.Abyss, modifier = Modifier.size(16.dp))
    }
}

@Composable
fun AppRow(item: AppItem, selected: Boolean, onToggle: () -> Unit, onInfo: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) Color.White.copy(alpha = 0.11f) else Color.Transparent)
            .clickable(enabled = !item.locked, onClick = onToggle)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.alpha(if (item.locked) 0.6f else 1f)) { AppIcon(item, 42.dp) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).alpha(if (item.locked) 0.7f else 1f)) {
            Text(item.label, style = Type.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            if (item.note != null) {
                Text(item.note, style = Type.Small, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else {
                Text(item.pkg, style = Type.Mono, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(4.dp))
            RatingTag(item)
        }
        Box(
            Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onInfo),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Info, contentDescription = "Details", tint = Palette.IceDim, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(4.dp))
        SelectMark(selected, item.locked)
        Spacer(Modifier.width(4.dp))
    }
}

// ---------- Apps / Restore ----------

@Composable
fun AppListScreen(vm: MainViewModel, restore: Boolean, modifier: Modifier = Modifier) {
    val shown by vm.visible.collectAsState()
    val selected by vm.selected.collectAsState()
    val loading by vm.loading.collectAsState()
    val filter by vm.filter.collectAsState()
    val query by vm.query.collectAsState()
    val counts by vm.counts.collectAsState()
    val conn by vm.adb.state.collectAsState()
    val helperOn by vm.assistConnected.collectAsState()

    Column(modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                if (restore) {
                    Text("Restore", style = Type.Display)
                    Text("Apps you removed or disabled", style = Type.Small)
                } else {
                    Text(
                        "Lucid",
                        style = Type.Display.copy(brush = Brush.linearGradient(listOf(Palette.Ice, Palette.Lagoon))),
                    )
                    Text("Clear out what you don't use", style = Type.Small)
                }
            }
            ConnPill(conn, helperOn) { vm.setTab(Tab.CONNECT) }
        }
        Spacer(Modifier.height(14.dp))
        GlassSearchField(query, { vm.query.value = it }, "Search apps or package names")
        if (!restore) {
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassChip("Known bloat", counts.first, filter == Filter.BLOAT) { vm.setFilter(Filter.BLOAT) }
                GlassChip("All system", counts.second, filter == Filter.SYSTEM) { vm.setFilter(Filter.SYSTEM) }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(if (loading) "Scanning…" else "${shown.size} apps", style = Type.Small)
            if (!restore && filter == Filter.BLOAT && shown.any { it.rating == Rating.SAFE }) {
                GlassButton("Select all safe", { vm.selectAllSafe() }, small = true)
            }
        }
        Spacer(Modifier.height(8.dp))
        GlassPanel(Modifier.weight(1f).fillMaxWidth(), shape = RoundedCornerShape(32.dp), fill = 0.07f) {
            when {
                loading && shown.isEmpty() -> CenterMessage("Scanning your apps…", null)
                shown.isEmpty() && restore -> CenterMessage(
                    "Nothing removed yet",
                    "Apps you remove or disable will show up here so you can bring them back.",
                )
                shown.isEmpty() && query.isNotBlank() -> CenterMessage("No matches", "Try a different word, or switch filters.")
                shown.isEmpty() && filter == Filter.BLOAT -> CenterMessage(
                    "No known bloat found",
                    "Lucid doesn't recognise any removable extras on this phone. Switch to All system to browse everything.",
                )
                shown.isEmpty() -> CenterMessage("Nothing here", null)
                else -> LazyColumn(contentPadding = PaddingValues(vertical = 10.dp)) {
                    items(shown, key = { it.pkg }) { item ->
                        AppRow(
                            item = item,
                            selected = item.pkg in selected,
                            onToggle = { vm.toggle(item.pkg) },
                            onInfo = { vm.detail.value = item },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CenterMessage(title: String, body: String?) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = Type.Title, textAlign = TextAlign.Center)
        if (body != null) {
            Spacer(Modifier.height(8.dp))
            Text(body, style = Type.BodyDim, textAlign = TextAlign.Center)
        }
    }
}

// ---------- Connect ----------

private fun openDeveloperSettings(ctx: Context) {
    val candidates = listOf(
        Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
        Intent(Settings.ACTION_DEVICE_INFO_SETTINGS),
        Intent(Settings.ACTION_SETTINGS),
    )
    for (intent in candidates) {
        try {
            ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (e: Exception) {
            // try the next one
        }
    }
}

@Composable
private fun StepRow(n: Int, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            Modifier.size(24.dp).glass(CircleShape, fill = 0.14f, glow = Palette.Ultraviolet),
            contentAlignment = Alignment.Center,
        ) { Text(n.toString(), style = Type.Tiny.copy(color = Palette.Ice)) }
        Text(text, style = Type.BodyDim, modifier = Modifier.weight(1f))
    }
}

@Composable
fun ConnectScreen(vm: MainViewModel, modifier: Modifier = Modifier) {
    val conn by vm.adb.state.collectAsState()
    val animated by vm.animatedBackground.collectAsState()
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var code by rememberSaveable { mutableStateOf("") }
    var pairPort by rememberSaveable { mutableStateOf("") }
    var tcpPort by rememberSaveable { mutableStateOf(vm.adb.classicPort.toString()) }

    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        PairingNotifier.prompt(ctx)
        openDeveloperSettings(ctx)
    }
    fun startPairing() {
        val needsPermission = Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (needsPermission) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            PairingNotifier.prompt(ctx)
            openDeveloperSettings(ctx)
        }
    }

    val (color, title, subtitle) = when (val c = conn) {
        is ConnState.Connected -> Triple(Palette.Mint, "Connected", c.via)
        is ConnState.Working -> Triple(Palette.Citrine, "Connecting…", c.message)
        is ConnState.Failed -> Triple(Palette.Bloom, "Not connected", c.message)
        ConnState.Disconnected -> Triple(Palette.IceFaint, "Not connected", "Lucid talks to your phone's own ADB service. Nothing leaves the device.")
    }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(Modifier.height(4.dp))
        Text("Connection", style = Type.Display)

        GlassPanel(Modifier.fillMaxWidth(), glow = color) {
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Dot(color, 10.dp)
                    Text(title, style = Type.Title)
                }
                Spacer(Modifier.height(8.dp))
                Text(subtitle, style = Type.BodyDim)
                Spacer(Modifier.height(16.dp))
                if (conn is ConnState.Connected) {
                    GlassButton("Disconnect", { vm.disconnect() })
                } else {
                    GlassButton("Connect", { vm.connect() }, accent = Palette.Lagoon, enabled = conn !is ConnState.Working)
                }
            }
        }

        NoComputerCard(vm)

        if (vm.adb.supportsWirelessDebugging) {
            GlassPanel(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Set up once", style = Type.Title)
                    StepRow(1, "Join a Wi-Fi network, then turn on Wireless debugging in Developer options.")
                    StepRow(2, "Tap Start pairing, choose Pair device with pairing code, and type the six digits into the Lucid notification.")
                    StepRow(3, "Come back here and tap Connect.")
                    Spacer(Modifier.height(2.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GlassButton("Developer options", { openDeveloperSettings(ctx) }, small = true)
                        GlassButton("Start pairing", { startPairing() }, accent = Palette.Ultraviolet, small = true)
                    }
                    Text(
                        "No Wi-Fi at home? A phone hotspot without data works too.",
                        style = Type.Small,
                    )
                }
            }
            GlassPanel(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Pair by hand", style = Type.Title)
                    Text(
                        "If the notification doesn't appear, use split-screen so the pairing dialog stays open while you type here.",
                        style = Type.BodyDim,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GlassField(pairPort, { pairPort = it.filter(Char::isDigit) }, "Pairing port", Modifier.weight(1f), KeyboardOptions(keyboardType = KeyboardType.Number))
                        GlassField(code, { code = it.filter(Char::isDigit).take(6) }, "Pairing code", Modifier.weight(1f), KeyboardOptions(keyboardType = KeyboardType.Number))
                    }
                    GlassButton("Pair", { vm.pairManually(code, pairPort) }, enabled = code.length == 6, small = true)
                }
            }
        }

        GlassPanel(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    if (vm.adb.supportsWirelessDebugging) "Already ran adb tcpip?" else "Full removal on Android 10",
                    style = Type.Title,
                )
                Text(
                    if (vm.adb.supportsWirelessDebugging) {
                        "If you switched ADB to network mode from a computer, connect to that port directly."
                    } else {
                        "Removing apps (not just disabling them) needs ADB. This Android version has no Wireless debugging, so only a computer can switch ADB to network mode. Turn on USB debugging, plug in, then run:"
                    },
                    style = Type.BodyDim,
                )
                Row(
                    Modifier.fillMaxWidth().glass(RoundedCornerShape(16.dp), fill = 0.06f).padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("adb tcpip $tcpPort", style = Type.Mono.copy(color = Palette.Ice, fontSize = 13.sp))
                    GlassButton("Copy", { clipboard.setText(AnnotatedString("adb tcpip $tcpPort")) }, small = true)
                }
                if (!vm.adb.supportsWirelessDebugging) {
                    Text("Lucid then connects to it locally. The setting resets when you restart the phone, so repeat it after a reboot.", style = Type.Small)
                }
                GlassField(tcpPort, { tcpPort = it.filter(Char::isDigit).take(5) }, "Port", Modifier.fillMaxWidth(), KeyboardOptions(keyboardType = KeyboardType.Number))
                GlassButton(
                    "Connect to port",
                    {
                        tcpPort.toIntOrNull()?.let { vm.adb.classicPort = it }
                        vm.connect()
                    },
                    enabled = tcpPort.toIntOrNull() != null && conn !is ConnState.Working,
                    small = true,
                )
            }
        }

        GlassPanel(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Animated background", style = Type.Body)
                    Text("Turn off to save battery on older phones", style = Type.Small)
                }
                GlassSwitch(animated) { vm.setAnimatedBackground(it) }
            }
        }

        GlassPanel(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("How removal works", style = Type.Title)
                Text(
                    "Lucid runs the same commands a computer would, but from this phone. Removed apps are hidden for your user only; the system copy stays on the phone, so Restore brings them back. A factory reset also restores everything. System updates can bring some apps back.",
                    style = Type.BodyDim,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun NoComputerCard(vm: MainViewModel) {
    val ctx = LocalContext.current
    val on by vm.assistConnected.collectAsState()
    GlassPanel(Modifier.fillMaxWidth(), glow = if (on) Palette.Mint else Palette.Ultraviolet) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Dot(if (on) Palette.Mint else Palette.IceFaint, 10.dp)
                Text("No computer needed", style = Type.Title)
            }
            Text(
                "Lucid can disable and re-enable apps by tapping through Settings for you, using an accessibility helper. " +
                    "It only watches the Settings screen and the system uninstall dialog, and nothing leaves your phone.",
                style = Type.BodyDim,
            )
            Text(
                if (on) "The helper is on. Disable and Bring back now work without ADB." else "The helper is off.",
                style = Type.Label,
            )
            GlassButton(
                if (on) "Accessibility settings" else "Turn it on",
                {
                    runCatching {
                        ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                },
                accent = if (on) null else Palette.Lagoon,
                small = true,
            )
            Text(
                "Switch on Lucid under Downloaded services (on some phones: Additional settings, then Accessibility). " +
                    "Disabled apps stop running and leave your launcher. Phones protect some core apps, and those can't be disabled this way.",
                style = Type.Small,
            )
        }
    }
}
