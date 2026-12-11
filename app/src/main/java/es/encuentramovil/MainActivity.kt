package es.encuentramovil

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowInsets
import android.widget.ProgressBar
import android.widget.Button
import android.widget.RadioGroup
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity(), ListenerService.Listener {

    private lateinit var status: TextView
    private lateinit var lastClap: TextView
    private lateinit var toggle: Button
    private lateinit var stopAlarm: Button
    private lateinit var sensLabel: TextView
    private lateinit var sensitivity: SeekBar
    private lateinit var clapsGroup: RadioGroup
    private lateinit var level: ProgressBar
    private val handler = Handler(Looper.getMainLooper())
    private val levelUpdater = object : Runnable {
        override fun run() {
            level.progress = ListenerService.micLevel
            handler.postDelayed(this, 100)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        fitToSystemBars()
        status = findViewById(R.id.status)
        lastClap = findViewById(R.id.lastClap)
        toggle = findViewById(R.id.toggle)
        stopAlarm = findViewById(R.id.stopAlarm)
        sensLabel = findViewById(R.id.sensLabel)
        sensitivity = findViewById(R.id.sensitivity)
        clapsGroup = findViewById(R.id.clapsGroup)
        level = findViewById(R.id.level)

        sensitivity.progress = Settings.sensitivity(this)
        clapsGroup.check(if (Settings.claps(this) == 3) R.id.claps3 else R.id.claps2)
        applySettings()

        sensitivity.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) = applySettings()
            override fun onStartTrackingTouch(s: SeekBar) {}
            override fun onStopTrackingTouch(s: SeekBar) {}
        })
        clapsGroup.setOnCheckedChangeListener { _, _ -> applySettings() }

        toggle.setOnClickListener {
            if (ListenerService.isListening) {
                ListenerService.send(this, ListenerService.ACTION_STOP)
            } else {
                startWithPermissions()
            }
        }
        findViewById<Button>(R.id.test).setOnClickListener {
            ListenerService.send(this, ListenerService.ACTION_ALARM)
        }
        stopAlarm.setOnClickListener {
            ListenerService.send(this, ListenerService.ACTION_STOP_ALARM)
        }
    }

    override fun onResume() {
        super.onResume()
        ListenerService.listener = this
        onStateChanged()
        handler.post(levelUpdater)
    }

    override fun onPause() {
        ListenerService.listener = null
        handler.removeCallbacks(levelUpdater)
        super.onPause()
    }

    /**
     * La app se dibuja de borde a borde en todas las versiones (en Android 15 es obligatorio),
     * y aquí dejamos sitio para la barra de estado arriba y la de navegación abajo.
     */
    private fun fitToSystemBars() {
        val root = findViewById<View>(R.id.root)
        val header = findViewById<View>(R.id.header)
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
        } else {
            @Suppress("DEPRECATION")
            root.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }
        @Suppress("DEPRECATION")
        window.statusBarColor = 0xFF212121.toInt()
        val pad = (16 * resources.displayMetrics.density).toInt()
        root.setOnApplyWindowInsetsListener { _, insets ->
            val top: Int
            val bottom: Int
            if (Build.VERSION.SDK_INT >= 30) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                top = bars.top
                bottom = bars.bottom
            } else {
                @Suppress("DEPRECATION")
                top = insets.systemWindowInsetTop
                @Suppress("DEPRECATION")
                bottom = insets.systemWindowInsetBottom
            }
            header.setPadding(header.paddingLeft, top + pad, header.paddingRight, pad)
            root.setPadding(0, 0, 0, bottom)
            insets
        }
    }

    private fun applySettings() {
        val sens = sensitivity.progress
        val claps = if (clapsGroup.checkedRadioButtonId == R.id.claps3) 3 else 2
        sensLabel.text = "Sensibilidad: $sens%"
        Settings.save(this, sens, claps)
        ListenerService.detector.sensitivity = sens / 100f
        ListenerService.detector.clapsNeeded = claps
    }

    private fun startWithPermissions() {
        val needed = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) needed += Manifest.permission.POST_NOTIFICATIONS
        val missing = needed.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) {
            ListenerService.send(this, ListenerService.ACTION_START)
        } else {
            requestPermissions(missing.toTypedArray(), 1)
        }
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<String>, results: IntArray) {
        super.onRequestPermissionsResult(code, perms, results)
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            ListenerService.send(this, ListenerService.ACTION_START)
        } else {
            Toast.makeText(this, "Sin permiso de micrófono no puedo oír las palmadas", Toast.LENGTH_LONG).show()
        }
    }

    override fun onStateChanged() {
        val listening = ListenerService.isListening
        val alarm = ListenerService.isAlarmOn
        when {
            alarm -> {
                status.text = "🔔 ¡SONANDO!"
                status.setBackgroundColor(Color.parseColor("#FFC62828"))
            }
            listening -> {
                status.text = "👂 Escuchando palmadas"
                status.setBackgroundColor(Color.parseColor("#FF2E7D32"))
            }
            else -> {
                status.text = "Desactivado"
                status.setBackgroundColor(Color.parseColor("#FF757575"))
            }
        }
        status.setTextColor(Color.WHITE)
        toggle.text = if (listening) "Desactivar" else "Activar escucha"
        stopAlarm.isEnabled = alarm
    }

    override fun onClap(count: Int, needed: Int) {
        lastClap.text = "👏 Palmada detectada ($count/$needed)"
    }
}
