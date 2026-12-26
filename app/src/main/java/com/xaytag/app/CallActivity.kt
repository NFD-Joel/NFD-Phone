package com.xaytag.app

import android.app.KeyguardManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import com.xaytag.app.call.Hub
import com.xaytag.app.ui.CallScreen
import kotlinx.coroutines.delay

/** Anrufbildschirm über dem Sperrbildschirm. Schließt sich von selbst, wenn niemand mehr dran ist. */
class CallActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.isNavigationBarContrastEnforced = false
        handle(intent)
        setContent {
            AppTheme {
                val none = Hub.shown.isEmpty()
                LaunchedEffect(none) { if (none) { if (Hub.ended?.quick == false) delay(1500); if (Hub.shown.isEmpty()) finishAndRemoveTask() } }
                CallScreen(application as App, { app(Intent(this, AppActivity::class.java).setAction(AppActivity.KEYPAD)) }) { c -> app(Intent(this, AppActivity::class.java).setAction(AppActivity.PERSON).putExtra("number", c.number)) }
            }
        }
    }

    override fun onStart() { super.onStart(); Hub.visible = true }
    override fun onStop() { super.onStop(); Hub.visible = false }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handle(intent) }

    private fun handle(intent: Intent) {
        if (intent.action == ANSWER) { intent.action = null; Hub.ringing?.answer() }
    }

    /** Hinter dem Sperrbildschirm liegen private Daten, deshalb vorher entsperren. */
    private fun app(intent: Intent) {
        val guard = getSystemService(KeyguardManager::class.java)
        if (!guard.isKeyguardLocked) startActivity(intent)
        else guard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() { override fun onDismissSucceeded() { startActivity(intent) } })
    }

    companion object { const val ANSWER = "com.xaytag.app.ANSWER" }
}
