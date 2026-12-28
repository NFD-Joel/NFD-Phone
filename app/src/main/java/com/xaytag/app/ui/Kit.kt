package com.xaytag.app.ui

import java.time.temporal.ChronoUnit
import java.time.YearMonth
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xaytag.app.LocalAccents
import com.xaytag.app.R
import com.xaytag.app.core.COLORS
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

/** Kleiner farbiger Strich. Mehr Farbe bekommt ein Eintrag nie. */
@Composable
fun Stroke(color: Color, modifier: Modifier = Modifier, width: Int = 18, height: Int = 4) = Box(modifier.size(width.dp, height.dp).background(color, RoundedCornerShape(2.dp)))

/** Merkt sich, wo etwas auf dem Bildschirm liegt, um es unter dem Finger wiederzufinden. */
class Hits<K : Any> {
    var root: LayoutCoordinates? = null
    val places = HashMap<K, LayoutCoordinates>()
    fun find(at: Offset): K? {
        val r = root?.takeIf { it.isAttached } ?: return null
        return places.entries.firstOrNull { (_, c) -> c.isAttached && r.localBoundingBoxOf(c).contains(at) }?.key
    }
}

fun <K : Any> Modifier.hitRoot(hits: Hits<K>) = onGloballyPositioned { hits.root = it }

@Composable
fun <K : Any> Modifier.hit(hits: Hits<K>, key: K?): Modifier {
    if (key == null) return this
    DisposableEffect(hits, key) { onDispose { hits.places.remove(key) } }
    return onGloballyPositioned { hits.places[key] = it }
}

/** Leiste unten mit Symbol und Wort, damit nichts Wichtiges in einem Menü steckt. */
@Composable
fun Actions(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) =
    Row(modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow).navigationBarsPadding().padding(4.dp, 6.dp), Arrangement.SpaceEvenly, content = content)

@Composable
fun RowScope.Action(icon: Int, name: String, color: Color = MaterialTheme.colorScheme.onSurface, on: Boolean? = null, onClick: () -> Unit) = Column(
    Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).semantics { if (on != null) selected = on }.padding(vertical = 9.dp), horizontalAlignment = Alignment.CenterHorizontally,
) {
    Icon(painterResource(icon), null, tint = color)
    Text(name, Modifier.padding(top = 3.dp), color = color, style = MaterialTheme.typography.labelMedium, maxLines = 1)
}

@Composable
fun CheckBox(done: Boolean, modifier: Modifier = Modifier, size: Int = 24) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier.size(size.dp).then(if (done) Modifier.background(colors.primaryContainer, RoundedCornerShape(8.dp)) else Modifier.border(2.2.dp, colors.outline, RoundedCornerShape(8.dp))), Alignment.Center,
    ) { if (done) Icon(painterResource(R.drawable.check), null, Modifier.size((size * 0.7f).dp), tint = colors.onPrimaryContainer) }
}

/** Kopf der Hauptansichten: großer Titel, darunter klein, was gerade zu sehen ist, rechts Suche und Menü. */
@Composable
fun Header(title: String, sub: String, onTitle: (() -> Unit)? = null, content: @Composable RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(12.dp, 10.dp, 6.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).then(if (onTitle != null) Modifier.clickable(onClick = onTitle) else Modifier).padding(8.dp, 2.dp)) {
            Text(title, style = MaterialTheme.typography.headlineLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        content()
    }

/** Kopf der Unterseiten mit Zurück-Pfeil. */
@Composable
fun BackHeader(title: String, sub: String? = null, onBack: () -> Unit, content: @Composable RowScope.() -> Unit = {}) =
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(4.dp, 10.dp, 6.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onBack) { Icon(painterResource(R.drawable.back), "Back") }
        Column(Modifier.weight(1f).padding(start = 4.dp)) {
            Text(title, style = MaterialTheme.typography.headlineMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (sub != null) Text(sub, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        content()
    }

@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow), content = content)

/** Zeile mit Symbol, wie in Einstellungen und Details. */
@Composable
fun Line(icon: Int?, title: String, sub: String? = null, modifier: Modifier = Modifier, stroke: Color? = null, onClick: (() -> Unit)? = null, end: @Composable () -> Unit = {}) = Row(
    modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).heightIn(min = 58.dp).padding(16.dp, 10.dp), verticalAlignment = Alignment.CenterVertically,
) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.width(24.dp), Alignment.Center) {
        if (stroke != null) Stroke(stroke) else if (icon != null) Icon(painterResource(icon), null, tint = colors.onSurfaceVariant)
    }
    Column(Modifier.weight(1f).padding(start = 16.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (sub != null) Text(sub, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
    end()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickDate(initial: LocalDate, action: String = "OK", onDismiss: () -> Unit, onPick: (LocalDate) -> Unit) {
    val start = if (initial.year < 1900) initial.withYear(LocalDate.now().year) else initial
    val state = rememberDatePickerState(start.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
    // Ein anderes Jahr behält Tag und Monat. Von sich aus würde Android nur dorthin blättern und den alten Tag gewählt lassen.
    LaunchedEffect(state) {
        fun date(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
        var shown = YearMonth.from(date(state.displayedMonthMillis))
        snapshotFlow { state.displayedMonthMillis }.collect { ms ->
            val now = YearMonth.from(date(ms))
            val months = ChronoUnit.MONTHS.between(shown, now)
            shown = now
            val picked = state.selectedDateMillis?.let(::date)
            // Ganze Jahre auf einmal gibt es nur über die Jahresliste, Blättern geht Monat für Monat.
            if (months == 0L || months % 12 != 0L || picked == null || picked.year == now.year) return@collect
            val same = picked.withYear(now.year)
            state.selectedDateMillis = same.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            if (YearMonth.from(same) != now) {
                shown = YearMonth.from(same)
                state.displayedMonthMillis = same.withDayOfMonth(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            }
        }
    }
    DatePickerDialog(
        onDismiss, { TextButton({ onDismiss(); state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) } }) { Text(action) } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    ) { DatePicker(state) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickTime(initial: LocalTime, onDismiss: () -> Unit, onPick: (LocalTime) -> Unit) {
    val state = rememberTimePickerState(initial.hour, initial.minute, DateFormat.is24HourFormat(LocalContext.current))
    AlertDialog(
        onDismiss, { TextButton({ onDismiss(); onPick(LocalTime.of(state.hour, state.minute)) }) { Text("OK") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } }, text = { TimePicker(state) },
    )
}

/** Eine Auswahl aus wenigen Möglichkeiten. */
@Composable
fun <T> Choice(title: String, options: List<Pair<T, String>>, now: T?, onDismiss: () -> Unit, onPick: (T) -> Unit) = AlertDialog(
    onDismissRequest = onDismiss, title = { Text(title) },
    text = {
        androidx.compose.foundation.lazy.LazyColumn {
            items(options.size) { n ->
                val (value, name) = options[n]
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { onDismiss(); onPick(value) }.semantics { selected = value == now }.padding(8.dp, 13.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, Modifier.weight(1f), color = if (value == now) MaterialTheme.colorScheme.primary else Color.Unspecified)
                    if (value == now) Icon(painterResource(R.drawable.check), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    },
    confirmButton = {}, dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
)

@Composable
fun Swatches(now: String, onPick: (String) -> Unit) = Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
    val colors = MaterialTheme.colorScheme
    COLORS.forEach { c ->
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).clickable { onPick(c) }.semantics { contentDescription = c; selected = c == now }, Alignment.Center) {
            Box(Modifier.size(30.dp).background(LocalAccents.current.line(c)!!, RoundedCornerShape(10.dp)).then(if (c == now) Modifier.border(3.dp, colors.onSurface, RoundedCornerShape(10.dp)) else Modifier))
        }
    }
}

@Composable
fun SectionTitle(text: String) = Text(text, Modifier.padding(8.dp, 14.dp, 8.dp, 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleSmall)
