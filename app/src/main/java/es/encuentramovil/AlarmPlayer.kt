package es.encuentramovil

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator

/** Hace sonar el móvil a todo volumen (canal de alarma, suena aunque esté en silencio). */
class AlarmPlayer(private val context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val vibrator = context.getSystemService(Vibrator::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var tone: ToneGenerator? = null
    private var previousVolume = -1
    private val beepLoop = object : Runnable {
        override fun run() {
            tone?.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 800)
            handler.postDelayed(this, 1000)
        }
    }

    var isPlaying = false
        private set

    fun start() {
        if (isPlaying) return
        isPlaying = true

        previousVolume = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        try {
            audio.setStreamVolume(
                AudioManager.STREAM_ALARM, audio.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0
            )
        } catch (e: Exception) {
            previousVolume = -1 // algunos móviles no dejan tocar el volumen (No molestar)
        }

        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        player = try {
            MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(context, uri!!)
                isLooping = true
                prepare()
                start()
            }
        } catch (e: Exception) {
            null
        }
        if (player == null) {
            // Sin tono de alarma disponible: pitidos.
            tone = ToneGenerator(AudioManager.STREAM_ALARM, ToneGenerator.MAX_VOLUME)
            handler.post(beepLoop)
        }

        if (vibrator?.hasVibrator() == true) {
            vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 600, 400), 0))
        }
    }

    fun stop() {
        if (!isPlaying) return
        isPlaying = false
        player?.run { try { stop() } catch (_: Exception) {}; release() }
        player = null
        handler.removeCallbacks(beepLoop)
        tone?.release()
        tone = null
        vibrator?.cancel()
        if (previousVolume >= 0) {
            try { audio.setStreamVolume(AudioManager.STREAM_ALARM, previousVolume, 0) } catch (_: Exception) {}
            previousVolume = -1
        }
    }
}
