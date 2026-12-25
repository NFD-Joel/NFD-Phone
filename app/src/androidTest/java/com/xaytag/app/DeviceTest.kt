package com.xaytag.app

import android.content.Context
import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith

/** Bedient die App wie ein Nutzer. Bilder landen auf dem Zweig "shots", bei Fehlern als FAIL-*.png. */
@RunWith(AndroidJUnit4::class)
class DeviceTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val shots = File(context.filesDir, "shots").apply { mkdirs() }

    @get:Rule val onFailure = object : TestWatcher() {
        override fun failed(e: Throwable?, d: Description) { device.takeScreenshot(File(shots, "FAIL-${d.methodName}.png")) }
    }

    private fun launch() {
        context.startActivity(Intent(context, AppActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        obj("Entries")
    }
    private fun shot(name: String) { device.waitForIdle(); Thread.sleep(600); device.takeScreenshot(File(shots, "$name.png")) }
    private fun obj(text: String): UiObject2 {
        repeat(40) { (device.findObject(By.text(text)) ?: device.findObject(By.desc(text)))?.let { return it }; Thread.sleep(200) }
        throw AssertionError("'$text' nicht gefunden")
    }

    @Test fun looks() {
        for (mode in listOf("light", "dark")) {
            device.executeShellCommand("cmd uimode night ${if (mode == "dark") "yes" else "no"}")
            launch(); shot("01-home-$mode")
            obj("Settings").click(); obj("Color accents"); shot("02-settings-$mode")
        }
        device.executeShellCommand("cmd uimode night no")
    }

    @Test fun deleteAndUndo() {
        launch()
        obj("First entry").longClick(); obj("1 selected"); shot("03-select")
        obj("Delete").click()
        assertTrue(device.wait(Until.gone(By.text("First entry")), 8000))
        obj("Undo").click(); obj("First entry")
    }
}
