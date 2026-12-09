package app.lucid.debloat.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.Intent
import android.provider.Settings
import app.lucid.debloat.MainViewModel
import app.lucid.debloat.NeedConnect
import app.lucid.debloat.OpState
import app.lucid.debloat.Pending
import app.lucid.debloat.Tab
import app.lucid.debloat.data.Act
import app.lucid.debloat.automation.AutomationController
import app.lucid.debloat.data.AppItem
import app.lucid.debloat.data.Backend
import app.lucid.debloat.data.PackageScanner
import app.lucid.debloat.data.Rating
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
private fun Scrim(visible: Boolean, onDismiss: () -> Unit) {
    AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0xB0050818))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
        )
    }
}

@Composable
fun BoxScope.GlassSheet(visible: Boolean, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Scrim(visible, onDismiss)
    AnimatedVisibility(
        visible,
        modifier = Modifier.align(Alignment.BottomCenter),
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
    ) {
        GlassPanel(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp)
                .navigationBarsPadding()
                .padding(bottom = 10.dp)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { },
            shape = RoundedCornerShape(36.dp),
            fill = 0.16f,
            glow = Palette.Ultraviolet,
        ) {
            Column(Modifier.padding(horizontal = 22.dp, vertical = 20.dp), content = content)
        }
    }
}

@Composable
fun BoxScope.GlassDialog(visible: Boolean, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Scrim(visible, onDismiss)
    AnimatedVisibility(
        visible,
        modifier = Modifier.align(Alignment.Center),
        enter = scaleIn(initialScale = 0.9f) + fadeIn(),
        exit = scaleOut(targetScale = 0.95f) + fadeOut(),
    ) {
        GlassPanel(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { },
            shape = RoundedCornerShape(32.dp),
            fill = 0.18f,
            glow = Palette.Ultraviolet,
        ) {
            Column(Modifier.padding(24.dp), content = content)
        }
    }
}

// ---------- Selection bar ----------

@Composable
fun SelectionBar(vm: MainViewModel, tab: Tab, count: Int, modifier: Modifier = Modifier) {
    GlassPanel(modifier.fillMaxWidth(), shape = RoundedCornerShape(50), fill = 0.20f, glow = Palette.Lagoon) {
        Row(
            Modifier.fillMaxWidth().padding(start = 8.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(40.dp).clip(CircleShape).clickable { vm.clearSelection() },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.Close, contentDescription = "Clear selection", tint = Palette.IceDim, modifier = Modifier.size(20.dp)) }
            Text("$count selected", style = Type.Label, modifier = Modifier.weight(1f))
            if (tab == Tab.APPS) {
                GlassButton("Disable", { vm.requestSelected(Act.DISABLE) }, small = true)
                Spacer(Modifier.width(8.dp))
                GlassButton("Remove", { vm.requestSelected(Act.REMOVE) }, accent = Palette.Bloom, small = true)
            } else {
                GlassButton("Bring back", { vm.requestSelected(Act.RESTORE) }, accent = Palette.Mint, small = true)
            }
        }
    }
}

// ---------- Details ----------

@Composable
fun BoxScope.DetailSheet(vm: MainViewModel, item: AppItem?) {
    var last by remember { mutableStateOf(item) }
    if (item != null) last = item
    val shown = last
    GlassSheet(visible = item != null, onDismiss = { vm.detail.value = null }) {
        if (shown == null) return@GlassSheet
        val ctx = LocalContext.current
        val clipboard = LocalClipboardManager.current
        val version by produceState<String?>(null, shown.pkg) {
            value = withContext(Dispatchers.IO) { PackageScanner.versionOf(ctx, shown.pkg) }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            AppIcon(shown, 56.dp)
            Column(Modifier.weight(1f)) {
                Text(shown.label, style = Type.Title)
                Spacer(Modifier.height(4.dp))
                RatingTag(shown)
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            shown.lockReason?.let { "Locked: $it" } ?: shown.note ?: if (shown.isSystem) "Lucid has no rating for this app. Search its package name before removing it." else "An app you installed.",
            style = Type.BodyDim,
        )
        Spacer(Modifier.height(14.dp))
        Row(
            Modifier.fillMaxWidth().glass(RoundedCornerShape(16.dp), fill = 0.06f).clickable { clipboard.setText(AnnotatedString(shown.pkg)) }.padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(shown.pkg, style = Type.Mono.copy(color = Palette.Ice), modifier = Modifier.weight(1f))
            Text("Copy", style = Type.Tiny)
        }
        Spacer(Modifier.height(10.dp))
        val state = when {
            !shown.installed -> "Removed for you"
            !shown.enabled -> "Disabled"
            else -> "Installed"
        }
        Text("$state${version?.let { "  ·  version $it" } ?: ""}", style = Type.Small)
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            when {
                shown.locked -> {}
                !shown.installed -> GlassButton("Bring back", { vm.request(Act.RESTORE, listOf(shown)) }, accent = Palette.Mint)
                !shown.enabled -> {
                    GlassButton("Turn on", { vm.request(Act.ENABLE, listOf(shown)) }, accent = Palette.Mint)
                    GlassButton("Remove", { vm.request(Act.REMOVE, listOf(shown)) }, accent = Palette.Bloom)
                }
                else -> {
                    GlassButton("Disable", { vm.request(Act.DISABLE, listOf(shown)) })
                    GlassButton("Remove", { vm.request(Act.REMOVE, listOf(shown)) }, accent = Palette.Bloom)
                }
            }
        }
        if (shown.installed) {
            Spacer(Modifier.height(10.dp))
            GlassButton(
                "Open app info in Settings",
                { runCatching { AutomationController.openAppInfo(ctx, shown.pkg) } },
                small = true,
            )
        }
    }
}

// ---------- Confirm ----------

@Composable
fun BoxScope.ConfirmDialog(vm: MainViewModel, pending: Pending?) {
    var last by remember { mutableStateOf(pending) }
    if (pending != null) last = pending
    val p = last
    var ack by remember(pending) { mutableStateOf(false) }
    GlassDialog(visible = pending != null, onDismiss = { vm.pending.value = null }) {
        if (p == null) return@GlassDialog
        val n = p.items.size
        val noun = if (n == 1) "app" else "apps"
        val destructive = p.act == Act.REMOVE || p.act == Act.DISABLE
        val risky = p.items.count { it.rating == Rating.RISKY }
        val unrated = p.items.count { it.isSystem && it.rating == Rating.UNKNOWN }
        val needsAck = destructive && (risky > 0 || unrated > 0)
        val assist = p.backend == Backend.ASSIST

        Text(
            when (p.act) {
                Act.REMOVE -> "Remove $n $noun?"
                Act.DISABLE -> "Disable $n $noun?"
                else -> "Bring back $n $noun?"
            },
            style = Type.Title,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            when {
                assist && destructive ->
                    "Lucid opens each app's info screen in Settings and taps Disable for you. Keep your hands off the screen until it finishes. You can stop at any time."
                assist ->
                    "Lucid opens each app's info screen in Settings and taps Enable for you. Keep your hands off the screen until it finishes."
                p.act == Act.REMOVE -> "They're hidden for your profile only. The system copy stays, so you can bring them back from Restore."
                p.act == Act.DISABLE -> "They stay installed but stop running and leave your launcher. Turn them back on from Restore."
                else -> "They'll return to how the phone shipped."
            },
            style = Type.BodyDim,
        )
        Spacer(Modifier.height(12.dp))
        val names = p.items.take(5).joinToString("\n") { "•  ${it.label}" } +
            if (n > 5) "\n•  and ${n - 5} more" else ""
        Text(names, style = Type.Small.copy(color = Palette.Ice, lineHeight = 20.sp))

        if (needsAck) {
            Spacer(Modifier.height(14.dp))
            val parts = buildList {
                if (risky > 0) add("$risky rated risky")
                if (unrated > 0) add("$unrated with no rating")
            }.joinToString(" and ")
            Text(
                "Includes $parts. Disabling or removing the wrong system app can cause crashes or a boot loop.",
                style = Type.Small.copy(color = Palette.Bloom),
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text("I understand", style = Type.Label)
                GlassSwitch(ack) { ack = it }
            }
        }
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassButton("Cancel", { vm.pending.value = null }, Modifier.weight(1f))
            GlassButton(
                when (p.act) { Act.REMOVE -> "Remove"; Act.DISABLE -> "Disable"; else -> "Bring back" },
                { vm.confirm() },
                Modifier.weight(1f),
                accent = if (p.act == Act.REMOVE) Palette.Bloom else if (destructive) Palette.Ultraviolet else Palette.Mint,
                enabled = !needsAck || ack,
            )
        }
    }
}

// ---------- Progress / result ----------

@Composable
fun BoxScope.ProgressDialog(vm: MainViewModel, op: OpState?) {
    var last by remember { mutableStateOf(op) }
    if (op != null) last = op
    val o = last
    val status by vm.assistStatus.collectAsState()
    GlassDialog(visible = op != null, onDismiss = { if (op?.finished == true) vm.op.value = null }) {
        if (o == null) return@GlassDialog
        val verb = when (o.act) {
            Act.REMOVE -> "Removing"
            Act.DISABLE -> "Disabling"
            else -> "Restoring"
        }
        if (!o.finished) {
            Text("$verb ${o.done + 1} of ${o.total}", style = Type.Title)
            Spacer(Modifier.height(6.dp))
            Text(o.current, style = Type.BodyDim, maxLines = 1)
            if (o.backend == Backend.ASSIST && status.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(status, style = Type.Small, maxLines = 1)
            }
            Spacer(Modifier.height(18.dp))
            GlassProgress(if (o.total == 0) 0f else o.done.toFloat() / o.total)
            if (o.backend == Backend.ASSIST) {
                Spacer(Modifier.height(16.dp))
                GlassButton("Stop", { vm.cancelOp() }, small = true)
            }
        } else {
            val allGood = o.failures.isEmpty()
            Text(if (allGood) "All done" else "${o.succeeded} of ${o.total} done", style = Type.Title)
            Spacer(Modifier.height(8.dp))
            Text(
                if (allGood) "Your list is updated. You can undo any of this from Restore." else "Some apps didn't change. Here's why:",
                style = Type.BodyDim,
            )
            if (!allGood) {
                Spacer(Modifier.height(10.dp))
                Column(Modifier.heightIn(max = 180.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    o.failures.forEach { Text(it, style = Type.Small.copy(color = Palette.Bloom)) }
                }
            }
            Spacer(Modifier.height(20.dp))
            GlassButton("Close", { vm.op.value = null }, Modifier.fillMaxWidth(), accent = Palette.Lagoon)
        }
    }
}

@Composable
fun BoxScope.NeedConnectDialog(vm: MainViewModel, info: NeedConnect?) {
    var last by remember { mutableStateOf(info) }
    if (info != null) last = info
    val i = last
    GlassDialog(visible = info != null, onDismiss = { vm.needConnect.value = null }) {
        if (i == null) return@GlassDialog
        Text("Removing needs the ADB link", style = Type.Title)
        Spacer(Modifier.height(10.dp))
        Text(
            if (i.assistReady) {
                "Fully removing apps needs a connection to your phone's ADB service. Lucid can disable these instead: they stop running and leave your launcher, and you can turn them back on from Restore."
            } else {
                "Lucid needs a link to your phone's ADB service before it can remove apps. You can also disable apps without it by switching on the accessibility helper in the Connect tab."
            },
            style = Type.BodyDim,
        )
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassButton("Not now", { vm.needConnect.value = null }, Modifier.weight(1f))
            if (i.assistReady) {
                GlassButton(
                    "Disable instead",
                    { vm.needConnect.value = null; vm.request(Act.DISABLE, i.items) },
                    Modifier.weight(1f),
                    accent = Palette.Ultraviolet,
                )
            } else {
                GlassButton(
                    "Open Connect",
                    { vm.needConnect.value = null; vm.setTab(Tab.CONNECT) },
                    Modifier.weight(1f),
                    accent = Palette.Lagoon,
                )
            }
        }
    }
}

@Composable
fun BoxScope.NeedAssistDialog(vm: MainViewModel, visible: Boolean) {
    val ctx = LocalContext.current
    GlassDialog(visible = visible, onDismiss = { vm.needAssist.value = false }) {
        Text("Turn on the accessibility helper", style = Type.Title)
        Spacer(Modifier.height(10.dp))
        Text(
            "To disable apps without a computer, Lucid taps through Settings for you. Switch on Lucid in Accessibility settings (look under Downloaded services), then come back and try again.",
            style = Type.BodyDim,
        )
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassButton("Not now", { vm.needAssist.value = false }, Modifier.weight(1f))
            GlassButton(
                "Open settings",
                {
                    vm.needAssist.value = false
                    runCatching {
                        ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                },
                Modifier.weight(1f),
                accent = Palette.Lagoon,
            )
        }
    }
}
