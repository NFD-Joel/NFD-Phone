package com.xaytag.app

import android.app.NotificationManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.SystemClock
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.MediaStore
import android.util.SizeF
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import com.xaytag.app.core.*
import com.xaytag.app.data.Widgets
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith

const val MIN = 60_000L
const val HOUR = 60 * MIN

/** Bedient die App wie ein Nutzer. Bilder landen auf dem Zweig "shots", bei Fehlern als FAIL-*.png. */
abstract class Base {
    val inst = InstrumentationRegistry.getInstrumentation()
    val context: Context = inst.targetContext
    val app = context.applicationContext as App
    val device = UiDevice.getInstance(inst)
    val shots = File(context.filesDir, "shots").apply { mkdirs() }
    val center: NotificationManager = context.getSystemService(NotificationManager::class.java)

    @get:Rule val onFailure = object : TestWatcher() {
        override fun failed(e: Throwable?, d: Description) { device.takeScreenshot(File(shots, "FAIL-${d.methodName}.png")) }
    }

    fun <T> main(work: () -> T): T { var out: T? = null; inst.runOnMainSync { out = work() }; @Suppress("UNCHECKED_CAST") return out as T }
    fun <T> onMain(work: suspend () -> T): T = runBlocking { withContext(Dispatchers.Main) { work() } }
    fun waitFor(what: String, ok: () -> Boolean) { repeat(80) { if (ok()) return else Thread.sleep(250) }; broken(what) }
    /** Bild sofort, bevor das Aufräumen etwas ändert. */
    fun broken(what: String): Nothing { device.takeScreenshot(File(shots, "FAIL-at-${what.filter { it.isLetterOrDigit() }.take(30)}.png")); throw AssertionError(what + ", Anrufe: " + main { com.xaytag.app.call.Hub.calls.map { "${it.number} ${it.state}" } }) }
    fun nice(number: String) = main { app.store.pretty(number) }
    fun shot(name: String) { device.waitForIdle(); Thread.sleep(700); device.takeScreenshot(File(shots, "$name.png")) }
    fun find(text: String): UiObject2? = device.findObject(By.text(text).pkg(context.packageName)) ?: device.findObject(By.desc(text).pkg(context.packageName))
    fun obj(text: String): UiObject2 { repeat(50) { find(text)?.let { return it }; Thread.sleep(200) }; broken("'$text' nicht gefunden") }
    fun gone(text: String) = waitFor("'$text' noch da") { find(text) == null }
    fun tap(text: String) { repeat(4) { try { obj(text).click(); device.waitForIdle(); return } catch (_: StaleObjectException) { Thread.sleep(200) } }; throw AssertionError("'$text' nicht antippbar") }

    fun launch() {
        context.startActivity(Intent(context, AppActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        obj("Settings"); device.waitForIdle()
    }

    fun phoneApp(on: Boolean) {
        val role = if (on) context.packageName else "com.android.dialer"
        device.executeShellCommand("cmd role add-role-holder android.app.role.DIALER $role")
        waitFor("Telefon-App nicht umgestellt") { com.xaytag.app.call.Dial.isPhoneApp(context) == on }
    }

    fun addCall(number: String, type: Int, ago: Long, seconds: Int = 0, new: Boolean = false) {
        context.contentResolver.insert(CallLog.Calls.CONTENT_URI, ContentValues().apply {
            put(CallLog.Calls.NUMBER, number); put(CallLog.Calls.NUMBER_PRESENTATION, if (number.isEmpty()) CallLog.Calls.PRESENTATION_RESTRICTED else CallLog.Calls.PRESENTATION_ALLOWED)
            put(CallLog.Calls.TYPE, type); put(CallLog.Calls.DATE, System.currentTimeMillis() - ago); put(CallLog.Calls.DURATION, seconds); put(CallLog.Calls.NEW, if (new) 1 else 0)
        })
    }

    fun wipe() {
        context.contentResolver.delete(CallLog.Calls.CONTENT_URI, null, null)
        context.contentResolver.delete(ContactsContract.RawContacts.CONTENT_URI.buildUpon().appendQueryParameter(ContactsContract.CALLER_IS_SYNCADAPTER, "true").build(), null, null)
        context.contentResolver.delete(ContactsContract.RawContacts.CONTENT_URI, null, null)
        main {
            val s = app.store
            s.deleteForever(s.trash); s.unblock(s.blocked.map { it.number }); s.callbacks.forEach { c -> s.callbackDone(c.number) }
            s.blockWho(false, false, false); s.showAccents(true); s.startWith("recents"); s.sortBy(false); s.useAlongside(); s.saveReplies(com.xaytag.app.data.FIRST_REPLIES)
            s.refresh()
        }
        waitFor("nicht leer") { main { app.store.people?.isEmpty() == true && app.store.calls?.isEmpty() == true } }
        center.cancelAll()
    }

    val names = listOf(
        Person(first = "Ana", last = "Benítez", phones = listOf(Field("0985 555 021")), mails = listOf(Field("anabenitez@example.com", "Home")), birthday = "2003-01-20", starred = true, note = "Likes tea"),
        Person(first = "Andreas", last = "Funk", phones = listOf(Field("0985 555 044"), Field("071 555 044", "Work"))), Person(company = "Electro Sur", phones = listOf(Field("0985 555 130", "Work"))),
        Person(first = "Martin", last = "Krause", phones = listOf(Field("+49 171 5550100")), starred = true), Person(company = "Motores Itapúa", phones = listOf(Field("071 555 200", "Work"))),
        Person(first = "Papa", phones = listOf(Field("0985 555 001")), starred = true), Person(first = "Workshop", phones = listOf(Field("0985 555 300", "Work")), starred = true), Person(first = "Lucia", phones = listOf(Field("0985 555 310")), starred = true),
    )

    fun seed() {
        names.forEach { app.store.contacts.save(null, it) }
        val c = CallLog.Calls.INCOMING_TYPE; val o = CallLog.Calls.OUTGOING_TYPE; val m = CallLog.Calls.MISSED_TYPE
        addCall("0985555021", c, 5 * MIN, 45); addCall("0985555300", o, 9 * MIN, 120); addCall("0985555014", m, 12 * MIN, new = true)
        addCall("+491715550100", o, 26 * HOUR, 1451); addCall("0985555130", c, 27 * HOUR, 60); addCall("0985555130", o, 27 * HOUR + MIN, 0); addCall("0985555130", c, 27 * HOUR + 3 * MIN, 30); addCall("0985555001", m, 29 * HOUR, new = true); addCall("", m, 30 * HOUR)
        addCall("0985555021", o, 75 * HOUR, 180)
        main { app.store.refresh() }
        waitFor("nicht geladen") { main { app.store.people?.size == names.size && app.store.calls?.size == 10 } }
    }

    @Before fun setUp() {
        device.wakeUp(); device.pressHome()
        onMain { app.store.ready.await() }
        phoneApp(true)
        wipe()
    }
}

@RunWith(AndroidJUnit4::class)
class DeviceTest : Base() {
    /** Eine Sekunde Ton als WAV, abgelegt wie von der Telefon-App. */
    private fun addRecording(file: String, seconds: Int = 3): Uri {
        val n = 8000 * seconds * 2
        val b = ByteBuffer.allocate(44 + n).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + n).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(8000).putInt(16000).putShort(2).putShort(16).put("data".toByteArray()).putInt(n)
        for (i in 0 until n / 2) b.putShort((Math.sin(i / 4.0) * 3000).toInt().toShort())
        val uri = context.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, file); put(MediaStore.MediaColumns.RELATIVE_PATH, "Recordings/Call Recordings"); put(MediaStore.MediaColumns.MIME_TYPE, "audio/x-wav") })!!
        context.contentResolver.openOutputStream(uri)!!.use { it.write(b.array()) }
        return uri
    }

    @Test fun looks() {
        seed()
        val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US)
        val made = listOf(addRecording("CallRecord_${stamp.format(System.currentTimeMillis() - 5 * MIN + 3000)}_0985555021.wav"), addRecording("CallRecord_${stamp.format(System.currentTimeMillis() - 26 * HOUR + 2000)}_x.wav"))
        try {
            main { app.store.block(listOf("0985 555 077")); app.store.blockWho(hidden = true); app.store.remind("0985555014", System.currentTimeMillis() + HOUR); app.store.refresh() }
            waitFor("Aufnahmen") { main { app.store.recordings.size == 2 && app.store.matched.size == 2 } }
            for (mode in listOf("light", "dark")) {
                device.executeShellCommand("cmd uimode night ${if (mode == "dark") "yes" else "no"}")
                launch(); obj("Workshop"); shot("01-recents-$mode")
                tap("Contacts"); obj("Favorites"); shot("02-contacts-$mode")
                tap("Ana Benítez"); obj("Remind me"); shot("03-contact-$mode")
                obj("Play recording").click(); Thread.sleep(800); shot("04-playing-$mode")
                tap("Edit"); obj("Add number"); shot("05-edit-$mode"); tap("Back"); tap("Back")
                tap("Keypad"); for (k in "0985555") tap("$k"); shot("06-keypad-$mode"); obj("Delete digit").longClick()
                tap("Recordings"); obj("Martin Krause"); shot("07-recordings-$mode")
                tap("Settings"); obj("Color accents"); shot("08-settings-$mode")
                tap("Blocking"); obj("Unknown numbers"); shot("10-blocking-$mode"); tap("Back"); tap("Quick replies"); shot("11-replies-$mode"); tap("Back"); device.swipe(500, 1900, 500, 500, 30); shot("09-settings2-$mode"); tap("Back")
                tap("Recents"); tap(nice("0985555014")); obj("Not in your contacts"); shot("12-number-$mode"); tap("Add"); obj("New contact"); shot("13-add-$mode")
            }
        } finally { made.forEach { context.contentResolver.delete(it, null, null) }; device.executeShellCommand("cmd uimode night no") }
    }

    @Test fun createEditDelete() {
        launch(); tap("Contacts"); tap("New contact")
        obj("First name").click(); device.executeShellCommand("input text Carla")
        obj("Last name").click(); device.executeShellCommand("input text Vera")
        tap("Add number"); obj("Number").click(); device.executeShellCommand("input text 0985555099")
        tap("Save"); obj("Carla Vera"); obj(nice("0985555099")); shot("20-saved")
        waitFor("nicht im Speicher") { main { app.store.person("+595985555099")?.first == "Carla" } }
        // Was die App nicht kennt, muss eine Änderung überleben.
        val id = main { app.store.person("0985555099")!!.id }
        val raw = context.contentResolver.query(ContactsContract.RawContacts.CONTENT_URI, arrayOf("_id"), "contact_id=$id", null, null)!!.use { it.moveToFirst(); it.getLong(0) }
        context.contentResolver.insert(ContactsContract.Data.CONTENT_URI, ContentValues().apply { put("raw_contact_id", raw); put("mimetype", ContactsContract.CommonDataKinds.Nickname.CONTENT_ITEM_TYPE); put("data1", "Carlita") })
        tap("Edit"); obj("Company").click(); device.executeShellCommand("input text Taller"); tap("Save"); obj("Taller")
        fun nick(n: Long) = context.contentResolver.query(ContactsContract.Data.CONTENT_URI, arrayOf("data1"), "contact_id=$n AND mimetype=?", arrayOf(ContactsContract.CommonDataKinds.Nickname.CONTENT_ITEM_TYPE), null)!!.use { if (it.moveToFirst()) it.getString(0) else null }
        assertEquals("Carlita", nick(id))
        tap("Delete"); obj("Carla Vera moved to trash")
        assertNull(main { app.store.person("0985555099") })
        tap("Undo"); waitFor("nicht zurück") { main { app.store.person("0985555099")?.company == "Taller" } }
        val back = main { app.store.person("0985555099")!! }
        assertEquals("Vera", back.last); assertEquals("Carlita", nick(back.id)); assertTrue(main { app.store.trash.isEmpty() })
        obj("Carla Vera").longClick(); obj("1 selected"); shot("21-select"); tap("Delete"); gone("1 selected")
        tap("Settings"); device.swipe(500, 1900, 500, 300, 20); tap("1 contact"); obj("Carla Vera"); shot("22-trash"); tap("Restore all")
        waitFor("nicht aus dem Papierkorb") { main { app.store.person("0985555099") != null } }
    }

    @Test fun unsavedInput() {
        launch(); tap("Contacts"); tap("New contact"); obj("First name").click(); device.executeShellCommand("input text Test")
        tap("Back"); obj("Save this contact?"); tap("Discard"); obj("Contacts"); assertTrue(main { app.store.people!!.isEmpty() })
    }

    @Test fun repository() {
        val c = app.store.contacts
        val photo = java.io.ByteArrayOutputStream().also { Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF336699.toInt()) }.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
        c.save(null, names[0].copy(places = listOf(Field("Calle 1\nHohenau", "Home")), company = "Firma"), photo)
        var p = c.load().single()
        assertEquals("Ana Benítez", p.heading); assertTrue(p.starred); assertNotNull(p.photo); assertEquals("Mobile", p.phones[0].label); assertEquals("Home", p.places[0].label); assertEquals("2003-01-20", p.birthday)
        // Ändern, entfernen, dazu.
        c.save(p, p.copy(phones = listOf(p.phones[0].copy(value = "0985 555 022", label = "Work"), Field("071 1", "Taller")), mails = emptyList(), note = "", birthday = "--02-29"))
        p = c.load().single()
        assertEquals(listOf("0985 555 022" to "Work", "071 1" to "Taller"), p.phones.map { it.value to it.label }); assertTrue(p.mails.isEmpty()); assertEquals("", p.note); assertEquals("--02-29", p.birthday); assertEquals("Firma", p.company); assertNotNull(p.photo)
        c.save(p, p, ByteArray(0)); assertNull(c.load().single().photo)
        c.save(p, p, photo); p = c.load().single()
        // Sicherung hin und zurück.
        c.save(null, Person(first = "Otto", phones = listOf(Field("911222333"))))
        val text = c.vcf(c.load())
        val cards = fromVcf(text)
        assertEquals(2, cards.size)
        val a = cards.first { it.person.first == "Ana" }
        assertTrue(a.person.starred); assertNotNull(a.photo); assertEquals("Benítez", a.person.last); assertEquals("--02-29", a.person.birthday); assertEquals(listOf("Work", "Taller"), a.person.phones.map { it.label }); assertFalse(cards.first { it.person.first == "Otto" }.person.starred)
        wipe()
        val file = File(context.cacheDir, "b.vcf").apply { writeText(text) }
        assertEquals("2 contacts added", onMain { app.store.import(Uri.fromFile(file)) }); assertEquals("Nothing new, 2 already here", onMain { app.store.import(Uri.fromFile(file)) })
        val again = c.load().first { it.first == "Ana" }
        assertTrue(again.starred); assertNotNull(again.photo); assertTrue("Calle 1" in again.places[0].value)
        assertEquals("Ana Benítez", c.find("+595985555022")?.name)
        onMain { app.store.importSim() }.let { android.util.Log.e("NFD", "SIM: $it") }
    }

    @Test fun recentsDeleteAndUndo() {
        seed(); launch()
        obj("Workshop").longClick(); obj("1 selected"); tap("Electro Sur (3)"); obj("2 selected"); shot("23-recents-select"); tap("Delete"); obj("4 calls deleted"); gone("Workshop")
        waitFor("nicht gelöscht") { main { app.store.calls!!.size == 6 } }
        tap("Undo"); obj("Workshop"); waitFor("nicht zurück") { main { app.store.calls!!.size == 10 } }
        assertEquals(120L, main { app.store.calls!!.first { it.number == "0985555300" }.seconds })
        assertEquals(2, main { app.store.calls!!.count { it.new && it.missed } })
        tap("Contacts"); waitFor("noch neu") { app.store.let { main { it.calls!!.none { c -> c.new && c.missed } } } }
        // Halten und ziehen.
        tap("Recents"); obj("All calls seen")
        val from = obj("Ana Benítez").visibleCenter; val to = obj(nice("0985555014")).visibleCenter
        device.executeShellCommand("input draganddrop ${from.x} ${from.y} ${to.x} ${to.y} 1500"); shot("24-drag")
        assertNotNull(find("3 selected") ?: find("2 selected"))
        device.pressBack(); gone("3 selected")
    }

    @Test fun keypadAndLinks() {
        seed(); launch()
        context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:0985%20555%20021")).setPackage(context.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        obj("Ana Benítez"); obj("Delete digit").longClick(); gone("Delete digit")
        "262".forEach { tap("$it") }; obj("Ana Benítez"); shot("25-t9"); obj("Delete digit").longClick()
        context.startActivity(Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI).setPackage(context.packageName).putExtra("name", "Neu Mann").putExtra("phone", "0985 555 400").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        obj("New contact"); obj("Mann"); obj("0985 555 400"); tap("Cancel"); obj("Keypad")
        tap("Search"); obj("Name, number or note"); device.executeShellCommand("input text tea"); obj("Ana Benítez"); shot("26-search")
    }

    @Test fun blocking() {
        seed()
        fun judge(n: String) = onMain { app.store.judge(n) }
        assertEquals(Verdict.ALLOW, judge("")); assertEquals(Verdict.ALLOW, judge("0985555999"))
        main { app.store.blockWho(hidden = true, unknown = true) }
        assertEquals(Verdict.BLOCK, judge("")); assertEquals(Verdict.BLOCK, judge("0985555999")); assertEquals(Verdict.ALLOW, judge("+595985555021"))
        addCall("0985555998", CallLog.Calls.OUTGOING_TYPE, 40 * HOUR); assertEquals(Verdict.ALLOW, judge("0985555998"))
        main { app.store.block(listOf("0985 555 021")) }; assertEquals(Verdict.BLOCK, judge("+595985555021"))
        // Nach einem Notruf kommt alles durch, nur ausdrücklich Gesperrtes nicht.
        addCall("911", CallLog.Calls.OUTGOING_TYPE, HOUR); assertEquals(Verdict.ALLOW, judge("")); assertEquals(Verdict.ALLOW, judge("0985555999")); assertEquals(Verdict.BLOCK, judge("0985555021"))
    }

    @Test fun reminder() {
        seed()
        main { app.store.remind("0985555014", System.currentTimeMillis() + 2500) }
        waitFor("keine Erinnerung") { center.activeNotifications.any { it.id == 2 && it.notification.extras.getString("android.title") == "Call back ${nice("0985555014")}" } }
        launch(); obj("Call back"); obj("Now"); shot("27-callback"); tap("Done"); gone("Now")
        waitFor("Erinnerung noch da") { center.activeNotifications.none { it.id == 2 } }
        tap("Undo"); obj("Now")
    }

    @Test fun missedNotification() {
        seed()
        main { app.reminders.missed() }
        waitFor("fehlt") { center.activeNotifications.any { it.id == 3 } }
        assertEquals("2 missed calls", center.activeNotifications.first { it.id == 3 }.notification.extras.getString("android.title"))
        device.openNotification(); Thread.sleep(1500); shot("28-missed"); device.pressBack()
    }

    @Test fun setup() {
        phoneApp(false)
        seed(); main { app.store.useAlongside(false) }
        context.startActivity(Intent(context, AppActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        obj("Use as phone app"); shot("31-setup"); tap("Keep my current phone app"); obj("Workshop")
        launch(); obj("Workshop"); tap("Settings"); obj("Another phone app. Tap to use NFD Phone."); shot("29-alongside")
        tap("Blocking"); obj("Turn on blocking"); shot("30-blocking-off")
    }

    @Test fun widget() {
        seed()
        var problems = ""
        for ((name, size) in listOf("4x2" to SizeF(374f, 225f), "4x1" to SizeF(374f, 136f), "2x2" to SizeF(180f, 225f))) for (dark in listOf(false, true)) main {
            val c = context.createConfigurationContext(android.content.res.Configuration(context.resources.configuration).apply { uiMode = if (dark) 0x21 else 0x11 })
            val people = app.store.favorites
            val v = Widgets.favorites(c, people, true, size).apply(c, FrameLayout(c))
            val d = c.resources.displayMetrics.density
            v.measure(View.MeasureSpec.makeMeasureSpec((size.width * d).toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec((size.height * d).toInt(), View.MeasureSpec.EXACTLY))
            v.layout(0, 0, v.measuredWidth, v.measuredHeight)
            fun check(x: View) { if (x.visibility != View.VISIBLE) return; if (x is TextView && x.text.isNotEmpty() && x.layout != null && x.layout.height > x.height) problems += "$name: '${x.text}' abgeschnitten\n"; if (x is ViewGroup) for (i in 0 until x.childCount) check(x.getChildAt(i)) }
            check(v)
            val b = Bitmap.createBitmap(v.measuredWidth, v.measuredHeight, Bitmap.Config.ARGB_8888); v.draw(Canvas(b))
            File(shots, "40-widget-$name-${if (dark) "dark" else "light"}.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        assertEquals("", problems)
    }
}

/** Echte Anrufe über das simulierte Netz. scripts/device-test.sh liest die Stichworte aus dem Protokoll und bedient das Netz. */
@RunWith(AndroidJUnit4::class)
class CallTest : Base() {
    fun net(command: String) { android.util.Log.i("NFDCUE", command); Thread.sleep(1200) }
    private fun quiet() = waitFor("noch ein Anruf") { main { com.xaytag.app.call.Hub.calls.isEmpty() } }

    @org.junit.After fun hangUp() { main { com.xaytag.app.call.Hub.calls.toList().forEach { it.hangUp() } }; net("clear"); Thread.sleep(1500) }

    @Test fun incomingAnswerControls() {
        seed()
        net("call 0985555021")
        waitFor("kein Anruf") { main { com.xaytag.app.call.Hub.ringing != null } }
        shot("50-headsup")
        waitFor("keine Benachrichtigung") { center.activeNotifications.any { it.id == 1 } }
        main { com.xaytag.app.call.Hub.service!!.open() }
        obj("Answer"); obj("Ana Benítez"); obj("Last call"); shot("51-incoming")
        tap("Reply"); obj("Decline and send"); shot("52-reply"); device.pressBack()
        tap("Answer"); obj("End call"); waitFor("nicht verbunden") { main { com.xaytag.app.call.Hub.front?.talking == true } }; shot("53-ongoing")
        tap("Mute"); waitFor("nicht stumm") { main { com.xaytag.app.call.Hub.muted } }
        tap("Speaker"); waitFor("kein Lautsprecher") { main { com.xaytag.app.call.Hub.route == 8 } }; shot("54-muted-speaker")
        tap("Keypad"); tap("5"); obj("Typed 5"); shot("55-call-keypad"); tap("Hide keypad")
        tap("Hold"); obj("On hold"); shot("56-hold"); tap("Resume"); gone("On hold")
        tap("End call"); quiet()
    }

    @Test fun secondCall() {
        seed()
        main { com.xaytag.app.call.Dial.place(context, "0985555130") }; obj("End call"); waitFor("nicht verbunden") { main { com.xaytag.app.call.Hub.front?.talking == true } }
        net("call 0985555300"); obj("Workshop"); obj("Answer"); shot("57-second")
        tap("Answer"); obj("Swap calls"); shot("58-two"); tap("End call"); gone("Swap calls")
        tap("Contact"); obj("Remind me"); obj("Back to the call"); shot("59-back-to-call"); tap("Back to the call"); tap("End call")
        quiet()
        waitFor("nicht in der Liste") { main { app.store.calls!!.any { it.number.endsWith("555300") && it.type == CallType.IN && it.time > System.currentTimeMillis() - 5 * MIN } } }
    }

    @Test fun outgoing() {
        seed(); launch()
        tap("Contacts"); tap("Call Electro Sur"); obj("End call"); obj("Electro Sur"); shot("60-calling")
        waitFor("nicht angenommen") { main { com.xaytag.app.call.Hub.front?.talking == true } }; shot("61-talking")
        tap("End call"); obj("Call ended"); shot("62-ended"); quiet(); obj("Contacts")
    }

    @Test fun missedAndDeclined() {
        seed(); main { app.store.seen() }
        net("call 0985555001"); waitFor("kein Anruf") { main { com.xaytag.app.call.Hub.ringing != null } }
        net("cancel 0985555001"); quiet()
        waitFor("nicht als verpasst gemeldet") { center.activeNotifications.any { it.id == 3 } }
        waitFor("Anruf-Benachrichtigung noch da") { center.activeNotifications.none { it.id == 1 } }
        net("call 0985555014"); waitFor("kein Anruf") { main { com.xaytag.app.call.Hub.ringing != null } }
        main { com.xaytag.app.call.Hub.service!!.open() }
        obj("Remind me"); tap("Remind me"); obj("In 15 minutes"); shot("63-remind"); tap("In 15 minutes"); quiet()
        assertEquals("0985555014", numberKeyless(main { app.store.callbacks.single().number }))
    }
    private fun numberKeyless(n: String) = n.filter { it.isDigit() }.let { if (it.startsWith("595")) "0" + it.drop(3) else it }

    @Test fun blockedCallsDoNotRing() {
        seed(); main { app.store.block(listOf("0985 555 077")) }
        net("call 0985555077"); Thread.sleep(3000)
        assertTrue(main { com.xaytag.app.call.Hub.ringing == null }); quiet()
        waitFor("nicht gezählt") { main { app.store.blockedCalls(app.store.blocked.single()) == 1 } }
        waitFor("nicht als blockiert in der Liste") { main { app.store.calls!!.any { it.type == CallType.BLOCKED } } }
        // Eine Sperre aus NFD Messages gilt auch hier.
        val list = com.xaytag.app.data.BlockList(context); list.add("0985555076"); waitFor("fremde Sperre fehlt") { main { app.store.isBlocked("+595985555076") } }
        main { app.store.unblock(listOf("0985555076")) }; waitFor("nicht entsperrt") { list.all().map { it.number } == listOf("0985 555 077") }
        main { app.store.blockWho(unknown = true, silent = true) }
        net("call 0985555078"); waitFor("kommt nicht an") { main { com.xaytag.app.call.Hub.ringing?.silent == true } }; shot("64-silenced")
        net("cancel 0985555078"); quiet()
    }

    @Test fun lockScreen() {
        seed()
        device.executeShellCommand("locksettings set-disabled false"); device.sleep(); SystemClock.sleep(1500)
        net("call 0985555021"); obj("Answer"); obj("Ana Benítez"); assertTrue(device.isScreenOn); shot("65-lockscreen"); tap("Decline"); quiet()
        waitFor("bleibt offen") { find("Answer") == null }
        device.wakeUp(); device.executeShellCommand("wm dismiss-keyguard")
    }

    /** Mit der Telefon-App des Systems darf diese App nicht dazwischenfunken. */
    @Test fun otherPhoneApp() {
        seed(); phoneApp(false)
        net("call 0985555021"); Thread.sleep(2500); assertTrue(main { com.xaytag.app.call.Hub.calls.isEmpty() }); shot("66-system"); net("cancel 0985555021")
        launch(); tap("Contacts"); tap("Call Electro Sur"); Thread.sleep(3000); shot("67-system-calling"); net("cancel 0985555130")
    }
}

/** Viele Einträge für die Messung im Skript. Läuft nur mit -e seed yes. */
@RunWith(AndroidJUnit4::class)
class PerfSeed : Base() {
    @Test fun fill() {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("seed") == "yes")
        val first = listOf("Ana", "Bruno", "Carla", "Diego", "Elena", "Franz", "Gerda", "Hugo", "Ines", "Jonas", "Karin", "Lucia", "Martin", "Nora", "Otto", "Paula"); val last = listOf("Benítez", "Funk", "Krause", "Vera", "Schmidt", "Rojas", "Weber", "Duarte", "Klein")
        for (i in 0 until 500) app.store.contacts.save(null, Person(first = first[i % 16], last = last[i % 9] + " ${i / 144}", phones = listOf(Field("0985 %06d".format(i * 37))), starred = i < 8))
        val ops = (0 until 1500).map { i -> ContentValues().apply { put(CallLog.Calls.NUMBER, "0985%06d".format((i * 7 % 700) * 37)); put(CallLog.Calls.NUMBER_PRESENTATION, 1); put(CallLog.Calls.TYPE, 1 + i % 3); put(CallLog.Calls.DATE, System.currentTimeMillis() - i * 3 * HOUR); put(CallLog.Calls.DURATION, i % 400); put(CallLog.Calls.NEW, 0) } }
        context.contentResolver.bulkInsert(CallLog.Calls.CONTENT_URI, ops.toTypedArray())
        Thread.sleep(3000)
    }
}
