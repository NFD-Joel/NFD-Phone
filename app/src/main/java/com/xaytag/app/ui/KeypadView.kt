package com.xaytag.app.ui

import android.media.AudioManager
import android.media.ToneGenerator
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xaytag.app.R
import com.xaytag.app.call.Dial
import com.xaytag.app.core.*

private val PADS = listOf("1" to "", "2" to "ABC", "3" to "DEF", "4" to "GHI", "5" to "JKL", "6" to "MNO", "7" to "PQRS", "8" to "TUV", "9" to "WXYZ", "*" to "", "0" to "+", "#" to "")
private val TONES = mapOf('1' to 1, '2' to 2, '3' to 3, '4' to 4, '5' to 5, '6' to 6, '7' to 7, '8' to 8, '9' to 9, '0' to 0, '*' to 10, '#' to 11)

/** Zwölf Tasten. [onDown] und [onUp] für Töne, [onLong] für + und Voicemail. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Pads(height: Int, onLong: (Char) -> Boolean = { false }, onDown: (Char) -> Unit = {}, onUp: () -> Unit = {}, onKey: (Char) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val down by rememberUpdatedState(onDown)
    val up by rememberUpdatedState(onUp)
    PADS.chunked(3).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { (key, letters) ->
                val c = key[0]
                Column(
                    Modifier.weight(1f).height(height.dp).clip(RoundedCornerShape(18.dp)).background(colors.surfaceContainerLow)
                        .pointerInput(c) { awaitEachGesture { awaitFirstDown(false); down(c); try { waitForUpOrCancellation() } finally { up() } } }
                        .combinedClickable(onLongClick = { if (onLong(c)) haptic.performHapticFeedback(HapticFeedbackType.LongPress) else onKey(c) }) { onKey(c) }
                        .semantics(true) { contentDescription = when (c) { '*' -> "Star"; '#' -> "Hash"; else -> key } },
                    Arrangement.Center, Alignment.CenterHorizontally,
                ) {
                    Text(key, fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleLarge)
                    if (letters.isNotEmpty()) Text(letters, color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium, fontSize = 11.sp, lineHeight = 13.sp)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun KeypadView(model: PhoneModel) {
    val store = model.store
    val colors = MaterialTheme.colorScheme
    val typed = model.typed
    val clip = LocalClipboardManager.current
    val tones = remember { runCatching { ToneGenerator(AudioManager.STREAM_DTMF, 70) }.getOrNull() }
    DisposableEffect(Unit) { onDispose { tones?.release() } }
    val found = remember(typed, store.people) {
        if (typed.isEmpty()) emptyList() else {
            val d = digits(typed)
            store.people.orEmpty().asSequence().mapNotNull { p ->
                val byNumber = if (d.length >= 2 && typed.none { it == '*' || it == '#' }) p.phones.firstOrNull { d in digits(it.value) || d.length >= 8 && sameNumber(it.value, typed) } else null
                if (byNumber != null) p to byNumber else if (nameMatches(p.heading, typed)) p.phones.firstOrNull()?.let { p to it } else null
            }.sortedBy { if (it.first.starred) 0 else 1 }.take(20).toList()
        }
    }
    val recent = remember(typed, store.calls, store.people) {
        val d = digits(typed)
        if (d.length < 3) emptyList() else store.calls.orEmpty().filter { !it.hidden && d in digits(it.number) && store.person(it.number) == null }.distinctBy { numberKey(it.number) }.take(5)
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Auf niedrigen Bildschirmen und quer werden die Tasten flacher.
        val pad = ((maxHeight.value - 300) / 5).toInt().coerceIn(38, 62)
        Column(Modifier.fillMaxSize()) {
            MainHeader(model, "Keypad", "Type a number or name")
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 12.dp)) {
                val last = found.size + recent.size - 1
                items(found, { "p${it.first.id}" }) { (p, f) ->
                    val i = found.indexOfFirst { it.first === p }
                    PersonRow(p.heading, p.photo, store.accents, true, Modifier.part(i == 0, i == last).clickable { model.open(p) }, sub = { Soft(store.pretty(f.value)) }) { CallButton(p.heading) { if (model.call(f.value)) model.typed = "" } }
                }
                items(recent, { "r${it.id}" }) { c ->
                    val i = found.size + recent.indexOf(c)
                    PersonRow(store.pretty(c.number), null, store.accents, false, Modifier.part(i == 0, i == last).clickable { model.openNumber(c.number) }, sub = { Soft("Recent call") }) { CallButton(c.number) { if (model.call(c.number)) model.typed = "" } }
                }
                if (digits(typed).length >= 3 && store.person(typed) == null && typed.none { it == '*' || it == '#' }) item("add") {
                    Card(Modifier.padding(top = 8.dp)) { Line(R.drawable.plus, "Add to contacts", onClick = { model.open(Screen.AddTo(Person(phones = listOf(Field(typed))))) }) }
                }
            }
            Row(Modifier.fillMaxWidth().padding(12.dp, 2.dp).heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.width(52.dp))
                Text(
                    if (typed.isEmpty()) "" else store.pretty(typed), Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).combinedClickable(onLongClickLabel = "Paste", onLongClick = {
                        val t = clip.getText()?.text.orEmpty().filter { it in "0123456789+*#,;" }
                        if (t.isEmpty()) model.message = Message("No number to paste") else model.typed = t.take(60)
                    }) {}.padding(vertical = 4.dp).semantics { contentDescription = if (typed.isEmpty()) "Number, hold to paste" else typed },
                    textAlign = TextAlign.Center, fontSize = if (typed.length > 14) 24.sp else 32.sp, lineHeight = 40.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.headlineMedium,
                )
                Box(Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)).then(if (typed.isEmpty()) Modifier else Modifier.combinedClickable(onLongClick = { model.typed = "" }) { model.typed = typed.dropLast(1) }.semantics { contentDescription = "Delete digit" }), Alignment.Center) {
                    if (typed.isNotEmpty()) Icon(painterResource(R.drawable.erase), null, tint = colors.onSurfaceVariant)
                }
            }
            Column(Modifier.padding(12.dp, 0.dp, 12.dp, 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Pads(pad, onLong = { c ->
                    when {
                        c == '0' -> { model.typed += "+"; true }
                        c == '1' && typed.isEmpty() -> { Dial.voicemail(model.getApplication())?.let { model.message = Message(it) }; true }
                        else -> false
                    }
                }, onDown = { c -> if (store.tones) tones?.startTone(TONES.getValue(c), 150) }) { c -> if (model.typed.length < 60) model.typed += c }
                Row(
                    Modifier.fillMaxWidth().height(pad.coerceAtLeast(50).dp).clip(RoundedCornerShape(18.dp)).background(colors.primaryContainer).clickable {
                        // Leer holt die zuletzt gewählte Nummer zurück.
                        if (model.typed.isEmpty()) store.calls?.firstOrNull { it.type == CallType.OUT }?.let { model.typed = it.number } else if (model.call(model.typed)) model.typed = ""
                    }, Arrangement.Center, Alignment.CenterVertically,
                ) {
                    Icon(painterResource(R.drawable.call), null, tint = colors.onPrimaryContainer)
                    Text("Call", Modifier.padding(start = 10.dp), color = colors.onPrimaryContainer, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}
