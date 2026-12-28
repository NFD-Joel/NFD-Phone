package com.xaytag.app.ui

import android.Manifest
import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.xaytag.app.BuildConfig
import com.xaytag.app.R
import com.xaytag.app.call.Dial
import com.xaytag.app.data.plural

private enum class Pref { START, SORT, TRASH }

private fun ago(time: Long): String {
    val m = ((System.currentTimeMillis() - time) / 60_000).toInt()
    return when { m < 1 -> "just now"; m < 60 -> "${plural(m, "minute")} ago"; m < 1440 -> "${plural(m / 60, "hour")} ago"; else -> "${plural(m / 1440, "day")} ago" }
}

/** Fragt Android, ob NFD Phone die Telefon-App werden darf. */
@Composable
fun askPhoneApp(model: PhoneModel, role: String = RoleManager.ROLE_DIALER): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { model.started() }
    return {
        val roles = context.getSystemService(RoleManager::class.java)
        if (roles.isRoleAvailable(role)) launcher.launch(roles.createRequestRoleIntent(role)) else model.message = Message("This device has no phone")
    }
}

private fun permissions() = buildList {
    addAll(listOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS, Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG, Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE))
    if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
}.toTypedArray()

@Composable
fun SetupScreen(model: PhoneModel) {
    val colors = MaterialTheme.colorScheme
    val ask = askPhoneApp(model)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { model.store.useAlongside(); model.started() }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text("NFD Phone", Modifier.padding(4.dp, 28.dp, 4.dp, 6.dp), style = MaterialTheme.typography.headlineLarge)
        Text("Calls and contacts in one app. No internet, no Google services.", Modifier.padding(horizontal = 4.dp), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(24.dp))
        Card {
            Line(R.drawable.call, "Calls", "NFD Phone shows your calls and lets you answer them")
            Line(R.drawable.person, "Contacts", "They stay in Android's own storage, so other apps still see them")
            Line(R.drawable.recording, "Recording", "Android only lets its own phone app record calls. You can switch back to it at any time in the settings.")
        }
        Spacer(Modifier.height(24.dp))
        Button(ask, Modifier.fillMaxWidth().height(58.dp), shape = RoundedCornerShape(18.dp), colors = blueButton()) { Text("Use as phone app", style = MaterialTheme.typography.titleMedium) }
        TextButton({ launcher.launch(permissions()) }, Modifier.fillMaxWidth().padding(top = 8.dp).height(52.dp)) { Text("Keep my current phone app", color = colors.primary) }
    }
}

private fun open(c: Context, vararg actions: String) = actions.any { a -> runCatching { c.startActivity(Intent(a).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess }

@Composable
fun SettingsScreen(model: PhoneModel) {
    val store = model.store
    val context = LocalContext.current
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { if (it != null) store.chooseBackup(it) }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) model.importFile(it) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { model.started() }
    val ask = askPhoneApp(model)
    var pick by remember { mutableStateOf<Pref?>(null) }
    var stop by remember { mutableStateOf(false) }
    fun files(launch: () -> Unit) = try { launch() } catch (_: ActivityNotFoundException) { model.message = Message("Android's file picker is not available") }
    val views = listOf("last" to "Last used") + Tab.entries.map { it.id to it.label }
    val missing = remember(model.checked) { permissions().filter { !store.may(it) } }
    Column(Modifier.fillMaxSize()) {
        BackHeader("Settings", null, model::back)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(12.dp, 0.dp, 12.dp, 80.dp)) {
            item { SectionTitle("Appearance") }
            item {
                Card {
                    Line(R.drawable.recents, "Start view", views.first { it.first == store.startView }.second, onClick = { pick = Pref.START })
                    Line(null, "Color accents", "Colored letters for your contacts. Turn off to keep everything grey.", Modifier.toggleable(store.accents, role = Role.Switch, onValueChange = store::showAccents)) { Switch(store.accents, null, Modifier.padding(start = 12.dp)) }
                    val icon = rememberAppIcon("com.xaytag.app.MainActivity", "com.xaytag.app.Icon")
                    var now by remember { mutableStateOf(icon.current) }
                    IconPicker("App icon", R.drawable.ic_fg, icon, now) { now = it }
                }
            }
            item { SectionTitle("Calls") }
            item {
                Card {
                    if (model.isPhoneApp) Line(R.drawable.call, "Call screen", "NFD Phone. To record a call, switch to the GrapheneOS phone app here first.", onClick = { if (!open(context, Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS, Settings.ACTION_SETTINGS)) model.message = Message("Android's settings can't be opened") })
                    else Line(R.drawable.call, "Call screen", "Another phone app. Tap to use NFD Phone.", onClick = ask)
                    if (missing.isNotEmpty()) Line(null, "Missing permissions", "Some things don't work yet. Tap to allow them.", onClick = {
                        permission.launch(missing.toTypedArray())
                        // Nach zwei Neins fragt Android nicht mehr, dann geht es nur in den App-Einstellungen.
                        if (missing.none { (context as? android.app.Activity)?.shouldShowRequestPermissionRationale(it) == true } && store.alongside) context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
                    })
                    Line(R.drawable.block, "Blocking", listOfNotNull(if (store.blockHidden) "Hidden numbers" else null, if (store.blockUnknown) "Unknown numbers" else null, store.blocked.size.takeIf { it > 0 }?.let { plural(it, "number") }).joinToString(", ").ifEmpty { "Nothing blocked" }, onClick = { model.open(Screen.Blocking) })
                    Line(R.drawable.message, "Quick replies", "Messages to send when you decline a call", onClick = { model.open(Screen.Replies) })
                    Line(R.drawable.keypad, "Keypad tones", null, Modifier.toggleable(store.tones, role = Role.Switch, onValueChange = store::playTones)) { Switch(store.tones, null, Modifier.padding(start = 12.dp)) }
                }
            }
            item { SectionTitle("Contacts") }
            item {
                Card {
                    Line(R.drawable.person, "Sort by", if (store.byLast) "Last name" else "First name", onClick = { pick = Pref.SORT })
                    Line(R.drawable.sim, "Import from SIM card", "Contacts you already have are skipped. The SIM card is not changed.", onClick = { if (store.mayContacts) model.importSim() else model.message = Message("Allow contacts first") })
                    Line(R.drawable.restore, "Import a .vcf file", "Also restores a backup", onClick = { files { file.launch(arrayOf("text/vcard", "text/x-vcard", "text/directory", "application/octet-stream", "text/plain")) } })
                }
            }
            item { SectionTitle("Quick settings tiles") }
            item { TileList { model.message = Message(it) } }
            item { SectionTitle("Backup") }
            item {
                Card {
                    val status = when {
                        store.backupFolder == null -> "Off. Your contacts are only on this phone."
                        store.backupError != null -> "Problem: ${store.backupError}"
                        store.backingUp -> "Saving…"
                        else -> "${store.backupFolder!!.lastPathSegment?.substringAfter(':').orEmpty().ifEmpty { "Chosen folder" }}. " + if (store.lastBackup > 0) "Last backup ${ago(store.lastBackup)}" else "Not saved yet"
                    }
                    Line(R.drawable.copy, if (store.backupFolder == null) "Choose backup folder" else "Backup folder", status, onClick = { files { folder.launch(null) } })
                    if (store.backupFolder != null) {
                        Line(null, "Back up now", "Also happens every time you leave the app after a change", onClick = { store.backup(true) })
                        Line(null, "Turn off backup", onClick = { stop = true })
                    }
                }
            }
            item { Text("One .vcf file per day with all contacts and pictures, the last 14 are kept. Calls are not included. Copy the folder to a computer now and then, because it is on the same phone.", Modifier.padding(8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
            item { SectionTitle("Trash") }
            item {
                Card {
                    Line(R.drawable.trash, "Trash", if (store.trash.isEmpty()) "Empty" else plural(store.trash.size, "contact"), onClick = { model.open(Screen.Trash) })
                    Line(null, "Empty trash automatically", if (store.trashDays == 0) "Never" else "After ${store.trashDays} days", onClick = { pick = Pref.TRASH })
                }
            }
            item { SectionTitle("About") }
            item { Card { Line(null, "NFD Phone ${BuildConfig.VERSION_NAME}", "No internet, no Google services. Emergency calls are always made by Android's own phone app.") } }
        }
    }
    val done = { pick = null }
    when (pick) {
        Pref.START -> Choice("Start view", views, store.startView, done, store::startWith)
        Pref.SORT -> Choice("Sort by", listOf(false to "First name", true to "Last name"), store.byLast, done, store::sortBy)
        Pref.TRASH -> Choice("Empty trash", listOf(7, 30, 90, 0).map { it to if (it == 0) "Never" else "After $it days" }, store.trashDays, done, store::keepTrash)
        null -> {}
    }
    if (stop) ConfirmDialog("Turn off backup?", "The files already in the folder stay there.", "Turn off", onDismiss = { stop = false }) { store.chooseBackup(null) }
}

@Composable
fun BlockingScreen(model: PhoneModel) {
    val store = model.store
    val context = LocalContext.current
    var add by remember { mutableStateOf(false) }
    val ask = askPhoneApp(model, RoleManager.ROLE_CALL_SCREENING)
    val works = remember(model.checked) { Dial.screens(context) }
    Column(Modifier.fillMaxSize()) {
        BackHeader("Blocking", if (works) "Blocked calls don't ring" else "Off", model::back)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(12.dp, 0.dp, 12.dp, 80.dp)) {
            if (!works) item { Card(Modifier.padding(bottom = 10.dp)) { Line(R.drawable.block, "Turn on blocking", "You use another phone app. Let NFD Phone check calls before they ring.", onClick = ask) } }
            item {
                Card {
                    Line(null, "Hidden numbers", "Callers who hide their number", Modifier.toggleable(store.blockHidden, role = Role.Switch) { store.blockWho(hidden = it) }) { Switch(store.blockHidden, null, Modifier.padding(start = 12.dp)) }
                    Line(null, "Unknown numbers", "Everyone not in your contacts, except numbers you called yourself", Modifier.toggleable(store.blockUnknown, role = Role.Switch) { store.blockWho(unknown = it) }) { Switch(store.blockUnknown, null, Modifier.padding(start = 12.dp)) }
                }
            }
            item { Text("For 24 hours after an emergency call, hidden and unknown numbers always get through.", Modifier.padding(8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
            item { SectionTitle("Hidden and unknown callers are") }
            item {
                Card {
                    fun icon(on: Boolean) = if (on) R.drawable.check else null
                    Line(icon(!store.silence), "Declined", "The call ends right away", Modifier.selectable(!store.silence, role = Role.RadioButton) { store.blockWho(silent = false) })
                    Line(icon(store.silence), "Silenced", "It rings for them, but not for you", Modifier.selectable(store.silence, role = Role.RadioButton) { store.blockWho(silent = true) })
                }
            }
            if (store.blocked.isNotEmpty()) item { SectionTitle("Blocked numbers") }
            if (store.blocked.isNotEmpty() && Dial.isPhoneApp(context)) item { Text("Always declined, for calls and messages. NFD Messages uses the same list.", Modifier.padding(8.dp, 0.dp, 8.dp, 10.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
            items(store.blocked, { it.key }) { b ->
                Card(Modifier.padding(bottom = 8.dp)) {
                    Line(R.drawable.block, store.nameOf(b.number), store.blockedCalls(b).let { if (it == 0) "No calls blocked yet" else "Blocked ${plural(it, "call")}" }) {
                        TextButton({ store.unblock(listOf(b.number)); model.message = Message("Unblocked") { store.block(listOf(b.number)) } }) { Text("Unblock", color = MaterialTheme.colorScheme.primary) }
                    }
                }
            }
        }
        Actions { Action(R.drawable.plus, "Add number", MaterialTheme.colorScheme.primary) { add = true } }
    }
    if (add) NameDialog("Block a number", "", "Block", "Type the number", { add = false }) { t -> if (t.count { it.isDigit() } >= 3) store.block(listOf(t)) else model.message = Message("This is not a phone number") }
}

@Composable
fun RepliesScreen(model: PhoneModel) {
    val store = model.store
    var edit by remember { mutableStateOf<Int?>(null) }
    Column(Modifier.fillMaxSize()) {
        BackHeader("Quick replies", "Sent as a text message", model::back)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(12.dp, 0.dp, 12.dp, 80.dp)) {
            items(store.replies.size) { i ->
                val r = store.replies[i]
                Card(Modifier.padding(bottom = 8.dp)) {
                    Line(R.drawable.message, r, onClick = { edit = i }) {
                        IconButton({ val before = store.replies; store.saveReplies(before.filterIndexed { n, _ -> n != i }); model.message = Message("Deleted") { store.saveReplies(before) } }) { Icon(painterResource(R.drawable.trash), "Delete $r", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
        }
        Actions { Action(R.drawable.plus, "New reply", MaterialTheme.colorScheme.primary) { edit = -1 } }
    }
    edit?.let { i -> NameDialog(if (i < 0) "New reply" else "Change reply", store.replies.getOrNull(i).orEmpty(), "Save", onDismiss = { edit = null }) { t -> val one = t.replace('\n', ' ').take(160); store.saveReplies(if (i < 0) store.replies + one else store.replies.mapIndexed { n, r -> if (n == i) one else r }) } }
}
