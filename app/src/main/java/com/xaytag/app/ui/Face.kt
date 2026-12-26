package com.xaytag.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xaytag.app.LocalAccents
import com.xaytag.app.R
import com.xaytag.app.core.faceColor
import com.xaytag.app.core.initial
import com.xaytag.app.data.Photos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Bild oder Anfangsbuchstabe. [known] false: unbekannte Nummer, immer grau. */
@Composable
fun Face(name: String, photo: String?, accents: Boolean, size: Int = 44, known: Boolean = true) {
    val context = LocalContext.current
    val px = with(LocalDensity.current) { size.dp.roundToPx() }
    val image by produceState(photo?.let { Photos.cached(it, px) }, photo, px) { if (photo != null) value = Photos.cached(photo, px) ?: withContext(Dispatchers.IO) { Photos.load(context, photo, px) } else value = null }
    val colors = MaterialTheme.colorScheme
    val fill = if (accents && known) LocalAccents.current.fill(faceColor(name)) ?: colors.secondaryContainer else colors.secondaryContainer
    Box(Modifier.size(size.dp).clip(RoundedCornerShape((size * 0.32f).dp)).background(fill).clearAndSetSemantics {}, Alignment.Center) {
        val b = image
        if (b != null) Image(remember(b) { b.asImageBitmap() }, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else if (known) Text(initial(name), color = colors.onSurface, fontSize = (size * 0.4f).sp, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
        else Icon(painterResource(R.drawable.person), null, Modifier.size((size * 0.5f).dp), tint = colors.onSurfaceVariant)
    }
}

/** Teil einer Karte in einer Liste: nur außen rund. */
fun Modifier.part(first: Boolean, last: Boolean): Modifier = clip(RoundedCornerShape(if (first) 22.dp else 0.dp, if (first) 22.dp else 0.dp, if (last) 22.dp else 0.dp, if (last) 22.dp else 0.dp))

/** Zeile mit Gesicht, wie in Recents, Contacts und Keypad. */
@Composable
fun PersonRow(
    title: String, photo: String?, accents: Boolean, known: Boolean, modifier: Modifier = Modifier, on: Boolean = false, alert: Boolean = false, count: Int = 1,
    sub: @Composable RowScope.() -> Unit, end: @Composable () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().background(if (on) colors.primary.copy(alpha = 0.18f).compositeOver(colors.surfaceContainerLow) else colors.surfaceContainerLow).padding(start = 14.dp, end = 6.dp).heightIn(min = 64.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Face(title, photo, accents, known = known)
        Column(Modifier.weight(1f).padding(14.dp, 9.dp, 6.dp, 9.dp)) {
            Text(if (count > 1) "$title ($count)" else title, color = if (alert) colors.error else colors.onSurface, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) { sub() }
        }
        end()
    }
}

@Composable
fun Soft(text: String, modifier: Modifier = Modifier) = Text(text, modifier, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)

@Composable
fun CallButton(name: String, onClick: () -> Unit) = IconButton(onClick) { Icon(painterResource(R.drawable.call), "Call $name", Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary) }

@Composable
fun Empty(title: String, text: String, action: String? = null, onClick: () -> Unit = {}) = Column(Modifier.fillMaxWidth().padding(28.dp, 56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Text(title, style = MaterialTheme.typography.titleLarge, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    Text(text, Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    if (action != null) androidx.compose.material3.Button(onClick, Modifier.padding(top = 18.dp).heightIn(min = 48.dp), shape = RoundedCornerShape(14.dp), colors = blueButton()) { Text(action) }
}

@Composable
fun blueButton() = androidx.compose.material3.ButtonDefaults.buttonColors(MaterialTheme.colorScheme.primaryContainer, Color.White)
