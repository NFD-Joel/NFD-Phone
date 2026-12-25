package com.xaytag.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xaytag.app.BuildConfig
import com.xaytag.app.LocalAccents
import com.xaytag.app.R

@Composable
fun Root(model: AppModel) {
    val snack = remember { SnackbarHostState() }
    val message = model.message
    LaunchedEffect(message) {
        if (message == null) return@LaunchedEffect
        val result = snack.showSnackbar(message.text, message.action.takeIf { message.undo != null }, duration = SnackbarDuration.Short)
        if (result == SnackbarResult.ActionPerformed) message.undo?.invoke()
        if (model.message === message) model.message = null
    }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
            if (model.settings) SettingsScreen(model) else Home(model)
        }
        BackHandler(model.settings || model.selected.isNotEmpty()) { if (model.selected.isNotEmpty()) model.selected = emptySet() else model.settings = false }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding().padding(bottom = 76.dp))
    }
}

@Composable
private fun Home(model: AppModel) {
    val colors = MaterialTheme.colorScheme
    val state = rememberLazyListState()
    Column(Modifier.fillMaxSize()) {
        Header("Entries", "${model.entries.size} in total") { IconButton({ model.settings = true }) { Icon(painterResource(R.drawable.settings), "Settings") } }
        LazyColumn(
            Modifier.weight(1f).dragSelect(state, model.entries.map { it.id }, model.selected, { at -> state.indexAt(at)?.let { model.entries.getOrNull(it)?.id } }) { model.selected = it },
            state, PaddingValues(12.dp, 0.dp, 12.dp, 16.dp),
        ) {
            items(model.entries, { it.id }) { e ->
                val on = e.id in model.selected
                Row(
                    Modifier.padding(bottom = 8.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp))
                        .background(if (on) colors.primary.copy(alpha = 0.18f).compositeOver(colors.surfaceContainerLow) else colors.surfaceContainerLow)
                        .selectable({ model.tap(e) }) { model.selected += e.id }.semantics { selected = on }.padding(16.dp, 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Stroke(LocalAccents.current.line(e.color)?.takeIf { model.accents } ?: colors.outline)
                    Text(e.title, Modifier.padding(start = 16.dp), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        // Beide Leisten sind gleich hoch, damit beim Auswählen nichts verrutscht.
        Actions {
            if (model.selected.isEmpty()) Action(R.drawable.plus, "New", colors.primary, onClick = model::add)
            else {
                Action(R.drawable.close, "${model.selected.size} selected", colors.primary) { model.selected = emptySet() }
                Action(R.drawable.trash, "Delete", colors.error, onClick = model::delete)
            }
        }
    }
}

@Composable
private fun SettingsScreen(model: AppModel) = Column(Modifier.fillMaxSize()) {
    BackHeader("Settings", null, { model.settings = false })
    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(12.dp, 0.dp, 12.dp, 80.dp)) {
        item { SectionTitle("Appearance") }
        item {
            Card {
                Line(null, "Color accents", "Small colored marks. Turn off to keep everything grey.", Modifier.toggleable(model.accents, role = Role.Switch, onValueChange = model::showAccents)) { Switch(model.accents, null, Modifier.padding(start = 12.dp)) }
                val icon = rememberAppIcon("com.xaytag.app.MainActivity", "com.xaytag.app.Icon")
                var now by remember { mutableStateOf(icon.current) }
                IconPicker("App icon", R.drawable.ic_fg, icon, now) { now = it }
            }
        }
        item { SectionTitle("About") }
        item { Card { Line(null, "Version ${BuildConfig.VERSION_NAME}", "No internet, no Google services.") } }
    }
}
