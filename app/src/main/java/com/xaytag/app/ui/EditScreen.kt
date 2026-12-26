package com.xaytag.app.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.xaytag.app.R
import com.xaytag.app.core.*
import com.xaytag.app.data.Photos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

@Composable
fun plainField() = TextFieldDefaults.colors(
    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow, focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
)

@Composable
private fun Input(value: String, label: String, modifier: Modifier = Modifier, type: KeyboardType = KeyboardType.Text, lines: Int = 1, onChange: (String) -> Unit) = TextField(
    value, onChange, modifier.fillMaxWidth(), label = { Text(label) }, singleLine = lines == 1, maxLines = lines, colors = plainField(),
    keyboardOptions = KeyboardOptions(if (type == KeyboardType.Text) (if (lines == 1) KeyboardCapitalization.Words else KeyboardCapitalization.Sentences) else KeyboardCapitalization.None, keyboardType = type),
)

@Composable
private fun Fields(name: String, add: String, list: List<Field>, labels: List<String>, type: KeyboardType, first: String, onChange: (List<Field>) -> Unit) {
    var pick by remember { mutableStateOf<Int?>(null) }
    Card(Modifier.padding(bottom = 10.dp)) {
        list.forEachIndexed { i, f ->
            fun set(n: Field) = onChange(list.toMutableList().also { it[i] = n })
            Row(verticalAlignment = Alignment.CenterVertically) {
                Input(f.value, name, Modifier.weight(1f), type, if (type == KeyboardType.Text) 5 else 1) { set(f.copy(value = it)) }
                TextButton({ pick = i }) { Text(f.label, color = MaterialTheme.colorScheme.primary, maxLines = 1) }
                IconButton({ onChange(list.filterIndexed { n, _ -> n != i }) }) { Icon(painterResource(R.drawable.close), "Remove $name", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        Line(R.drawable.plus, add, onClick = { onChange(list + Field("", first)) })
    }
    pick?.let { i -> list.getOrNull(i)?.let { f -> Choice("Label", (labels + f.label).distinct().map { it to it }, f.label, { pick = null }) { l -> onChange(list.toMutableList().also { it[i] = f.copy(label = l) }) } } }
}

@Composable
fun EditScreen(model: PhoneModel, e: Screen.Edit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val d = e.draft
    var leave by remember { mutableStateOf(false) }
    var date by remember { mutableStateOf(false) }
    var picture by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) scope.launch { runCatching { withContext(Dispatchers.IO) { Photos.jpeg(context, uri) } }.onSuccess { e.photo = it; e.picture = uri }.onFailure { model.message = Message("This picture can't be opened") } }
    }
    fun choose() = runCatching { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }.onFailure { model.message = Message("There is no app for pictures") }.let {}
    fun close() { if (e.changed) leave = true else model.back() }
    BackHandler { close() }
    Column(Modifier.fillMaxSize().imePadding()) {
        BackHeader(if (e.old == null) "New contact" else "Edit contact", null, ::close)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp, 0.dp, 12.dp, 16.dp)) {
            val photo = if (e.photo?.isEmpty() == true) null else e.picture?.toString() ?: d.photo
            Column(Modifier.align(Alignment.CenterHorizontally).clip(RoundedCornerShape(28.dp)).clickable { if (photo == null) choose() else picture = true }.padding(12.dp, 6.dp, 12.dp, 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val name = d.copy(name = "").let { if (it.first.isBlank() && it.last.isBlank() && it.company.isBlank()) "" else it.heading }
                Face(name, photo, model.store.accents, 84, name.isNotEmpty())
                Text(if (photo == null) "Add picture" else "Change picture", Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
            }
            Card(Modifier.padding(bottom = 10.dp)) {
                Input(d.first, "First name") { e.draft = d.copy(first = it) }
                Input(d.last, "Last name") { e.draft = d.copy(last = it) }
                Input(d.company, "Company") { e.draft = d.copy(company = it) }
            }
            Fields("Number", "Add number", d.phones, PHONE_LABELS, KeyboardType.Phone, "Mobile") { e.draft = d.copy(phones = it) }
            Fields("Mail", "Add mail", d.mails, OTHER_LABELS, KeyboardType.Email, "Home") { e.draft = d.copy(mails = it) }
            Fields("Address", "Add address", d.places, OTHER_LABELS, KeyboardType.Text, "Home") { e.draft = d.copy(places = it) }
            Card(Modifier.padding(bottom = 10.dp)) {
                Line(R.drawable.cake, "Birthday", birthText(d.birthday) ?: "None", onClick = { date = true }) { if (d.birthday.isNotEmpty()) IconButton({ e.draft = d.copy(birthday = "") }) { Icon(painterResource(R.drawable.close), "Remove birthday", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) } }
                birthDate(d.birthday)?.let { b ->
                    Row(Modifier.fillMaxWidth().clickable { e.draft = d.copy(birthday = if (b.year == 1600) b.withYear(LocalDate.now().year - 30).toString() else "--%02d-%02d".format(b.monthValue, b.dayOfMonth)) }.padding(16.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        CheckBox(b.year == 1600); Text("Year not known", Modifier.padding(start = 16.dp), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
            Card { Input(d.note, "Notes", lines = 8) { e.draft = d.copy(note = it) } }
        }
        Actions {
            Action(R.drawable.close, "Cancel") { close() }
            Action(R.drawable.check, if (e.saving) "Saving…" else "Save", MaterialTheme.colorScheme.primary) { model.save(e) }
        }
    }
    if (date) PickDate(birthDate(d.birthday)?.takeIf { it.year > 1900 } ?: LocalDate.of(LocalDate.now().year - 30, 1, 1), onDismiss = { date = false }) { e.draft = e.draft.copy(birthday = it.toString()) }
    if (leave) AlertDialog({ leave = false }, title = { Text("Save this contact?") }, text = { Text("You changed something.") },
        confirmButton = { TextButton({ leave = false; model.save(e) }) { Text("Save") } }, dismissButton = { TextButton({ leave = false; model.back() }) { Text("Discard", color = MaterialTheme.colorScheme.error) } })
    if (picture) Choice("Picture", listOf(true to "Choose another", false to "Remove"), null, { picture = false }) { if (it) choose() else { e.photo = ByteArray(0); e.picture = null } }
}
