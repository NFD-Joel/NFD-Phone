package com.xaytag.app.ui

import android.app.StatusBarManager
import android.content.ComponentName
import android.graphics.drawable.Icon as Picture
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.xaytag.app.data.TILES
import com.xaytag.app.data.TileInfo

/** Fügt die Kacheln per Tipp hinzu, Android fragt noch einmal nach. */
@Composable
fun TileList(tell: (String) -> Unit) {
    val context = LocalContext.current
    fun add(t: TileInfo) {
        // Vor Android 13 gibt es die Abfrage nicht
        if (Build.VERSION.SDK_INT < 33) return tell("Swipe down twice, tap the pencil and drag “${t.name}” up")
        context.getSystemService(StatusBarManager::class.java).requestAddTileService(ComponentName(context, t.type), t.name, Picture.createWithResource(context, t.icon), context.mainExecutor) { r ->
            when (r) {
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> tell("${t.name} added to the quick settings")
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> tell("${t.name} is already in the quick settings")
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED -> {}
                else -> tell("Android could not add the tile")
            }
        }
    }
    Card { TILES.forEach { t -> Line(t.icon, t.name, t.text, onClick = { add(t) }) } }
}
