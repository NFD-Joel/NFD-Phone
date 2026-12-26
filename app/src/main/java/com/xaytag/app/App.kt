package com.xaytag.app

import android.app.Activity
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.UserManager
import com.xaytag.app.data.Reminders
import com.xaytag.app.data.Store
import com.xaytag.app.data.Widgets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Vor dem ersten Entsperren nach einem Neustart sind Kontakte und Einstellungen noch verschlüsselt. GrapheneOS startet
 * regelmäßig von selbst neu, deshalb müssen Anrufe auch dann schon funktionieren, nur eben ohne Namen.
 */
class App : Application(), Application.ActivityLifecycleCallbacks {
    lateinit var store: Store
        private set
    lateinit var reminders: Reminders
        private set
    var unlocked = false
        private set
    private var visible = 0

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(this)
        if (getSystemService(UserManager::class.java).isUserUnlocked) start()
        else registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { unregisterReceiver(this); start() }
        }, IntentFilter(Intent.ACTION_USER_UNLOCKED))
    }

    private fun start() {
        if (unlocked) return
        store = Store(this)
        reminders = Reminders(this, store)
        store.onChanged = { reminders.plan(); Widgets.later(this) }
        unlocked = true
        CoroutineScope(Dispatchers.Main).launch { store.ready.await(); reminders.fire() }
    }

    override fun onActivityStarted(activity: Activity) { visible++ }
    override fun onActivityStopped(activity: Activity) {
        visible--
        if (visible <= 0 && !activity.isChangingConfigurations && unlocked) store.backup()
    }
    override fun onActivityCreated(activity: Activity, state: Bundle?) {}
    override fun onActivityResumed(activity: Activity) {}
    override fun onActivityPaused(activity: Activity) {}
    override fun onActivitySaveInstanceState(activity: Activity, out: Bundle) {}
    override fun onActivityDestroyed(activity: Activity) {}
}
