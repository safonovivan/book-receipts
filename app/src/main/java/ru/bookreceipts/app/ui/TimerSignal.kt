package ru.bookreceipts.app.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.delay
import ru.bookreceipts.app.R

class TimerSignal(context: Context) {

    private val appContext = context.applicationContext
    private var player: MediaPlayer? = null
    private var toneGenerator: ToneGenerator? = null

    suspend fun ring() {
        vibrate()
        if (!playBell()) {
            playBeeps()
        }
    }

    fun release() {
        runCatching { player?.release() }
        player = null
        runCatching { toneGenerator?.release() }
        toneGenerator = null
    }

    private fun playBell(): Boolean {
        val existing = player
        if (existing != null) {
            return runCatching {
                existing.seekTo(0)
                existing.start()
                true
            }.getOrDefault(false)
        }
        return runCatching {
            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val uri = Uri.parse("android.resource://${appContext.packageName}/${R.raw.timer_bell}")
            val created = MediaPlayer().apply {
                setAudioAttributes(attributes)
                setDataSource(appContext, uri)
                prepare()
                setVolume(1f, 1f)
                start()
            }
            player = created
            true
        }.getOrDefault(false)
    }

    private suspend fun playBeeps() {
        val generator = toneGenerator ?: runCatching {
            ToneGenerator(AudioManager.STREAM_MUSIC, 85).also { toneGenerator = it }
        }.getOrNull() ?: return
        repeat(3) { index ->
            runCatching { generator.startTone(ToneGenerator.TONE_PROP_BEEP, 220) }
            if (index < 2) delay(340)
        }
    }

    private fun vibrate() {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                appContext.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator == null || !vibrator.hasVibrator()) return
            vibrator.vibrate(
                VibrationEffect.createWaveform(
                    longArrayOf(0L, 350L, 150L, 350L, 150L, 600L),
                    -1
                )
            )
        }
    }
}
