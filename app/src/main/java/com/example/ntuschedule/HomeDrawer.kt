package com.example.ntuschedule

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
internal fun HomeDrawer(state: DrawerState, onElectricity: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    val scope = rememberCoroutineScope()
    fun close(then: () -> Unit = {}) {
        scope.launch {
            state.close()
            if (state.isClosed) then()
        }
    }

    ModalNavigationDrawer(
        drawerState = state,
        // Keep horizontal drags on the agenda and week pagers until the menu is opened.
        gesturesEnabled = state.isOpen,
        drawerContent = {
            ModalDrawerSheet(drawerState = state, modifier = Modifier.widthIn(max = 320.dp)) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp)) {
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, bottom = 16.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("NTU 课程表", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold)
                        IconButton(onClick = { close() }, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.Rounded.Close, "关闭侧栏")
                        }
                    }
                    NavigationDrawerItem(
                        label = { Text("课程表") }, icon = { Icon(Icons.Rounded.CalendarMonth, null) },
                        selected = true, onClick = { close() }
                    )
                    NavigationDrawerItem(
                        label = { Text("宿舍电量") }, icon = { Icon(Icons.Rounded.Bolt, null) },
                        selected = false, onClick = { close(onElectricity) }
                    )
                }
            }
        }
    ) {
        Box(Modifier.fillMaxSize(), content = content)
    }
}
