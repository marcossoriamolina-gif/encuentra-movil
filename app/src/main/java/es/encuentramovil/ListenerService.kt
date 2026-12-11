package es.encuentramovil

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock

/**
 * Servicio en primer plano que escucha el micrófono y hace sonar la alarma
 * al detectar las palmadas.
 */
class ListenerService : Service() {

    /** La pantalla principal se suscribe para mostrar el estado. */
    interface Listener {
        fun onStateChanged()
        fun onClap(count: Int, needed: Int)
    }

    companion object {
        const val ACTION_START = "start"
        const val ACTION_STOP = "stop"
        const val ACTION_ALARM = "alarm"
        const val ACTION_STOP_ALARM = "stop_alarm"
        private const val CH_LISTEN = "escucha"
        private const val CH_ALARM = "alarma"
        private const val NOTIF_ID = 1
        private const val ALARM_TIMEOUT_MS = 60_000L
        private const val SAMPLE_RATE = 44_100
        private const val FRAME = 512 // ~12 ms

        @Volatile var isListening = false
            private set
        @Volatile var isAlarmOn = false
            private set
        /** Nivel actual del micrófono, 0..100, para el medidor de la pantalla. */
        @Volatile var micLevel = 0
            private set
        var listener: Listener? = null

        /** Ajustes en vivo, para no tener que reiniciar el servicio. */
        val detector = ClapDetector()

        fun send(ctx: Context, action: String) {
            val i = Intent(ctx, ListenerService::class.java).setAction(action)
            if (action == ACTION_START) ctx.startForegroundService(i) else ctx.startService(i)
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private lateinit var alarm: AlarmPlayer
    private var thread: Thread? = null
    @Volatile private var running = false
    private var wakeLock: PowerManager.WakeLock? = null
    private val autoStop = Runnable { stopAlarm() }

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == Intent.ACTION_USER_PRESENT) stopAlarm()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        alarm = AlarmPlayer(this)
        createChannels()
        registerReceiver(unlockReceiver, IntentFilter(Intent.ACTION_USER_PRESENT))
        detector.sensitivity = Settings.sensitivity(this) / 100f
        detector.clapsNeeded = Settings.claps(this)
        detector.onClap = { c, n -> main.post { listener?.onClap(c, n) } }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopAlarm()
                stopListening()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            ACTION_STOP_ALARM -> stopAlarm()
            ACTION_ALARM -> {
                goForeground(listenNotification())
                startAlarm()
            }
            else -> {
                if (!goForeground(listenNotification())) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                startListening()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        stopAlarm()
        stopListening()
        unregisterReceiver(unlockReceiver)
        detector.onClap = null
        super.onDestroy()
    }

    // ---------- Micrófono ----------

    private fun startListening() {
        if (running) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            stopSelf()
            return
        }
        running = true
        isListening = true
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "EncuentraMovil:escucha")
            .apply { acquire() }
        thread = Thread({ listenLoop() }, "clap-listener").apply { start() }
        notifyState()
    }

    private fun stopListening() {
        running = false
        thread?.join(500)
        thread = null
        isListening = false
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        notifyState()
    }

    @Suppress("MissingPermission")
    private fun listenLoop() {
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        val rec = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC, SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuf, FRAME * 8)
            )
        } catch (e: Exception) {
            main.post { stopListening(); stopSelf() }
            return
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            main.post { stopListening(); stopSelf() }
            return
        }
        val buf = ShortArray(FRAME)
        rec.startRecording()
        detector.reset()
        try {
            while (running) {
                val n = rec.read(buf, 0, FRAME)
                if (n <= 0) continue
                micLevel = levelOf(buf, n)
                if (isAlarmOn) { // no escuchamos nuestra propia alarma
                    detector.reset()
                    continue
                }
                if (detector.process(buf, n, SystemClock.elapsedRealtime())) {
                    main.post { startAlarm() }
                }
            }
        } finally {
            micLevel = 0
            rec.stop()
            rec.release()
        }
    }

    private fun levelOf(buf: ShortArray, n: Int): Int {
        var peak = 1
        for (i in 0 until n) peak = maxOf(peak, kotlin.math.abs(buf[i].toInt()))
        val db = 20 * kotlin.math.log10(peak / 32768.0) // -90..0
        return ((db + 60) / 60 * 100).toInt().coerceIn(0, 100)
    }

    // ---------- Alarma ----------

    private fun startAlarm() {
        if (isAlarmOn) return
        isAlarmOn = true
        try {
            alarm.start()
        } catch (e: Exception) {
            android.util.Log.e("EncuentraMovil", "No se pudo hacer sonar la alarma", e)
        }
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, alarmNotification())
        main.postDelayed(autoStop, ALARM_TIMEOUT_MS)
        notifyState()
    }

    private fun stopAlarm() {
        main.removeCallbacks(autoStop)
        if (!isAlarmOn) return
        alarm.stop()
        // Pequeña pausa antes de volver a escuchar, para que no salte con el eco.
        main.postDelayed({ isAlarmOn = false; detector.reset(); notifyState() }, 1500)
        if (isListening) {
            getSystemService(NotificationManager::class.java).notify(NOTIF_ID, listenNotification())
        } else {
            // Era solo una prueba: no hace falta seguir en marcha.
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        notifyState()
    }

    private fun notifyState() = main.post { listener?.onStateChanged() }

    // ---------- Notificaciones ----------

    private fun goForeground(n: Notification): Boolean = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIF_ID, n)
        }
        true
    } catch (e: Exception) {
        // Android no deja usar el micrófono si la app no se abrió en primer plano.
        false
    }

    private fun createChannels() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_LISTEN, "Escuchando", NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_ALARM, "Alarma", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null) // el sonido lo pone AlarmPlayer
            }
        )
    }

    private fun pending(action: String, code: Int) = PendingIntent.getService(
        this, code, Intent(this, ListenerService::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun openApp() = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun listenNotification(): Notification =
        Notification.Builder(this, CH_LISTEN)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle("Escuchando palmadas 👏")
            .setContentText("Da palmadas para que el móvil suene")
            .setContentIntent(openApp())
            .setOngoing(true)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, R.drawable.ic_notif), "Desactivar",
                    pending(ACTION_STOP, 1)
                ).build()
            )
            .build()

    private fun alarmNotification(): Notification =
        Notification.Builder(this, CH_ALARM)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle("¡Aquí estoy! 📱")
            .setContentText("Toca para parar la alarma")
            .setContentIntent(pending(ACTION_STOP_ALARM, 2))
            .setCategory(Notification.CATEGORY_ALARM)
            .setOngoing(true)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, R.drawable.ic_notif), "Parar",
                    pending(ACTION_STOP_ALARM, 3)
                ).build()
            )
            .build()
}
