package com.xaytag.app.ui

import android.app.Activity
import android.content.Intent
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xaytag.app.R
import com.xaytag.app.core.*
import com.xaytag.app.data.plural
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class Sound(val key: String, val title: String, val recording: Recording?, val first: Boolean, val last: Boolean)

/** Android fragt bei fremden Dateien selbst nach. Gibt eine Funktion zurück, die [work] nach dem Ja ausführt. */
@Composable
private fun systemAsk(): (android.app.PendingIntent, () -> Unit) -> Unit {
    var then by remember { mutableStateOf<(() -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r -> if (r.resultCode == Activity.RESULT_OK) then?.invoke(); then = null }
    return { intent, work -> then = work; launcher.launch(IntentSenderRequest.Builder(intent.intentSender).build()) }
}

@Composable
fun RecordingsView(model: PhoneModel) {
    val store = model.store
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val list = remember(store.recordings) {
        val out = ArrayList<Sound>()
        store.recordings.groupBy { dayOf(it.time) }.forEach { (d, l) -> out += Sound("day $d", dayName(d), null, false, false); l.forEachIndexed { i, r -> out += Sound("${r.id}", "", r, i == 0, i == l.lastIndex) } }
        out
    }
    val state = rememberLazyListState()
    val askAudio = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { model.started() }
    val ask = systemAsk()
    var rename by remember { mutableStateOf<Recording?>(null) }
    val resolver = context.contentResolver
    val chosen = store.recordings.filter { "${it.id}" in model.selected }
    Column(Modifier.fillMaxSize()) {
        MainHeader(model, "Recordings", if (store.recordings.isEmpty()) "Made with the GrapheneOS phone app" else "${plural(store.recordings.size, "recording")}, ${roughTime(store.recordings.sumOf { it.millis } / 1000)}")
        LazyColumn(
            Modifier.weight(1f).dragSelect(state, remember(list) { list.mapNotNull { s -> s.recording?.let { s.key } } }, model.selected, { at -> state.indexAt(at)?.let { n -> list.getOrNull(n)?.takeIf { it.recording != null }?.key } }) { model.selected = it },
            state, PaddingValues(12.dp, 0.dp, 12.dp, 16.dp),
        ) {
            items(list, { it.key }, { it.recording == null }) { s ->
                val r = s.recording
                if (r == null) { SectionTitle(s.title); return@items }
                val on = s.key in model.selected
                Column(
                    Modifier.fillMaxWidth().part(s.first, s.last).background(if (on) colors.primary.copy(alpha = 0.18f).compositeOver(colors.surfaceContainerLow) else colors.surfaceContainerLow)
                        .selectable({ if (model.selected.isEmpty()) model.play(r) else model.selected = if (on) model.selected - s.key else model.selected + s.key }) { model.selected += s.key }.semantics { selected = on },
                ) {
                    val now = model.player.current == r.id
                    Row(Modifier.heightIn(min = 66.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(44.dp).background(if (now) colors.primaryContainer else colors.background, RoundedCornerShape(14.dp)), Alignment.Center) {
                            Icon(painterResource(if (now && model.player.playing) R.drawable.pause else R.drawable.play), if (now && model.player.playing) "Pause" else "Play", tint = if (now) colors.onPrimaryContainer else colors.primary)
                        }
                        Column(Modifier.weight(1f).padding(start = 14.dp)) {
                            Text(model.title(r), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Soft("${clock(context, r.time)}, ${talkTime(r.millis / 1000)}")
                        }
                    }
                    if (now) Progress(model, Modifier.padding(16.dp, 0.dp, 16.dp, 12.dp))
                }
            }
            if (!store.mayAudio) item { Empty("Listen to your call recordings", "Allow access to audio files. NFD Phone only shows recorded calls.", "Allow") { askAudio.launch(store.audio) } }
            else if (store.recordings.isEmpty()) item { Empty("No recordings", "Android only lets its own phone app record calls. To record one, switch to it first under Settings, Call screen. The recording then shows up here.", "Open settings") { model.open(Screen.Settings) } }
        }
        if (model.selected.isNotEmpty()) Actions {
            Selected(model)
            if (chosen.size == 1) Action(R.drawable.edit, "Rename") { rename = chosen[0] }
            Action(R.drawable.share, "Share") {
                val uris = ArrayList(chosen.map(store.files::uri))
                model.selected = emptySet()
                model.send(Intent.createChooser((if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0]) else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)).setType("audio/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null), "Nothing to share with")
            }
            Action(R.drawable.trash, "Delete", colors.error) {
                val uris = chosen.map(store.files::uri)
                if (uris.isNotEmpty()) ask(MediaStore.createTrashRequest(resolver, uris, true)) {
                    model.player.stop()
                    model.selected = emptySet()
                    model.message = Message("${plural(uris.size, "recording")} moved to Android's trash") { ask(MediaStore.createTrashRequest(resolver, uris, false)) { store.refresh() } }
                    store.refresh()
                }
            }
        }
    }
    rename?.let { r ->
        NameDialog("Rename recording", model.title(r), "Rename", onDismiss = { rename = null }) { name ->
            val file = name.replace(Regex("[\\\\/:*?\"<>|]"), " ").trim().take(100)
            val end = r.name.substringAfterLast('.', "")
            ask(MediaStore.createWriteRequest(resolver, listOf(store.files.uri(r)))) {
                model.selected = emptySet()
                scope.launch {
                    runCatching { withContext(Dispatchers.IO) { store.files.rename(r, if (end.isEmpty()) file else "$file.$end") } }.onSuccess { store.markRenamed(r.id); store.loadRecordings() }.onFailure { model.message = Message("Could not rename. Is there already a recording with this name?") }
                }
            }
        }
    }
}

fun PhoneModel.play(r: Recording) = player.toggle(r.id, store.files.uri(r)) { message = Message("This recording can't be played") }

/** Fortschritt zum Antippen und Ziehen. */
@Composable
private fun Progress(model: PhoneModel, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val p = model.player
    LaunchedEffect(p.playing) { while (p.playing) { p.tick(); delay(200) } }
    Column(modifier) {
        Box(
            Modifier.fillMaxWidth().height(28.dp).semantics { contentDescription = "Position" }.pointerInput(Unit) { detectTapGestures { p.seek((it.x / size.width).coerceIn(0f, 1f)) } }
                .pointerInput(Unit) { detectHorizontalDragGestures { c, _ -> c.consume(); p.seek((c.position.x / size.width).coerceIn(0f, 1f)) } }, Alignment.CenterStart,
        ) {
            Box(Modifier.fillMaxWidth().height(5.dp).background(colors.secondaryContainer, RoundedCornerShape(3.dp)))
            Box(Modifier.fillMaxWidth(if (p.length > 0) (p.position.toFloat() / p.length).coerceIn(0f, 1f) else 0f).height(5.dp).background(colors.primary, RoundedCornerShape(3.dp)))
        }
        Row { Text(talkTime(p.position / 1000L), Modifier.weight(1f), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium); Text(talkTime(p.length / 1000), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium) }
    }
}

/** Aufnahme unter einem Anruf, wie in den Kontaktdetails. */
@Composable
fun RecordingBar(model: PhoneModel, r: Recording) {
    val colors = MaterialTheme.colorScheme
    val now = model.player.current == r.id
    Column(Modifier.padding(16.dp, 0.dp, 16.dp, 12.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(colors.background).clickable { model.play(r) }.padding(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(38.dp).background(colors.primaryContainer, RoundedCornerShape(12.dp)), Alignment.Center) {
                Icon(painterResource(if (now && model.player.playing) R.drawable.pause else R.drawable.play), if (now && model.player.playing) "Pause" else "Play recording", Modifier.size(20.dp), tint = colors.onPrimaryContainer)
            }
            Text("Recording", Modifier.weight(1f).padding(start = 12.dp), style = MaterialTheme.typography.bodyMedium)
            if (!now) Soft(talkTime(r.millis / 1000), Modifier.padding(end = 8.dp))
        }
        if (now) Progress(model, Modifier.padding(4.dp, 4.dp, 4.dp, 0.dp))
    }
}
