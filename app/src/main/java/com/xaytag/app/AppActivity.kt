package com.xaytag.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.xaytag.app.ui.AppModel
import com.xaytag.app.ui.Root

/** Im Manifest starten die Icons über activity-alias. Der erste heißt .MainActivity und darf nie umbenannt werden. */
class AppActivity : ComponentActivity() {
    private val model: AppModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Sonst legt Android einen weißen Streifen hinter die drei Knöpfe.
        window.isNavigationBarContrastEnforced = false
        setContent { AppTheme { Root(model) } }
    }
}
