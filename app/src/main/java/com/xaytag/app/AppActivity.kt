package com.xaytag.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import com.xaytag.app.core.Field
import com.xaytag.app.core.Person
import com.xaytag.app.ui.PhoneModel
import com.xaytag.app.ui.Root
import com.xaytag.app.ui.Screen
import com.xaytag.app.ui.Tab
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Im Manifest starten die Icons über activity-alias. Der erste heißt .MainActivity und darf nie umbenannt werden.
 * Von außen kommt hier nur an, was eine Ansicht öffnet. Nichts davon ruft an oder ändert etwas, ohne dass man tippt.
 */
class AppActivity : ComponentActivity() {
    private val model: PhoneModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Sonst legt Android einen weißen Streifen hinter die drei Knöpfe.
        window.isNavigationBarContrastEnforced = false
        if (savedInstanceState == null) handle(intent)
        setContent { AppTheme { Root(model) } }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handle(intent) }
    override fun onStart() { super.onStart(); model.started() }
    override fun onStop() { super.onStop(); model.stopped() }

    private fun handle(intent: Intent) {
        val action = intent.action ?: return
        val data = intent.data
        when (action) {
            RECENTS -> model.fresh { model.show(Tab.RECENTS) }
            CONTACTS -> model.fresh { model.show(Tab.CONTACTS) }
            KEYPAD -> model.fresh { model.show(Tab.KEYPAD) }
            PERSON -> intent.getStringExtra("number")?.let { n -> model.fresh { model.openNumber(n) } }
            Intent.ACTION_DIAL -> model.fresh { model.show(Tab.KEYPAD); if (data?.scheme == "tel") model.typed = clean(data) }
            Intent.ACTION_VIEW -> when {
                data?.scheme == "tel" -> model.fresh { model.show(Tab.KEYPAD); model.typed = clean(data) }
                data?.authority == ContactsContract.AUTHORITY -> lifecycleScope.launch {
                    val found = withContext(Dispatchers.IO) { runCatching { contentResolver.query(data, arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.LOOKUP_KEY), null, null, null)?.use { c -> if (c.moveToFirst()) c.getLong(0) to c.getString(1).orEmpty() else null } }.getOrNull() }
                    model.fresh { if (found != null) model.open(Screen.Contact(found.first, found.second)) else model.show(Tab.CONTACTS) }
                }
                data?.scheme == "content" -> model.fresh { model.importing = data }
            }
            Intent.ACTION_INSERT, Intent.ACTION_INSERT_OR_EDIT -> {
                fun text(key: String) = intent.getStringExtra(key)?.trim().orEmpty()
                val name = text(ContactsContract.Intents.Insert.NAME)
                val p = Person(
                    first = name.substringBeforeLast(' ', name), last = if (' ' in name) name.substringAfterLast(' ') else "", company = text(ContactsContract.Intents.Insert.COMPANY), note = text(ContactsContract.Intents.Insert.NOTES),
                    phones = listOf(ContactsContract.Intents.Insert.PHONE, ContactsContract.Intents.Insert.SECONDARY_PHONE, ContactsContract.Intents.Insert.TERTIARY_PHONE).map(::text).filter { it.isNotEmpty() }.map { Field(it) },
                    mails = listOf(ContactsContract.Intents.Insert.EMAIL, ContactsContract.Intents.Insert.SECONDARY_EMAIL).map(::text).filter { it.isNotEmpty() }.map { Field(it, "Home") },
                )
                model.fresh { if (action == Intent.ACTION_INSERT) model.new(p) else model.open(Screen.AddTo(p)) }
            }
            else -> return
        }
        intent.action = null
        setIntent(intent)
    }

    private fun clean(uri: Uri) = uri.schemeSpecificPart.orEmpty().filter { it in "0123456789+*#,;" }.take(60)

    companion object {
        const val RECENTS = "com.xaytag.app.RECENTS"
        const val CONTACTS = "com.xaytag.app.CONTACTS"
        const val KEYPAD = "com.xaytag.app.KEYPAD"
        const val PERSON = "com.xaytag.app.PERSON"
    }
}
