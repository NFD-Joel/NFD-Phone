package com.xaytag.app.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Spielt eine Aufnahme ab. Kommt ein Anruf oder andere Musik, hält sie an. */
class Player(private val context: Context) {
    var current by mutableStateOf<Long?>(null); private set
    var playing by mutableStateOf(false); private set
    var position by mutableIntStateOf(0); private set
    var length by mutableLongStateOf(0); private set
    private var media: MediaPlayer? = null
    private val audio = context.getSystemService(AudioManager::class.java)
    private val sound = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(sound).setOnAudioFocusChangeListener { if (it < 0) pause() }.build()

    fun toggle(id: Long, uri: Uri, onError: () -> Unit) {
        if (current == id) { if (playing) pause() else resume(); return }
        stop()
        val m = MediaPlayer()
        try {
            m.setAudioAttributes(sound)
            m.setDataSource(context, uri)
            m.setOnPreparedListener { if (media === it) { length = it.duration.toLong(); resume() } }
            m.setOnCompletionListener { playing = false; position = 0; runCatching { it.seekTo(0) }; audio.abandonAudioFocusRequest(focus) }
            m.setOnErrorListener { _, _, _ -> stop(); onError(); true }
            media = m
            current = id
            m.prepareAsync()
        } catch (_: Exception) { m.release(); media = null; current = null; onError() }
    }

    private fun resume() { val m = media ?: return; if (audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) { m.start(); playing = true } }
    fun pause() { if (playing) { runCatching { media?.pause() }; playing = false } }
    fun seek(part: Float) { if (length > 0) { position = (length * part).toInt(); runCatching { media?.seekTo(position.toLong(), MediaPlayer.SEEK_CLOSEST) } } }
    fun tick() { if (playing) position = runCatching { media?.currentPosition }.getOrNull() ?: position }
    fun stop() { runCatching { media?.release() }; media = null; current = null; playing = false; position = 0; audio.abandonAudioFocusRequest(focus) }
}
