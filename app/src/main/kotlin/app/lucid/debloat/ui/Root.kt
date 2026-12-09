package app.lucid.debloat.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import app.lucid.debloat.MainViewModel
import app.lucid.debloat.Tab

@Composable
fun LucidRoot(vm: MainViewModel = viewModel()) {
    val tab by vm.tab.collectAsState()
    val animated by vm.animatedBackground.collectAsState()
    val selected by vm.selected.collectAsState()
    val detail by vm.detail.collectAsState()
    val pending by vm.pending.collectAsState()
    val op by vm.op.collectAsState()
    val needConnect by vm.needConnect.collectAsState()
    val needAssist by vm.needAssist.collectAsState()

    BackHandler(enabled = detail != null || pending != null || needConnect != null || needAssist || op?.finished == true || tab != Tab.APPS) {
        when {
            op?.finished == true -> vm.op.value = null
            pending != null -> vm.pending.value = null
            needConnect != null -> vm.needConnect.value = null
            needAssist -> vm.needAssist.value = false
            detail != null -> vm.detail.value = null
            else -> vm.setTab(Tab.APPS)
        }
    }

    val tabs = listOf(
        TabSpec("Apps") { AppsGlyph(it) },
        TabSpec("Restore") { Icon(Icons.Filled.Refresh, contentDescription = null, tint = it, modifier = Modifier) },
        TabSpec("Connect") { LinkGlyph(it) },
    )

    Box(Modifier.fillMaxSize()) {
        LiquidBackground(animated)

        Box(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(start = 16.dp, end = 16.dp, bottom = 92.dp),
        ) {
            Crossfade(targetState = tab, label = "tab") { t ->
                when (t) {
                    Tab.APPS -> AppListScreen(vm, restore = false)
                    Tab.RESTORE -> AppListScreen(vm, restore = true)
                    Tab.CONNECT -> ConnectScreen(vm)
                }
            }
        }

        AnimatedVisibility(
            visible = selected.isNotEmpty() && tab != Tab.CONNECT,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 92.dp),
            enter = slideInVertically { it / 2 } + fadeIn(),
            exit = slideOutVertically { it / 2 } + fadeOut(),
        ) {
            SelectionBar(vm, tab, selected.size)
        }

        GlassTabBar(
            tabs = tabs,
            selected = tab.ordinal,
            onSelect = { vm.setTab(Tab.entries[it]) },
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = 28.dp, end = 28.dp, bottom = 12.dp),
        )

        DetailSheet(vm, detail)
        ConfirmDialog(vm, pending)
        NeedConnectDialog(vm, needConnect)
        NeedAssistDialog(vm, needAssist)
        ProgressDialog(vm, op)
    }
}
