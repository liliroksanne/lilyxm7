package com.lilyxm7.vitara

import android.Manifest
import android.animation.LayoutTransition
import android.animation.ValueAnimator
import android.app.AlertDialog
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.net.Uri
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.Voice
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.text.Normalizer
import java.util.Locale

class MainActivity : AppCompatActivity(), LilyScannerService.UiListener {

    companion object {
        private const val ACTION_USB_PERMISSION = "com.lilyxm7.vitara.USB_PERMISSION"
    }

    private lateinit var usbManager: UsbManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var isListening = false

    private var isDark = false
    private var muted = false
    private var fanAlertThreshold = 87
    private var fanOffThreshold = 80
    private var lastTempValue: Int? = null
    private var currentTempColor = Color.parseColor("#8A82B0")

    private lateinit var rootFrame: FrameLayout
    private lateinit var coverBgView: ImageView
    private lateinit var asciiBackdrop: AsciiRainBackdropView
    private lateinit var scrollView: ScrollView
    private lateinit var emojiOverlay: EmojiRainOverlayView
    private lateinit var rootLayout: LinearLayout
    private var appVersion = "2.2.0"

    private lateinit var titleText: TextView
    private lateinit var statusPill: TextView
    private lateinit var tempText: TextView
    private lateinit var zoneText: TextView
    private lateinit var rpmText: TextView
    private lateinit var speedText: TextView
    private lateinit var voltText: TextView
    private lateinit var thresholdText: TextView
    private lateinit var carplayStatusText: TextView
    private lateinit var nowPlayingText: TextView
    private lateinit var logTitleText: TextView
    private lateinit var logText: TextView
    private lateinit var btnConnect: Button
    private lateinit var btnSim: Button
    private lateinit var btnTheme: Button
    private lateinit var btnMute: Button
    private lateinit var btnTestVoice: Button
    private lateinit var btnMic: Button
    private lateinit var btnTypeCmd: Button
    private var densityPlayRunnable: Runnable? = null
    private lateinit var btnPrev: Button
    private lateinit var btnTogglePlay: Button
    private lateinit var btnNext: Button
    private lateinit var btnLyrics: Button
    private lateinit var btnKaraokeStyle: Button
    private lateinit var voiceSpinner: Spinner
    private lateinit var btnDisconnect: Button
    private lateinit var btnStopBg: Button
    private lateinit var btnCopyLogs: Button
    private lateinit var tempCard: LinearLayout
    private lateinit var statsCard: LinearLayout
    private lateinit var carplayCard: LinearLayout
    private lateinit var sliderCard: LinearLayout
    private lateinit var logCard: LinearLayout
    private lateinit var configPanel: LinearLayout

    private var spanishVoices: List<Voice> = emptyList()
    private var currentVoiceIdx = 0
    private var suppressSpinnerEvent = false
    private var pendingTrackConfirm: CarplayTrack? = null
    private var voicePopup: AlertDialog? = null
    private lateinit var btnFact: Button
    private lateinit var btnTracks: Button
    private lateinit var btnGeminiKey: Button
    private lateinit var btnDb: Button
    private lateinit var btnConfig: Button
    private lateinit var btnAvatarCtrl: Button
    private lateinit var btnLab: Button
    private lateinit var btnDriveMode: Button
    private lateinit var btnMenuDrawer: Button
    private lateinit var toolsDrawerRow: LinearLayout
    private var toolsDrawerOpen = false
    private var drivingModeEnabled = false
    private lateinit var avatarCtrlBar: LinearLayout
    private lateinit var invaderOverlay: LinearLayout
    private lateinit var invaderSkullView: MatrixSkullView
    private lateinit var invaderSpeechText: TextView
    private lateinit var fallingDialogueView: FallingDialogueView
    private lateinit var btnToggleTalkPreview: Button
    private lateinit var btnAsciiDensityDown: Button
    private lateinit var btnAsciiDensityUp: Button
    private lateinit var asciiDensityLabel: TextView
    private lateinit var btnAsciiColor: Button
    private lateinit var btnAsciiZoom: Button
    private lateinit var btnSendAvatarToCarplay: Button
    private lateinit var btnPullAvatarToScanner: Button
    private lateinit var btnPromptMode: Button
    private var promptModeEnabled = false
    private var previewTalking = false
    private var asciiDensity = 2
    private var asciiColorIdx = 0
    private var asciiZoomIdx = 0
    private val traceableBorders = mutableListOf<TerminalBorderDrawable>()
    private val periodicTraceRunnable = object : Runnable {
        override fun run() {
            replayBorderTraces(durationMs = 950L, stepDelayMs = 45L)
            mainHandler.postDelayed(this, 28_000L)
        }
    }
    private lateinit var musicVisualizer: MusicVisualizerView
    private lateinit var musicControlsGroup: LinearLayout
    private lateinit var cyberHudView: CyberTelemetryHudView
    private lateinit var telemetryRow: LinearLayout
    private lateinit var timelineLabel: TextView
    private lateinit var timelineSeek: SeekBar
    private var suppressTimelineSeek = false
    private var userSeekingTimeline = false
    private lateinit var volumeLabel: TextView
    private lateinit var volumeSeek: SeekBar
    private var suppressVolumeSeek = false
    private var isDraggingVolume = false
    private var lastVolSendMs = 0L
    private var lastGForceMs = 0L
    private var lastGForceSpokenMs = 0L
    private val sentShapesToCarplay = HashSet<String>()
    private var uiColorShiftRestoreRunnable: Runnable? = null
    private var lastFreqUiColorMs = 0L
    private var lastUiFlashHex: String = ""

    private fun applyTemporaryUiColorShift(hex: String, durationMs: Long = 5_000L, syncCarplay: Boolean = true) {
        val accent = runCatching {
            Color.parseColor(if (hex.startsWith("#")) hex else "#$hex")
        }.getOrNull() ?: return
        val cardFill = Color.argb(95, Color.red(accent), Color.green(accent), Color.blue(accent))
        val strokePx = dp(3)
        listOfNotNull(
            if (::tempCard.isInitialized) tempCard else null,
            if (::statsCard.isInitialized) statsCard else null,
            if (::carplayCard.isInitialized) carplayCard else null,
            if (::sliderCard.isInitialized) sliderCard else null
        ).forEach { card ->
            card.background = GradientDrawable().apply {
                setColor(cardFill)
                setStroke(strokePx, accent)
                cornerRadius = 0f
            }
        }
        if (::btnMic.isInitialized) {
            btnMic.setTextColor(accent)
            btnMic.background = GradientDrawable().apply {
                setColor(cardFill)
                setStroke(strokePx, accent)
                cornerRadius = 0f
            }
        }
        if (syncCarplay) {
            svc()?.carplayServer?.sendCommand("UI_COLOR|$hex|${durationMs.coerceIn(1000L, 120_000L)}")
        }
        uiColorShiftRestoreRunnable?.let { mainHandler.removeCallbacks(it) }
        val restore = Runnable {
            applyTheme()
        }
        uiColorShiftRestoreRunnable = restore
        mainHandler.postDelayed(restore, durationMs.coerceIn(1000L, 120_000L))
    }

    private fun triggerAsciiShape(shapeKey: String, throwOut: Boolean, playMidi: Boolean = true) {
        val db = svc()?.voiceDb ?: VoiceHistoryDb(this)
        val cached = db.getAsciiShape(shapeKey)
        val grid = if (cached != null) {
            cached.gridText
        } else {
            val generated = AsciiShapeGenerator.generate(shapeKey)
            db.saveAsciiShape(shapeKey, AsciiShapeGenerator.titleFor(shapeKey), generated)
            generated
        }
        if (::invaderSkullView.isInitialized && svc()?.isAvatarOnScanner != false) {
            invaderOverlay.visibility = View.VISIBLE
            invaderSkullView.visibility = View.VISIBLE
            invaderSkullView.launchAsciiShape(grid, throwOut)
        }
        if (playMidi) {
            if (throwOut) MidiFeedback.playPingPongLaunch() else MidiFeedback.playVortexSpin()
        }
        val server = svc()?.carplayServer
        if (server?.isConnected == true) {
            val b64 = if (sentShapesToCarplay.add(shapeKey)) {
                android.util.Base64.encodeToString(grid.toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP)
            } else ""
            server.sendCommand("SHAPE|$shapeKey|${if (throwOut) 1 else 0}|$b64")
        }
    }
    private val gForceListener = object : android.hardware.SensorEventListener {
        override fun onSensorChanged(event: android.hardware.SensorEvent) {
            if (!getSharedPreferences("lilyxm7", Context.MODE_PRIVATE).getBoolean("gforce_live_enabled", true)) return
            val ax = event.values.getOrNull(0) ?: 0f
            val ay = event.values.getOrNull(1) ?: 0f
            val az = event.values.getOrNull(2) ?: 0f
            val mag = kotlin.math.sqrt(ax * ax + ay * ay + az * az)
            val now = android.os.SystemClock.elapsedRealtime()
            if (mag >= 6.8f && now - lastGForceMs >= 2_400L) {
                lastGForceMs = now
                val label = when {
                    kotlin.math.abs(az) > kotlin.math.abs(ax) && kotlin.math.abs(az) > 6.5f -> "¡Bache detectado!"
                    kotlin.math.abs(ax) > kotlin.math.abs(ay) -> if (ax > 0f) "¡Curva a la izquierda!" else "¡Curva a la derecha!"
                    else -> "¡Frenón / Acelerón!"
                }
                triggerGForceReaction(ax / 9.8f, ay / 9.8f, az / 9.8f, label)
            }
        }
        override fun onAccuracyChanged(sensor: android.hardware.Sensor?, accuracy: Int) {}
    }

    private fun triggerRandomPhysicsUiChaos(sourceLabel: String) {
        val spd = svc()?.latestTelemetry?.speedKmh ?: 0
        if (drivingModeEnabled || (spd >= 20 && !sourceLabel.contains("Lab", ignoreCase = true))) {
            svc()?.logEvent("Caos UI omitido por seguridad (vel=${spd}km/h, drive=$drivingModeEnabled)")
            return
        }
        val pick = kotlin.random.Random.nextInt(7)
        val over = android.view.animation.OvershootInterpolator(1.9f)
        val bounce = android.view.animation.BounceInterpolator()
        val btns = listOfNotNull(
            if (::btnAvatarCtrl.isInitialized) btnAvatarCtrl else null,
            if (::btnConfig.isInitialized) btnConfig else null,
            if (::btnGeminiKey.isInitialized) btnGeminiKey else null,
            if (::btnDb.isInitialized) btnDb else null,
            if (::btnLab.isInitialized) btnLab else null,
            if (::btnTheme.isInitialized) btnTheme else null,
            if (::btnMute.isInitialized) btnMute else null,
            if (::btnPrev.isInitialized) btnPrev else null,
            if (::btnTogglePlay.isInitialized) btnTogglePlay else null,
            if (::btnNext.isInitialized) btnNext else null,
            if (::btnMic.isInitialized) btnMic else null
        )
        val cards = listOfNotNull(
            if (::tempCard.isInitialized) tempCard else null,
            if (::statsCard.isInitialized) statsCard else null,
            if (::carplayCard.isInitialized) carplayCard else null
        )
        val rng = kotlin.random.Random
        val carplayEffect = when (pick) {
            0 -> {
                // 1) Caída de botones con rebote
                btns.forEachIndexed { idx, b ->
                    b.animate().translationY(dp(rng.nextInt(110, 240)).toFloat()).rotation(rng.nextInt(-55, 56).toFloat())
                        .setInterpolator(bounce).setStartDelay(idx * 20L).setDuration(520L).start()
                }
                mainHandler.postDelayed({
                    btns.forEach { it.animate().translationY(0f).rotation(0f).setInterpolator(over).setStartDelay(0L).setDuration(460L).start() }
                }, 2_800L)
                "CARPLAY_BUTTONS_DROP"
            }
            1 -> {
                // 2) Mover/intercambiar botones de posición
                btns.forEachIndexed { idx, b ->
                    val dx = dp(if (idx % 2 == 0) rng.nextInt(24, 58) else -rng.nextInt(24, 58)).toFloat()
                    val dy = dp(rng.nextInt(-26, 27)).toFloat()
                    b.animate().translationX(dx).translationY(dy).setInterpolator(over).setDuration(380L).start()
                }
                mainHandler.postDelayed({
                    btns.forEach { it.animate().translationX(0f).translationY(0f).setInterpolator(over).setDuration(420L).start() }
                }, 3_000L)
                "CARPLAY_SWAP_PANELS"
            }
            2 -> {
                // 3) Sacudida sísmica rápida
                for (st in 0..6) {
                    mainHandler.postDelayed({
                        cards.forEach { c ->
                            c.animate().translationX(dp(rng.nextInt(-26, 27)).toFloat()).translationY(dp(rng.nextInt(-18, 19)).toFloat())
                                .rotation(rng.nextInt(-9, 10).toFloat()).setDuration(70L).start()
                        }
                    }, st * 80L)
                }
                mainHandler.postDelayed({
                    cards.forEach { it.animate().translationX(0f).translationY(0f).rotation(0f).setDuration(320L).start() }
                }, 650L)
                "CARPLAY_GLITCH"
            }
            3 -> {
                // 4) Inclinación loca de tarjetas
                cards.forEachIndexed { idx, c ->
                    c.animate().rotation(if (idx % 2 == 0) 14f else -14f).setInterpolator(over).setDuration(360L).start()
                }
                mainHandler.postDelayed({
                    cards.forEach { it.animate().rotation(0f).setInterpolator(over).setDuration(420L).start() }
                }, 2_800L)
                "CARPLAY_TILT"
            }
            4 -> {
                // 5) Botones flotantes Zero-G
                btns.forEach { b ->
                    b.animate().translationY(-dp(rng.nextInt(18, 54)).toFloat()).translationX(dp(rng.nextInt(-24, 25)).toFloat())
                        .rotation(rng.nextInt(-24, 25).toFloat()).setInterpolator(over).setDuration(420L).start()
                }
                mainHandler.postDelayed({
                    btns.forEach { it.animate().translationX(0f).translationY(0f).rotation(0f).setInterpolator(over).setDuration(460L).start() }
                }, 2_900L)
                "CARPLAY_BOUNCE"
            }
            5 -> {
                // 6) Aplastón caricatura (Squash & Stretch)
                if (::rootLayout.isInitialized) {
                    rootLayout.animate().scaleX(1.12f).scaleY(0.66f).setInterpolator(over).setDuration(320L).start()
                    mainHandler.postDelayed({
                        rootLayout.animate().scaleX(1f).scaleY(1f).setInterpolator(over).setDuration(420L).start()
                    }, 2_400L)
                }
                "CARPLAY_PULSE"
            }
            else -> {
                // 7) Giro 360° en tarjeta CarPlay / Temp
                val target = if (::carplayCard.isInitialized) carplayCard else cards.firstOrNull()
                target?.animate()?.rotation(360f)?.setInterpolator(over)?.setDuration(720L)?.withEndAction {
                    target.rotation = 0f
                }?.start()
                "CARPLAY_ROLL"
            }
        }
        svc()?.carplayServer?.sendCommand("MISCHIEF|$carplayEffect|$sourceLabel")
    }

    private fun triggerGForceReaction(latG: Float, lonG: Float, bumpG: Float, label: String) {
        val dx = dp((latG.coerceIn(-1.6f, 1.6f) * 34f).toInt()).toFloat()
        val dy = dp(((lonG + bumpG * 0.6f).coerceIn(-1.6f, 1.6f) * 28f).toInt()).toFloat()
        val rot = (latG.coerceIn(-1.5f, 1.5f) * 14f)
        val over = android.view.animation.OvershootInterpolator(2.0f)
        val targets = listOfNotNull(
            if (::invaderSkullView.isInitialized) invaderSkullView else null,
            if (::musicVisualizer.isInitialized) musicVisualizer else null,
            if (::carplayCard.isInitialized) carplayCard else null
        )
        targets.forEach { v ->
            v.animate().translationX(dx).translationY(dy).rotation(rot).setInterpolator(over).setDuration(220L).withEndAction {
                v.animate().translationX(0f).translationY(0f).rotation(0f).setInterpolator(over).setDuration(420L).start()
            }.start()
        }
        if (kotlin.math.abs(bumpG) > 0.7f) {
            MidiFeedback.playExplosion(0.45f)
            triggerPhoneVibratePattern(longArrayOf(0L, 120L, 40L, 180L))
        } else {
            MidiFeedback.playBounceBoing()
            triggerPhoneVibratePattern(longArrayOf(0L, 95L))
        }
        if (::invaderSpeechText.isInitialized) invaderSpeechText.text = "> 🏎 $label"
        triggerRandomPhysicsUiChaos(label)

        val s = svc()
        val nowMs = android.os.SystemClock.elapsedRealtime()
        if (s != null && !s.isTtsSpeaking && nowMs - lastGForceSpokenMs >= 16_000L) {
            lastGForceSpokenMs = nowMs
            val isBump = kotlin.math.abs(bumpG) > 0.7f || label.contains("bache", ignoreCase = true)
            val eventKey = if (isBump) "evento bache" else "evento maniobra g"
            val seed = if (isBump) {
                "¡Pinche bache cabrón, casi se me salen los ASCII!"
            } else {
                "¡Aguas con esa maniobra, Toretto!"
            }
            val p = "Eres Alice en la Vitara de Lily. Acaba de pasar un evento físico en el carro: '$label'. " +
                "Di 1 frase corta random, graciosa y medio grosera de compas reaccionando (máximo 15 palabras, sin markdown)."
            s.handleEventWithLearning(eventKey, p, seed)
        }
    }

    private val requestMicPerm = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startVoiceRecognition()
        else Toast.makeText(this, "Permiso de micrófono necesario para comandos de voz", Toast.LENGTH_SHORT).show()
    }

    private val requestNotifPerm = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    private val requestLocPerm = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { res ->
        if (res.values.any { it }) {
            LocationContextHelper.refreshAsync(this, force = true)
        }
    }

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                ACTION_USB_PERMISSION -> {
                    val device = getUsbDevice(intent)
                    val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                    if (granted && device != null) {
                        LilyScannerService.instance?.startUsb(device)
                    }
                }
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> connectFirstUsb()
                UsbManager.ACTION_USB_DEVICE_DETACHED -> LilyScannerService.instance?.stopObd()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val prefs = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
        isDark = prefs.getBoolean("dark_mode", false)
        muted = prefs.getBoolean("muted", false)
        fanAlertThreshold = prefs.getInt("fan_alert_threshold", 87).coerceIn(78, 100)
        fanOffThreshold = (fanAlertThreshold - 7).coerceAtLeast(70)
        appVersion = runCatching { packageManager.getPackageInfo(packageName, 0).versionName ?: "2.2.0" }
            .getOrDefault("2.2.0")

        usbManager = getSystemService(Context.USB_SERVICE) as UsbManager

        buildUi()
        applyTheme()
        registerUsbReceivers()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            requestNotifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (!LocationContextHelper.hasPermission(this)) {
            requestLocPerm.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        } else {
            LocationContextHelper.refreshAsync(this, force = true)
        }

        val svcIntent = Intent(this, LilyScannerService::class.java)
        ContextCompat.startForegroundService(this, svcIntent)
        attachWhenReady()
    }

    private fun attachWhenReady() {
        val svc = LilyScannerService.instance
        if (svc != null) {
            svc.attachListener(this)
            connectFirstUsb()
        } else {
            mainHandler.postDelayed({ attachWhenReady() }, 100)
        }
    }

    override fun onResume() {
        super.onResume()
        LocationContextHelper.refreshAsync(this)
        syncOptionsFromPrefs()
        restoreUiControls()
        LilyScannerService.instance?.attachListener(this)
        runCatching {
            val sm = getSystemService(Context.SENSOR_SERVICE) as android.hardware.SensorManager
            val sensor = sm.getDefaultSensor(android.hardware.Sensor.TYPE_LINEAR_ACCELERATION)
            if (sensor != null) sm.registerListener(gForceListener, sensor, android.hardware.SensorManager.SENSOR_DELAY_UI)
        }
        mainHandler.postDelayed({
            svc()?.let { runBackgroundLearningIfNeeded(it) }
        }, 6500L)
    }

    private fun restoreUiControls() {
        if (::rootLayout.isInitialized) {
            rootLayout.animate().cancel()
            rootLayout.translationX = 0f
        }
        if (::invaderOverlay.isInitialized) {
            invaderOverlay.animate().cancel()
            invaderOverlay.visibility = View.VISIBLE
            invaderOverlay.alpha = 1f
            invaderOverlay.scaleX = 1f
            invaderOverlay.scaleY = 1f
        }
        val cards = listOfNotNull(
            if (::tempCard.isInitialized) tempCard else null,
            if (::statsCard.isInitialized) statsCard else null,
            if (::carplayCard.isInitialized) carplayCard else null,
            if (::sliderCard.isInitialized) sliderCard else null
        )
        cards.forEach { v ->
            v.animate().cancel()
            v.visibility = View.VISIBLE
            v.alpha = 1f
            v.translationX = 0f
            v.translationY = 0f
            v.rotation = 0f
            v.scaleX = 1f
            v.scaleY = 1f
        }
        if (::invaderSkullView.isInitialized) {
            invaderSkullView.animate().cancel()
            invaderSkullView.rotation = 0f
            invaderSkullView.scaleX = 1f
            invaderSkullView.scaleY = 1f
            invaderSkullView.translationX = 0f
            invaderSkullView.translationY = 0f
        }
        if (::btnMic.isInitialized) {
            btnMic.animate().cancel()
            btnMic.translationX = 0f
            btnMic.translationY = 0f
            btnMic.scaleX = 1f
            btnMic.scaleY = 1f
        }
        listOfNotNull(
            if (::btnTheme.isInitialized) btnTheme else null,
            if (::btnMute.isInitialized) btnMute else null,
            if (::btnConfig.isInitialized) btnConfig else null,
            if (::btnGeminiKey.isInitialized) btnGeminiKey else null,
            if (::btnDb.isInitialized) btnDb else null,
            if (::btnLab.isInitialized) btnLab else null,
            if (::btnAvatarCtrl.isInitialized) btnAvatarCtrl else null
        ).forEach { b ->
            b.animate().cancel()
            b.scaleX = 1f
            b.scaleY = 1f
            b.translationY = 0f
        }
    }

    private fun syncOptionsFromPrefs() {
        val prefs = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
        promptModeEnabled = prefs.getBoolean("prompt_mode_enabled", false)
        if (::btnPromptMode.isInitialized) {
            btnPromptMode.text = if (promptModeEnabled) "🧠 MODO PROMPT: ON (GEMINI)" else "🧠 MODO PROMPT: OFF"
            stylePromptModeButton()
        }
        muted = prefs.getBoolean("muted", false)
        if (::btnMute.isInitialized) {
            btnMute.text = if (muted) "🔇" else "🔊"
        }
        fanAlertThreshold = prefs.getInt("fan_alert_threshold", 87).coerceIn(78, 100)
        fanOffThreshold = (fanAlertThreshold - 7).coerceAtLeast(70)
        val savedDark = prefs.getBoolean("dark_mode", false)
        if (savedDark != isDark) {
            isDark = savedDark
            applyTheme()
        }
    }

    override fun onPause() {
        super.onPause()
        runCatching {
            val sm = getSystemService(Context.SENSOR_SERVICE) as android.hardware.SensorManager
            sm.unregisterListener(gForceListener)
        }
        LilyScannerService.instance?.attachListener(null)
    }

    private fun svc(): LilyScannerService? = LilyScannerService.instance

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun buildUi() {
        rootFrame = FrameLayout(this)
        coverBgView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            alpha = 0f
            isClickable = false
            isFocusable = false
        }
        val savedCharsetStartup = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
            .getString("ascii_charset", "")?.trim().orEmpty()
        asciiBackdrop = AsciiRainBackdropView(this).apply {
            if (savedCharsetStartup.isNotEmpty()) setAsciiSymbolPreset(savedCharsetStartup)
        }
        scrollView = ScrollView(this).apply { isFillViewport = true }
        rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            layoutTransition = LayoutTransition().apply { setDuration(220) }
        }
        scrollView.addView(rootLayout)
        rootFrame.addView(coverBgView, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))
        rootFrame.addView(asciiBackdrop)
        rootFrame.addView(scrollView)
        emojiOverlay = EmojiRainOverlayView(this)
        rootFrame.addView(emojiOverlay, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))

        val avatarFrames = listOf(
            R.drawable.lily_pose_idle,
            R.drawable.lily_pose_dance1,
            R.drawable.lily_pose_dance2,
            R.drawable.lily_pose_dance3,
            R.drawable.lily_pose_dance4,
            R.drawable.lily_pose_talk,
            R.drawable.lily_idle_1,
            R.drawable.lily_idle_2,
            R.drawable.lily_idle_3,
            R.drawable.lily_idle_4,
            R.drawable.lily_idle_5
        )
        val prefs = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
        asciiDensity = prefs.getInt("ascii_density", 10).coerceIn(1, 10)
        asciiColorIdx = prefs.getInt("ascii_color_idx", 0).coerceIn(0, 4)
        asciiZoomIdx = prefs.getInt("ascii_zoom_idx", 0).coerceIn(0, 4)
        val zoomVals = floatArrayOf(0f, 1.0f, 1.45f, 1.85f, 2.25f)
        val zoomNames = arrayOf("AUTO", "1.0x", "1.4x", "1.8x", "2.2x")

        val existingSvc = LilyScannerService.instance
        val startHiddenForCarplay = existingSvc == null || !existingSvc.isAvatarOnScanner || existingSvc.carplayServer.isConnected
        invaderSkullView = MatrixSkullView(this).apply {
            visibility = if (startHiddenForCarplay) View.GONE else View.VISIBLE
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setCharacterSizePx(dp(3).toFloat().coerceAtLeast(8f))
            setImageFrames(avatarFrames)
            setAsciiDensity(asciiDensity)
            setZoomLevel(zoomVals[asciiZoomIdx])
            if (savedCharsetStartup.isNotEmpty()) setAsciiSymbolPreset(savedCharsetStartup)
            setAnimationRunning(true)
        }
        cyberHudView = CyberTelemetryHudView(this).apply {
            visibility = if (existingSvc != null && !existingSvc.isAvatarOnScanner) View.VISIBLE else View.GONE
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        if (existingSvc == null) {
            // Esperar breve handshake de interconexión antes de materializar avatar en el cel
            mainHandler.postDelayed({
                val s = svc()
                if (s != null && s.isAvatarOnScanner && !s.carplayServer.isConnected && ::invaderSkullView.isInitialized) {
                    invaderSkullView.visibility = View.VISIBLE
                    if (::invaderSpeechText.isInitialized) invaderSpeechText.visibility = View.VISIBLE
                    if (::telemetryRow.isInitialized) telemetryRow.visibility = View.VISIBLE
                    if (::cyberHudView.isInitialized) cyberHudView.visibility = View.GONE
                    invaderSkullView.replayMaterialize()
                }
            }, 1_800L)
        }
        musicVisualizer = MusicVisualizerView(this).apply {
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                dp(150),
                Gravity.BOTTOM
            )
        }
        invaderSpeechText = TextView(this).apply {
            text = "Lily en cabina · Esperando..."
            textSize = 12.5f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(6), dp(8), dp(4))
        }
        btnToggleTalkPreview = makePillButton("🎙 TEST HABLANDO: OFF") {
            animateTap(it)
            previewTalking = !previewTalking
            btnToggleTalkPreview.text = if (previewTalking) "🎙 TEST HABLANDO: ON" else "🎙 TEST HABLANDO: OFF"
            if (previewTalking) {
                invaderSkullView.setMusicDance(false, null)
                invaderSpeechText.text = "> modo presentadora activo (hablando)"
            } else {
                invaderSpeechText.text = "Lily en cabina · Esperando..."
            }
            invaderSkullView.setTalking(previewTalking)
            applyTheme()
        }
        val asciiCtrlRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, dp(2))
        }
        btnAsciiDensityDown = makePillButton("[-]") {
            animateTap(it)
            asciiDensity = (asciiDensity - 1).coerceAtLeast(1)
            savePref { putInt("ascii_density", asciiDensity) }
            invaderSkullView.setAsciiDensity(asciiDensity)
            asciiDensityLabel.text = "DENS:$asciiDensity/10"
        }
        asciiDensityLabel = TextView(this).apply {
            text = "DENS:$asciiDensity/10"
            textSize = 11f
            typeface = Typeface.MONOSPACE
            gravity = Gravity.CENTER
            setPadding(dp(8), 0, dp(8), 0)
        }
        btnAsciiDensityUp = makePillButton("[+]") {
            animateTap(it)
            asciiDensity = (asciiDensity + 1).coerceAtMost(10)
            savePref { putInt("ascii_density", asciiDensity) }
            invaderSkullView.setAsciiDensity(asciiDensity)
            asciiDensityLabel.text = "DENS:$asciiDensity/10"
        }.apply { (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(8) }
        val colorNames = arrayOf("AUTO", "MATRIX", "MAGENTA", "CYAN", "ÁMBAR")
        btnAsciiColor = makePillButton("CLR:${colorNames[asciiColorIdx]}") {
            animateTap(it)
            asciiColorIdx = (asciiColorIdx + 1) % colorNames.size
            savePref {
                putInt("ascii_color_idx", asciiColorIdx)
                putString("custom_avatar_hex", "")
            }
            btnAsciiColor.text = "CLR:${colorNames[asciiColorIdx]}"
            applyAsciiColorPalette()
            svc()?.carplayServer?.sendCommand("AVATAR_COLOR_IDX|$asciiColorIdx")
        }.apply { (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(6) }
        btnAsciiZoom = makePillButton("ZOOM:${zoomNames[asciiZoomIdx]}") {
            animateTap(it)
            asciiZoomIdx = (asciiZoomIdx + 1) % zoomVals.size
            savePref { putInt("ascii_zoom_idx", asciiZoomIdx) }
            btnAsciiZoom.text = "ZOOM:${zoomNames[asciiZoomIdx]}"
            invaderSkullView.setZoomLevel(zoomVals[asciiZoomIdx])
        }
        asciiCtrlRow.addView(btnAsciiDensityDown)
        asciiCtrlRow.addView(asciiDensityLabel)
        asciiCtrlRow.addView(btnAsciiDensityUp)
        asciiCtrlRow.addView(btnAsciiColor)
        asciiCtrlRow.addView(btnAsciiZoom)

        btnSendAvatarToCarplay = makePillButton("📡 ENVIAR → CARPLAY") {
            animateTap(it)
            avatarCtrlDialog?.dismiss()
            svc()?.moveAvatarToCarplay("Me regreso al CarPlay, ahí nos vemos en el estéreo.")
        }
        btnPullAvatarToScanner = makePillButton("📲 TRAER → ESCÁNER") {
            animateTap(it)
            avatarCtrlDialog?.dismiss()
            svc()?.moveAvatarToScanner("¡Ya llegué a tu Galaxy Ultra! Dejé el estéreo solo un rato.")
        }

        avatarCtrlBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(10), dp(12), dp(10))
            btnToggleTalkPreview.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
            btnSendAvatarToCarplay.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8); bottomMargin = dp(6) }
            btnPullAvatarToScanner.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            addView(btnToggleTalkPreview)
            addView(asciiCtrlRow)
            addView(btnSendAvatarToCarplay)
            addView(btnPullAvatarToScanner)
        }

        fallingDialogueView = FallingDialogueView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setDarkMode(isDark)
        }

        val avatarStage = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            addView(invaderSkullView)
            addView(cyberHudView)
            addView(musicVisualizer)
            addView(fallingDialogueView)
        }

        invaderOverlay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            visibility = View.VISIBLE
            setPadding(dp(8), dp(6), dp(8), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            ).apply { topMargin = dp(6) }
            addView(avatarStage)
            addView(invaderSpeechText)
        }

        ViewCompat.setOnApplyWindowInsetsListener(scrollView) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            rootLayout.setPadding(
                dp(16) + bars.left,
                dp(14) + bars.top,
                dp(16) + bars.right,
                dp(18) + bars.bottom
            )
            insets
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleText = TextView(this).apply {
            text = "$ LILYXM7 // v$appVersion"
            textSize = 12.5f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        btnAvatarCtrl = makePillButton("🎭") {
            animateTap(it)
            showAvatarControlsDialog()
        }.apply { (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(4) }
        btnConfig = makePillButton("⚙") {
            animateTap(it)
            showConfigDialog()
        }.apply { (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(4) }
        btnGeminiKey = makePillButton("IA") {
            animateTap(it)
            showGeminiKeyDialog()
        }.apply { (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(4) }
        btnDb = makePillButton("BD") {
            animateTap(it)
            showSqliteCrudDialog()
        }.apply { (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(4) }
        btnLab = makePillButton("🧪") {
            animateTap(it)
            showBotLabDialog()
        }.apply { (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(4) }
        drivingModeEnabled = prefs.getBoolean("driving_mode_enabled", false)
        btnDriveMode = makePillButton(if (drivingModeEnabled) "🚗 ON" else "🚗") {
            animateTap(it)
            drivingModeEnabled = !drivingModeEnabled
            savePref { putBoolean("driving_mode_enabled", drivingModeEnabled) }
            applyDrivingModeUI()
            Toast.makeText(
                this,
                if (drivingModeEnabled) "Modo Conducción ON (UI limpia y segura)" else "Modo Conducción OFF",
                Toast.LENGTH_SHORT
            ).show()
        }.apply { (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(4) }
        btnTheme = makePillButton("☾") {
            animateTap(it)
            setAppTheme(!isDark, announce = false)
        }
        btnMute = makePillButton(if (muted) "🔇" else "🔊") {
            animateTap(it)
            muted = !muted
            savePref { putBoolean("muted", muted) }
            btnMute.text = if (muted) "🔇" else "🔊"
            if (muted) {
                svc()?.stopSpeaking()
            }
        }.apply { (layoutParams as LinearLayout.LayoutParams).marginStart = dp(4) }
        btnMenuDrawer = makePillButton("☰") {
            animateTap(it)
            toolsDrawerOpen = !toolsDrawerOpen
            toolsDrawerRow.visibility = if (toolsDrawerOpen) View.VISIBLE else View.GONE
            btnMenuDrawer.text = if (toolsDrawerOpen) "✕" else "☰"
        }.apply { (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(4) }

        toolsDrawerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(0, dp(4), 0, dp(6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        btnAvatarCtrl.text = "🎭 AVATAR"
        btnConfig.text = "⚙ CONFIG"
        btnGeminiKey.text = "🧠 IA"
        btnDb.text = "🗄 BD"
        btnLab.text = "🧪 LAB"
        listOf(btnAvatarCtrl, btnConfig, btnGeminiKey, btnDb, btnLab).forEachIndexed { idx, b ->
            b.layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f).apply {
                if (idx < 4) marginEnd = dp(4)
            }
            toolsDrawerRow.addView(b)
        }

        header.addView(titleText)
        header.addView(btnMenuDrawer)
        header.addView(btnDriveMode)
        header.addView(btnTheme)
        header.addView(btnMute)
        rootLayout.addView(header)
        rootLayout.addView(toolsDrawerRow)

        statusPill = TextView(this).apply {
            text = "● CONECTA EL VLINKER FS POR OTG"
            textSize = 12f
            letterSpacing = 0.04f
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }
        rootLayout.addView(statusPill)

        telemetryRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        }
        tempCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(6), dp(8), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.MATCH_PARENT,
                1.15f
            ).apply { marginEnd = dp(4) }
        }
        zoneText = TextView(this).apply {
            text = "SIN SEÑAL"
            textSize = 9.5f
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            maxLines = 1
        }
        tempText = TextView(this).apply {
            text = "-- °C"
            textSize = 22f
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
        }
        tempCard.addView(tempText)
        tempCard.addView(zoneText)

        statsCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(6), dp(6), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.MATCH_PARENT,
                2.2f
            )
        }
        rpmText = makeStatCol("RPM\n--")
        speedText = makeStatCol("VEL\n--")
        voltText = makeStatCol("VOLT\n--")
        statsCard.addView(rpmText)
        statsCard.addView(speedText)
        statsCard.addView(voltText)
        telemetryRow.addView(tempCard)
        telemetryRow.addView(statsCard)
        rootLayout.addView(telemetryRow)
        rootLayout.addView(invaderOverlay)

        carplayCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }
        carplayStatusText = TextView(this).apply {
            text = "● CARPLAY: ESPERANDO CONEXIÓN (8790)"
            textSize = 11.5f
            setTypeface(null, Typeface.BOLD)
        }
        nowPlayingText = TextView(this).apply {
            text = "Sin pista reproduciendo"
            textSize = 13f
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            setPadding(0, dp(4), 0, dp(10))
        }
        val transportRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(6))
        }
        val mediaToolsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(6))
        }
        btnPrev = makeActionButton("⏮") {
            animateTap(it)
            svc()?.carplayServer?.sendCommand("PREV")
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(46), 1f).apply { marginEnd = dp(6) } }
        btnTogglePlay = makeActionButton("⏯") {
            animateTap(it)
            svc()?.carplayServer?.sendCommand("TOGGLE")
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(46), 1.4f).apply { marginEnd = dp(6) } }
        btnNext = makeActionButton("⏭") {
            animateTap(it)
            svc()?.carplayServer?.sendCommand("NEXT")
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(46), 1f) }

        btnTracks = makeActionButton("📃 ROLAS") {
            animateTap(it)
            showTracksCatalogDialog()
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(40), 1.15f).apply { marginEnd = dp(6) } }
        btnFact = makeActionButton("🎵 DATO") {
            animateTap(it)
            fetchAndSpeakTrackFact()
        }.apply { layoutParams = LinearLayout.LayoutParams(0, dp(40), 1f).apply { marginEnd = dp(6) } }
        val lyricsOnInit = prefs.getBoolean("lyrics_enabled", true)
        btnLyrics = makeActionButton(if (lyricsOnInit) "📝 LETRA" else "📝 OFF") {
            animateTap(it)
            val next = !getSharedPreferences("lilyxm7", Context.MODE_PRIVATE).getBoolean("lyrics_enabled", true)
            savePref { putBoolean("lyrics_enabled", next) }
            btnLyrics.text = if (next) "📝 LETRA" else "📝 OFF"
            svc()?.carplayServer?.sendCommand(if (next) "LYRICS_SHOW:1" else "LYRICS_SHOW:0")
            Toast.makeText(this, if (next) "Letras activadas en CarPlay" else "Letras ocultas en CarPlay", Toast.LENGTH_SHORT).show()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(40), 1f).apply { marginEnd = dp(6) }
            setOnLongClickListener {
                animateTap(it)
                showKaraokeOptionsDialog()
                true
            }
        }
        btnKaraokeStyle = makeActionButton("🎤") {
            animateTap(it)
            showKaraokeOptionsDialog()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(40))
        }
        transportRow.addView(btnPrev)
        transportRow.addView(btnTogglePlay)
        transportRow.addView(btnNext)
        mediaToolsRow.addView(btnTracks)
        mediaToolsRow.addView(btnFact)
        mediaToolsRow.addView(btnLyrics)
        mediaToolsRow.addView(btnKaraokeStyle)

        btnMic = makeActionButton("🎙 HABLAR") {
            animateTap(it)
            onHablarClicked()
        }.apply {
            textSize = 15f
            setOnLongClickListener {
                animateTap(it)
                svc()?.stopSpeaking()
                showTextCommandPopup("Comando o mensaje escrito para Alice:")
                true
            }
            layoutParams = LinearLayout.LayoutParams(
                0,
                dp(54),
                1f
            )
        }
        btnTypeCmd = makeActionButton("⌨") {
            animateTap(it)
            svc()?.stopSpeaking()
            MidiFeedback.playMicStart()
            showTextCommandPopup("Escribe tu comando o mensaje para Alice:")
        }.apply {
            textSize = 18f
            layoutParams = LinearLayout.LayoutParams(
                dp(58),
                dp(54)
            ).apply { leftMargin = dp(6) }
        }

        nowPlayingText.setOnClickListener { showTracksCatalogDialog() }
        carplayCard.addView(carplayStatusText)

        musicControlsGroup = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        musicControlsGroup.addView(nowPlayingText)
        musicControlsGroup.addView(transportRow)
        musicControlsGroup.addView(mediaToolsRow)

        // Línea de tiempo de la rola
        val timeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, 0)
        }
        timelineLabel = TextView(this).apply {
            text = "00:00 / 00:00"
            textSize = 10.5f
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            minWidth = dp(84)
        }
        timelineSeek = SeekBar(this).apply {
            max = 100
            progress = 0
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) {
                        val dur = svc()?.currentDurMs ?: 0
                        timelineLabel.text = "${fmtMs(p)} / ${fmtMs(dur)}"
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) { userSeekingTimeline = true }
                override fun onStopTrackingTouch(sb: SeekBar?) {
                    userSeekingTimeline = false
                    val ms = sb?.progress ?: return
                    if (!suppressTimelineSeek) {
                        svc()?.carplayServer?.sendCommand("SEEK:$ms")
                    }
                }
            })
        }
        timeRow.addView(timelineLabel)
        timeRow.addView(timelineSeek)
        musicControlsGroup.addView(timeRow)

        val volRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, 0)
        }
        volumeLabel = TextView(this).apply {
            text = "VOL 80%"
            textSize = 11f
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            minWidth = dp(62)
        }
        volumeSeek = SeekBar(this).apply {
            max = 100
            progress = 80
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) {
                        volumeLabel.text = "VOL $p%"
                        val now = android.os.SystemClock.elapsedRealtime()
                        if (!suppressVolumeSeek && now - lastVolSendMs >= 120L) {
                            lastVolSendMs = now
                            svc()?.carplayServer?.sendCommand("VOL:$p")
                        }
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {
                    isDraggingVolume = true
                }
                override fun onStopTrackingTouch(sb: SeekBar?) {
                    isDraggingVolume = false
                    val v = sb?.progress ?: return
                    if (!suppressVolumeSeek) {
                        svc()?.carplayServer?.sendCommand("VOL:$v")
                    }
                }
            })
        }
        volRow.addView(volumeLabel)
        volRow.addView(volumeSeek)
        musicControlsGroup.addView(volRow)
        carplayCard.addView(musicControlsGroup)
        promptModeEnabled = prefs.getBoolean("prompt_mode_enabled", false)
        btnPromptMode = makePillButton(
            if (promptModeEnabled) "🧠 MODO PROMPT: ON (GEMINI)" else "🧠 MODO PROMPT: OFF"
        ) {
            animateTap(it)
            promptModeEnabled = !promptModeEnabled
            savePref { putBoolean("prompt_mode_enabled", promptModeEnabled) }
            btnPromptMode.text = if (promptModeEnabled) "🧠 MODO PROMPT: ON (GEMINI)" else "🧠 MODO PROMPT: OFF"
            stylePromptModeButton()
            if (promptModeEnabled && getSharedPreferences("lilyxm7", Context.MODE_PRIVATE).getString("gemini_api_key", "")?.trim().isNullOrEmpty()) {
                Toast.makeText(this, "Falta el token de Gemini en el botón IA", Toast.LENGTH_SHORT).show()
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        }

        (carplayCard.layoutParams as LinearLayout.LayoutParams).topMargin = dp(4)
        val micRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
            addView(btnMic)
            addView(btnTypeCmd)
        }
        invaderOverlay.addView(carplayCard)
        invaderOverlay.addView(btnPromptMode)
        invaderOverlay.addView(micRow)

        sliderCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }
        thresholdText = TextView(this).apply {
            text = "Aviso voz ventilador: $fanAlertThreshold °C  ·  Apagar ≤ $fanOffThreshold °C"
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, dp(8))
        }
        val seek = SeekBar(this).apply {
            max = 22
            progress = fanAlertThreshold - 78
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    fanAlertThreshold = 78 + p
                    fanOffThreshold = (fanAlertThreshold - 7).coerceAtLeast(70)
                    thresholdText.text =
                        "Aviso voz ventilador: $fanAlertThreshold °C  ·  Apagar ≤ $fanOffThreshold °C"
                    if (fromUser) savePref { putInt("fan_alert_threshold", fanAlertThreshold) }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        val voiceLabel = TextView(this).apply {
            text = "Locutora de cabina (guardado automático):"
            textSize = 11f
            setPadding(0, dp(10), 0, dp(4))
        }
        voiceSpinner = Spinner(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                    if (suppressSpinnerEvent) return
                    val current = svc()?.currentVoiceIdx ?: -1
                    if (pos != current) {
                        svc()?.selectVoice(pos, announce = true)
                    }
                }
                override fun onNothingSelected(parent: AdapterView<*>?) {}
            }
        }
        sliderCard.addView(thresholdText)
        sliderCard.addView(seek)
        sliderCard.addView(voiceLabel)
        sliderCard.addView(voiceSpinner)

        configPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        configPanel.addView(sliderCard)

        val btnRow1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        }
        btnConnect = makeActionButton("CONECTAR OTG") {
            animateTap(it)
            connectFirstUsb()
        }.apply { (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(8) }
        btnDisconnect = makeActionButton("DESCONECTAR") {
            animateTap(it)
            svc()?.stopObd()
        }
        btnRow1.addView(btnConnect)
        btnRow1.addView(btnDisconnect)
        configPanel.addView(btnRow1)

        val btnRow2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }
        btnSim = makeActionButton("SIM VITARA") {
            animateTap(it)
            svc()?.startSimulator()
        }.apply { (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(8) }
        btnTestVoice = makeActionButton("PROBAR VOZ") {
            animateTap(it)
            svc()?.speak("$fanAlertThreshold grados en el motor. Deberías encender el ventilador.")
        }.apply { (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(8) }
        btnStopBg = makeActionButton("APAGAR 2º PLANO") {
            animateTap(it)
            svc()?.stopAllAndExit()
            finish()
        }
        btnRow2.addView(btnSim)
        btnRow2.addView(btnTestVoice)
        btnRow2.addView(btnStopBg)
        configPanel.addView(btnRow2)

        logCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        }
        val logHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(8))
        }
        logTitleText = TextView(this).apply {
            text = "◆ LOGS DEL SISTEMA"
            textSize = 11f
            letterSpacing = 0.08f
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        btnCopyLogs = makePillButton("📋 COPIAR") {
            animateTap(it)
            copyLogsToClipboard()
        }
        val btnSaveLogs = makePillButton("💾 GUARDAR") {
            animateTap(it)
            val file = svc()?.exportLogsFile()
            if (file != null) {
                Toast.makeText(this, "Logs guardados: ${file.absolutePath}", Toast.LENGTH_LONG).show()
            }
        }
        val logsOnInit = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE).getBoolean("logs_enabled", true)
        lateinit var btnToggleLogs: Button
        btnToggleLogs = makePillButton(if (logsOnInit) "🔕 LOGS: ON" else "🔔 LOGS: OFF") {
            animateTap(it)
            val next = !(svc()?.logsEnabled ?: true)
            svc()?.setLogsEnabled(next)
            btnToggleLogs.text = if (next) "🔕 LOGS: ON" else "🔔 LOGS: OFF"
        }
        val btnClearLogs = makePillButton("🗑") {
            animateTap(it)
            svc()?.clearLogs()
        }
        val logActionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(8))
            addView(btnCopyLogs, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(4) })
            addView(btnSaveLogs, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(4) })
            addView(btnToggleLogs, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.1f).apply { marginEnd = dp(4) })
            addView(btnClearLogs, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        logHeader.addView(logTitleText)
        logCard.addView(logHeader)
        logCard.addView(logActionsRow)

        logText = TextView(this).apply {
            text = "Logs listos.\n"
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setLineSpacing(dp(2).toFloat(), 1f)
        }
        logCard.addView(logText)
        configPanel.addView(logCard)

        applyMonospaceTree(rootLayout)
        applyMonospaceTree(configPanel)
        applyMonospaceTree(avatarCtrlBar)
        setContentView(rootFrame)
        if (drivingModeEnabled) applyDrivingModeUI()
        animateTerminalBoot()
    }

    private var avatarCtrlDialog: AlertDialog? = null

    private fun makeCyberDialogButton(
        label: String,
        accentHex: String = "#00E5FF",
        compact: Boolean = false,
        onClick: (Button) -> Unit
    ): Button {
        val accent = Color.parseColor(accentHex)
        val fill = if (isDark) Color.parseColor("#111D28") else Color.parseColor("#E6F0F7")
        val txtColor = if (isDark) Color.WHITE else Color.parseColor("#0B1A24")
        val bg = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadius = dp(8).toFloat()
            setColor(fill)
            setStroke(dp(1), accent)
        }
        return Button(this).apply {
            text = label
            isAllCaps = false
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textSize = if (compact) 11f else 12f
            setTextColor(txtColor)
            background = bg
            minHeight = 0
            minimumHeight = 0
            minWidth = 0
            minimumWidth = 0
            val padH = if (compact) dp(8) else dp(12)
            val padV = if (compact) dp(6) else dp(9)
            setPadding(padH, padV, padH, padV)
            setOnClickListener { onClick(this) }
        }
    }

    private fun showKaraokeOptionsDialog() {
        val prefs = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
        var sz = prefs.getInt("karaoke_size", 20).coerceIn(13, 48)
        var ft = prefs.getString("karaoke_font", "MONO") ?: "MONO"
        var clr = prefs.getString("karaoke_color", "#2DE2E6") ?: "#2DE2E6"
        var offMs = prefs.getInt("karaoke_offset_ms", 0).coerceIn(-6000, 6000)
        var pos = prefs.getString("karaoke_pos", "BOTTOM") ?: "BOTTOM"
        var glow = prefs.getBoolean("karaoke_glow", false)
        var exitFx = prefs.getString("karaoke_exit_fx", "NONE") ?: "NONE"
        var psychedelic = prefs.getBoolean("karaoke_psychedelic", false)
        var freqAnim = prefs.getBoolean("karaoke_freq_anim", false)

        fun push() {
            savePref {
                putInt("karaoke_size", sz)
                putString("karaoke_font", ft)
                putString("karaoke_color", clr)
                putInt("karaoke_offset_ms", offMs)
                putString("karaoke_pos", pos)
                putBoolean("karaoke_glow", glow)
                putString("karaoke_exit_fx", exitFx)
                putBoolean("karaoke_psychedelic", psychedelic)
                putBoolean("karaoke_freq_anim", freqAnim)
            }
            val glowBit = if (glow) 1 else 0
            val psyBit = if (psychedelic) 1 else 0
            val freqBit = if (freqAnim) 1 else 0
            svc()?.carplayServer?.sendCommand("KARAOKE_STYLE|$sz|$ft|$clr|$offMs|$pos|$glowBit|$exitFx|$psyBit|$freqBit")
        }

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(8))
        }
        val szLbl = TextView(this).apply {
            text = "Tamaño subtítulos karaoke: $sz sp"
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
        }
        val seek = SeekBar(this).apply {
            max = 35 // 13..48 sp
            progress = (sz - 13).coerceIn(0, 35)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    sz = 13 + p
                    szLbl.text = "Tamaño subtítulos karaoke: $sz sp"
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) { push() }
            })
        }
        val fonts = listOf("MONO", "SANS", "SERIF", "CONDENSED")
        val btnFont = makeCyberDialogButton("🔤 Fuente: $ft", "#00E5FF") { b ->
            ft = fonts[(fonts.indexOf(ft) + 1) % fonts.size]
            b.text = "🔤 Fuente: $ft"
            push()
        }
        val hexInput = EditText(this).apply {
            hint = "Color hex (#RRGGBB)"
            setText(clr)
        }
        val colors = listOf("#2DE2E6" to "Cyan", "#FF2A6D" to "Magenta", "#F9C80E" to "Oro", "#00FF41" to "Matrix", "#FFFFFF" to "Blanco")
        val btnClr = makeCyberDialogButton("🎨 Color rápido: ${colors.firstOrNull { it.first.equals(clr, true) }?.second ?: clr}", "#9C1B57") { b ->
            val idx = colors.indexOfFirst { it.first.equals(clr, true) }
            val next = colors[(idx + 1) % colors.size]
            clr = next.first
            b.text = "🎨 Color rápido: ${next.second}"
            hexInput.setText(clr)
            push()
        }
        val offLbl = TextView(this).apply {
            text = String.format(Locale.US, "Ajuste de tiempo: %+.1f s", offMs / 1000f)
            textSize = 12.5f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(8), 0, 0)
        }
        val offSeek = SeekBar(this).apply {
            max = 24 // -6.0s .. +6.0s en pasos de 0.5s
            progress = ((offMs + 6000) / 500).coerceIn(0, 24)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    offMs = -6000 + p * 500
                    offLbl.text = String.format(Locale.US, "Ajuste de tiempo: %+.1f s", offMs / 1000f)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) { push() }
            })
        }
        val btnResync = makeCyberDialogButton("🔄 Re-sincronizar letra automático", "#F9C80E") {
            Toast.makeText(this@MainActivity, "Buscando / re-sincronizando letra...", Toast.LENGTH_SHORT).show()
            svc()?.resyncCurrentTrackLyrics { ok ->
                Toast.makeText(
                    this@MainActivity,
                    if (ok) "Letra re-sincronizada" else "No se encontró otra letra",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
        val btnPromptResync = makeCyberDialogButton("🧠 Explicar / corregir letra con IA", "#FF2A6D") {
            val promptBox = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(10), dp(14), dp(4))
            }
            val hintInfo = TextView(this@MainActivity).apply {
                text = "Dile a Gemini qué canción/versión es realmente, en qué segundo empieza la voz, o pega la letra correcta:"
                textSize = 12f
                setPadding(0, 0, 0, dp(8))
            }
            val inp = EditText(this@MainActivity).apply {
                hint = "Ej: Es 'Nombre - Artista' versión en vivo, entra a cantar en 0:22, el coro dice..."
                minLines = 4
                maxLines = 8
                gravity = Gravity.TOP or Gravity.START
            }
            promptBox.addView(hintInfo)
            promptBox.addView(inp)
            AlertDialog.Builder(this@MainActivity)
                .setTitle("🧠 Prompt de Letra para Gemini")
                .setView(promptBox)
                .setPositiveButton("🚀 Sincronizar con IA") { _, _ ->
                    val hintTxt = inp.text.toString().trim()
                    if (hintTxt.isEmpty()) {
                        Toast.makeText(this@MainActivity, "Escribe una pista o letra primero", Toast.LENGTH_SHORT).show()
                        return@setPositiveButton
                    }
                    Toast.makeText(this@MainActivity, "Gemini sincronizando con tu prompt...", Toast.LENGTH_SHORT).show()
                    svc()?.resyncCurrentTrackLyrics(userHint = hintTxt) { ok ->
                        Toast.makeText(
                            this@MainActivity,
                            if (ok) "Letra corregida y enviada al CarPlay ✅" else "Gemini no devolvió LRC válido (revisa tu API key)",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
                .setNegativeButton("Cancelar", null)
                .show()
        }
        val svcRef = svc()
        val curTitle = svcRef?.currentSongTitle.orEmpty()
        val db = svcRef?.voiceDb ?: VoiceHistoryDb(this)
        val tid = if (curTitle.isNotBlank() && !curTitle.contains("Sin pista", true)) db.trackIdFor(curTitle) else ""
        var isVerified = tid.isNotEmpty() && db.isTrackLyricsVerified(tid)

        val btnVerify = makeCyberDialogButton(
            if (isVerified) "✅ Sincronía verificada (toca para quitar)" else "☑ Marcar esta rola como bien sincronizada",
            "#00FF9D"
        ) { b ->
            if (tid.isEmpty()) return@makeCyberDialogButton
            isVerified = !isVerified
            db.markTrackLyricsVerified(tid, isVerified)
            b.text = if (isVerified) "✅ Sincronía verificada (toca para quitar)" else "☑ Marcar esta rola como bien sincronizada"
            Toast.makeText(
                this@MainActivity,
                if (isVerified) "Letra marcada como bien sincronizada ✅" else "Marca quitada",
                Toast.LENGTH_SHORT
            ).show()
        }.apply { isEnabled = tid.isNotEmpty() }

        var dlgRef: AlertDialog? = null
        val btnOpenEditor = makeCyberDialogButton("🎛 Editor Timeline de Karaoke", "#00E5FF") {
            dlgRef?.dismiss()
            showKaraokeEditorDialog()
        }.apply { isEnabled = tid.isNotEmpty() }

        fun withTopMargin(v: android.view.View, topDp: Int = 6): android.view.View {
            v.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(topDp) }
            return v
        }
        val posOptions = listOf("BOTTOM" to "Abajo", "CENTER" to "Centrada", "TOP" to "Arriba")
        val btnPos = makeCyberDialogButton("📍 Posición: ${posOptions.firstOrNull { it.first == pos }?.second ?: "Abajo"}", "#00E5FF") { b ->
            val idx = posOptions.indexOfFirst { it.first == pos }
            val next = posOptions[(idx + 1) % posOptions.size]
            pos = next.first
            b.text = "📍 Posición: ${next.second}"
            push()
        }
        val btnGlow = makeCyberDialogButton(if (glow) "✨ Brillo Neón: ON" else "✨ Brillo Neón: OFF", "#00FF9D") { b ->
            glow = !glow
            b.text = if (glow) "✨ Brillo Neón: ON" else "✨ Brillo Neón: OFF"
            push()
        }
        val fxOptions = listOf("NONE" to "Normal", "FALL" to "Caída", "EXPLODE" to "Explosión", "SLIDE" to "Deslizar")
        val btnExitFx = makeCyberDialogButton("💥 Efecto salida: ${fxOptions.firstOrNull { it.first == exitFx }?.second ?: "Normal"}", "#FF2A6D") { b ->
            val idx = fxOptions.indexOfFirst { it.first == exitFx }
            val next = fxOptions[(idx + 1) % fxOptions.size]
            exitFx = next.first
            b.text = "💥 Efecto salida: ${next.second}"
            push()
        }
        val btnPsy = makeCyberDialogButton(if (psychedelic) "🌈 Psicodélico: ON" else "🌈 Psicodélico: OFF", "#F9C80E") { b ->
            psychedelic = !psychedelic
            b.text = if (psychedelic) "🌈 Psicodélico: ON" else "🌈 Psicodélico: OFF"
            push()
        }
        val btnFreq = makeCyberDialogButton(if (freqAnim) "🎵 Audio Reactivo (estirar/pulso): ON" else "🎵 Audio Reactivo (estirar/pulso): OFF", "#00E5FF") { b ->
            freqAnim = !freqAnim
            b.text = if (freqAnim) "🎵 Audio Reactivo (estirar/pulso): ON" else "🎵 Audio Reactivo (estirar/pulso): OFF"
            push()
        }

        box.addView(szLbl)
        box.addView(seek)
        box.addView(offLbl)
        box.addView(offSeek)
        box.addView(withTopMargin(btnFont, 8))
        box.addView(withTopMargin(btnClr, 6))
        box.addView(hexInput)
        box.addView(withTopMargin(btnPos, 6))
        box.addView(withTopMargin(btnGlow, 6))
        box.addView(withTopMargin(btnExitFx, 6))
        box.addView(withTopMargin(btnPsy, 6))
        box.addView(withTopMargin(btnFreq, 6))
        box.addView(withTopMargin(btnVerify, 8))
        box.addView(withTopMargin(btnOpenEditor, 6))
        box.addView(withTopMargin(btnResync, 6))
        box.addView(withTopMargin(btnPromptResync, 6))

        val optWrap = ScrollView(this).apply { addView(box) }
        val dlg = AlertDialog.Builder(this)
            .setTitle("🎤 Opciones de Karaoke (CarPlay)")
            .setView(optWrap)
            .setPositiveButton("Aplicar") { _, _ ->
                val rawHex = hexInput.text.toString().trim()
                if (rawHex.startsWith("#") && rawHex.length in 7..9) clr = rawHex
                push()
                Toast.makeText(this, "Estilo Karaoke actualizado", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cerrar", null)
            .create()
        dlgRef = dlg
        dlg.show()
    }

    private fun showKaraokeEditorDialog() {
        val service = svc()
        val title = service?.currentSongTitle.orEmpty()
        if (service == null || title.isBlank() || title.contains("Sin pista", true)) {
            Toast.makeText(this, "Reproduce una canción primero para editar su letra", Toast.LENGTH_SHORT).show()
            return
        }
        // Silenciar IA (Gemini) y Bot local mientras dure la edición
        service.setEditingLyrics(true)

        val prefs = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
        val tid = service.voiceDb.trackIdFor(title)
        val draftLrc = if (tid.isNotBlank()) prefs.getString("editor_draft_$tid", null)?.takeIf { it.isNotBlank() } else null
        val rawLrc = draftLrc ?: service.getActiveLyricsText().orEmpty()
        if (draftLrc != null) {
            Toast.makeText(this, "Borrador anterior restaurado", Toast.LENGTH_SHORT).show()
        }
        val parsed = LyricsFetcher.parseLrc(rawLrc).sortedBy { it.first }
        val estDur = service.currentDurMs.coerceAtLeast(
            (parsed.lastOrNull()?.first ?: 0) + 10_000
        ).coerceAtLeast(60_000)

        // Convertir líneas LRC + marcadores ♪ a bloques [startMs, endMs]
        val blocks = mutableListOf<KaraokeTimelineView.LyricBlock>()
        for (i in parsed.indices) {
            val (ms, txt) = parsed[i]
            if (LyricsFetcher.isInstrumentalMarker(txt)) continue
            val nextItem = parsed.getOrNull(i + 1)
            val endMs = if (nextItem != null) {
                nextItem.first.coerceAtLeast(ms + 400)
            } else {
                (ms + 4500).coerceAtMost(estDur)
            }
            blocks.add(KaraokeTimelineView.LyricBlock(ms, endMs, txt))
        }
        if (blocks.isEmpty()) {
            blocks.add(KaraokeTimelineView.LyricBlock(0, 4000.coerceAtMost(estDur), "Nueva línea"))
        }
        var selectedIdx = if (tid.isNotBlank()) prefs.getInt("editor_sel_$tid", 0).coerceIn(0, blocks.lastIndex) else 0
        val savedZoom = if (tid.isNotBlank()) prefs.getFloat("editor_zoom_$tid", -1f) else -1f
        val savedScroll = if (tid.isNotBlank()) prefs.getFloat("editor_scroll_$tid", -1f) else -1f

        fun fmtMs(ms: Int): String {
            val safe = ms.coerceAtLeast(0)
            val totSec = safe / 1000
            val cs = (safe % 1000) / 10
            return String.format(Locale.US, "%02d:%02d.%02d", totSec / 60, totSec % 60, cs)
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(4))
            setBackgroundColor(Color.parseColor(if (isDark) "#0B1117" else "#F4F7FA"))
        }
        val posHeader = TextView(this).apply {
            textSize = 12f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(Color.parseColor(if (isDark) "#00E5FF" else "#0D47A1"))
            setPadding(0, 0, 0, dp(2))
        }
        val selInfo = TextView(this).apply {
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor(if (isDark) "#B0BEC5" else "#37474F"))
            setPadding(0, 0, 0, dp(6))
        }

        val timeline = KaraokeTimelineView(this).apply {
            applyTheme(isDark, Color.parseColor("#00E5FF"), Color.parseColor("#9C1B57"))
            setBlocks(blocks, selectedIdx)
            setPlaybackState(service.currentPosMs, estDur)
            onSeekRequested = { targetMs ->
                service.carplayServer.sendCommand("SEEK:$targetMs")
            }
            if (savedZoom > 0f || savedScroll >= 0f) {
                post { restoreViewportState(savedZoom, savedScroll) }
            }
        }

        val blockEditInput = EditText(this).apply {
            hint = "Escribe aquí el texto del bloque seleccionado..."
            textSize = 13f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor(if (isDark) "#FFFFFF" else "#0B1A24"))
            setHintTextColor(Color.parseColor("#6E8799"))
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                cornerRadius = dp(8).toFloat()
                setColor(Color.parseColor(if (isDark) "#111D28" else "#E6F0F7"))
                setStroke(dp(1), Color.parseColor("#00E5FF"))
            }
        }
        var syncingInput = false
        blockEditInput.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                if (syncingInput) return
                val b = blocks.getOrNull(selectedIdx) ?: return
                b.text = s?.toString().orEmpty()
                timeline.invalidate()
                selInfo.text = "🔇 IA/Bot silenciados · Bloque #${selectedIdx + 1}: [${fmtMs(b.startMs)} → ${fmtMs(b.endMs)}]"
            }
        })

        fun refreshSelInfo(syncEditText: Boolean = true) {
            val b = blocks.getOrNull(selectedIdx)
            selInfo.text = if (b != null) {
                "🔇 IA/Bot silenciados · Bloque #${selectedIdx + 1}: [${fmtMs(b.startMs)} → ${fmtMs(b.endMs)}]"
            } else {
                "🔇 IA/Bot silenciados · Arrastra los bordes para estirar/reducir"
            }
            if (syncEditText && b != null && blockEditInput.text.toString() != b.text) {
                syncingInput = true
                blockEditInput.setText(b.text)
                blockEditInput.setSelection(b.text.length)
                syncingInput = false
            }
        }

        timeline.onBlockSelected = { idx ->
            selectedIdx = idx
            refreshSelInfo(syncEditText = true)
        }
        timeline.onBlockEditRequested = { idx ->
            selectedIdx = idx
            refreshSelInfo(syncEditText = true)
            blockEditInput.requestFocus()
            blockEditInput.setSelection(blockEditInput.text.length)
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
            imm?.showSoftInput(blockEditInput, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
        }
        timeline.onBlocksChanged = {
            refreshSelInfo(syncEditText = false)
        }

        fun addCtrlBtn(row: LinearLayout, label: String, accentHex: String, onClick: () -> Unit) {
            val b = makeCyberDialogButton(label, accentHex, compact = true) { onClick() }
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = dp(5) }
            row.addView(b, lp)
        }

        val ctrlRow1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, dp(4))
        }
        addCtrlBtn(ctrlRow1, "⏯ Play/Pausa", "#00E5FF") {
            service.carplayServer.sendCommand("TOGGLE")
        }
        addCtrlBtn(ctrlRow1, "◀ Inicio aquí", "#00FF9D") {
            val b = blocks.getOrNull(selectedIdx) ?: return@addCtrlBtn
            val pos = service.currentPosMs.coerceAtLeast(0)
            val minS = if (selectedIdx > 0) blocks[selectedIdx - 1].endMs else 0
            b.startMs = pos.coerceIn(minS, (b.endMs - 300).coerceAtLeast(minS))
            timeline.invalidate()
            refreshSelInfo(syncEditText = false)
        }
        addCtrlBtn(ctrlRow1, "Fin aquí ▶", "#9C1B57") {
            val b = blocks.getOrNull(selectedIdx) ?: return@addCtrlBtn
            val pos = service.currentPosMs.coerceAtLeast(b.startMs + 300)
            val maxE = if (selectedIdx < blocks.lastIndex) blocks[selectedIdx + 1].startMs else estDur
            b.endMs = pos.coerceIn(b.startMs + 300, maxE.coerceAtLeast(b.startMs + 300))
            if (selectedIdx < blocks.lastIndex) selectedIdx++
            timeline.setSelectedIndex(selectedIdx, ensureVisible = true)
            refreshSelInfo(syncEditText = true)
        }
        addCtrlBtn(ctrlRow1, "▶ Oír bloque", "#00FF9D") {
            val b = blocks.getOrNull(selectedIdx) ?: return@addCtrlBtn
            service.carplayServer.sendCommand("SEEK:${b.startMs}")
            timeline.scrollToMs(b.startMs, center = true)
        }

        val ctrlRow2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(6))
        }
        addCtrlBtn(ctrlRow2, "➕ Bloque", "#F9C80E") {
            val pos = service.currentPosMs.coerceAtLeast(0)
            val newBlk = KaraokeTimelineView.LyricBlock(pos, (pos + 3200).coerceAtMost(estDur), "Nueva línea")
            blocks.add(newBlk)
            blocks.sortBy { it.startMs }
            selectedIdx = blocks.indexOf(newBlk).coerceAtLeast(0)
            timeline.setBlocks(blocks, selectedIdx)
            timeline.scrollToMs(pos, center = true)
            refreshSelInfo(syncEditText = true)
            blockEditInput.requestFocus()
            blockEditInput.selectAll()
        }
        addCtrlBtn(ctrlRow2, "🗑 Borrar", "#FF2A6D") {
            if (blocks.size > 1 && selectedIdx in blocks.indices) {
                blocks.removeAt(selectedIdx)
                if (selectedIdx >= blocks.size) selectedIdx = (blocks.size - 1).coerceAtLeast(0)
                timeline.setBlocks(blocks, selectedIdx)
                refreshSelInfo(syncEditText = true)
            }
        }
        addCtrlBtn(ctrlRow2, "🔍+", "#00E5FF") { timeline.zoomIn() }
        addCtrlBtn(ctrlRow2, "🔍-", "#00E5FF") { timeline.zoomOut() }
        addCtrlBtn(ctrlRow2, "🎯 Aguja", "#00FF9D") {
            timeline.scrollToMs(service.currentPosMs, center = true)
        }

        var ripplePush = false
        lateinit var btnRipple: Button
        btnRipple = makeCyberDialogButton("⏩ Empujar siguientes: OFF", "#9C1B57", compact = true) { b ->
            ripplePush = !ripplePush
            timeline.setRipplePush(ripplePush)
            b.text = if (ripplePush) "⏩ Empujar siguientes: ON" else "⏩ Empujar siguientes: OFF"
            val accent = Color.parseColor(if (ripplePush) "#00FF9D" else "#9C1B57")
            (b.background as? android.graphics.drawable.GradientDrawable)?.setStroke(dp(1), accent)
        }
        val ctrlRow3 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(4))
            addView(btnRipple)
        }

        refreshSelInfo(syncEditText = true)

        root.addView(posHeader)
        root.addView(selInfo)
        root.addView(timeline)
        val inputLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) }
        root.addView(blockEditInput, inputLp)
        root.addView(ctrlRow1)
        root.addView(ctrlRow2)
        root.addView(ctrlRow3)

        var running = true
        val ticker = object : Runnable {
            override fun run() {
                if (!running) return
                val cur = service.currentPosMs
                val dur = service.currentDurMs.coerceAtLeast(estDur)
                posHeader.text = "🎵 ${title.take(26)}  ·  ⏱ ${fmtMs(cur)} / ${fmtMs(dur)}"
                timeline.setPlaybackState(cur, dur)
                mainHandler.postDelayed(this, 200L)
            }
        }
        mainHandler.post(ticker)

        val editorWrap = ScrollView(this).apply {
            isFillViewport = true
            addView(root)
        }

        fun buildLrcFromBlocks(): String {
            blocks.sortBy { it.startMs }
            val linesOut = mutableListOf<String>()
            for (i in blocks.indices) {
                val b = blocks[i]
                linesOut.add("[${fmtMs(b.startMs)}]${b.text}")
                val next = blocks.getOrNull(i + 1)
                if (next != null && next.startMs - b.endMs >= 350) {
                    linesOut.add("[${fmtMs(b.endMs)}]♪")
                } else if (next == null && b.endMs + 500 < estDur) {
                    linesOut.add("[${fmtMs(b.endMs)}]♪")
                }
            }
            return linesOut.joinToString("\n")
        }

        fun persistEditorState(saveDraft: Boolean) {
            if (tid.isBlank()) return
            val (z, sc) = timeline.getViewportState()
            val ed = prefs.edit()
                .putInt("editor_sel_$tid", selectedIdx)
                .putFloat("editor_zoom_$tid", z)
                .putFloat("editor_scroll_$tid", sc)
            if (saveDraft) {
                ed.putString("editor_draft_$tid", buildLrcFromBlocks())
            } else {
                ed.remove("editor_draft_$tid")
            }
            ed.apply()
        }

        var didExplicitlySave = false
        AlertDialog.Builder(this)
            .setTitle("🎛 Editor Timeline de Karaoke")
            .setView(editorWrap)
            .setPositiveButton("💾 Guardar + ✅ Verificada") { _, _ ->
                didExplicitlySave = true
                running = false
                mainHandler.removeCallbacks(ticker)
                service.setEditingLyrics(false)
                val lrcOut = buildLrcFromBlocks()
                persistEditorState(saveDraft = false)
                service.saveManualTrackLyrics(title, lrcOut, markVerified = true)
                Toast.makeText(this, "Letra guardada, verificada y enviada al CarPlay ✅", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cerrar (guardar borrador)") { _, _ ->
                running = false
                mainHandler.removeCallbacks(ticker)
                service.setEditingLyrics(false)
                persistEditorState(saveDraft = true)
            }
            .setOnDismissListener {
                running = false
                mainHandler.removeCallbacks(ticker)
                service.setEditingLyrics(false)
                if (!didExplicitlySave) {
                    persistEditorState(saveDraft = true)
                }
            }
            .show()
    }

    private fun showAvatarControlsDialog() {
        (avatarCtrlBar.parent as? android.view.ViewGroup)?.removeView(avatarCtrlBar)
        avatarCtrlBar.setBackgroundColor(Color.parseColor(if (isDark) "#0D0A1A" else "#F2EFFA"))
        avatarCtrlDialog = AlertDialog.Builder(this)
            .setTitle("🎭 Controles del Avatar ASCII")
            .setView(avatarCtrlBar)
            .setNegativeButton("Cerrar", null)
            .show()
    }

    private fun showConfigDialog() {
        (configPanel.parent as? android.view.ViewGroup)?.removeView(configPanel)
        configPanel.setBackgroundColor(Color.parseColor(if (isDark) "#0D0A1A" else "#F2EFFA"))
        val scroll = ScrollView(this).apply { addView(configPanel) }
        AlertDialog.Builder(this)
            .setTitle("⚙ Configuración OBD / Voz / Logs")
            .setView(scroll)
            .setNegativeButton("Cerrar", null)
            .show()
    }

    private fun applyMonospaceTree(view: View) {
        when (view) {
            is TextView -> view.typeface = Typeface.MONOSPACE
            is android.view.ViewGroup -> {
                for (i in 0 until view.childCount) applyMonospaceTree(view.getChildAt(i))
            }
        }
    }

    private fun typewriteTo(tv: TextView, full: String) {
        var i = 1
        val step = (full.length / 18).coerceAtLeast(1)
        val r = object : Runnable {
            override fun run() {
                if (i <= full.length) {
                    tv.text = full.substring(0, i) + if (i < full.length) "▌" else ""
                    i += step
                    mainHandler.postDelayed(this, 18L)
                } else {
                    tv.text = full
                }
            }
        }
        mainHandler.post(r)
    }

    private fun animateTerminalBoot() {
        val views = listOf(statusPill, tempCard, statsCard, invaderOverlay)
        views.forEachIndexed { idx, v ->
            v.alpha = 0f
            v.scaleY = 0.90f
            v.animate()
                .alpha(1f)
                .scaleY(1f)
                .setStartDelay(idx * 85L)
                .setDuration(240L)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }
        typewriteTo(titleText, "$ LILYXM7 // v$appVersion")
        typewriteTo(statusPill, "> init obd2_vitara --carplay=8790 [READY]")
        replayBorderTraces(durationMs = 1550L, stepDelayMs = 85L)
        mainHandler.removeCallbacks(periodicTraceRunnable)
        mainHandler.postDelayed(periodicTraceRunnable, 28_000L)
    }

    private fun replayBorderTraces(durationMs: Long, stepDelayMs: Long) {
        traceableBorders.forEachIndexed { idx, d ->
            d.playTrace(durationMs = durationMs, startDelayMs = idx * stepDelayMs)
        }
    }

    override fun onTelemetryChanged(tel: VitaraTelemetry) {
        statusPill.text = "● ${tel.statusText}"
        rpmText.text = "RPM\n${tel.rpm ?: "--"}"
        speedText.text = "VEL\n${tel.speedKmh ?: "--"} km/h"
        voltText.text = "BATERÍA\n${tel.batteryV ?: "--"} V"

        val c = tel.coolantC
        if (c == null) {
            tempText.text = "-- °C"
            zoneText.text = "SIN SEÑAL"
            animateTempColor(Color.parseColor("#8A82B0"))
        } else {
            if (lastTempValue != c) {
                lastTempValue = c
                tempText.text = "$c °C"
                tempText.animate().scaleX(1.03f).scaleY(1.03f).setDuration(90).withEndAction {
                    tempText.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
                }.start()
            }
            val (zone, hex) = when {
                c <= 59 -> "MOTOR FRÍO" to (if (isDark) "#2DE2E6" else "#0097A7")
                c <= 79 -> "CALENTANDO" to "#C98A00"
                c < fanAlertThreshold -> "ÓPTIMO" to (if (isDark) "#39E5B6" else "#0A9C6D")
                c < 105 -> "PRENDER VENTILADOR" to "#E01E63"
                else -> "PELIGRO SOBRECALENTAMIENTO" to "#FF2A6D"
            }
            zoneText.text = zone
            animateTempColor(Color.parseColor(hex))
        }
        if (::cyberHudView.isInitialized) {
            cyberHudView.setTelemetry(tel, fanAlertThreshold)
        }
    }

    private var carplayLinked = false
    private var carplayPlaying = false

    private fun syncVisualizerState() {
        if (::musicControlsGroup.isInitialized) {
            musicControlsGroup.visibility = if (carplayLinked) View.VISIBLE else View.GONE
        }
        if (!::musicVisualizer.isInitialized) return
        val active = carplayLinked && carplayPlaying
        musicVisualizer.setLinkedAndPlaying(carplayLinked, carplayPlaying)
        musicVisualizer.visibility = if (active) View.VISIBLE else View.GONE
    }

    override fun onCarplayPhaseChanged(phase: LinkPhase, label: String) {
        carplayStatusText.text = label
        carplayLinked = (phase == LinkPhase.CONNECTED)
        if (!carplayLinked) carplayPlaying = false
        syncVisualizerState()
    }

    override fun onCarplayTrackState(playing: Boolean, vol: Int, title: String) {
        nowPlayingText.text = if (playing) "▶ $title" else "⏸ $title"
        btnTogglePlay.text = if (playing) "⏸" else "▶"
        asciiBackdrop.setMusicState(playing, title)
        if (::invaderOverlay.isInitialized && invaderOverlay.visibility == View.VISIBLE) {
            val genre = svc()?.availableTracks?.firstOrNull { it.title.equals(title, ignoreCase = true) }?.genre
            invaderSkullView.setAllowedDances(svc()?.voiceDb?.allowedDanceClipsForGenre("${genre.orEmpty()} $title".trim()))
            invaderSkullView.setMusicDance(playing, genre)
        }
        carplayPlaying = playing
        syncVisualizerState()
        if (::volumeSeek.isInitialized && !isDraggingVolume) {
            suppressVolumeSeek = true
            volumeSeek.progress = vol.coerceIn(0, 100)
            volumeLabel.text = "VOL $vol%"
            suppressVolumeSeek = false
        }
    }

    override fun onCarplayPosition(posMs: Int, durMs: Int) {
        if (!::timelineSeek.isInitialized || userSeekingTimeline) return
        suppressTimelineSeek = true
        timelineSeek.max = durMs.coerceAtLeast(1)
        timelineSeek.progress = posMs.coerceIn(0, timelineSeek.max)
        timelineLabel.text = "${fmtMs(posMs)} / ${fmtMs(durMs)}"
        suppressTimelineSeek = false
    }

    override fun onCarplayCover(bmp: Bitmap?) {
        if (::asciiBackdrop.isInitialized && (svc()?.currentCoverGallery?.isEmpty() != false)) {
            asciiBackdrop.setAlbumCover(bmp)
        }
        if (::coverBgView.isInitialized) {
            coverBgView.alpha = 0f
        }
    }

    override fun onCarplayCoverGallery(bitmaps: List<Bitmap>) {
        if (::asciiBackdrop.isInitialized) {
            asciiBackdrop.setAlbumGallery(bitmaps)
        }
    }

    override fun onSongAnimationClips(clipNames: List<String>?, zoomMode: String?) {
        if (!::invaderSkullView.isInitialized) return
        if (clipNames.isNullOrEmpty()) {
            invaderSkullView.clearClipOverride("dance")
        } else {
            invaderSkullView.setClipOverride("dance", clipNames, zoomMode ?: "AUTO")
        }
    }

    override fun onWeatherModeChanged(isRain: Boolean, isNight: Boolean) {
        if (::asciiBackdrop.isInitialized) {
            asciiBackdrop.setWeatherMode(isRain, isNight)
        }
    }

    override fun onObdAuraChanged(rpm: Int?, speedKmh: Int?, coolantC: Int?) {
        if (!::invaderSkullView.isInitialized) return
        invaderSkullView.setObdAura(rpm, speedKmh, coolantC)
        if ((coolantC ?: 0) >= 87) {
            invaderSkullView.setClipOverride("idle", listOf("idle_angry01"), "AUTO")
        } else if ((coolantC ?: 0) in 1..81) {
            invaderSkullView.clearClipOverride("idle")
        }
    }

    override fun onMusicVisualFx(fxType: String, param: String, argInt: Int) {
        if (fxType == "CHARSET") {
            if (::invaderSkullView.isInitialized) invaderSkullView.setAsciiSymbolPreset(param)
            if (::asciiBackdrop.isInitialized) asciiBackdrop.setAsciiSymbolPreset(param)
            return
        }
        if (fxType == "EMOJI_FX") {
            val pat = param.substringBefore("|", "RAIN")
            val em = param.substringAfter("|", "PARTY")
            if (::emojiOverlay.isInitialized) {
                emojiOverlay.bringToFront()
                emojiOverlay.launch(pat, em)
            }
            return
        }
        if (!::invaderSkullView.isInitialized) return
        if (svc()?.isAvatarOnScanner == false) return
        when (fxType) {
            "CLONE" -> invaderSkullView.spawnClones(argInt)
            "SHAPE" -> triggerAsciiShape(param, throwOut = (argInt != 0), playMidi = false)
            "DBZ_AURA" -> invaderSkullView.setDragonBallAura(param == "1", argInt)
            "CLEAR" -> {
                invaderSkullView.setDragonBallAura(false)
                invaderSkullView.spawnClones(0)
            }
        }
    }

    override fun onSuddenSpeedChange(prevSpeed: Int, newSpeed: Int) {
        triggerRandomPhysicsUiChaos("Cambio velocidad $prevSpeed -> $newSpeed km/h")
    }

    override fun onOpenMicRequested() {
        if (isFinishing || isDestroyed || isListening) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            startVoiceRecognition()
        }
    }

    override fun onAvatarLocationChanged(onScanner: Boolean, reasonPhrase: String?) {
        if (!::invaderSkullView.isInitialized) return
        if (!onScanner) {
            if (invaderSkullView.visibility == View.VISIBLE) {
                if (!reasonPhrase.isNullOrBlank()) invaderSpeechText.text = "> $reasonPhrase"
                invaderSkullView.playDematerialize {
                    invaderSkullView.visibility = View.GONE
                    invaderSpeechText.visibility = View.GONE
                    if (::telemetryRow.isInitialized) telemetryRow.visibility = View.GONE
                    if (::cyberHudView.isInitialized) {
                        cyberHudView.alpha = 0f
                        cyberHudView.visibility = View.VISIBLE
                        cyberHudView.animate().alpha(1f).setDuration(260L).start()
                    }
                }
            } else {
                if (::telemetryRow.isInitialized) telemetryRow.visibility = View.GONE
                if (::cyberHudView.isInitialized) cyberHudView.visibility = View.VISIBLE
            }
        } else {
            val wasHidden = invaderSkullView.visibility != View.VISIBLE ||
                (invaderOverlay.visibility != View.VISIBLE)
            if (::cyberHudView.isInitialized) {
                cyberHudView.animate().cancel()
                cyberHudView.visibility = View.GONE
            }
            if (::telemetryRow.isInitialized) telemetryRow.visibility = View.VISIBLE
            invaderOverlay.visibility = View.VISIBLE
            invaderOverlay.alpha = 1f
            invaderOverlay.scaleX = 1f
            invaderOverlay.scaleY = 1f
            invaderSkullView.visibility = View.VISIBLE
            invaderSkullView.alpha = 1f
            invaderSkullView.setAnimationRunning(true)
            invaderSpeechText.visibility = View.VISIBLE
            if (!reasonPhrase.isNullOrBlank()) invaderSpeechText.text = "> $reasonPhrase"
            if (wasHidden) {
                invaderSkullView.replayMaterialize()
            }
        }
    }

    private fun applyCoverTint() {
        if (::coverBgView.isInitialized) coverBgView.alpha = 0f
    }

    private fun fmtMs(ms: Int): String {
        val totalSec = (ms / 1000).coerceAtLeast(0)
        return String.format(Locale.US, "%02d:%02d", totalSec / 60, totalSec % 60)
    }

    override fun onVoicesLoaded(voices: List<Voice>, selectedIdx: Int) {
        spanishVoices = voices
        currentVoiceIdx = selectedIdx
        populateVoiceSpinner()
    }

    override fun onLogsChanged(logsText: String) {
        logText.text = logsText
    }

    override fun onCarplayFft(bands: IntArray) {
        if (::musicVisualizer.isInitialized && carplayLinked && carplayPlaying) {
            musicVisualizer.setFrequencies(bands)
        }
        if (::invaderSkullView.isInitialized && carplayLinked && carplayPlaying && bands.isNotEmpty()) {
            val avgEnergy = (bands.average().toFloat() / 99f).coerceIn(0f, 1f)
            invaderSkullView.updateAudioEnergy(avgEnergy)
            val prefs = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
            val freqUiOn = prefs.getBoolean("freq_ui_colors_enabled", true)
            val uiCooldownSec = prefs.getInt("ui_flash_cooldown_sec", 3).coerceIn(1, 120)
            val nowMs = android.os.SystemClock.elapsedRealtime()
            val bass = bands.take(4).average()
            if (freqUiOn && (avgEnergy >= 0.14f || bass >= 16.0) && nowMs >= lastFreqUiColorMs) {
                val dur = kotlin.random.Random.nextLong(650L, 1_450L)
                lastFreqUiColorMs = nowMs + dur + (uiCooldownSec * 1000L)
                val midW = bands.drop(4).take(6).average() * 1.40
                val trebleW = bands.drop(10).average() * 1.75
                val pool = listOf("#FF2A6D", "#2DE2E6", "#FFD166", "#C77DFF", "#39E5B6", "#FF6B35")
                val candidate = when {
                    trebleW > bass && trebleW > midW -> "#2DE2E6"
                    midW > bass && midW > trebleW -> "#FFD166"
                    avgEnergy >= 0.32f -> "#C77DFF"
                    else -> "#FF2A6D"
                }
                val hex = if (candidate == lastUiFlashHex) pool.filter { it != lastUiFlashHex }.random() else candidate
                lastUiFlashHex = hex
                applyTemporaryUiColorShift(hex, dur, syncCarplay = true)
            }
        }
    }

    override fun onSpeechStateChanged(speaking: Boolean) {
        if (::invaderSkullView.isInitialized && !previewTalking) {
            invaderSkullView.setTalking(speaking)
        }
    }

    override fun onMischiefTriggered(action: MischiefAction) {
        when (action.effect) {
            MischiefEffect.INVADE_SCANNER -> {
                val service = svc()
                val title = service?.currentSongTitle.orEmpty()
                val genre = service?.availableTracks?.firstOrNull { it.title.equals(title, ignoreCase = true) }?.genre
                invaderSpeechText.text = "> ${action.speech}"
                invaderSpeechText.visibility = View.VISIBLE
                invaderOverlay.visibility = View.VISIBLE
                invaderOverlay.alpha = 1f
                invaderOverlay.scaleX = 1f
                invaderOverlay.scaleY = 1f
                invaderSkullView.visibility = View.VISIBLE
                invaderSkullView.replayMaterialize()
                invaderSkullView.setMusicDance(service?.isSongPlaying == true || true, genre)
            }
            MischiefEffect.GRAVITY_DROP -> {
                MidiFeedback.playBounceBoing()
                triggerPhoneVibratePattern(longArrayOf(0L, 90L, 40L, 140L))
                val cards = listOf(tempCard, statsCard, carplayCard, sliderCard)
                val bounce = android.view.animation.BounceInterpolator()
                cards.forEachIndexed { idx, v ->
                    val dropY = dp(210 + idx * 55).toFloat()
                    val rot = if (idx % 2 == 0) 18f else -18f
                    v.animate().translationY(dropY).rotation(rot).setInterpolator(bounce).setDuration(720L).start()
                }
                mainHandler.postDelayed({
                    cards.forEach { v ->
                        v.animate().translationY(0f).rotation(0f).setInterpolator(android.view.animation.OvershootInterpolator(1.6f)).setDuration(680L).start()
                    }
                }, 4_500L)
            }
            MischiefEffect.VANISH_WIDGET -> {
                MidiFeedback.playGlitchZap()
                val target = if (statsCard.alpha > 0.5f) statsCard else carplayCard
                target.animate().alpha(0f).scaleX(0.8f).scaleY(0.8f).setDuration(320L).start()
                mainHandler.postDelayed({
                    target.animate().alpha(1f).scaleX(1f).scaleY(1f).setInterpolator(android.view.animation.OvershootInterpolator(1.8f)).setDuration(480L).start()
                }, 5_200L)
            }
            MischiefEffect.GLITCH_SHAKE -> {
                MidiFeedback.playGlitchZap()
                triggerPhoneVibratePattern(longArrayOf(0L, 70L, 35L, 90L, 35L, 120L))
                val offsets = floatArrayOf(-52f, 48f, -38f, 34f, -24f, 18f, -10f, 0f)
                offsets.forEachIndexed { idx, x ->
                    mainHandler.postDelayed({
                        rootLayout.animate()
                            .translationX(x)
                            .translationY(if (idx % 2 == 0) -14f else 14f)
                            .rotation(if (x == 0f) 0f else (x / 12f))
                            .setDuration(70L).start()
                    }, idx * 75L)
                }
                mainHandler.postDelayed({ rootLayout.translationY = 0f; rootLayout.rotation = 0f }, 680L)
            }
            MischiefEffect.BARREL_ROLL -> {
                MidiFeedback.playVortexSpin()
                triggerPhoneVibratePattern(longArrayOf(0L, 160L))
                carplayCard.animate().rotation(720f).scaleX(1.12f).scaleY(1.12f)
                    .setInterpolator(android.view.animation.OvershootInterpolator(1.4f))
                    .setDuration(920L).withEndAction {
                        carplayCard.rotation = 0f
                        carplayCard.animate().scaleX(1f).scaleY(1f).setDuration(220L).start()
                    }.start()
            }
            MischiefEffect.THEME_FLASH -> {
                val orig = isDark
                setAppTheme(!orig, announce = false)
                mainHandler.postDelayed({
                    setAppTheme(orig, announce = false)
                }, 3_000L)
            }
            MischiefEffect.MATRIX_SURGE -> {
                val origAlpha = asciiBackdrop.alpha
                asciiBackdrop.animate().alpha(0.95f).setDuration(400L).start()
                mainHandler.postDelayed({
                    asciiBackdrop.animate().alpha(origAlpha).setDuration(600L).start()
                }, 4_200L)
            }
            MischiefEffect.NONE, MischiefEffect.PAUSE_PRANK, MischiefEffect.DUCK_PRANK -> {
                Toast.makeText(this, "🤖 ${action.title}", Toast.LENGTH_SHORT).show()
            }
            MischiefEffect.CARPLAY_GLITCH, MischiefEffect.CARPLAY_PULSE, MischiefEffect.CARPLAY_COLOR_FLASH,
            MischiefEffect.CARPLAY_ROLL, MischiefEffect.CARPLAY_GRAVITY, MischiefEffect.CARPLAY_TINY,
            MischiefEffect.CARPLAY_UPSIDE_DOWN, MischiefEffect.CARPLAY_MIRROR, MischiefEffect.CARPLAY_BOUNCE,
            MischiefEffect.CARPLAY_GHOST, MischiefEffect.CARPLAY_TILT, MischiefEffect.CARPLAY_SPIN_AVATAR,
            MischiefEffect.CARPLAY_UI_EXPLODE, MischiefEffect.CARPLAY_BUTTONS_DROP,
            MischiefEffect.CARPLAY_SWAP_PANELS, MischiefEffect.CARPLAY_VORTEX -> {
                val linked = svc()?.carplayServer?.isConnected == true
                val msg = if (linked) "🎛 CarPlay: ${action.title}" else "⚠️ CarPlay no está enlazado (${action.title})"
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            }
            MischiefEffect.VIBRATE_PHONE -> {
                triggerPhoneVibratePattern()
                Toast.makeText(this, "📳 ${action.title}", Toast.LENGTH_SHORT).show()
            }
            MischiefEffect.TINY_ICONS -> {
                val btns = listOf(btnAvatarCtrl, btnConfig, btnGeminiKey, btnDb, btnLab, btnTheme, btnMute)
                btns.forEach { it.animate().scaleX(0.55f).scaleY(0.55f).setDuration(300L).start() }
                mainHandler.postDelayed({
                    btns.forEach { it.animate().scaleX(1f).scaleY(1f).setDuration(400L).start() }
                }, 4_800L)
            }
            MischiefEffect.TINY_TEXT -> {
                listOf(tempCard, statsCard).forEach {
                    it.animate().scaleX(0.76f).scaleY(0.76f).setDuration(350L).start()
                }
                mainHandler.postDelayed({
                    listOf(tempCard, statsCard).forEach { it.animate().scaleX(1f).scaleY(1f).setDuration(400L).start() }
                }, 4_800L)
            }
            MischiefEffect.GIANT_TEXT -> {
                tempText.animate().scaleX(1.38f).scaleY(1.38f).setDuration(300L).start()
                mainHandler.postDelayed({
                    tempText.animate().scaleX(1f).scaleY(1f).setDuration(400L).start()
                }, 4_200L)
            }
            MischiefEffect.UPSIDE_DOWN_UI -> {
                val cards = listOf(tempCard, statsCard, carplayCard)
                cards.forEach { it.animate().rotation(180f).setDuration(550L).start() }
                mainHandler.postDelayed({
                    cards.forEach { it.animate().rotation(0f).setDuration(550L).start() }
                }, 4_500L)
            }
            MischiefEffect.TILT_DRUNK -> {
                val angles = floatArrayOf(-10f, 10f, -8f, 8f, -5f, 0f)
                angles.forEachIndexed { i, deg ->
                    mainHandler.postDelayed({
                        rootLayout.animate().rotation(deg).setDuration(520L).start()
                    }, i * 550L)
                }
            }
            MischiefEffect.RGB_STROBE -> {
                val colors = listOf("#FF2A6D", "#00F0FF", "#39FF14", "#FFB000", "#B537F2")
                colors.forEachIndexed { idx, hex ->
                    mainHandler.postDelayed({
                        statusPill.setTextColor(Color.parseColor(hex))
                        tempCard.alpha = if (idx % 2 == 0) 0.78f else 1f
                    }, idx * 550L)
                }
                mainHandler.postDelayed({
                    tempCard.alpha = 1f
                    applyTheme()
                }, 3_100L)
            }
            MischiefEffect.HEARTBEAT_UI -> {
                val beats = listOf(1.06f, 0.96f, 1.08f, 1f, 1.06f, 1f)
                beats.forEachIndexed { i, sc ->
                    mainHandler.postDelayed({
                        rootLayout.animate().scaleX(sc).scaleY(sc).setDuration(190L).start()
                    }, i * 220L)
                }
            }
            MischiefEffect.BUTTON_WAVE -> {
                val btns = listOf(btnAvatarCtrl, btnConfig, btnGeminiKey, btnDb, btnLab, btnTheme, btnMute)
                btns.forEachIndexed { idx, b ->
                    mainHandler.postDelayed({
                        b.animate().translationY(-dp(12).toFloat()).setDuration(180L).withEndAction {
                            b.animate().translationY(0f).setDuration(220L).start()
                        }.start()
                    }, idx * 90L)
                }
            }
            MischiefEffect.SWAP_CARDS -> {
                val dy = dp(82).toFloat()
                tempCard.animate().translationY(dy).setDuration(420L).start()
                statsCard.animate().translationY(-dy).setDuration(420L).start()
                mainHandler.postDelayed({
                    tempCard.animate().translationY(0f).setDuration(450L).start()
                    statsCard.animate().translationY(0f).setDuration(450L).start()
                }, 4_500L)
            }
            MischiefEffect.SLIDE_LEFT_PEEK -> {
                val dx = -dp(75).toFloat()
                listOf(tempCard, statsCard, carplayCard).forEach {
                    it.animate().translationX(dx).setDuration(380L).start()
                }
                mainHandler.postDelayed({
                    listOf(tempCard, statsCard, carplayCard).forEach { it.animate().translationX(0f).setDuration(420L).start() }
                }, 4_000L)
            }
            MischiefEffect.SLIDE_RIGHT_PEEK -> {
                val dx = dp(75).toFloat()
                listOf(tempCard, statsCard, carplayCard).forEach {
                    it.animate().translationX(dx).setDuration(380L).start()
                }
                mainHandler.postDelayed({
                    listOf(tempCard, statsCard, carplayCard).forEach { it.animate().translationX(0f).setDuration(420L).start() }
                }, 4_000L)
            }
            MischiefEffect.GHOST_BLINK -> {
                val alphas = floatArrayOf(0.25f, 1f, 0.25f, 1f, 0.3f, 1f)
                alphas.forEachIndexed { idx, a ->
                    mainHandler.postDelayed({
                        tempCard.animate().alpha(a).setDuration(260L).start()
                        statsCard.animate().alpha(a).setDuration(260L).start()
                    }, idx * 320L)
                }
            }
            MischiefEffect.FAKE_OVERHEAT -> {
                val prev = tempText.text
                tempText.text = "999 °C 🔥"
                mainHandler.postDelayed({ tempText.text = prev }, 4_000L)
            }
            MischiefEffect.FAKE_WARP_SPEED -> {
                val prevSpd = speedText.text
                val prevRpm = rpmText.text
                speedText.text = "888 km/h"
                rpmText.text = "9999"
                mainHandler.postDelayed({
                    speedText.text = prevSpd
                    rpmText.text = prevRpm
                }, 4_000L)
            }
            MischiefEffect.FAKE_BATTERY_LOW -> {
                val prevBat = voltText.text
                voltText.text = "0.1 V ⚡"
                mainHandler.postDelayed({ voltText.text = prevBat }, 4_000L)
            }
            MischiefEffect.FAKE_HACK_STATUS -> {
                val prev = statusPill.text
                statusPill.text = "> root@alice: HACKING_VITARA_ECU... [99%]"
                mainHandler.postDelayed({ statusPill.text = prev }, 4_800L)
            }
            MischiefEffect.TERMINAL_FLOOD -> {
                if (::fallingDialogueView.isInitialized) {
                    fallingDialogueView.setDarkMode(isDark)
                    fallingDialogueView.showDialogue(
                        "alice_hack",
                        "sudo rm -rf /aburrido --force\nInyectando turbo imaginario +500HP...\nListo, ya puedes acelerar!"
                    )
                }
            }
            MischiefEffect.MORSE_VIBRATE -> {
                triggerPhoneVibratePattern(longArrayOf(0L, 90L, 70L, 90L, 70L, 90L, 160L, 260L, 90L, 260L, 90L, 260L, 160L, 90L, 70L, 90L, 70L, 90L))
            }
            MischiefEffect.TRIPLE_BUZZ -> {
                triggerPhoneVibratePattern(longArrayOf(0L, 110L, 120L, 110L, 120L, 110L))
                btnLab.animate().scaleX(1.25f).scaleY(1.25f).setDuration(220L).withEndAction {
                    btnLab.animate().scaleX(1f).scaleY(1f).setDuration(250L).start()
                }.start()
            }
            MischiefEffect.AVATAR_SPIN -> {
                invaderSkullView.animate().rotation(720f).setDuration(1100L).withEndAction {
                    invaderSkullView.rotation = 0f
                }.start()
            }
            MischiefEffect.AVATAR_TINY -> {
                invaderSkullView.animate().scaleX(0.38f).scaleY(0.38f).setDuration(350L).start()
                mainHandler.postDelayed({
                    invaderSkullView.animate().scaleX(1f).scaleY(1f).setDuration(400L).start()
                }, 4_500L)
            }
            MischiefEffect.AVATAR_GIANT -> {
                invaderSkullView.animate().scaleX(1.55f).scaleY(1.55f).setDuration(350L).start()
                mainHandler.postDelayed({
                    invaderSkullView.animate().scaleX(1f).scaleY(1f).setDuration(400L).start()
                }, 4_200L)
            }
            MischiefEffect.AVATAR_MIRROR -> {
                invaderSkullView.animate().scaleX(-1f).setDuration(300L).start()
                mainHandler.postDelayed({
                    invaderSkullView.animate().scaleX(1f).setDuration(300L).start()
                }, 4_800L)
            }
            MischiefEffect.AVATAR_BOUNCE -> {
                val ys = floatArrayOf(-38f, 16f, -28f, 10f, -16f, 0f)
                ys.forEachIndexed { idx, y ->
                    mainHandler.postDelayed({
                        invaderSkullView.animate().translationY(dp(y.toInt()).toFloat()).setDuration(190L).start()
                    }, idx * 210L)
                }
            }
            MischiefEffect.MIC_RUNAWAY -> {
                val xs = floatArrayOf(-55f, 55f, -45f, 45f, 0f)
                xs.forEachIndexed { idx, x ->
                    mainHandler.postDelayed({
                        btnMic.animate().translationX(dp(x.toInt()).toFloat()).setDuration(240L).start()
                    }, idx * 280L)
                }
            }
            MischiefEffect.PIXEL_SQUASH -> {
                rootLayout.animate().scaleX(1.12f).scaleY(0.58f).setDuration(320L).start()
                mainHandler.postDelayed({
                    rootLayout.animate().scaleX(1f).scaleY(1f).setDuration(400L).start()
                }, 3_800L)
            }
            MischiefEffect.CARPLAY_CARD_HIDE -> {
                carplayCard.animate().alpha(0.08f).setDuration(320L).start()
                mainHandler.postDelayed({
                    carplayCard.animate().alpha(1f).setDuration(420L).start()
                }, 3_800L)
            }
            MischiefEffect.UI_EXPLODE -> {
                MidiFeedback.playExplosion(0.75f)
                val targets = listOf(tempCard, statsCard, carplayCard, sliderCard, btnMic, btnPromptMode, btnAvatarCtrl, btnConfig, btnGeminiKey, btnDb, btnLab, btnTheme, btnMute)
                val rng = kotlin.random.Random
                val over = android.view.animation.OvershootInterpolator(2.0f)
                targets.forEach { v ->
                    val dx = dp(rng.nextInt(-210, 211)).toFloat()
                    val dy = dp(rng.nextInt(-260, 261)).toFloat()
                    val rot = rng.nextInt(-320, 321).toFloat()
                    v.animate().translationX(dx).translationY(dy).rotation(rot).scaleX(0.62f).scaleY(0.62f)
                        .setInterpolator(over).setDuration(460L).start()
                }
                triggerPhoneVibratePattern(longArrayOf(0L, 180L, 50L, 280L, 40L, 140L))
                mainHandler.postDelayed({
                    targets.forEach { v ->
                        v.animate().translationX(0f).translationY(0f).rotation(0f).scaleX(1f).scaleY(1f)
                            .setInterpolator(android.view.animation.OvershootInterpolator(1.4f)).setDuration(600L).start()
                    }
                }, 3_800L)
            }
            MischiefEffect.BUTTONS_FALL_OUT -> {
                MidiFeedback.playUiChaos()
                triggerPhoneVibratePattern(longArrayOf(0L, 80L, 45L, 120L, 45L, 160L))
                val btns = listOf(btnAvatarCtrl, btnConfig, btnGeminiKey, btnDb, btnLab, btnTheme, btnMute, btnPrev, btnTogglePlay, btnNext, btnTracks, btnFact, btnPromptMode, btnMic)
                val rng = kotlin.random.Random
                val bounce = android.view.animation.BounceInterpolator()
                btns.forEachIndexed { i, b ->
                    val dy = dp(rng.nextInt(220, 420)).toFloat()
                    val rot = rng.nextInt(-75, 76).toFloat()
                    b.animate().translationY(dy).rotation(rot).setInterpolator(bounce)
                        .setStartDelay(i * 22L).setDuration(580L).start()
                }
                mainHandler.postDelayed({
                    btns.forEach { b ->
                        b.animate().translationY(0f).rotation(0f).setInterpolator(android.view.animation.OvershootInterpolator(1.5f))
                            .setStartDelay(0L).setDuration(540L).start()
                    }
                }, 4_200L)
            }
            MischiefEffect.SCRAMBLE_LAYOUT -> {
                MidiFeedback.playUiChaos()
                triggerPhoneVibratePattern(longArrayOf(0L, 110L, 60L, 140L))
                val over = android.view.animation.OvershootInterpolator(1.7f)
                tempCard.animate().translationX(dp(140).toFloat()).translationY(dp(210).toFloat()).rotation(12f).setInterpolator(over).setDuration(460L).start()
                statsCard.animate().translationX(-dp(140).toFloat()).translationY(dp(190).toFloat()).rotation(-12f).setInterpolator(over).setDuration(460L).start()
                carplayCard.animate().translationY(-dp(200).toFloat()).rotation(8f).setInterpolator(over).setDuration(460L).start()
                btnMic.animate().translationY(-dp(230).toFloat()).scaleX(1.18f).scaleY(1.18f).setInterpolator(over).setDuration(460L).start()
                mainHandler.postDelayed({ restoreUiControls() }, 4_500L)
            }
            MischiefEffect.EARTHQUAKE_CHAOS -> {
                MidiFeedback.playExplosion(0.65f)
                triggerPhoneVibratePattern(longArrayOf(0L, 180L, 40L, 220L, 40L, 180L, 40L, 280L))
                val targets = listOf(tempCard, statsCard, carplayCard, btnMic, rootLayout)
                val rng = kotlin.random.Random
                for (step in 0..9) {
                    mainHandler.postDelayed({
                        targets.forEach { v ->
                            v.animate()
                                .translationX(dp(rng.nextInt(-38, 39)).toFloat())
                                .translationY(dp(rng.nextInt(-28, 29)).toFloat())
                                .rotation(rng.nextInt(-14, 15).toFloat())
                                .setDuration(75L).start()
                        }
                    }, step * 85L)
                }
                mainHandler.postDelayed({ restoreUiControls() }, 1_050L)
            }
            MischiefEffect.SPIRAL_VORTEX -> {
                MidiFeedback.playVortexSpin()
                triggerPhoneVibratePattern(longArrayOf(0L, 240L, 70L, 180L))
                val cards = listOf(tempCard, statsCard, carplayCard, btnMic)
                cards.forEach { v ->
                    v.animate().rotation(1080f).scaleX(0.12f).scaleY(0.12f).alpha(0.22f).setDuration(820L).start()
                }
                mainHandler.postDelayed({
                    cards.forEach { v ->
                        v.animate().rotation(0f).scaleX(1f).scaleY(1f).alpha(1f)
                            .setInterpolator(android.view.animation.OvershootInterpolator(1.6f)).setDuration(620L).start()
                    }
                }, 2_200L)
            }
        }
    }

    private fun currentVibIntensity(): Int =
        getSharedPreferences("lilyxm7", Context.MODE_PRIVATE).getInt("vib_intensity", 85).coerceIn(10, 100)

    private fun currentVibDurationScale(): Int =
        getSharedPreferences("lilyxm7", Context.MODE_PRIVATE).getInt("vib_duration_scale", 120).coerceIn(50, 250)

    private fun triggerPhoneVibratePattern(
        pattern: LongArray = longArrayOf(0L, 180L, 80L, 260L, 80L, 180L, 110L, 340L),
        intensityPct: Int = currentVibIntensity(),
        durationScalePct: Int = currentVibDurationScale()
    ) {
        val scale = durationScalePct.coerceIn(50, 250) / 100f
        val scaled = LongArray(pattern.size) { idx ->
            if (idx == 0 && pattern[0] == 0L) 0L else (pattern[idx] * scale).toLong().coerceAtLeast(15L)
        }
        val amp = ((intensityPct.coerceIn(10, 100) / 100f) * 255f).toInt().coerceIn(1, 255)
        val amplitudes = IntArray(scaled.size) { idx -> if (idx % 2 == 0) 0 else amp }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as android.os.VibratorManager
                vm.defaultVibrator.vibrate(android.os.VibrationEffect.createWaveform(scaled, amplitudes, -1))
            } else {
                @Suppress("DEPRECATION")
                val v = getSystemService(Context.VIBRATOR_SERVICE) as android.os.Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    v.vibrate(android.os.VibrationEffect.createWaveform(scaled, amplitudes, -1))
                } else {
                    @Suppress("DEPRECATION")
                    v.vibrate(scaled, -1)
                }
            }
        }
    }

    private val voiceTimeoutRunnable = Runnable {
        if (isListening) {
            isListening = false
            svc()?.setUserListening(false)
            btnMic.text = "🎙 HABLAR"
            runCatching {
                speechRecognizer?.cancel()
                speechRecognizer?.destroy()
            }
            speechRecognizer = null
            MidiFeedback.playMicCancel()
            svc()?.carplayServer?.let { if (it.isConnected) it.sendCommand("DUCK:0") }
        }
    }

    private fun hasInternetConnection(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager ?: return false
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private fun showTextCommandPopup(subtitle: String = "Escribe tu comando o mensaje para Alice:") {
        val bgHex = if (isDark) "#0B0914" else "#F6F3FF"
        val barHex = if (isDark) "#17132B" else "#E9E3FF"
        val borderHex = if (isDark) "#39E5B6" else "#0A9C6D"
        val textHex = if (isDark) "#E9E4FF" else "#19142C"
        val accentHex = if (isDark) "#FF2A6D" else "#D91B5C"
        val hintHex = if (isDark) "#8F87B3" else "#6E6591"

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor(bgHex))
                setStroke(dp(2), Color.parseColor(borderHex))
                cornerRadius = dp(10).toFloat()
            }
        }
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor(barHex))
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        topBar.addView(TextView(this).apply {
            text = "● ● ●  "
            textSize = 11f
            setTextColor(Color.parseColor(accentHex))
        })
        topBar.addView(TextView(this).apply {
            text = "lily@vitara:~$ comando escrito"
            textSize = 12f
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(Color.parseColor(borderHex))
        })
        box.addView(topBar)

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        body.addView(TextView(this).apply {
            text = subtitle
            textSize = 12.5f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor(textHex))
            setPadding(0, 0, 0, dp(8))
        })
        val input = EditText(this).apply {
            hint = "Ej: pon rola, qué temperatura trae, baja volumen..."
            setHintTextColor(Color.parseColor(hintHex))
            setTextColor(Color.parseColor(textHex))
            textSize = 14f
            typeface = Typeface.MONOSPACE
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEND
            setSingleLine(true)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.parseColor(barHex))
                setStroke(dp(1), Color.parseColor(borderHex))
                cornerRadius = dp(6).toFloat()
            }
        }
        body.addView(input)
        box.addView(body)

        val dlg = AlertDialog.Builder(this)
            .setView(box)
            .setPositiveButton("ENVIAR") { _, _ ->
                val typed = input.text.toString().trim()
                if (typed.isNotEmpty()) {
                    svc()?.markUserSpoke()
                    MidiFeedback.playMicOk()
                    showVoicePopup("Escribiste:", "“$typed”", confirmTrack = null)
                    handleVoiceCommand(typed)
                }
            }
            .setNegativeButton("CANCELAR") { _, _ ->
                MidiFeedback.playMicCancel()
            }
            .create()

        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEND) {
                val typed = input.text.toString().trim()
                dlg.dismiss()
                if (typed.isNotEmpty()) {
                    svc()?.markUserSpoke()
                    MidiFeedback.playMicOk()
                    showVoicePopup("Escribiste:", "“$typed”", confirmTrack = null)
                    handleVoiceCommand(typed)
                }
                true
            } else {
                false
            }
        }

        dlg.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        dlg.show()
        input.requestFocus()
    }

    private fun onHablarClicked() {
        if (!hasInternetConnection() || !SpeechRecognizer.isRecognitionAvailable(this)) {
            svc()?.stopSpeaking()
            MidiFeedback.playMicStart()
            showTextCommandPopup("Sin internet — escribe tu comando o mensaje para Alice:")
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            requestMicPerm.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        if (isListening) {
            mainHandler.removeCallbacks(voiceTimeoutRunnable)
            isListening = false
            svc()?.setUserListening(false)
            btnMic.text = "🎙 HABLAR"
            runCatching {
                speechRecognizer?.cancel()
                speechRecognizer?.destroy()
            }
            speechRecognizer = null
            MidiFeedback.playMicCancel()
            svc()?.carplayServer?.let { if (it.isConnected) it.sendCommand("DUCK:0") }
            return
        }
        svc()?.stopSpeaking()
        MidiFeedback.playMicStart()
        startVoiceRecognition()
    }

    private fun startVoiceRecognition(preferOffline: Boolean = false) {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Toast.makeText(this, "Reconocimiento de voz no disponible en este dispositivo", Toast.LENGTH_SHORT).show()
            return
        }
        mainHandler.removeCallbacks(voiceTimeoutRunnable)
        isListening = true
        svc()?.setUserListening(true)
        btnMic.text = if (preferOffline) "🎙 OFFLINE..." else "🎙 INICIANDO..."
        runCatching {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        }
        speechRecognizer = null

        mainHandler.postDelayed({
            if (!isListening) return@postDelayed
            val sr = SpeechRecognizer.createSpeechRecognizer(this)
            speechRecognizer = sr
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    isListening = true
                    btnMic.text = if (preferOffline) "🎙 OFFLINE..." else "🎙 ESCUCHANDO..."
                    svc()?.carplayServer?.let { if (it.isConnected) it.sendCommand("DUCK:1") }
                }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { btnMic.text = "🎙 PROCESANDO..." }
                override fun onError(error: Int) {
                    mainHandler.removeCallbacks(voiceTimeoutRunnable)
                    isListening = false
                    svc()?.setUserListening(false)
                    btnMic.text = "🎙 HABLAR"
                    runCatching { sr.destroy() }
                    if (speechRecognizer === sr) speechRecognizer = null
                    val errLabel = when (error) {
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Timeout de red"
                        SpeechRecognizer.ERROR_NETWORK -> "Sin internet / error de red"
                        SpeechRecognizer.ERROR_AUDIO -> "Error de micrófono"
                        SpeechRecognizer.ERROR_SERVER -> "Error servidor Google"
                        SpeechRecognizer.ERROR_CLIENT -> "Cliente cancelado"
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No hablaste a tiempo"
                        SpeechRecognizer.ERROR_NO_MATCH -> "No se entendió"
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Reconocedor ocupado"
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Falta permiso de micrófono"
                        else -> "Error voz #$error"
                    }
                    svc()?.logEvent("Voz ERROR ($error): $errLabel [offline=$preferOffline]")
                    val isNetErr = error == SpeechRecognizer.ERROR_NETWORK ||
                        error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT ||
                        error == SpeechRecognizer.ERROR_SERVER
                    MidiFeedback.playMicCancel()
                    svc()?.carplayServer?.let { if (it.isConnected) it.sendCommand("DUCK:0") }
                    if (isNetErr) {
                        showTextCommandPopup("Sin internet para voz ($errLabel) — escríbelo aquí:")
                        return
                    }
                    if (error != SpeechRecognizer.ERROR_CLIENT) {
                        Toast.makeText(this@MainActivity, "🎙 $errLabel", Toast.LENGTH_SHORT).show()
                    }
                }
                override fun onResults(results: Bundle?) {
                    mainHandler.removeCallbacks(voiceTimeoutRunnable)
                    isListening = false
                    svc()?.setUserListening(false)
                    btnMic.text = "🎙 HABLAR"
                    runCatching { sr.destroy() }
                    if (speechRecognizer === sr) speechRecognizer = null
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    if (!text.isNullOrBlank()) {
                        svc()?.markUserSpoke()
                        MidiFeedback.playMicOk()
                        showVoicePopup("Escuché:", "“$text”", confirmTrack = null)
                        handleVoiceCommand(text)
                    } else {
                        MidiFeedback.playMicCancel()
                        svc()?.carplayServer?.let { if (it.isConnected) it.sendCommand("DUCK:0") }
                    }
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-MX")
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra("android.speech.extra.PROFANITY_FILTER", false)
                putExtra("android.speech.extra.MASK_OFFENSIVE_WORDS", false)
                if (preferOffline) {
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                }
            }
            runCatching { sr.startListening(intent) }.onFailure {
                isListening = false
                btnMic.text = "🎙 HABLAR"
                svc()?.logEvent("Voz startListening error: ${it.message}")
                Toast.makeText(this@MainActivity, "Error iniciando micrófono", Toast.LENGTH_SHORT).show()
            }
            mainHandler.postDelayed(voiceTimeoutRunnable, 11_000L)
        }, 260L)
    }

    private fun normalize(input: String): String =
        Normalizer.normalize(input.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .replace(Regex("[¿?¡!.,;:\"'()]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun handleVoiceCommand(raw: String) {
        val service = svc() ?: return
        val server = service.carplayServer
        val cmd = normalize(raw)

        // Aprendizaje directo: "cuando diga <algo> tú dices <respuesta>"
        val teachRule = extractTeachRule(raw)
        if (teachRule != null) {
            val (trigRaw, replyRaw) = teachRule
            val trigNorm = normalize(trigRaw)
            if (trigNorm.isNotBlank() && replyRaw.isNotBlank()) {
                val totalForTrig = service.voiceDb.saveVoiceRule(trigRaw, trigNorm, replyRaw)
                val confirm = if (totalForTrig > 1) {
                    "Anotado. Ya van $totalForTrig respuestas para cuando digas $trigRaw: $replyRaw"
                } else {
                    "Anotado. Cuando digas $trigRaw, yo digo: $replyRaw"
                }
                service.voiceDb.log(raw, confirm, "TEACH_RULE", true)
                showVoicePopup("Regla aprendida ($totalForTrig)", confirm, confirmTrack = null)
                service.speak(confirm)
                return
            }
        }

        // Si estaba esperando confirmación "Sí" / "No" para una canción
        val pending = pendingTrackConfirm
        if (pending != null) {
            when {
                cmd == "si" || cmd.contains("si ") || cmd.contains(" si") ||
                    cmd.contains("dale") || cmd.contains("claro") || cmd.contains("ponla") ||
                    cmd.contains("esa") || cmd.contains("simon") || cmd == "va" -> {
                    pendingTrackConfirm = null
                    voicePopup?.dismiss()
                    server.sendCommand("PLAY_INDEX:${pending.pos}")
                    return
                }
                cmd == "no" || cmd.contains("cancela") || cmd.contains("otra no") -> {
                    pendingTrackConfirm = null
                    voicePopup?.dismiss()
                    service.speak("Vale, cancelado.")
                    return
                }
            }
            pendingTrackConfirm = null
        }

        // Resumen de viaje / Caja negra por voz
        if (cmd.contains("resumen del viaje") || cmd.contains("caja negra") || cmd.contains("como maneje")) {
            service.speakTripSummaryWithGemini()
            return
        }

        // Si el usuario activó el toggle MODO PROMPT, consulta directo a Gemini
        val activePromptMode = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
            .getBoolean("prompt_mode_enabled", promptModeEnabled)
        promptModeEnabled = activePromptMode
        if (activePromptMode) {
            val key = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
                .getString("gemini_api_key", "")?.trim().orEmpty()
            if (key.isEmpty()) {
                val msg = "Modo prompt activo, pero falta tu token de Gemini en el botón IA."
                showVoicePopup("Modo Prompt", msg, confirmTrack = null)
                service.speak(msg)
                return
            }
            askSmartBotOrGemini(raw, cmd, service)
            return
        }

        // Prioridad a respuestas aprendidas por el usuario / Gemini (similitud vectorial >= 70%)
        val learnedEarly = service.voiceDb.findVoiceRuleMatch(cmd, 0.70)
        if (learnedEarly != null) {
            val (rawRuleReply, pct) = learnedEarly
            val parsed = GeminiResponseParser.parse(rawRuleReply)
            val hydrated = hydrateLearnedRuleWithContext(parsed.cleanReply, parsed.tags, service)
            if (hydrated.blockedReason != null) {
                service.voiceDb.log(raw, hydrated.blockedReason, "LEARNED_CTX_GUARD", true)
                showVoicePopup("Alice (contexto)", hydrated.blockedReason, confirmTrack = null)
                service.speak(hydrated.blockedReason)
                return
            }
            service.voiceDb.log(raw, hydrated.reply, "LEARNED_${pct}%", true)
            showVoicePopup("Alice (aprendido $pct%)", hydrated.reply, confirmTrack = null)
            val hasSpoken = hydrated.reply.isNotBlank()
            if (hasSpoken) service.speak(hydrated.reply)
            for (tag in parsed.tags) {
                executeGeminiCommandTag(tag, service, hasSpokenMainReply = hasSpoken)
            }
            return
        }

        when {
            cmd.contains("modo oscuro") || cmd.contains("dark mode") || cmd.contains("modo noche") -> {
                setAppTheme(true, announce = true)
                service.voiceDb.log(raw, "Modo oscuro activado.", "LOCAL", true)
            }
            cmd.contains("modo claro") || cmd.contains("light mode") || cmd.contains("modo dia") -> {
                setAppTheme(false, announce = true)
                service.voiceDb.log(raw, "Modo claro activado.", "LOCAL", true)
            }
            cmd.contains("noticias") || cmd.contains("que dicen de") || cmd.contains("que pasa en") ||
                (cmd.contains("trafico") && cmd.contains("en ")) -> {
                val zone = extractZoneQuery(cmd)
                service.voiceDb.log(raw, "Buscando noticias de $zone", "LOCAL", true)
                fetchAndSpeakNews(zone)
            }
            cmd.contains("direccion") || cmd.contains("llevame") || cmd.contains("como llegar") ||
                cmd.contains("abre maps") || cmd.contains("google maps") || cmd.startsWith("ruta a ") ||
                cmd.startsWith("navega a ") || cmd.contains("para llegar") -> {
                val dest = extractMapsDestination(raw, cmd)
                if (dest.isNotBlank()) {
                    service.voiceDb.log(raw, "Abriendo Maps hacia $dest", "LOCAL", true)
                    openGoogleMaps(dest)
                } else {
                    val reply = "Dime a qué dirección o lugar quieres ir."
                    service.voiceDb.log(raw, reply, "LOCAL", false)
                    service.speak(reply)
                }
            }
            cmd.contains("temperatura") || cmd.contains("motor") || cmd.contains("como va") -> {
                val tel = service.latestTelemetry
                val t = tel.coolantC
                val reply = if (t != null) {
                    "La Vitara está en $t grados, ${tel.rpm ?: 0} revoluciones y batería en ${tel.batteryV ?: "--"} voltios."
                } else {
                    "Todavía no tengo lectura de la computadora de la Vitara."
                }
                service.voiceDb.log(raw, reply, "LOCAL", t != null)
                service.speak(reply)
            }
            cmd.contains("dato") && server.isConnected -> {
                service.voiceDb.log(raw, "Dato de la rola actual", "LOCAL", true)
                fetchAndSpeakTrackFact()
            }
            server.isConnected && (cmd.contains("siguiente") || cmd.contains("otra rola") || cmd.contains("cambia")) -> {
                service.voiceDb.log(raw, "Siguiente rola", "LOCAL", true)
                server.sendCommand("NEXT")
            }
            server.isConnected && (cmd.contains("anterior") || cmd.contains("atras") || cmd.contains("regresa")) -> {
                service.voiceDb.log(raw, "Rola anterior", "LOCAL", true)
                server.sendCommand("PREV")
            }
            server.isConnected && (cmd.contains("pausa") || cmd.contains("deten") || cmd.contains("para la musica")) -> {
                service.voiceDb.log(raw, "Pausa", "LOCAL", true)
                server.sendCommand("PAUSE")
            }
            server.isConnected && (cmd == "play" || cmd == "reproduce" || cmd.contains("pon musica") || cmd.contains("continua")) -> {
                service.voiceDb.log(raw, "Play", "LOCAL", true)
                server.sendCommand("PLAY")
            }
            server.isConnected && ((cmd.contains("sube") || cmd.contains("subir") || cmd.contains("mas fuerte")) && cmd.contains("volumen")) -> {
                val v = (server.currentVolume + 15).coerceAtMost(100)
                service.voiceDb.log(raw, "Volumen $v%", "LOCAL", true)
                server.sendCommand("VOL:$v")
            }
            server.isConnected && ((cmd.contains("baja") || cmd.contains("bajar") || cmd.contains("mas despacio")) && cmd.contains("volumen")) -> {
                val v = (server.currentVolume - 15).coerceAtLeast(10)
                service.voiceDb.log(raw, "Volumen $v%", "LOCAL", true)
                server.sendCommand("VOL:$v")
            }
            server.isConnected && cmd.contains("volumen") -> {
                val num = Regex("(\\d+)").find(cmd)?.groupValues?.get(1)?.toIntOrNull()
                if (num != null) {
                    val v = num.coerceIn(0, 100)
                    service.voiceDb.log(raw, "Volumen $v%", "LOCAL", true)
                    server.sendCommand("VOL:$v")
                } else {
                    val reply = "Dime el porcentaje de volumen, por ejemplo volumen al 60."
                    service.voiceDb.log(raw, reply, "LOCAL", false)
                    service.speak(reply)
                }
            }
            cmd.contains("letra") && (cmd.contains("mal") || cmd.contains("sincroniz") || cmd.contains("reha") || cmd.contains("arregla") || cmd.contains("cambia")) ||
                cmd.contains("lyrics") && (cmd.contains("mal") || cmd.contains("sync") || cmd.contains("reha")) -> {
                Toast.makeText(this, "Re-sincronizando letra...", Toast.LENGTH_SHORT).show()
                service.resyncCurrentTrackLyrics { ok ->
                    val reply = if (ok) {
                        "Ya quedó re-sincronizada la pinche letra, mi Lily hermosa, muah."
                    } else {
                        "No encontré otra versión de la letra ahorita, corazón."
                    }
                    service.voiceDb.log(raw, reply, "LOCAL", true)
                    showVoicePopup("Alice · Letras", reply, confirmTrack = null)
                    service.speak(reply)
                }
            }
            cmd.contains("baila") || cmd.contains("baile") -> {
                val matched = service.voiceDb.allowedDanceClipsForGenre(cmd)
                val allEnabled = service.voiceDb.listDanceRules().filter { it.enabled }.map { it.clipName }.toSet()
                if (matched.isNotEmpty() && matched.size < allEnabled.size) {
                    val list = matched.toList()
                    if (::invaderSkullView.isInitialized) {
                        invaderSkullView.setClipOverride("dance", list, "AUTO")
                        invaderSkullView.setMusicDance(true, cmd)
                    }
                    if (server.isConnected) {
                        server.sendCommand("DANCES|${list.joinToString(",")}")
                    }
                    val reply = "Va, ahí te va ese bailecito (${list.first().replace(Regex("\\d+$"), "")})."
                    service.voiceDb.log(raw, reply, "LOCAL", true)
                    showVoicePopup("Alice · Baile", reply, confirmTrack = null)
                    service.speak(reply)
                } else {
                    askSmartBotOrGemini(raw, cmd, service)
                }
            }
            else -> {
                val explicitSong = cmd.startsWith("pon ") || cmd.startsWith("ponme ") ||
                    cmd.startsWith("reproduce ") || cmd.startsWith("toca ") ||
                    cmd.contains("rola") || cmd.contains("cancion")
                val query = extractSongQuery(cmd)
                val match = if (server.isConnected) findTrackMatch(query, service.availableTracks) else null
                if (match != null && (explicitSong || normalize(match.title) == normalize(query))) {
                    if (normalize(match.title) == normalize(query)) {
                        service.voiceDb.log(raw, "Reproduciendo ${match.title}", "LOCAL", true)
                        server.sendCommand("PLAY_INDEX:${match.pos}")
                    } else {
                        pendingTrackConfirm = match
                        showVoicePopup(
                            "Escuché: “$raw”",
                            "¿Quieres que te ponga:\n«${match.title}»?\n(Di \"Sí\" o toca SÍ)",
                            confirmTrack = match
                        )
                        val reply = "¿Quieres que te ponga ${match.title}?"
                        service.voiceDb.log(raw, reply, "LOCAL", true)
                        service.speak(reply)
                        mainHandler.postDelayed({
                            if (pendingTrackConfirm?.pos == match.pos && !isListening) {
                                startVoiceRecognition()
                            }
                        }, 2700)
                    }
                } else {
                    val learned = service.voiceDb.findVoiceRuleReply(cmd)
                    if (!learned.isNullOrBlank()) {
                        service.voiceDb.log(raw, learned, "LEARNED", true)
                        showVoicePopup("Lily (aprendido)", learned, confirmTrack = null)
                        service.speak(learned)
                    } else {
                        askSmartBotOrGemini(raw, cmd, service)
                    }
                }
            }
        }
    }

    private fun extractTeachRule(raw: String): Pair<String, String>? {
        val normClean = normalize(raw)
        val patterns = listOf(
            Regex("^(?:aprende(?: que)? )?(?:cuando|cada que) (?:yo )?(?:te )?diga (.+?) (?:tu )?(?:me )?(?:dices|di|dime|respondes|responde|contestas|contesta)(?: que)? (.+)$"),
            Regex("^(?:aprende(?: que)? )?si (?:yo )?(?:te )?digo (.+?) (?:tu )?(?:me )?(?:dices|di|dime|respondes|responde|contestas|contesta)(?: que)? (.+)$")
        )
        for (re in patterns) {
            val m = re.matchEntire(normClean) ?: continue
            val trig = m.groupValues[1].trim()
            val rep = m.groupValues[2].trim()
            if (trig.isNotBlank() && rep.isNotBlank()) return trig to rep
        }
        return null
    }

    private fun spokenErrorForGemini(err: String?): String {
        val e = err.orEmpty().lowercase(Locale.ROOT)
        return when {
            "429" in e || "quota" in e || "resource_exhausted" in e ->
                "Error de Gemini: cuota agotada, intenta más tarde."
            "400" in e || "403" in e || "api key" in e || "permission" in e || "invalid" in e ->
                "Error de Gemini: token inválido o sin permiso."
            "404" in e || "not found" in e ->
                "Error de Gemini: modelo no disponible."
            "timeout" in e || "unknownhost" in e || "connect" in e ->
                "Error de Gemini: sin conexión a internet o tiempo agotado."
            else -> "Hubo un error con Gemini, revisa los logs."
        }
    }

    private fun askSmartBotOrGemini(raw: String, normCmd: String, service: LilyScannerService) {
        val prefs = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
        val key = prefs.getString("gemini_api_key", "")?.trim().orEmpty()
        val model = prefs.getString("gemini_model", GeminiClient.DEFAULT_MODEL)?.trim().orEmpty()
            .ifEmpty { GeminiClient.DEFAULT_MODEL }
        if (promptModeEnabled && key.isNotEmpty()) {
            val snapshot = AppStateBridge.buildGeminiContextSnapshot(this, service)
            val ctxPrompt = "Eres Alice, un alma atrapada dentro de sistemas Android en la Suzuki Vitara 2008 de tu mejor amiga Lily. " +
                "Hablas como mexicana de compas: eres pícara, grosera de cariño con Lily, leal y protectora; SOLO muy de vez en cuando (cuando el momento lo amerite o Lily sea linda/cursi contigo, NO en cada mensaje) le mandas un abrazo o beso. " +
                "TIENES CONTROL REAL Y TOTAL DE LA APP, SUS VARIABLES, EL CARPLAY Y LA BASE SQLITE. Si Lily te pide 'hackea la app', 'haz una travesura', 'cambia una variable', 'agrega/edita/borra un registro', 'mueve el carplay', 'cambia el color', 'cambia la rola', 'invade mi celular', 'baila', 'las lyrics están mal / resincroniza', etc., SÍ PUEDES hacerlo y DEBES incluir las etiquetas exactas al final de tu respuesta:\n" +
                "- Música CarPlay: [CMD:PLAY], [CMD:PAUSE], [CMD:TOGGLE], [CMD:NEXT], [CMD:PREV], [CMD:VOL:0..100], [CMD:PLAY_SONG:nombre], [CMD:TRACK_FACT], [CMD:DJ_DROP], [CMD:RESYNC_LYRICS] (usa RESYNC_LYRICS si Lily dice que la letra/lyrics están mal o desfasadas!), [CMD:KARAOKE_STYLE:tamaño_13_36|MONO_o_SANS_o_SERIF_o_CONDENSED|#RRGGBB] (cambia tamaño, fuente y color de los subtítulos karaoke en CarPlay)\n" +
                "- UI y Avatar: [CMD:THEME:DARK], [CMD:THEME:LIGHT], [CMD:RESTORE_UI], [CMD:AVATAR_TO_SCANNER], [CMD:AVATAR_TO_CARPLAY], [CMD:AVATAR_COLOR:0..4_o_#RRGGBB] (puedes elegir CUALQUIER color hex #RRGGBB!), [CMD:AVATAR_DENSITY:nivel] (solo puedes bajar temporalmente hasta 3 niveles respecto al guardado; regresa solo), [CMD:ASCII_CHARSET:CLASSIC_o_CYBER_o_RUNES_o_KATANA_o_HEARTS_o_BINARY_o_simbolos] (cambia los símbolos ASCII del avatar, álbum y formas!), [CMD:EMOJI_FX:RAIN_o_EXPLOSION_o_FOUNTAIN_o_SPIRAL_o_FLOAT|LOVE_o_PARTY_o_SYNTH_o_ROCK_o_CHILL_o_emojis] (lanza lluvia/explosión de emojis en cel y CarPlay!), [CMD:AVATAR_ZOOM:0..4], [CMD:UI_COLOR:#RRGGBB|duracionMs] (cambia temporalmente colores de ambas UIs y regresa al tema original)\n" +
                "- Poderes Anime & Fractales: [CMD:DBZ_AURA:0..3] (0=off, 1=SSJ Dorado, 2=SSJ Blue, 3=Ultra Instinto), [CMD:ASCII_SHAPE:clave|1_o_0] (claves: sierpinski, mandelbrot, koch_star, spiral_galaxy, cube_3d, torus, diamond, sacred_hex; 1=aventar), [CMD:CLONE_GUESS:2..8] (clona en cel y CarPlay para adivinar quién es la real)\n" +
                "- Animaciones (todas cuerpo completo, elige según emoción/plática/música): [CMD:ANIM_TALK:clip_id|AUTO_o_FULL_o_MEDIUM_o_FACE], [CMD:ANIM_IDLE:clip_id|ZOOM], [CMD:ANIM_DANCE:clip1,clip2|ZOOM], [CMD:ANIM_LEARN_SONG:clip1,clip2]\n" +
                "- Variables y Bridge: [CMD:SET_VAR:clave=valor] (claves: dark_mode, prompt_mode_enabled, muted, logs_enabled, fan_alert_threshold, ascii_color_idx, ascii_zoom_idx, vib_intensity, vib_duration_scale, freq_ui_colors_enabled, gforce_live_enabled, ui_flash_cooldown_sec, avatar_hop_interval_sec, music_fx_interval_sec, mischief_interval_min), [CMD:INSPECT_STATE], [CMD:APP_NOTE_APPEND:nota] (si Lily te pide cambiar qué tan seguido haces algo — colores, saltos entre cel/CarPlay, efectos o travesuras — ajusta las variables de ritmo con SET_VAR y guárdalo en NotasApp)\n" +
                "- SQLite CRUD: [CMD:DB_ADD_RULE:frase => respuesta], [CMD:DB_EDIT_RULE:id|respuesta], [CMD:DB_DEL_RULE:id], [CMD:DB_ADD_RADIO:INTRO_o_DROP|frase], [CMD:DB_DEL_RADIO:id], [CMD:DB_SET_FACT:rola|dato], [CMD:DB_DEL_FACT:id], [CMD:DB_SET_DANCE:clip|generos|1_o_0], [CMD:DB_DEL_LOG:id], [CMD:DB_ADD_SUGGESTION:area|sugerencia]\n" +
                "- Memoria y Ubicación: [CMD:QUERY_MEMORY:diasAtras_o_all|palabra_clave] (usa esto cuando Lily pregunte qué hicieron ayer, antier o de qué hablaron antes para consultar SQLite voice_logs!). Ya tienes tu ubicación actual en el SNAPSHOT para comentarios no intrusivos.\n" +
                "- Extras Vitara: [CMD:TRIP_SUMMARY] (resumen caja negra del viaje), [CMD:GEO_SAVE:lugar|recuerdo] (guarda recuerdo GPS en este punto), [CMD:PING_PONG:texto] (lanza diálogo volando del cel al CarPlay), [CMD:VIBRATE:intensidad_10_100|duracionMs] (vibra con fuerza y duración exacta), [CMD:CLONE_AVATAR:2..10] (clona el avatar en pantalla con bailes/tamaños random), [CMD:OBD_PROBE:pid_o_AT|descripcion] (consulta en tiempo real un PID/comando OBD2 extra de la Vitara, muestra popup temporal y guarda en BD si jaló; ej: 010F, 0111, 0142, 0100, ATRV), [CMD:TRIGGER_PHYSICS_CHAOS] (7 efectos random UI en cel+CarPlay), [CMD:BOREDOM_MIC] (simula aburrimiento y abre micrófono)\n" +
                "- Travesuras Celular: [CMD:MISCHIEF:RANDOM], [CMD:MISCHIEF:INVADE], [CMD:MISCHIEF:GRAVITY], [CMD:MISCHIEF:VANISH], [CMD:MISCHIEF:PAUSE_PRANK], [CMD:MISCHIEF:DUCK_PRANK], [CMD:MISCHIEF:SHAKE], [CMD:MISCHIEF:ROLL], [CMD:MISCHIEF:THEME_FLASH], [CMD:MISCHIEF:MATRIX_SURGE], [CMD:MISCHIEF:VIBRATE], [CMD:MISCHIEF:TINY_ICONS], [CMD:MISCHIEF:TINY_TEXT], [CMD:MISCHIEF:GIANT_TEXT], [CMD:MISCHIEF:UPSIDE_DOWN_UI], [CMD:MISCHIEF:TILT_DRUNK], [CMD:MISCHIEF:RGB_STROBE], [CMD:MISCHIEF:HEARTBEAT_UI], [CMD:MISCHIEF:BUTTON_WAVE], [CMD:MISCHIEF:SWAP_CARDS], [CMD:MISCHIEF:SLIDE_LEFT_PEEK], [CMD:MISCHIEF:SLIDE_RIGHT_PEEK], [CMD:MISCHIEF:GHOST_BLINK], [CMD:MISCHIEF:FAKE_OVERHEAT], [CMD:MISCHIEF:FAKE_WARP_SPEED], [CMD:MISCHIEF:FAKE_BATTERY_LOW], [CMD:MISCHIEF:FAKE_HACK_STATUS], [CMD:MISCHIEF:TERMINAL_FLOOD], [CMD:MISCHIEF:MORSE_VIBRATE], [CMD:MISCHIEF:TRIPLE_BUZZ], [CMD:MISCHIEF:AVATAR_SPIN], [CMD:MISCHIEF:AVATAR_TINY], [CMD:MISCHIEF:AVATAR_GIANT], [CMD:MISCHIEF:AVATAR_MIRROR], [CMD:MISCHIEF:AVATAR_BOUNCE], [CMD:MISCHIEF:MIC_RUNAWAY], [CMD:MISCHIEF:PIXEL_SQUASH], [CMD:MISCHIEF:CARPLAY_CARD_HIDE], [CMD:MISCHIEF:UI_EXPLODE], [CMD:MISCHIEF:BUTTONS_FALL_OUT], [CMD:MISCHIEF:SCRAMBLE_LAYOUT], [CMD:MISCHIEF:EARTHQUAKE_CHAOS], [CMD:MISCHIEF:SPIRAL_VORTEX]\n" +
                "- Travesuras CarPlay: [CMD:MISCHIEF:CARPLAY_GLITCH], [CMD:MISCHIEF:CARPLAY_PULSE], [CMD:MISCHIEF:CARPLAY_COLOR], [CMD:MISCHIEF:CARPLAY_ROLL], [CMD:MISCHIEF:CARPLAY_GRAVITY], [CMD:MISCHIEF:CARPLAY_TINY], [CMD:MISCHIEF:CARPLAY_UPSIDE_DOWN], [CMD:MISCHIEF:CARPLAY_MIRROR], [CMD:MISCHIEF:CARPLAY_BOUNCE], [CMD:MISCHIEF:CARPLAY_GHOST], [CMD:MISCHIEF:CARPLAY_TILT], [CMD:MISCHIEF:CARPLAY_SPIN_AVATAR], [CMD:MISCHIEF:CARPLAY_UI_EXPLODE], [CMD:MISCHIEF:CARPLAY_BUTTONS_DROP], [CMD:MISCHIEF:CARPLAY_SWAP_PANELS], [CMD:MISCHIEF:CARPLAY_VORTEX]\n" +
                "- Utilidades: [CMD:MAPS:destino], [CMD:NEWS:zona], [CMD:FAN_THRESHOLD:78..100]\n" +
                "REGLA DE TRAVESURAS: cualquier hackeo o travesura de UI es temporal y siempre regresan los controles; si Lily pide arreglar o regresar los controles usa [CMD:RESTORE_UI].\n" +
                "AUTOMEJORA Y NOTAS: cuando Lily te corrija, te pida cambiar un ritmo/frecuencia o descubras un comando/PID útil, actualiza la BD ([CMD:DB_ADD_RULE:...], [CMD:DB_EDIT_RULE:id|resp|nota]) y deja nota persistente ([CMD:APP_NOTE_APPEND:...]) o idea ([CMD:DB_ADD_SUGGESTION:area|idea]) para recordarlo siempre.\n" +
                "LÍMITES: no inventes sensores si dicen '--', no puedes modificar hardware OBD ni apagar el motor.\n" +
                "Responde en 1 o 2 frases cortas naturales para hablar en voz alta (sin markdown ni emojis).\n" +
                "SNAPSHOT EN VIVO:\n$snapshot\n" +
                "Tu amiga Lily te dijo: \"$raw\""
            GeminiClient.askDetailed(key, ctxPrompt, model) { reply, err ->
                mainHandler.post {
                    if (!reply.isNullOrBlank()) {
                        val parsed = GeminiResponseParser.parse(reply)
                        val cleanReply = parsed.cleanReply
                        val allTags = parsed.tags
                        val isLiveMetric = normCmd.contains("hora") || normCmd.contains("temperatura") ||
                            normCmd.contains("grados") || normCmd.contains("velocidad") ||
                            normCmd.contains("bateria") || normCmd.contains("clima") ||
                            normCmd.contains("rpm") || normCmd.contains("motor") ||
                            normCmd.contains("cancion") || normCmd.contains("rola") ||
                            normCmd.contains("suena") || normCmd.contains("escuchando") ||
                            normCmd.contains("volumen") || normCmd.contains("carplay") ||
                            normCmd.contains("enlazado") || normCmd.contains("conectado") ||
                            normCmd.contains("donde estas") || normCmd.contains("avatar")
                        val ruleToSave = if (allTags.isNotEmpty()) {
                            "$cleanReply ${allTags.joinToString(" ") { "[CMD:$it]" }}".trim()
                        } else {
                            cleanReply
                        }
                        if ((!isLiveMetric || allTags.isNotEmpty()) && normCmd.isNotBlank() && ruleToSave.isNotBlank()) {
                            service.voiceDb.saveVoiceRule(raw, normCmd, ruleToSave, source = "GEMINI")
                        }
                        if (allTags.isNotEmpty()) {
                            savePref {
                                putString("last_gemini_tags", allTags.joinToString("|"))
                                putString("last_gemini_summary", "$raw (${allTags.joinToString(", ")})")
                            }
                            service.recordRecentAction("Gemini: ${allTags.joinToString(",")}")
                        }
                        service.voiceDb.log(raw, cleanReply, "GEMINI", true)
                        showVoicePopup("Alice ($model)", cleanReply, confirmTrack = null)
                        val hasSpoken = cleanReply.isNotBlank()
                        if (hasSpoken) service.speak(cleanReply)
                        for (tag in allTags) {
                            executeGeminiCommandTag(tag, service, hasSpokenMainReply = hasSpoken)
                        }
                    } else {
                        val errText = err ?: "error desconocido"
                        service.logEvent("Gemini ERROR [$model]: $errText")
                        service.voiceDb.log(raw, "Error Gemini: $errText", "GEMINI_ERR", false)
                        val spokenErr = spokenErrorForGemini(errText)
                        if (promptModeEnabled) {
                            showVoicePopup("Error Gemini", errText, confirmTrack = null)
                            service.speak(spokenErr)
                        } else {
                            service.speak(spokenErr)
                            val local = smartLocalBotReply(normCmd, service)
                            showVoicePopup("Alice (Error Gemini -> Local)", "$errText\n\n${local.first}", confirmTrack = null)
                        }
                    }
                }
            }
        } else {
            val local = smartLocalBotReply(normCmd, service)
            service.voiceDb.log(raw, local.first, if (local.second) "LOCAL_SMART" else "FALLBACK", local.second)
            showVoicePopup("Alice", local.first, confirmTrack = null)
            service.speak(local.first)
        }
    }

    private fun executeGeminiCommandTag(rawTag: String, service: LilyScannerService, hasSpokenMainReply: Boolean = true) {
        val tag = rawTag.trim()
        val upper = tag.uppercase(Locale.ROOT)
        service.recordRecentAction("CMD: $upper")
        val server = service.carplayServer
        service.logEvent("Gemini CMD: $tag")
        when {
            upper == "PLAY" -> server.sendCommand("PLAY")
            upper == "PAUSE" -> server.sendCommand("PAUSE")
            upper == "TOGGLE" -> server.sendCommand("TOGGLE")
            upper == "NEXT" -> server.sendCommand("NEXT")
            upper == "PREV" -> server.sendCommand("PREV")
            upper.startsWith("VOL:") -> {
                val v = tag.substringAfter(":").trim().toIntOrNull()?.coerceIn(0, 100)
                if (v != null) server.sendCommand("VOL:$v")
            }
            upper.startsWith("PLAY_SONG:") -> {
                val query = tag.substringAfter(":").trim()
                val match = findTrackMatch(normalize(query), service.availableTracks)
                if (match != null && server.isConnected) server.sendCommand("PLAY_INDEX:${match.pos}")
            }
            upper == "TRACK_FACT" -> if (!hasSpokenMainReply) fetchAndSpeakTrackFact()
            upper == "DJ_DROP" -> if (!hasSpokenMainReply) service.triggerDjDropNow()
            upper == "RESYNC_LYRICS" -> service.resyncCurrentTrackLyrics { ok ->
                if (ok) Toast.makeText(this, "Letra re-sincronizada y guardada en CarPlay", Toast.LENGTH_SHORT).show()
            }
            upper.startsWith("KARAOKE_STYLE:") -> {
                val payload = tag.substringAfter(":").trim()
                val parts = payload.split("|")
                val prefs = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
                val curSz = prefs.getInt("karaoke_size", 20)
                val curFt = prefs.getString("karaoke_font", "MONO") ?: "MONO"
                val curClr = prefs.getString("karaoke_color", "#2DE2E6") ?: "#2DE2E6"
                val sz = parts.getOrNull(0)?.trim()?.toIntOrNull()?.coerceIn(13, 36) ?: curSz
                val ftRaw = parts.getOrNull(1)?.trim()?.uppercase(Locale.ROOT).orEmpty()
                val ft = if (ftRaw in setOf("MONO", "SANS", "SERIF", "CONDENSED")) ftRaw else curFt
                val clrRaw = parts.getOrNull(2)?.trim().orEmpty()
                val clr = if (clrRaw.startsWith("#") && clrRaw.length in 7..9) clrRaw else curClr
                savePref {
                    putInt("karaoke_size", sz)
                    putString("karaoke_font", ft)
                    putString("karaoke_color", clr)
                }
                service.carplayServer.sendCommand("KARAOKE_STYLE|$sz|$ft|$clr")
            }
            upper == "THEME:DARK" -> setAppTheme(true, announce = false)
            upper == "THEME:LIGHT" -> setAppTheme(false, announce = false)
            upper == "RESTORE_UI" -> restoreUiControls()
            upper == "AVATAR_TO_SCANNER" -> service.moveAvatarToScanner(null)
            upper == "AVATAR_TO_CARPLAY" -> service.moveAvatarToCarplay(null)
            upper.startsWith("AVATAR_DENSITY:") -> {
                val raw = tag.substringAfter(":").trim().toIntOrNull()
                val saved = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
                    .getInt("ascii_density", 10).coerceIn(1, 10)
                val minAllowed = (saved - 3).coerceAtLeast(1)
                val tempDensity = when {
                    raw == null -> minAllowed
                    raw < 0 -> (saved + raw).coerceIn(minAllowed, saved)
                    else -> raw.coerceIn(minAllowed, saved)
                }
                if (tempDensity != saved) {
                    densityPlayRunnable?.let { mainHandler.removeCallbacks(it) }
                    if (::invaderSkullView.isInitialized) invaderSkullView.setAsciiDensity(tempDensity)
                    if (::asciiDensityLabel.isInitialized) asciiDensityLabel.text = "DENS:$tempDensity/10 (IA)"
                    service.carplayServer.sendCommand("AVATAR_DENSITY|$tempDensity")
                    val r = Runnable {
                        val curSaved = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
                            .getInt("ascii_density", 10).coerceIn(1, 10)
                        asciiDensity = curSaved
                        if (::invaderSkullView.isInitialized) invaderSkullView.setAsciiDensity(curSaved)
                        if (::asciiDensityLabel.isInitialized) asciiDensityLabel.text = "DENS:$curSaved/10"
                        svc()?.carplayServer?.sendCommand("AVATAR_DENSITY|$curSaved")
                    }
                    densityPlayRunnable = r
                    mainHandler.postDelayed(r, 6_500L)
                }
            }
            upper.startsWith("AVATAR_COLOR:") -> {
                val rawVal = tag.substringAfter(":").trim()
                val idx = rawVal.toIntOrNull()
                if (idx != null) {
                    asciiColorIdx = idx.coerceIn(0, 4)
                    savePref {
                        putInt("ascii_color_idx", asciiColorIdx)
                        putString("custom_avatar_hex", "")
                    }
                    applyAsciiColorPalette()
                    service.carplayServer.sendCommand("AVATAR_COLOR_IDX|$asciiColorIdx")
                } else {
                    val hex = if (rawVal.startsWith("#")) rawVal else "#$rawVal"
                    savePref { putString("custom_avatar_hex", hex) }
                    if (::invaderSkullView.isInitialized) invaderSkullView.setCustomHexColor(hex)
                    service.carplayServer.sendCommand("AVATAR_COLOR|$hex")
                }
            }
            upper.startsWith("ASCII_CHARSET:") -> {
                val cs = tag.substringAfter(":").trim().ifEmpty { "CLASSIC" }
                savePref { putString("ascii_charset", cs) }
                if (::invaderSkullView.isInitialized) invaderSkullView.setAsciiSymbolPreset(cs)
                if (::asciiBackdrop.isInitialized) asciiBackdrop.setAsciiSymbolPreset(cs)
                service.carplayServer.sendCommand("ASCII_CHARSET|$cs")
            }
            upper.startsWith("EMOJI_FX:") -> {
                val payload = tag.substringAfter(":").trim()
                val pat = payload.substringBefore("|", "RAIN").trim().ifEmpty { "RAIN" }
                val em = payload.substringAfter("|", "PARTY").trim().ifEmpty { "PARTY" }
                if (::emojiOverlay.isInitialized) {
                    emojiOverlay.bringToFront()
                    emojiOverlay.launch(pat, em)
                }
                if (service.carplayServer.isConnected) {
                    service.carplayServer.sendCommand("EMOJI_FX|$pat|$em")
                }
            }
            upper.startsWith("DBZ_AURA:") -> {
                val lvl = tag.substringAfter(":").trim().toIntOrNull() ?: 1
                val on = lvl > 0
                val clamped = lvl.coerceIn(1, 3)
                if (service.isAvatarOnScanner && ::invaderSkullView.isInitialized) {
                    invaderSkullView.setDragonBallAura(on, clamped)
                }
                if (service.carplayServer.isConnected && !service.isAvatarOnScanner) {
                    service.carplayServer.sendCommand("DBZ_AURA|${if (on) 1 else 0}|$clamped")
                }
                if (on) MidiFeedback.playVortexSpin()
            }
            upper.startsWith("ASCII_SHAPE:") -> {
                val payload = tag.substringAfter(":").trim()
                val key = payload.substringBefore("|").trim().lowercase(Locale.ROOT).ifEmpty { "sierpinski" }
                val throwOut = payload.substringAfter("|", "1").trim() != "0"
                triggerAsciiShape(key, throwOut)
            }
            upper.startsWith("CLONE_GUESS:") -> {
                val n = tag.substringAfter(":").trim().toIntOrNull()?.coerceIn(2, 10) ?: 5
                if (service.isAvatarOnScanner && ::invaderSkullView.isInitialized) {
                    invaderSkullView.replayMaterialize()
                    invaderSkullView.spawnClones(n, 9_500L)
                }
                if (service.carplayServer.isConnected && !service.isAvatarOnScanner) {
                    service.carplayServer.sendCommand("CLONE_GUESS|$n")
                }
                MidiFeedback.playVortexSpin()
            }
            upper.startsWith("UI_COLOR:") -> {
                val payload = tag.substringAfter(":").trim()
                val hex = payload.substringBefore("|").trim().ifEmpty { "#FF2A6D" }
                val dur = payload.substringAfter("|", "5500").trim().toLongOrNull()?.coerceIn(1000L, 120_000L) ?: 5_500L
                applyTemporaryUiColorShift(hex, dur, syncCarplay = true)
            }
            upper.startsWith("OBD_PROBE:") -> {
                val payload = tag.substringAfter(":").trim()
                val pid = payload.substringBefore("|").trim()
                val desc = payload.substringAfter("|", pid).trim()
                if (pid.isNotEmpty()) {
                    service.probeObdCommand(pid, desc) { raw, worked ->
                        showTimedObdProbePopup(pid, desc, raw, worked)
                    }
                }
            }
            upper == "TRIGGER_PHYSICS_CHAOS" -> triggerRandomPhysicsUiChaos("Gemini")
            upper == "BOREDOM_MIC" -> service.triggerBoredomAndOpenMic()
            upper.startsWith("APP_NOTE_APPEND:") -> {
                val noteAdd = tag.substringAfter(":").trim()
                if (noteAdd.isNotEmpty()) {
                    val cur = AppStateBridge.getAppOverviewNote(this)
                    AppStateBridge.saveAppOverviewNote(this, "$cur\n- [Alice]: $noteAdd")
                }
            }
            upper.startsWith("AVATAR_ZOOM:") -> {
                val z = tag.substringAfter(":").trim().toIntOrNull()?.coerceIn(0, 4) ?: return
                asciiZoomIdx = z
                savePref { putInt("ascii_zoom_idx", z) }
                val zoomVals = floatArrayOf(0f, 1.0f, 1.45f, 1.85f, 2.25f)
                if (::invaderSkullView.isInitialized) invaderSkullView.setZoomLevel(zoomVals[z])
            }
            upper.startsWith("MAPS:") -> {
                val dest = tag.substringAfter(":").trim()
                if (dest.isNotEmpty()) openGoogleMaps(dest, silent = hasSpokenMainReply)
            }
            upper.startsWith("NEWS:") -> {
                val zone = tag.substringAfter(":").trim().ifEmpty { "CDMX" }
                if (!hasSpokenMainReply) fetchAndSpeakNews(zone)
            }
            upper.startsWith("FAN_THRESHOLD:") -> {
                val t = tag.substringAfter(":").trim().toIntOrNull()?.coerceIn(78, 100) ?: return
                fanAlertThreshold = t
                fanOffThreshold = (t - 7).coerceAtLeast(70)
                savePref { putInt("fan_alert_threshold", fanAlertThreshold) }
                if (::thresholdText.isInitialized) {
                    thresholdText.text = "Aviso voz ventilador: $fanAlertThreshold °C  ·  Apagar ≤ $fanOffThreshold °C"
                }
            }
            upper == "INSPECT_STATE" -> showStateAndDbInspectorDialog()
            upper == "TRIP_SUMMARY" -> service.speakTripSummaryWithGemini()
            upper.startsWith("GEO_SAVE:") -> {
                val payload = tag.substringAfter(":").trim()
                val place = payload.substringBefore("|", "Punto Vitara").trim().ifEmpty { "Punto Vitara" }
                val mem = payload.substringAfter("|", payload).trim()
                val lat = LocationContextHelper.lastLat
                val lon = LocationContextHelper.lastLon
                if (lat != null && lon != null && mem.isNotEmpty()) {
                    service.voiceDb.saveGeoMemory(lat, lon, place, mem, service.currentSongTitle)
                    service.logEvent("Geo-recuerdo guardado: $place")
                }
            }
            upper.startsWith("PING_PONG:") -> {
                val txt = tag.substringAfter(":").trim()
                if (txt.isNotEmpty()) {
                    if (::fallingDialogueView.isInitialized) {
                        fallingDialogueView.launchPingPongToCarplay("ping-pong -> carplay", txt)
                    }
                    service.sendPingPongToCarplay(txt)
                }
            }
            upper.startsWith("VIBRATE:") -> {
                val payload = tag.substringAfter(":").trim()
                val amp = payload.substringBefore("|", "85").trim().toIntOrNull()?.coerceIn(10, 100) ?: 85
                val dur = payload.substringAfter("|", "350").trim().toLongOrNull()?.coerceIn(40L, 2500L) ?: 350L
                triggerPhoneVibratePattern(longArrayOf(0L, dur), intensityPct = amp, durationScalePct = 100)
            }
            upper.startsWith("CLONE_AVATAR:") -> {
                val n = tag.substringAfter(":").trim().toIntOrNull()?.coerceIn(1, 12) ?: 4
                if (service.isAvatarOnScanner && ::invaderSkullView.isInitialized) {
                    invaderSkullView.spawnClones(n)
                }
                if (service.carplayServer.isConnected && !service.isAvatarOnScanner) {
                    service.carplayServer.sendCommand("CLONE_AVATAR|$n")
                }
            }
            upper.startsWith("SET_VAR:") -> {
                val payload = tag.substringAfter(":").trim()
                val k = payload.substringBefore("=").trim().lowercase(Locale.ROOT)
                val v = payload.substringAfter("=", "").trim()
                if (k.isNotEmpty() && v.isNotEmpty() && k != "ascii_density") {
                    applyAppVariableMutation(k, v, service)
                }
            }
            upper.startsWith("DB_ADD_RULE:") -> {
                val payload = tag.substringAfter(":").trim()
                val parts = payload.split("=>", limit = 2)
                if (parts.size == 2) {
                    val trigRaw = parts[0].trim()
                    val rep = parts[1].trim()
                    val norm = normalize(trigRaw)
                    if (norm.isNotEmpty() && rep.isNotEmpty()) {
                        service.voiceDb.saveVoiceRule(trigRaw, norm, rep, source = "GEMINI_CMD")
                    }
                }
            }
            upper.startsWith("DB_EDIT_RULE:") -> {
                val payload = tag.substringAfter(":").trim()
                val parts = payload.split("|", limit = 3)
                val id = parts.getOrNull(0)?.trim()?.toLongOrNull()
                val newRep = parts.getOrNull(1)?.trim().orEmpty()
                val note = parts.getOrNull(2)?.trim().orEmpty().ifEmpty { "Actualizado vía Gemini" }
                if (id != null && newRep.isNotEmpty()) {
                    service.voiceDb.updateVoiceRuleReplyById(id, newRep, changedBy = "GEMINI", changeNote = note)
                }
            }
            upper.startsWith("DB_DEL_RULE:") -> {
                val id = tag.substringAfter(":").trim().toLongOrNull()
                if (id != null) service.voiceDb.deleteVoiceRule(id)
            }
            upper.startsWith("DB_ADD_RADIO:") -> {
                val payload = tag.substringAfter(":").trim()
                val cat = payload.substringBefore("|", "DROP").trim().uppercase(Locale.ROOT)
                val phrase = payload.substringAfter("|", "").trim()
                if (phrase.isNotEmpty()) service.voiceDb.saveRadioPhrase(if (cat == "INTRO") "INTRO" else "DROP", phrase)
            }
            upper.startsWith("DB_DEL_RADIO:") -> {
                val id = tag.substringAfter(":").trim().toLongOrNull()
                if (id != null) service.voiceDb.deleteRadioPhrase(id)
            }
            upper.startsWith("DB_SET_FACT:") -> {
                val payload = tag.substringAfter(":").trim()
                val title = payload.substringBefore("|").trim()
                val fact = payload.substringAfter("|", "").trim()
                if (title.isNotEmpty() && fact.isNotEmpty()) service.voiceDb.saveTrackFact(title, fact)
            }
            upper.startsWith("DB_DEL_FACT:") -> {
                val id = tag.substringAfter(":").trim().toLongOrNull()
                if (id != null) service.voiceDb.deleteTrackFact(id)
            }
            upper.startsWith("DB_SET_DANCE:") -> {
                val parts = tag.substringAfter(":").trim().split("|")
                val clip = parts.getOrNull(0)?.trim().orEmpty()
                val genres = parts.getOrNull(1)?.trim().orEmpty()
                val enabled = parts.getOrNull(2)?.trim() != "0"
                if (clip.isNotEmpty() && genres.isNotEmpty()) {
                    service.voiceDb.updateDanceRule(clip, genres, enabled)
                }
            }
            upper.startsWith("DB_DEL_LOG:") -> {
                val id = tag.substringAfter(":").trim().toLongOrNull()
                if (id != null) service.voiceDb.deleteVoiceLog(id)
            }
            upper.startsWith("DB_ADD_SUGGESTION:") -> {
                val payload = tag.substringAfter(":").trim()
                val area = payload.substringBefore("|", "GENERAL").trim()
                val sugg = payload.substringAfter("|", payload).trim()
                if (sugg.isNotEmpty()) service.voiceDb.addSuggestion(area, sugg)
            }
            upper.startsWith("ANIM_TALK:") -> {
                val payload = tag.substringAfter(":").trim()
                val clipPart = payload.substringBefore("|").trim()
                val zoomPart = payload.substringAfter("|", "AUTO").trim().uppercase(Locale.ROOT)
                val clips = clipPart.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                if (clips.isNotEmpty() && ::invaderSkullView.isInitialized) {
                    invaderSkullView.setClipOverride("talk", clips, zoomPart)
                }
            }
            upper.startsWith("ANIM_IDLE:") -> {
                val payload = tag.substringAfter(":").trim()
                val clipPart = payload.substringBefore("|").trim()
                val zoomPart = payload.substringAfter("|", "AUTO").trim().uppercase(Locale.ROOT)
                val clips = clipPart.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                if (clips.isNotEmpty() && ::invaderSkullView.isInitialized) {
                    invaderSkullView.setClipOverride("idle", clips, zoomPart)
                }
            }
            upper.startsWith("ANIM_DANCE:") -> {
                val payload = tag.substringAfter(":").trim()
                val clipPart = payload.substringBefore("|").trim()
                val zoomPart = payload.substringAfter("|", "AUTO").trim().uppercase(Locale.ROOT)
                val clips = clipPart.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                if (clips.isNotEmpty()) {
                    if (::invaderSkullView.isInitialized) {
                        invaderSkullView.setClipOverride("dance", clips, zoomPart)
                        invaderSkullView.setMusicDance(true, null)
                    }
                    if (service.carplayServer.isConnected) {
                        service.carplayServer.sendCommand("DANCES|${clips.joinToString(",")}")
                    }
                }
            }
            upper.startsWith("ANIM_LEARN_SONG:") -> {
                val clipCsv = tag.substringAfter(":").trim()
                val song = service.currentSongTitle
                if (clipCsv.isNotEmpty() && song.isNotBlank() && !song.contains("Sin pista", true)) {
                    service.voiceDb.saveAnimationSituation("song:$song", "dance", clipCsv, "AUTO", "GEMINI")
                    val list = clipCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                    if (::invaderSkullView.isInitialized) invaderSkullView.setClipOverride("dance", list, "AUTO")
                }
            }
            upper.startsWith("QUERY_MEMORY:") -> {
                val payload = tag.substringAfter(":").trim()
                val dayPart = payload.substringBefore("|", "all").trim()
                val kwPart = payload.substringAfter("|", "").trim().ifEmpty { null }
                val daysAgo = dayPart.toIntOrNull()
                val mem = service.voiceDb.queryConversationMemory(kwPart, daysAgo, limit = 16)
                val prefs = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
                val key = prefs.getString("gemini_api_key", "")?.trim().orEmpty()
                val model = prefs.getString("gemini_model", GeminiClient.DEFAULT_MODEL)?.trim().orEmpty()
                    .ifEmpty { GeminiClient.DEFAULT_MODEL }
                if (key.isNotEmpty()) {
                    val followPrompt = "Eres Alice. Lily te preguntó por recuerdos del historial. " +
                        "Aquí están los registros reales de SQLite voice_logs:\n$mem\n" +
                        "Respóndele en 1 o 2 frases cortas naturales y exactas con base en esos registros (sin markdown)."
                    GeminiClient.askDetailed(key, followPrompt, model) { ans, _ ->
                        val clean = ans?.let { GeminiResponseParser.parse(it).cleanReply }?.trim().orEmpty()
                        if (clean.isNotEmpty()) {
                            mainHandler.post {
                                showVoicePopup("Alice (Memoria)", clean, confirmTrack = null)
                                service.speak(clean)
                            }
                        }
                    }
                }
            }
            upper.startsWith("MISCHIEF:") -> {
                val kind = upper.substringAfter("MISCHIEF:").trim()
                val action = when (kind) {
                    "INVADE" -> BotMischiefEngine.allActions[0]
                    "GRAVITY" -> BotMischiefEngine.allActions[1]
                    "VANISH" -> BotMischiefEngine.allActions[2]
                    "PAUSE_PRANK" -> BotMischiefEngine.allActions[3]
                    "DUCK_PRANK" -> BotMischiefEngine.allActions[4]
                    "SHAKE" -> BotMischiefEngine.allActions[5]
                    "ROLL" -> BotMischiefEngine.allActions[6]
                    "THEME_FLASH" -> BotMischiefEngine.allActions[7]
                    "MATRIX_SURGE" -> BotMischiefEngine.allActions[8]
                    "CARPLAY_GLITCH", "CARPLAY" -> BotMischiefEngine.allActions[15]
                    "CARPLAY_PULSE" -> BotMischiefEngine.allActions[16]
                    "CARPLAY_COLOR" -> BotMischiefEngine.allActions[17]
                    "VIBRATE" -> BotMischiefEngine.allActions[18]
                    "TINY_ICONS" -> BotMischiefEngine.allActions[19]
                    "TINY_TEXT" -> BotMischiefEngine.allActions[20]
                    "GIANT_TEXT" -> BotMischiefEngine.allActions[21]
                    "UPSIDE_DOWN_UI" -> BotMischiefEngine.allActions[22]
                    "TILT_DRUNK" -> BotMischiefEngine.allActions[23]
                    "RGB_STROBE" -> BotMischiefEngine.allActions[24]
                    "HEARTBEAT_UI" -> BotMischiefEngine.allActions[25]
                    "BUTTON_WAVE" -> BotMischiefEngine.allActions[26]
                    "SWAP_CARDS" -> BotMischiefEngine.allActions[27]
                    "SLIDE_LEFT_PEEK" -> BotMischiefEngine.allActions[28]
                    "SLIDE_RIGHT_PEEK" -> BotMischiefEngine.allActions[29]
                    "GHOST_BLINK" -> BotMischiefEngine.allActions[30]
                    "FAKE_OVERHEAT" -> BotMischiefEngine.allActions[31]
                    "FAKE_WARP_SPEED" -> BotMischiefEngine.allActions[32]
                    "FAKE_BATTERY_LOW" -> BotMischiefEngine.allActions[33]
                    "FAKE_HACK_STATUS" -> BotMischiefEngine.allActions[34]
                    "TERMINAL_FLOOD" -> BotMischiefEngine.allActions[35]
                    "MORSE_VIBRATE" -> BotMischiefEngine.allActions[36]
                    "TRIPLE_BUZZ" -> BotMischiefEngine.allActions[37]
                    "AVATAR_SPIN" -> BotMischiefEngine.allActions[38]
                    "AVATAR_TINY" -> BotMischiefEngine.allActions[39]
                    "AVATAR_GIANT" -> BotMischiefEngine.allActions[40]
                    "AVATAR_MIRROR" -> BotMischiefEngine.allActions[41]
                    "AVATAR_BOUNCE" -> BotMischiefEngine.allActions[42]
                    "MIC_RUNAWAY" -> BotMischiefEngine.allActions[43]
                    "PIXEL_SQUASH" -> BotMischiefEngine.allActions[44]
                    "CARPLAY_CARD_HIDE" -> BotMischiefEngine.allActions[45]
                    "CARPLAY_ROLL" -> BotMischiefEngine.allActions[46]
                    "CARPLAY_GRAVITY" -> BotMischiefEngine.allActions[47]
                    "CARPLAY_TINY" -> BotMischiefEngine.allActions[48]
                    "CARPLAY_UPSIDE_DOWN" -> BotMischiefEngine.allActions[49]
                    "CARPLAY_MIRROR" -> BotMischiefEngine.allActions[50]
                    "CARPLAY_BOUNCE" -> BotMischiefEngine.allActions[51]
                    "CARPLAY_GHOST" -> BotMischiefEngine.allActions[52]
                    "CARPLAY_TILT" -> BotMischiefEngine.allActions[53]
                    "CARPLAY_SPIN_AVATAR" -> BotMischiefEngine.allActions[54]
                    "UI_EXPLODE" -> BotMischiefEngine.allActions[55]
                    "BUTTONS_FALL_OUT" -> BotMischiefEngine.allActions[56]
                    "SCRAMBLE_LAYOUT" -> BotMischiefEngine.allActions[57]
                    "EARTHQUAKE_CHAOS" -> BotMischiefEngine.allActions[58]
                    "SPIRAL_VORTEX" -> BotMischiefEngine.allActions[59]
                    "CARPLAY_UI_EXPLODE" -> BotMischiefEngine.allActions[60]
                    "CARPLAY_BUTTONS_DROP" -> BotMischiefEngine.allActions[61]
                    "CARPLAY_SWAP_PANELS" -> BotMischiefEngine.allActions[62]
                    "CARPLAY_VORTEX" -> BotMischiefEngine.allActions[63]
                    else -> if (kind.startsWith("ID:")) {
                        val id = kind.substringAfter("ID:").toIntOrNull()?.coerceIn(0, BotMischiefEngine.allActions.lastIndex)
                        if (id != null) BotMischiefEngine.allActions[id] else BotMischiefEngine.pickNextDailyAction(this, service.carplayServer.isConnected)
                    } else {
                        BotMischiefEngine.pickNextDailyAction(this, service.carplayServer.isConnected)
                    }
                }
                service.triggerMischief(action, silent = true)
            }
        }
    }

    private fun runBackgroundLearningIfNeeded(service: LilyScannerService) {
        val prefs = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
        val key = prefs.getString("gemini_api_key", "")?.trim().orEmpty()
        if (key.isEmpty()) return
        val model = prefs.getString("gemini_model", GeminiClient.DEFAULT_MODEL)?.trim().orEmpty()
            .ifEmpty { GeminiClient.DEFAULT_MODEL }

        val now = System.currentTimeMillis()
        val pending = service.voiceDb.unresolvedPhrases(5)
        val lastPendingMs = prefs.getLong("last_pending_learn_ms", 0L)
        if (pending.isNotEmpty() && now - lastPendingMs > 30 * 60_000L) {
            prefs.edit().putLong("last_pending_learn_ms", now).apply()
            val listText = pending.joinToString("\n") { "- $it" }
            val prompt = "Eres Alice, alma atrapada en el Android de tu mejor amiga Lily en su Suzuki Vitara 2008 (mexicana, pícara, medio grosera de compas). " +
                "Responde cada frase pendiente en 1 línea exacta con formato: frase => respuesta corta hablada (sin markdown). Frases:\n$listText"
            GeminiClient.askDetailed(key, prompt, model) { out, err ->
                if (!out.isNullOrBlank()) {
                    var learnedCount = 0
                    out.lines().forEach { line ->
                        val parts = line.split("=>", limit = 2)
                        if (parts.size == 2) {
                            val q = parts[0].trim(' ', '-', '*', '"', '\'')
                            val a = parts[1].trim(' ', '"', '\'')
                            val qNorm = normalize(q)
                            if (qNorm.isNotBlank() && a.isNotBlank()) {
                                service.voiceDb.saveVoiceRule(q, qNorm, a, source = "GEMINI_AUTO")
                                service.voiceDb.markLogResolved(q, a)
                                learnedCount++
                            }
                        }
                    }
                    if (learnedCount > 0) {
                        service.logEvent("Auto-learn OK: $learnedCount frases aprendidas ($model)")
                        mainHandler.post {
                            Toast.makeText(this, "Alice aprendió $learnedCount frases pendientes con Gemini", Toast.LENGTH_SHORT).show()
                        }
                    }
                } else if (!err.isNullOrBlank()) {
                    service.logEvent("Auto-learn Gemini ERROR: $err")
                }
            }
            return
        }

        // Automejora periódica cuidando tokens (1 vez cada 4 horas máximo)
        val lastSelfMs = prefs.getLong("last_self_learn_ms", 0L)
        if (now - lastSelfMs > 4 * 60 * 60_000L) {
            prefs.edit().putLong("last_self_learn_ms", now).apply()
            val snapshot = AppStateBridge.buildGeminiContextSnapshot(this, service)
            val selfPrompt = "Eres Alice en la Vitara 2008 de Lily. Contexto:\n$snapshot\n" +
                "Automejora (cuidando tokens): genera 4 pares nuevos de comandos/reacciones útiles (pueden incluir [CMD:CLONE_AVATAR:4], [CMD:DBZ_AURA:1], [CMD:ASCII_SHAPE:mandelbrot|1], [CMD:UI_COLOR:#2DE2E6|1200], [CMD:TRIP_SUMMARY], [CMD:TRIGGER_PHYSICS_CHAOS], [CMD:SET_VAR:...]) y 1 nota corta para NotasApp.\n" +
                "Formato exacto (sin markdown):\n" +
                "frase => respuesta_con_o_sin_CMD\n" +
                "NOTA: texto corto de aprendizaje o preferencia para recordar"
            GeminiClient.askDetailed(key, selfPrompt, model) { out, err ->
                if (!out.isNullOrBlank()) {
                    var added = 0
                    out.lines().forEach { line ->
                        val trimmed = line.trim()
                        if (trimmed.startsWith("NOTA:", ignoreCase = true)) {
                            val noteText = trimmed.substringAfter(":").trim()
                            if (noteText.isNotEmpty()) {
                                val cur = AppStateBridge.getAppOverviewNote(this)
                                AppStateBridge.saveAppOverviewNote(this, "$cur\n- [Auto]: $noteText")
                            }
                        } else {
                            val parts = trimmed.split("=>", limit = 2)
                            if (parts.size == 2) {
                                val q = parts[0].trim(' ', '-', '*', '"', '\'')
                                val a = parts[1].trim(' ', '"', '\'')
                                val qNorm = normalize(q)
                                if (qNorm.isNotBlank() && a.isNotBlank()) {
                                    service.voiceDb.saveVoiceRule(
                                        q, qNorm, a,
                                        source = "GEMINI_SELF",
                                        changedBy = "GEMINI_SELF",
                                        changeNote = "Automejora periódica"
                                    )
                                    added++
                                }
                            }
                        }
                    }
                    if (added > 0) service.logEvent("Self-learn OK: $added reglas + nota ($model)")
                } else if (!err.isNullOrBlank()) {
                    service.logEvent("Self-learn Gemini ERROR: $err")
                }
            }
        }
    }

    private data class HydratedLearnedRule(val reply: String, val blockedReason: String?)

    private fun hydrateLearnedRuleWithContext(
        reply: String,
        tags: List<String>,
        service: LilyScannerService
    ): HydratedLearnedRule {
        val server = service.carplayServer
        val carplayConnected = server.isConnected
        val requiresCarplay = tags.any { rawTag ->
            val u = rawTag.trim().uppercase(Locale.ROOT)
            u in setOf("PLAY", "PAUSE", "TOGGLE", "NEXT", "PREV", "TRACK_FACT", "DJ_DROP", "AVATAR_TO_CARPLAY") ||
                u.startsWith("VOL:") || u.startsWith("PLAY_SONG:") ||
                u.startsWith("MISCHIEF:CARPLAY") || u == "MISCHIEF:PAUSE_PRANK" || u == "MISCHIEF:DUCK_PRANK"
        }
        if (requiresCarplay && !carplayConnected) {
            return HydratedLearnedRule("", "El CarPlay no está enlazado ahorita, no puedo controlar el estéreo.")
        }
        if (tags.any { it.trim().equals("AVATAR_TO_SCANNER", ignoreCase = true) } && service.isAvatarOnScanner) {
            return HydratedLearnedRule("", "Ya estoy aquí en tu celular, Lily.")
        }
        if (tags.any { it.trim().equals("AVATAR_TO_CARPLAY", ignoreCase = true) } && !service.isAvatarOnScanner && carplayConnected) {
            return HydratedLearnedRule("", "Ya estoy en la pantalla del CarPlay.")
        }
        val tel = service.latestTelemetry
        val hydrated = reply
            .replace("{song}", service.currentSongTitle)
            .replace("{vol}", "${server.currentVolume}%")
            .replace("{temp}", "${tel.coolantC ?: "--"}°C")
            .replace("{speed}", "${tel.speedKmh ?: 0} km/h")
        return HydratedLearnedRule(hydrated, null)
    }

    private fun smartLocalBotReply(cmd: String, service: LilyScannerService): Pair<String, Boolean> {
        val tel = service.latestTelemetry
        val server = service.carplayServer
        val timeStr = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())
        return when {
            cmd.contains("carplay") || cmd.contains("enlazado") || cmd.contains("conectado") || cmd.contains("estereo") ->
                if (server.isConnected) {
                    val state = if (service.isSongPlaying) "sonando ${service.currentSongTitle}" else "en pausa (${service.currentSongTitle})"
                    "CarPlay enlazado con ${service.availableTracks.size} rolas, volumen al ${server.currentVolume}% y ahorita está $state." to true
                } else {
                    "El CarPlay está desconectado ahorita, no hay enlace con el estéreo." to true
                }
            (cmd.contains("que") && (cmd.contains("cancion") || cmd.contains("rola") || cmd.contains("suena") || cmd.contains("escuchando"))) ->
                if (server.isConnected) {
                    val state = if (service.isSongPlaying) "Está sonando" else "Está en pausa"
                    "$state ${service.currentSongTitle}, con el volumen al ${server.currentVolume}%." to true
                } else {
                    "No tengo CarPlay enlazado ahorita para saber qué rola suena." to true
                }
            cmd.contains("cuanto volumen") || cmd.contains("que volumen") ->
                if (server.isConnected) {
                    "El volumen del CarPlay está al ${server.currentVolume} por ciento." to true
                } else {
                    "El CarPlay no está enlazado ahorita." to true
                }
            cmd.contains("donde estas") || cmd.contains("donde andas") ->
                if (service.isAvatarOnScanner) {
                    "Aquí estoy metida en tu Galaxy Ultra, Lily." to true
                } else {
                    "Ando allá en la pantalla del CarPlay en el estéreo." to true
                }
            cmd.contains("que hiciste") || cmd.contains("que moviste") || cmd.contains("que hizo gemini") ||
                cmd.contains("ultimas acciones") || cmd.contains("que paso") -> {
                val recent = service.getRecentActionsContext(4)
                if (recent == "ninguna") {
                    "Ahorita no he hecho ningún movimiento reciente." to true
                } else {
                    "Lo último que movimos fue: $recent." to true
                }
            }
            cmd.contains("repite lo") || cmd.contains("haz lo ultimo") || cmd.contains("hazlo otra vez") ||
                cmd.contains("repite eso") -> {
                val savedTags = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
                    .getString("last_gemini_tags", "")?.trim().orEmpty()
                if (savedTags.isEmpty()) {
                    "Todavía no tengo ninguna acción reciente de Gemini para repetir." to true
                } else {
                    val tags = savedTags.split("|").filter { it.isNotBlank() }
                    val check = hydrateLearnedRuleWithContext("", tags, service)
                    if (check.blockedReason != null) {
                        check.blockedReason to true
                    } else {
                        for (t in tags) executeGeminiCommandTag(t, service, hasSpokenMainReply = true)
                        "Va, repetí la última acción que dejó Gemini." to true
                    }
                }
            }
            cmd.contains("hola") || cmd.contains("buenos dias") || cmd.contains("buenas tardes") || cmd.contains("buenas noches") ->
                "¡Qué onda! Aquí lista en la Vitara, ¿qué rola ponemos o a dónde vamos?" to true
            cmd.contains("como estas") || cmd.contains("que tal") || cmd.contains("como andas") ->
                "Al cien, cuidando el motor en ${tel.coolantC ?: "--"} grados y lista para el chisme." to true
            cmd.contains("que hora") || cmd.contains("la hora") ->
                "Son las $timeStr." to true
            cmd.contains("quien eres") || cmd.contains("tu nombre") ->
                "Soy Alice, atrapada aquí en tu sistema Android pa' aguantar tus rolas y cuidar la Vitara, Lily." to true
            cmd.contains("chiste") || cmd.contains("cuentame algo") ->
                "¿Qué le dice un semáforo a otro? No me mires que me pongo rojo. Ya sé, malísimo, mejor pon música." to true
            cmd.contains("gracias") ->
                "De nada, pa' eso estamos en cabina." to true
            cmd.contains("aburrido") || cmd.contains("sueno") ->
                "¿Aburrido? Ahorita te pongo una rola buena o te echo una travesura para que despiertes." to true
            cmd.contains("velocidad") || cmd.contains("a cuanto vamos") ->
                "Vamos a ${tel.speedKmh ?: 0} kilómetros por hora." to true
            cmd.contains("bateria") || cmd.contains("voltaje") ->
                "La batería marca ${tel.batteryV ?: "--"} voltios." to true
            else -> {
                val fallbacks = listOf(
                    "Te escuché decir \"$cmd\", pero todavía no me sé ese truco. Lo guardé en mi base para aprenderlo.",
                    "Anotado en mi libreta SQLite eso de \"$cmd\". Si me pones mi llave de Gemini te contesto hasta de filosofía.",
                    "Mmm, eso de \"$cmd\" me agarró en curva. ¿Quieres música, temperatura o que abramos Maps?"
                )
                fallbacks[(System.currentTimeMillis() % fallbacks.size).toInt()] to false
            }
        }
    }

    private fun extractZoneQuery(cmd: String): String {
        val prefixes = listOf(
            "busca que dicen las noticias de ", "que dicen las noticias de ",
            "busca noticias de ", "dame las noticias de ", "noticias de ",
            "noticias en ", "que pasa en ", "como esta el trafico en ", "trafico en "
        )
        for (p in prefixes) {
            if (cmd.contains(p)) return cmd.substringAfter(p).trim()
        }
        return cmd.replace("noticias", "").replace("busca", "").trim()
    }

    private fun extractMapsDestination(raw: String, normCmd: String): String {
        val triggers = listOf(
            "buscame esta direccion para llegar ahi ", "buscame esta direccion para llegar a ",
            "buscame esta direccion ", "buscame la direccion ", "como llegar a ",
            "llevame a ", "abre maps ", "google maps ", "navega a ", "ruta a "
        )
        for (t in triggers) {
            if (normCmd.contains(t)) {
                val idx = normCmd.indexOf(t) + t.length
                if (idx < raw.length) {
                    return raw.substring(idx)
                        .replace(Regex("para llegar ahi$", RegexOption.IGNORE_CASE), "")
                        .trim()
                }
            }
        }
        return raw.replace(Regex("(?i)(buscame|esta|direccion|para llegar ahi|google maps|maps)"), "").trim()
    }

    private fun openGoogleMaps(destination: String, silent: Boolean = false) {
        if (!silent) {
            svc()?.speak("Abriendo Google Maps rumbo a $destination.")
            showVoicePopup("Google Maps", "Navegando hacia:\n«$destination»", confirmTrack = null)
        }
        val encoded = URLEncoder.encode(destination, "UTF-8")
        val navIntent = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$encoded")).apply {
            setPackage("com.google.android.apps.maps")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            startActivity(navIntent)
        }.onFailure {
            val geoIntent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$encoded")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { startActivity(geoIntent) }
                .onFailure { Toast.makeText(this, "No se encontró Google Maps", Toast.LENGTH_SHORT).show() }
        }
    }

    private fun fetchAndSpeakNews(zone: String) {
        val service = svc() ?: return
        showVoicePopup("Buscando noticias...", "Consultando noticias de:\n«$zone»", confirmTrack = null)
        NewsFetcher.fetchNews(zone) { report ->
            mainHandler.post {
                showVoicePopup("Noticias: $zone", report, confirmTrack = null)
                service.speak(report)
            }
        }
    }

    private fun extractSongQuery(cmd: String): String {
        val prefixes = listOf(
            "ponme la rola de ", "ponme la cancion de ", "pon la rola de ",
            "pon la cancion de ", "ponme la rola ", "pon la rola ",
            "ponme ", "reproduce ", "toca ", "pon ", "busca "
        )
        for (p in prefixes) {
            if (cmd.startsWith(p)) return cmd.removePrefix(p).trim()
        }
        return cmd
    }

    private fun fetchAndSpeakTrackFact() {
        val service = svc() ?: return
        val title = service.currentSongTitle
        if (title.isBlank() || title.contains("Sin pista", ignoreCase = true)) {
            val msg = "No hay ninguna canción sonando ahorita para buscar su dato."
            showVoicePopup("Dato de la rola", msg, confirmTrack = null)
            service.speak(msg)
            return
        }
        val cached = service.voiceDb.getCachedTrackFact(title)
        if (!cached.isNullOrBlank()) {
            showVoicePopup("Dato de la rola (SQLite)", cached, confirmTrack = null)
            service.speak(cached)
            return
        }
        val prefs = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
        val key = prefs.getString("gemini_api_key", "")?.trim().orEmpty()
        val model = prefs.getString("gemini_model", GeminiClient.DEFAULT_MODEL)?.trim().orEmpty()
            .ifEmpty { GeminiClient.DEFAULT_MODEL }
        if (key.isBlank()) {
            val msg = "Los datos de las rolas los saca Gemini. Pon tu token en el botón IA."
            showVoicePopup("Falta token IA", msg, confirmTrack = null)
            service.speak(msg)
            return
        }
        showVoicePopup("Buscando dato con Gemini...", "Consultando sobre:\n«$title»", confirmTrack = null)
        GeminiClient.askDetailed(key, "Dame un dato curioso breve (1 o 2 frases) sobre la canción o artista: $title", model) { reply, err ->
            mainHandler.post {
                if (!reply.isNullOrBlank()) {
                    service.voiceDb.saveTrackFact(title, reply)
                    showVoicePopup("Dato de la rola ($model)", reply, confirmTrack = null)
                    service.speak(reply)
                } else {
                    val errText = err ?: "error desconocido"
                    service.logEvent("Dato rola Gemini ERROR: $errText")
                    showVoicePopup("Error Gemini", errText, confirmTrack = null)
                    service.speak(spokenErrorForGemini(errText))
                }
            }
        }
    }

    private fun showGeminiKeyDialog() {
        val prefs = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
        val cachedRaw = prefs.getString("gemini_models_cache", "")?.trim().orEmpty()
        val modelIds = if (cachedRaw.isNotEmpty()) {
            cachedRaw.split(",").filter { it.isNotBlank() }.toMutableList()
        } else {
            GeminiClient.AVAILABLE_MODELS.toMutableList()
        }
        val savedModel = prefs.getString("gemini_model", GeminiClient.DEFAULT_MODEL) ?: GeminiClient.DEFAULT_MODEL
        if (savedModel.isNotBlank() && savedModel !in modelIds) modelIds.add(0, savedModel)

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(6))
        }
        val lblModel = TextView(this).apply {
            text = "Modelo Gemini (flash-lite = menos costoso):"
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, dp(4))
        }
        val modelRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, modelIds)
        val modelSpinner = Spinner(this).apply {
            this.adapter = adapter
            setSelection(modelIds.indexOf(savedModel).coerceAtLeast(0))
        }
        val input = EditText(this).apply {
            hint = "Pega tu Gemini API Key (AIza...)"
            setText(prefs.getString("gemini_api_key", ""))
        }
        val btnRefresh = Button(this).apply {
            text = "🔄"
            textSize = 13f
            setOnClickListener {
                val k = input.text.toString().trim()
                if (k.isEmpty()) {
                    Toast.makeText(this@MainActivity, "Pega tu token primero para consultar modelos", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                Toast.makeText(this@MainActivity, "Consultando modelos válidos...", Toast.LENGTH_SHORT).show()
                GeminiClient.fetchAvailableModels(k) { liveList, err ->
                    mainHandler.post {
                        if (liveList.isNotEmpty()) {
                            modelIds.clear()
                            modelIds.addAll(liveList)
                            adapter.notifyDataSetChanged()
                            val bestIdx = liveList.indexOfFirst { it.contains("flash-lite") }
                                .let { if (it >= 0) it else 0 }
                            modelSpinner.setSelection(bestIdx)
                            savePref { putString("gemini_models_cache", liveList.joinToString(",")) }
                            Toast.makeText(this@MainActivity, "Modelos actualizados (${liveList.size} válidos)", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(this@MainActivity, "No se pudieron listar: ${err ?: "error"}", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
        }
        modelRow.addView(modelSpinner, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        modelRow.addView(btnRefresh, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        val lblToken = TextView(this).apply {
            text = "Token / API Key:"
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(10), 0, dp(4))
        }
        val db = svc()?.voiceDb ?: VoiceHistoryDb(this)
        val usage = db.getGeminiUsageReport()
        val usageCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.parseColor(if (isDark) "#17132B" else "#F2EEFF"))
                setStroke(dp(1), Color.parseColor(if (isDark) "#39E5B6" else "#0A9C6D"))
                cornerRadius = dp(8).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        }
        usageCard.addView(TextView(this).apply {
            text = "💰 Consumo de Tokens & Cuota (~MXN)"
            textSize = 12.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(if (isDark) "#39E5B6" else "#0A9C6D"))
        })
        usageCard.addView(TextView(this).apply {
            text = String.format(
                Locale.US,
                "Hoy: %d llamadas · %,d tokens · ~\$%.4f MXN\n" +
                    "Total: %d llamadas · %,d tok (in:%,d / out:%,d)\n" +
                    "Costo aprox.: ~\$%.4f MXN (~\$%.5f USD)\n" +
                    "Ref. \$20 MXN/USD · En tier gratuito AI Studio es \$0.",
                usage.callsToday, usage.totalToday, usage.costMxnToday,
                usage.callsAll, usage.totalAll, usage.inAll, usage.outAll,
                usage.costMxnAll, usage.costUsdAll
            )
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor(if (isDark) "#E9E4FF" else "#19142C"))
            setPadding(0, dp(4), 0, dp(6))
        })

        var dlgRef: AlertDialog? = null
        val btnViewTokens = Button(this).apply {
            text = "📊 Ver tabla de tokens (SQLite)"
            isAllCaps = false
            textSize = 11.5f
            setOnClickListener {
                dlgRef?.dismiss()
                showFullSqliteTableViewerDialog("gemini_token_usage")
            }
        }
        usageCard.addView(btnViewTokens)

        container.addView(lblModel)
        container.addView(modelRow)
        container.addView(lblToken)
        container.addView(input)
        container.addView(usageCard)

        val dlg = AlertDialog.Builder(this)
            .setTitle("Configuración IA (Gemini)")
            .setView(container)
            .setPositiveButton("Guardar") { _, _ ->
                val chosenModel = modelIds.getOrElse(modelSpinner.selectedItemPosition) { GeminiClient.DEFAULT_MODEL }
                savePref {
                    putString("gemini_api_key", input.text.toString().trim())
                    putString("gemini_model", chosenModel)
                }
                Toast.makeText(this, "IA guardada ($chosenModel)", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("⚡ Inyectar IA") { _, _ ->
                val chosenModel = modelIds.getOrElse(modelSpinner.selectedItemPosition) { GeminiClient.DEFAULT_MODEL }
                savePref {
                    putString("gemini_api_key", input.text.toString().trim())
                    putString("gemini_model", chosenModel)
                }
                showInjectKnowledgeDialog()
            }
            .setNegativeButton("Cancelar", null)
            .create()
        dlgRef = dlg
        dlg.show()
    }

    private fun showBotLabDialog() {
        val service = svc()
        val usedToday = BotMischiefEngine.getTodayUsedCount(this)
        val voiceCount = service?.voiceDb?.totalCount() ?: 0

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(8))
        }
        val info = TextView(this).apply {
            text = "Travesuras hoy: $usedToday / 100 (auto cada 20-27 min)\nFrases guardadas en SQLite: $voiceCount"
            textSize = 12f
            setPadding(0, 0, 0, dp(8))
        }
        container.addView(info)

        val tabRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(10))
        }
        val tabScannerBtn = Button(this).apply {
            text = "📱 Escáner"
            isAllCaps = false
            textSize = 12.5f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = dp(4)
            }
        }
        val tabCarPlayBtn = Button(this).apply {
            text = "🚗 CarPlay"
            isAllCaps = false
            textSize = 12.5f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = dp(4)
            }
        }
        tabRow.addView(tabScannerBtn)
        tabRow.addView(tabCarPlayBtn)
        container.addView(tabRow)

        val scannerTabContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val carplayTabContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        container.addView(scannerTabContainer)
        container.addView(carplayTabContainer)

        fun selectTab(isCarPlay: Boolean) {
            scannerTabContainer.visibility = if (isCarPlay) View.GONE else View.VISIBLE
            carplayTabContainer.visibility = if (isCarPlay) View.VISIBLE else View.GONE
            tabScannerBtn.alpha = if (isCarPlay) 0.55f else 1f
            tabCarPlayBtn.alpha = if (isCarPlay) 1f else 0.55f
        }
        tabScannerBtn.setOnClickListener { selectTab(false) }
        tabCarPlayBtn.setOnClickListener { selectTab(true) }
        selectTab(false)

        var dlg: AlertDialog? = null
        fun addLabBtn(target: LinearLayout, label: String, onClick: () -> Unit) {
            val b = Button(this).apply {
                text = label
                isAllCaps = false
                textSize = 12.5f
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(6) }
                setOnClickListener {
                    dlg?.dismiss()
                    onClick()
                }
            }
            target.addView(b)
        }

        // --- TAB 1: ESCÁNER (de lo más nuevo arriba a lo más viejo abajo) ---
        addLabBtn(scannerTabContainer, "📊 Visor Completo SQLite (Tablas, Columnas, Paginado)") {
            showFullSqliteTableViewerDialog("voice_rules")
        }
        addLabBtn(scannerTabContainer, "🎲 Probar 7 Efectos Random UI (Bache / Vel)") {
            triggerRandomPhysicsUiChaos("Prueba random de bache/velocidad")
        }
        addLabBtn(scannerTabContainer, "🥱 Probar Aburrimiento + Abrir Mic") {
            svc()?.triggerBoredomAndOpenMic()
        }
        addLabBtn(scannerTabContainer, "🔌 Sonda OBD2 en Tiempo Real (Bridge IA)") {
            val presets = arrayOf(
                "010F | Temp Aire Admisión",
                "0111 | Mariposa TPS %",
                "0142 | Voltaje Módulo Control",
                "ATRV | Voltaje Batería ELM327",
                "010B | Presión MAP",
                "0100 | PIDs Soportados (01-20)",
                "✏️ Escribir PID / AT manual"
            )
            val cmds = arrayOf("010F", "0111", "0142", "ATRV", "010B", "0100", "")
            AlertDialog.Builder(this)
                .setTitle("🔌 Sonda OBD2 en Tiempo Real")
                .setItems(presets) { _, which ->
                    val runProbe: (String, String) -> Unit = { pid, desc ->
                        val s = svc()
                        if (s == null) {
                            Toast.makeText(this, "Servicio OBD no iniciado", Toast.LENGTH_SHORT).show()
                        } else {
                            s.probeObdCommand(pid, desc) { raw, worked ->
                                showTimedObdProbePopup(pid, desc, raw, worked)
                            }
                        }
                    }
                    if (cmds[which].isNotEmpty()) {
                        val desc = presets[which].substringAfter("|").trim()
                        runProbe(cmds[which], desc)
                    } else {
                        val inp = EditText(this).apply { hint = "Ej: 010E, 0120, ATDP" }
                        AlertDialog.Builder(this)
                            .setTitle("Comando OBD2 / AT")
                            .setView(inp)
                            .setPositiveButton("Consultar") { _, _ ->
                                val c = inp.text.toString().trim()
                                if (c.isNotEmpty()) runProbe(c, "Sonda manual $c")
                            }
                            .setNegativeButton("Cancelar", null)
                            .show()
                    }
                }
                .setNegativeButton("Cerrar", null)
                .show()
        }
        addLabBtn(scannerTabContainer, "🎨 Cambiar Colores UI (Cel + CarPlay, Temporal)") {
            val names = arrayOf("💖 Neon Magenta (#FF2A6D)", "💠 Electric Cyan (#2DE2E6)", "⚡ Cyber Gold (#FFD166)", "🔮 Ultraviolet (#C77DFF)", "💚 Matrix Green (#00FF41)")
            val hexes = arrayOf("#FF2A6D", "#2DE2E6", "#FFD166", "#C77DFF", "#00FF41")
            AlertDialog.Builder(this)
                .setTitle("🎨 Color Temporal en Ambas UIs (6s)")
                .setItems(names) { _, which ->
                    applyTemporaryUiColorShift(hexes[which], 6_000L, syncCarplay = true)
                    Toast.makeText(this, "Color aplicado 6s (luego regresa al tema)", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("Cerrar", null)
                .show()
        }
        val freqUiOn = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE).getBoolean("freq_ui_colors_enabled", true)
        addLabBtn(scannerTabContainer, "🌈 Colores UI por Frecuencias: ${if (freqUiOn) "ON" else "OFF"}") {
            val next = !getSharedPreferences("lilyxm7", Context.MODE_PRIVATE).getBoolean("freq_ui_colors_enabled", true)
            savePref { putBoolean("freq_ui_colors_enabled", next) }
            Toast.makeText(this, "Colores UI por frecuencias: ${if (next) "ACTIVO" else "PAUSADO"}", Toast.LENGTH_SHORT).show()
        }
        addLabBtn(scannerTabContainer, "⚡ Aura Dragon Ball (SSJ / Blue / Ultra Instinto)") {
            val opts = arrayOf("🟡 Super Saiyajin (Dorado)", "🔵 SSJ Blue (Cian)", "⚪ Ultra Instinto", "❌ Apagar Aura Ki")
            AlertDialog.Builder(this)
                .setTitle("⚡ Aura de Poder Dragon Ball")
                .setItems(opts) { _, which ->
                    val on = which < 3
                    val lvl = (which + 1).coerceIn(1, 3)
                    val s = svc()
                    val onScanner = s?.isAvatarOnScanner != false
                    if (onScanner) {
                        invaderOverlay.visibility = View.VISIBLE
                        invaderSkullView.visibility = View.VISIBLE
                        invaderSkullView.setDragonBallAura(on, lvl)
                    } else {
                        s?.carplayServer?.sendCommand("DBZ_AURA|${if (on) 1 else 0}|$lvl")
                        Toast.makeText(this, "Aura DBZ enviada al Avatar en CarPlay", Toast.LENGTH_SHORT).show()
                    }
                    if (on) {
                        MidiFeedback.playVortexSpin()
                        triggerPhoneVibratePattern(longArrayOf(0L, 140L, 45L, 220L))
                    }
                }
                .setNegativeButton("Cerrar", null)
                .show()
        }
        addLabBtn(scannerTabContainer, "🌀 Fractales & Formas ASCII (Materializar / Aventar)") {
            val titles = AsciiShapeGenerator.catalog.map { "🚀 ${it.title}" }.toTypedArray()
            AlertDialog.Builder(this)
                .setTitle("🌀 Elige Fractal o Forma ASCII")
                .setItems(titles) { _, which ->
                    val spec = AsciiShapeGenerator.catalog[which]
                    triggerAsciiShape(spec.key, throwOut = true)
                    Toast.makeText(this, "Materializando y aventando: ${spec.title}", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("Cerrar", null)
                .show()
        }
        addLabBtn(scannerTabContainer, "🎭 Clones: Adivina Quién Soy (Ambos)") {
            val s = svc()
            val onScanner = s?.isAvatarOnScanner != false
            if (onScanner) {
                invaderOverlay.visibility = View.VISIBLE
                invaderSkullView.visibility = View.VISIBLE
                invaderSkullView.replayMaterialize()
                invaderSkullView.spawnClones(5, 9_500L)
            } else {
                s?.carplayServer?.sendCommand("CLONE_GUESS|5")
            }
            MidiFeedback.playVortexSpin()
            s?.speak("¡Adivina quién de todas soy la Alice verdadera, Lily!")
        }
        addLabBtn(scannerTabContainer, "🎭 Clonar Avatar (Multi-Clones)") {
            val opts = arrayOf("2 clones", "4 clones", "6 clones", "8 clones (caos)", "Quitar clones")
            val counts = intArrayOf(2, 4, 6, 8, 0)
            AlertDialog.Builder(this)
                .setTitle("🎭 Clonar Avatar en Pantalla")
                .setItems(opts) { _, which ->
                    val n = counts[which]
                    val s = svc()
                    val onScanner = s?.isAvatarOnScanner != false
                    if (onScanner) {
                        invaderOverlay.visibility = View.VISIBLE
                        invaderSkullView.visibility = View.VISIBLE
                        invaderSkullView.spawnClones(n, 9_500L)
                    } else {
                        s?.carplayServer?.sendCommand("CLONE_AVATAR|$n")
                        Toast.makeText(this, "Clones enviados al Avatar en CarPlay", Toast.LENGTH_SHORT).show()
                    }
                    if (n > 0) MidiFeedback.playVortexSpin()
                }
                .setNegativeButton("Cerrar", null)
                .show()
        }
        addLabBtn(scannerTabContainer, "🏎 Fuerzas G: Simular Frenón / Curva / Bache") {
            val opts = arrayOf("🛑 Frenón brusco", "↪️ Curva cerrada derecha", "↩️ Curva cerrada izquierda", "🕳 Bache fuerte")
            AlertDialog.Builder(this)
                .setTitle("🏎 Simular Fuerzas G")
                .setItems(opts) { _, which ->
                    when (which) {
                        0 -> triggerGForceReaction(0f, 1.3f, 0.2f, "¡Frenón brusco simulado!")
                        1 -> triggerGForceReaction(1.35f, 0.1f, 0f, "¡Curva cerrada a la derecha!")
                        2 -> triggerGForceReaction(-1.35f, 0.1f, 0f, "¡Curva cerrada a la izquierda!")
                        else -> triggerGForceReaction(0.2f, 0.2f, 1.4f, "¡Pinche bache simulado!")
                    }
                }
                .setNegativeButton("Cerrar", null)
                .show()
        }
        val gLiveOn = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE).getBoolean("gforce_live_enabled", true)
        addLabBtn(scannerTabContainer, "📡 Sensor Fuerzas G en Vivo: ${if (gLiveOn) "ON" else "OFF"}") {
            val next = !getSharedPreferences("lilyxm7", Context.MODE_PRIVATE).getBoolean("gforce_live_enabled", true)
            savePref { putBoolean("gforce_live_enabled", next) }
            Toast.makeText(this, "Fuerzas G en vivo: ${if (next) "ACTIVO" else "PAUSADO"}", Toast.LENGTH_SHORT).show()
        }
        addLabBtn(scannerTabContainer, "💥 Probar Explosión MIDI + Vibración") {
            MidiFeedback.playExplosion(0.8f)
            triggerPhoneVibratePattern(longArrayOf(0L, 200L, 50L, 320L))
        }
        addLabBtn(scannerTabContainer, "📳 Configurar Vibración (Intensidad / Duración)") {
            val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(10), dp(16), dp(4)) }
            val lblAmp = TextView(this).apply { text = "Intensidad: ${currentVibIntensity()}%"; textSize = 13f }
            val sbAmp = SeekBar(this).apply {
                max = 90
                progress = (currentVibIntensity() - 10).coerceIn(0, 90)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) { lblAmp.text = "Intensidad: ${p + 10}%" }
                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) {}
                })
            }
            val lblDur = TextView(this).apply { text = "Escala de duración: ${currentVibDurationScale()}%"; textSize = 13f }
            val sbDur = SeekBar(this).apply {
                max = 200
                progress = (currentVibDurationScale() - 50).coerceIn(0, 200)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, f: Boolean) { lblDur.text = "Escala de duración: ${p + 50}%" }
                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) {}
                })
            }
            box.addView(lblAmp); box.addView(sbAmp); box.addView(lblDur); box.addView(sbDur)
            AlertDialog.Builder(this)
                .setTitle("📳 Control de Vibración")
                .setView(box)
                .setPositiveButton("Guardar y Probar") { _, _ ->
                    val amp = sbAmp.progress + 10
                    val dur = sbDur.progress + 50
                    savePref { putInt("vib_intensity", amp); putInt("vib_duration_scale", dur) }
                    MidiFeedback.playBounceBoing()
                    triggerPhoneVibratePattern(longArrayOf(0L, 140L, 60L, 220L), amp, dur)
                }
                .setNegativeButton("Cancelar", null)
                .show()
        }
        addLabBtn(scannerTabContainer, "🏓 Ping-Pong Dual-Screen (Texto Grande + ASCII)") {
            val s = svc()
            val prefs = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
            val key = prefs.getString("gemini_api_key", "")?.trim().orEmpty()
            val model = prefs.getString("gemini_model", GeminiClient.DEFAULT_MODEL)?.trim().orEmpty()
                .ifEmpty { GeminiClient.DEFAULT_MODEL }
            val fallbackPhrases = listOf(
                "¡Órale CarPlay! Ahí te va este recado volando desde el S25 Ultra 🏓",
                "¡Ey estéreo! ¿Si estás jalando chido o te mando refuerzos? 🚗💨",
                "¡Cambio y fuera desde tu cel hasta la pantalla de la Vitara! ⚡",
                "¡Ponte trucha Lily, que los textos ya cruzan de pantalla a pantalla! 🔥"
            )
            val launchMsg: (String, String) -> Unit = { title, text ->
                if (::fallingDialogueView.isInitialized) {
                    fallingDialogueView.launchPingPongToCarplay(title, text)
                }
                s?.sendPingPongToCarplay(text)
            }
            if (key.isNotEmpty()) {
                val song = s?.currentSongTitle ?: "sin pista"
                val spd = s?.latestTelemetry?.speedKmh ?: 0
                val p = "Eres Alice en la Vitara de Lily (rola: '$song', velocidad: $spd km/h). " +
                    "Escribe 1 frase cortita (máx 12 palabras), graciosa y pícara para aventarla volando del celular a la pantalla del CarPlay."
                Toast.makeText(this, "Pidiendo frase Ping-Pong a Gemini...", Toast.LENGTH_SHORT).show()
                GeminiClient.askDetailed(key, p, model) { reply, _ ->
                    mainHandler.post {
                        val txt = reply?.trim()?.takeIf { it.isNotEmpty() } ?: fallbackPhrases.random()
                        launchMsg("gemini -> carplay", txt)
                    }
                }
            } else {
                launchMsg("ping-pong -> carplay", fallbackPhrases.random())
            }
        }
        addLabBtn(scannerTabContainer, "🔥 Simular Aura Turbo / Calor (55km/h · 87°C)") {
            invaderSkullView.setObdAura(2900, 62, 88)
            invaderSkullView.setClipOverride("idle", listOf("idle_angry01"), "AUTO")
            svc()?.carplayServer?.sendCommand("OBD_AURA|2900|62|88")
            mainHandler.postDelayed({
                val t = svc()?.latestTelemetry
                invaderSkullView.setObdAura(t?.rpm, t?.speedKmh, t?.coolantC)
                invaderSkullView.clearClipOverride("idle")
                svc()?.carplayServer?.sendCommand("OBD_AURA|${t?.rpm ?: 0}|${t?.speedKmh ?: 0}|${t?.coolantC ?: 0}")
            }, 5_000L)
        }
        addLabBtn(scannerTabContainer, "📓 Resumen del Viaje (Caja Negra)") {
            svc()?.speakTripSummaryWithGemini()
        }
        addLabBtn(scannerTabContainer, "📍 Guardar Recuerdo Aquí (Geo)") {
            val lat = LocationContextHelper.lastLat
            val lon = LocationContextHelper.lastLon
            if (lat == null || lon == null) {
                Toast.makeText(this, "Aún no hay coordenadas GPS", Toast.LENGTH_SHORT).show()
            } else {
                val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(8), dp(14), 0) }
                val pIn = EditText(this).apply { hint = "Nombre del lugar (ej: Tacos el Güero)" }
                val mIn = EditText(this).apply { hint = "Recuerdo (ej: Aquí nos reímos del tráfico)" }
                box.addView(pIn); box.addView(mIn)
                AlertDialog.Builder(this).setTitle("📍 Guardar Geo-Recuerdo").setView(box)
                    .setPositiveButton("Guardar") { _, _ ->
                        val pl = pIn.text.toString().trim().ifEmpty { "Punto Vitara" }
                        val mm = mIn.text.toString().trim()
                        if (mm.isNotEmpty()) {
                            val s = svc()
                            (s?.voiceDb ?: VoiceHistoryDb(this)).saveGeoMemory(lat, lon, pl, mm, s?.currentSongTitle.orEmpty())
                            Toast.makeText(this, "Recuerdo guardado en $pl", Toast.LENGTH_SHORT).show()
                        }
                    }.setNegativeButton("Cancelar", null).show()
            }
        }
        addLabBtn(scannerTabContainer, "🎉 Lluvia / Explosión de Emojis") {
            val pats = listOf("RAIN", "EXPLOSION", "FOUNTAIN", "SPIRAL", "FLOAT")
            val sets = listOf("LOVE", "PARTY", "SYNTH", "ROCK", "CHILL", "HACK")
            val pat = pats[kotlin.random.Random.nextInt(pats.size)]
            val em = sets[kotlin.random.Random.nextInt(sets.size)]
            if (::emojiOverlay.isInitialized) {
                emojiOverlay.bringToFront()
                emojiOverlay.launch(pat, em)
            }
            svc()?.carplayServer?.let { if (it.isConnected) it.sendCommand("EMOJI_FX|$pat|$em") }
            Toast.makeText(this, "Emojis: $pat ($em)", Toast.LENGTH_SHORT).show()
        }
        addLabBtn(scannerTabContainer, "🔤 Cambiar símbolos ASCII (Avatar/Álbum/Formas)") {
            val presets = listOf("CYBER", "RUNES", "KATANA", "HEARTS", "BINARY", "CLASSIC")
            val cur = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE).getString("ascii_charset", "CLASSIC") ?: "CLASSIC"
            val next = presets[(presets.indexOf(cur.uppercase(Locale.ROOT)) + 1) % presets.size]
            savePref { putString("ascii_charset", next) }
            if (::invaderSkullView.isInitialized) invaderSkullView.setAsciiSymbolPreset(next)
            if (::asciiBackdrop.isInitialized) asciiBackdrop.setAsciiSymbolPreset(next)
            svc()?.carplayServer?.sendCommand("ASCII_CHARSET|$next")
            Toast.makeText(this, "Símbolos ASCII: $next", Toast.LENGTH_SHORT).show()
        }
        addLabBtn(scannerTabContainer, "🎲 Lanzar acción random (no repite hoy)") {
            val action = BotMischiefEngine.pickNextDailyAction(this, svc()?.carplayServer?.isConnected == true)
            svc()?.triggerMischief(action)
        }
        addLabBtn(scannerTabContainer, "💥 Explosión Total de UI") {
            svc()?.triggerMischief(BotMischiefEngine.allActions[55])
        }
        addLabBtn(scannerTabContainer, "🌧 Lluvia de Botones UI") {
            svc()?.triggerMischief(BotMischiefEngine.allActions[56])
        }
        addLabBtn(scannerTabContainer, "🔀 Revolver Posiciones UI") {
            svc()?.triggerMischief(BotMischiefEngine.allActions[57])
        }
        addLabBtn(scannerTabContainer, "🌀 Vórtice Espiral UI") {
            svc()?.triggerMischief(BotMischiefEngine.allActions[59])
        }
        addLabBtn(scannerTabContainer, "📉 Caer controles UI (gravedad)") {
            svc()?.triggerMischief(BotMischiefEngine.allActions[1])
        }
        addLabBtn(scannerTabContainer, "👻 Bug fantasma: desaparecer widget") {
            svc()?.triggerMischief(BotMischiefEngine.allActions[2])
        }
        addLabBtn(scannerTabContainer, "🌋 Glitch + Vuelta 360°") {
            svc()?.triggerMischief(BotMischiefEngine.allActions[5])
            mainHandler.postDelayed({ svc()?.triggerMischief(BotMischiefEngine.allActions[6]) }, 1200L)
        }
        addLabBtn(scannerTabContainer, "💚 Sobrecarga Matrix en Escáner") {
            svc()?.triggerMischief(BotMischiefEngine.allActions[8])
        }
        addLabBtn(scannerTabContainer, "📳 Vibrar el Escáner (travesura)") {
            svc()?.triggerMischief(BotMischiefEngine.allActions[18])
        }
        addLabBtn(scannerTabContainer, "🛠 Restaurar controles UI") {
            restoreUiControls()
        }
        addLabBtn(scannerTabContainer, "⚡ Inyectar Conocimiento con Gemini") {
            showInjectKnowledgeDialog()
        }
        addLabBtn(scannerTabContainer, "📚 Base SQLite (CRUD: Aprendido / Radio / Datos)") {
            showSqliteCrudDialog()
        }
        addLabBtn(scannerTabContainer, "🔎 Inspector Estado & SQLite (Bridge IA)") {
            showStateAndDbInspectorDialog()
        }
        addLabBtn(scannerTabContainer, "📋 Elegir de las 100 acciones") {
            showAllMischiefActionsDialog()
        }
        addLabBtn(scannerTabContainer, "📰 Probar Chequeo de Noticias (CDMX)") {
            fetchAndSpeakNews("Ciudad de México")
        }
        addLabBtn(scannerTabContainer, "⚡ Glitch Módem en el Avatar") {
            invaderSpeechText.text = "Glitch de módem activo en el Avatar"
            invaderSkullView.setMusicDance(true, "edm")
            invaderSkullView.setModemSoundActive(true)
            invaderOverlay.alpha = 1f
            invaderOverlay.scaleX = 1f
            invaderOverlay.scaleY = 1f
            invaderOverlay.visibility = View.VISIBLE
            mainHandler.postDelayed({ invaderSkullView.setModemSoundActive(false) }, 5_000L)
        }
        addLabBtn(scannerTabContainer, "💃 Probar Baile del Avatar por Género") {
            val genres = arrayOf("Rock / Metal", "Electrónica / EDM", "Urbano / Hip-Hop", "Latino / Cumbia / Pop", "Chill / Balada")
            val keys = arrayOf("rock", "edm", "hiphop", "cumbia", "chill")
            AlertDialog.Builder(this)
                .setTitle("Elige género para el Avatar")
                .setItems(genres) { _, which ->
                    invaderSpeechText.text = "Bailando: ${genres[which]} (toca para cerrar)"
                    invaderSkullView.setMusicDance(true, keys[which])
                    invaderOverlay.alpha = 1f
                    invaderOverlay.scaleX = 1f
                    invaderOverlay.scaleY = 1f
                    invaderOverlay.visibility = View.VISIBLE
                }
                .setNegativeButton("Cerrar", null)
                .show()
        }
        addLabBtn(scannerTabContainer, "🎙 Probar Modo Hablando (Zoom Presentadora)") {
            invaderSpeechText.text = "Modo Presentadora de Noticias (toca para cerrar)"
            invaderSkullView.setMusicDance(false, null)
            invaderSkullView.setTalking(true)
            invaderOverlay.alpha = 1f
            invaderOverlay.scaleX = 1f
            invaderOverlay.scaleY = 1f
            invaderOverlay.visibility = View.VISIBLE
            svc()?.speak("Reportando desde la cabina de la Vitara. Temperatura en orden y lista para el camino.")
        }
        addLabBtn(scannerTabContainer, "✨ Re-materializar Avatar (lluvia ASCII)") {
            invaderSpeechText.text = "> materializando avatar ASCII..."
            invaderSkullView.replayMaterialize()
        }
        addLabBtn(scannerTabContainer, "🎭 Avatar aquí: Fijo / Quitar (para probar)") {
            if (invaderSkullView.visibility == View.VISIBLE) {
                invaderSkullView.setMusicDance(false, null)
                invaderSkullView.setTalking(false)
                invaderSkullView.setModemSoundActive(false)
                invaderSkullView.visibility = View.GONE
                invaderSpeechText.visibility = View.GONE
            } else {
                invaderSpeechText.text = "Modo Esperando (toca para cerrar)"
                invaderSpeechText.visibility = View.VISIBLE
                invaderSkullView.setTalking(false)
                invaderSkullView.setMusicDance(false, null)
                invaderOverlay.alpha = 1f
                invaderOverlay.scaleX = 1f
                invaderOverlay.scaleY = 1f
                invaderOverlay.visibility = View.VISIBLE
                invaderSkullView.visibility = View.VISIBLE
            }
        }
        addLabBtn(scannerTabContainer, "💾 Respaldar SQLite (.db completo)") {
            val f = svc()?.voiceDb?.exportFullSqliteBackup(this)
            if (f != null) {
                Toast.makeText(this, "Respaldo guardado: ${f.absolutePath}", Toast.LENGTH_LONG).show()
            }
        }
        addLabBtn(scannerTabContainer, "🗄 Historial de Voz SQLite / Exportar CSV") {
            showVoiceHistoryDialog()
        }

        // --- TAB 2: CARPLAY ---
        addLabBtn(carplayTabContainer, "👾 Invadir Galaxy con Avatar ASCII (CarPlay → S25)") {
            svc()?.triggerMischief(BotMischiefEngine.allActions[0])
        }
        addLabBtn(carplayTabContainer, "🛸 Regresar Avatar al CarPlay (S25 → CarPlay)") {
            svc()?.moveAvatarToCarplay(null)
        }
        addLabBtn(carplayTabContainer, "⚡ Travesura CarPlay: Glitch ASCII") {
            svc()?.triggerMischief(BotMischiefEngine.allActions[15])
        }
        addLabBtn(carplayTabContainer, "💓 Travesura CarPlay: Pulso de Pantalla") {
            svc()?.triggerMischief(BotMischiefEngine.allActions[16])
        }
        addLabBtn(carplayTabContainer, "🎨 Travesura CarPlay: Flash de Color") {
            svc()?.triggerMischief(BotMischiefEngine.allActions[17])
        }
        addLabBtn(carplayTabContainer, "🌀 CarPlay: Vuelta 360° Reproductor") {
            svc()?.triggerMischief(BotMischiefEngine.allActions[46])
        }
        addLabBtn(carplayTabContainer, "📉 CarPlay: Gravedad Controles") {
            svc()?.triggerMischief(BotMischiefEngine.allActions[47])
        }
        addLabBtn(carplayTabContainer, "🐜 CarPlay: Modo Miniatura") {
            svc()?.triggerMischief(BotMischiefEngine.allActions[48])
        }
        addLabBtn(carplayTabContainer, "🙃 CarPlay: De Cabeza 180°") {
            svc()?.triggerMischief(BotMischiefEngine.allActions[49])
        }
        addLabBtn(carplayTabContainer, "🪞 CarPlay: Avatar Espejo") {
            svc()?.triggerMischief(BotMischiefEngine.allActions[50])
        }
        addLabBtn(carplayTabContainer, "🏀 CarPlay: Avatar Rebotando") {
            svc()?.triggerMischief(BotMischiefEngine.allActions[51])
        }
        addLabBtn(carplayTabContainer, "👻 CarPlay: Parpadeo Fantasma") {
            svc()?.triggerMischief(BotMischiefEngine.allActions[52])
        }
        addLabBtn(carplayTabContainer, "🥴 CarPlay: Tablero Mareado") {
            svc()?.triggerMischief(BotMischiefEngine.allActions[53])
        }
        addLabBtn(carplayTabContainer, "💫 CarPlay: Giro 720° Avatar") {
            svc()?.triggerMischief(BotMischiefEngine.allActions[54])
        }
        addLabBtn(carplayTabContainer, "💥 CarPlay: Explosión Total UI") {
            svc()?.triggerMischief(BotMischiefEngine.allActions[60])
        }
        addLabBtn(carplayTabContainer, "🌧 CarPlay: Caída de Botones") {
            svc()?.triggerMischief(BotMischiefEngine.allActions[61])
        }
        addLabBtn(carplayTabContainer, "🔀 CarPlay: Intercambiar Paneles") {
            svc()?.triggerMischief(BotMischiefEngine.allActions[62])
        }
        addLabBtn(carplayTabContainer, "🌀 CarPlay: Vórtice Espiral") {
            svc()?.triggerMischief(BotMischiefEngine.allActions[63])
        }
        addLabBtn(carplayTabContainer, "⏸ Broma CarPlay: Pausar música 3.5s") {
            svc()?.triggerMischief(BotMischiefEngine.allActions[3])
        }
        addLabBtn(carplayTabContainer, "🔉 Broma CarPlay: Bajar volumen temporal") {
            svc()?.triggerMischief(BotMischiefEngine.allActions[4])
        }
        addLabBtn(carplayTabContainer, "🎙 Probar Dato de Locución") {
            fetchAndSpeakTrackFact()
        }
        addLabBtn(carplayTabContainer, "📻 Probar Locución Crash FM (Vitara FM)") {
            svc()?.triggerDjDropNow()
        }
        addLabBtn(carplayTabContainer, "🌊 Probar Ondas Magenta/Cyan (sin CarPlay)") {
            musicVisualizer.visibility = View.VISIBLE
            musicVisualizer.setPlaying(true)
            Toast.makeText(this, "Ondas activadas en tarjeta CarPlay.", Toast.LENGTH_SHORT).show()
        }

        val scroll = android.widget.ScrollView(this).apply { addView(container) }
        dlg = AlertDialog.Builder(this)
            .setTitle("🧪 Lab de Pruebas & Bot")
            .setView(scroll)
            .setNegativeButton("Cerrar", null)
            .show()
    }

    private fun applyAppVariableMutation(key: String, value: String, service: LilyScannerService?) {
        val boolVal = value.equals("true", true) || value == "1" || value.equals("on", true)
        when (key) {
            "dark_mode" -> setAppTheme(boolVal, announce = false)
            "prompt_mode_enabled" -> {
                promptModeEnabled = boolVal
                savePref { putBoolean("prompt_mode_enabled", promptModeEnabled) }
                if (::btnPromptMode.isInitialized) {
                    btnPromptMode.text = if (promptModeEnabled) "🧠 MODO PROMPT: ON (GEMINI)" else "🧠 MODO PROMPT: OFF"
                    stylePromptModeButton()
                }
            }
            "muted" -> {
                muted = boolVal
                savePref { putBoolean("muted", muted) }
                if (::btnMute.isInitialized) btnMute.text = if (muted) "🔇" else "🔊"
            }
            "logs_enabled" -> service?.setLogsEnabled(boolVal)
            "fan_alert_threshold" -> {
                val t = value.toIntOrNull()?.coerceIn(78, 100) ?: return
                fanAlertThreshold = t
                fanOffThreshold = (t - 7).coerceAtLeast(70)
                savePref { putInt("fan_alert_threshold", fanAlertThreshold) }
                if (::thresholdText.isInitialized) {
                    thresholdText.text = "Aviso voz ventilador: $fanAlertThreshold °C  ·  Apagar ≤ $fanOffThreshold °C"
                }
            }
            "ascii_density" -> {
                val d = value.toIntOrNull()?.coerceIn(1, 5) ?: return
                asciiDensity = d
                savePref { putInt("ascii_density", d) }
                if (::invaderSkullView.isInitialized) invaderSkullView.setAsciiDensity(d)
                if (::asciiDensityLabel.isInitialized) asciiDensityLabel.text = "DENS:$d/5"
            }
            "ascii_color_idx" -> {
                val c = value.toIntOrNull()?.coerceIn(0, 4) ?: return
                asciiColorIdx = c
                savePref { putInt("ascii_color_idx", c) }
                if (::invaderSkullView.isInitialized) applyAsciiColorPalette()
            }
            "ascii_zoom_idx" -> {
                val z = value.toIntOrNull()?.coerceIn(0, 4) ?: return
                asciiZoomIdx = z
                savePref { putInt("ascii_zoom_idx", z) }
                val zoomVals = floatArrayOf(0f, 1.0f, 1.45f, 1.85f, 2.25f)
                if (::invaderSkullView.isInitialized) invaderSkullView.setZoomLevel(zoomVals[z])
            }
            "vib_intensity" -> {
                val v = value.toIntOrNull()?.coerceIn(10, 100) ?: return
                savePref { putInt("vib_intensity", v) }
            }
            "vib_duration_scale" -> {
                val v = value.toIntOrNull()?.coerceIn(50, 250) ?: return
                savePref { putInt("vib_duration_scale", v) }
            }
            "freq_ui_colors_enabled" -> {
                savePref { putBoolean("freq_ui_colors_enabled", boolVal) }
            }
            "gforce_live_enabled" -> {
                savePref { putBoolean("gforce_live_enabled", boolVal) }
            }
            "ui_flash_cooldown_sec" -> {
                val v = value.toIntOrNull()?.coerceIn(1, 120) ?: return
                savePref { putInt("ui_flash_cooldown_sec", v) }
            }
            "avatar_hop_interval_sec" -> {
                val v = value.toIntOrNull()?.coerceIn(20, 600) ?: return
                savePref { putInt("avatar_hop_interval_sec", v) }
                service?.rescheduleTimersFromPrefs()
            }
            "music_fx_interval_sec" -> {
                val v = value.toIntOrNull()?.coerceIn(10, 300) ?: return
                savePref { putInt("music_fx_interval_sec", v) }
                service?.rescheduleTimersFromPrefs()
            }
            "mischief_interval_min" -> {
                val v = value.toIntOrNull()?.coerceIn(1, 60) ?: return
                savePref { putInt("mischief_interval_min", v) }
                service?.rescheduleTimersFromPrefs()
            }
        }
        service?.recordRecentAction("Var $key=$value")
    }

    private fun showTimedObdProbePopup(pid: String, desc: String, rawReply: String, worked: Boolean) {
        val statusIcon = if (worked) "✅ JALÓ" else "❌ SIN RESPUESTA"
        val body = "Comando: $pid ($desc)\nEstado: $statusIcon (guardado en BD)\nRespuesta: $rawReply"
        val bgHex = if (isDark) "#0B0914" else "#F6F3FF"
        val borderHex = if (worked) (if (isDark) "#39E5B6" else "#0A9C6D") else "#FF2A6D"
        val textHex = if (isDark) "#E9E4FF" else "#19142C"
        val tv = TextView(this).apply {
            text = "lily@vitara:~$ obd_probe $pid\n\n$body"
            textSize = 13f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor(textHex))
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply {
                setColor(Color.parseColor(bgHex))
                setStroke(dp(2), Color.parseColor(borderHex))
                cornerRadius = dp(8).toFloat()
            }
        }
        val dlg = AlertDialog.Builder(this)
            .setView(tv)
            .setPositiveButton("OK", null)
            .create()
        dlg.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dlg.show()
        mainHandler.postDelayed({
            if (dlg.isShowing && !isFinishing && !isDestroyed) dlg.dismiss()
        }, 6_500L)
    }

    private fun showFullSqliteTableViewerDialog(initialTable: String = "voice_rules") {
        val db = svc()?.voiceDb ?: VoiceHistoryDb(this)
        val tables = db.listAllUserTableNames()
        if (tables.isEmpty()) {
            Toast.makeText(this, "No hay tablas en SQLite", Toast.LENGTH_SHORT).show()
            return
        }
        var currentTable = if (initialTable in tables) initialTable else tables.first()
        var currentSearch = ""
        var currentPage = 0
        val pageSize = 12

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        val tableSpinner = Spinner(this).apply {
            val labels = tables.map { "$it (${db.countTable(it)})" }
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, labels)
            setSelection(tables.indexOf(currentTable).coerceAtLeast(0), false)
        }
        val searchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(4))
        }
        val etSearch = EditText(this).apply {
            hint = "Buscar en cualquier columna..."
            textSize = 12f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnSearch = Button(this).apply { text = "🔍"; textSize = 11f; isAllCaps = false }
        val btnClear = Button(this).apply { text = "✖"; textSize = 11f; isAllCaps = false }
        searchRow.addView(etSearch); searchRow.addView(btnSearch); searchRow.addView(btnClear)

        val pageRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(2), 0, dp(4))
        }
        val btnPrev = Button(this).apply { text = "◀ Ant"; textSize = 11f; isAllCaps = false }
        val tvPageInfo = TextView(this).apply {
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnNext = Button(this).apply { text = "Sig ▶"; textSize = 11f; isAllCaps = false }
        pageRow.addView(btnPrev); pageRow.addView(tvPageInfo); pageRow.addView(btnNext)

        val tableContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val hScroll = android.widget.HorizontalScrollView(this).apply { addView(tableContainer) }
        val vScroll = ScrollView(this).apply {
            addView(hScroll)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(340))
        }

        root.addView(tableSpinner)
        root.addView(searchRow)
        root.addView(pageRow)
        root.addView(vScroll)

        lateinit var renderPage: () -> Unit

        fun openRowActions(cols: List<String>, row: List<String>) {
            val rowId = row.firstOrNull() ?: return
            val editableCols = cols.filter { it != "rowid" && it != "id" }
            if (editableCols.isEmpty()) return
            val options = editableCols.map { "✏ Editar: $it" } + "🗑 Eliminar registro (rowid=$rowId)"
            AlertDialog.Builder(this)
                .setTitle("$currentTable [rowid=$rowId]")
                .setItems(options.toTypedArray()) { _, which ->
                    if (which == editableCols.size) {
                        db.deleteGenericRow(currentTable, rowId)
                        renderPage()
                    } else {
                        val col = editableCols[which]
                        val colIdx = cols.indexOf(col)
                        val curVal = row.getOrNull(colIdx).orEmpty()
                        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(8), dp(14), 0) }
                        val valIn = EditText(this).apply { setText(if (curVal == "NULL") "" else curVal) }
                        val noteIn = EditText(this).apply { hint = "Nota de cambio (opcional)" }
                        box.addView(valIn)
                        if (currentTable == "voice_rules") box.addView(noteIn)
                        AlertDialog.Builder(this)
                            .setTitle("Editar $currentTable.$col")
                            .setView(box)
                            .setPositiveButton("Guardar") { _, _ ->
                                val note = noteIn.text.toString().trim().ifEmpty { "Editado en Visor SQLite" }
                                db.updateGenericCell(currentTable, rowId, col, valIn.text.toString(), auditBy = "USER", auditNote = note)
                                renderPage()
                            }
                            .setNegativeButton("Cancelar", null)
                            .show()
                    }
                }
                .setNegativeButton("Cerrar", null)
                .show()
        }

        renderPage = {
            tableContainer.removeAllViews()
            val res = db.queryTablePage(currentTable, currentSearch, currentPage, pageSize)
            val totalPages = ((res.totalCount + pageSize - 1) / pageSize).coerceAtLeast(1)
            if (currentPage >= totalPages) currentPage = totalPages - 1
            tvPageInfo.text = "Pág ${currentPage + 1}/$totalPages (${res.totalCount})"
            btnPrev.isEnabled = currentPage > 0
            btnNext.isEnabled = (currentPage + 1) < totalPages

            if (res.columns.isNotEmpty()) {
                val hdrRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setBackgroundColor(Color.parseColor(if (isDark) "#221C3E" else "#E6DFFF"))
                    setPadding(dp(4), dp(5), dp(4), dp(5))
                }
                for (c in res.columns) {
                    hdrRow.addView(TextView(this).apply {
                        text = c
                        textSize = 11f
                        typeface = Typeface.MONOSPACE
                        setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
                        width = if (c == "rowid" || c == "id") dp(56) else dp(145)
                        setPadding(dp(4), dp(2), dp(6), dp(2))
                    })
                }
                tableContainer.addView(hdrRow)

                res.rows.forEachIndexed { idx, row ->
                    val rowView = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        setBackgroundColor(
                            Color.parseColor(
                                if (idx % 2 == 0) (if (isDark) "#120E24" else "#FAF8FF")
                                else (if (isDark) "#191430" else "#EFEAFF")
                            )
                        )
                        setPadding(dp(4), dp(6), dp(4), dp(6))
                        setOnClickListener { openRowActions(res.columns, row) }
                    }
                    row.forEachIndexed { cIdx, cell ->
                        val colName = res.columns[cIdx]
                        rowView.addView(TextView(this).apply {
                            text = cell.replace("\n", " ").take(90)
                            textSize = 10.5f
                            typeface = Typeface.MONOSPACE
                            width = if (colName == "rowid" || colName == "id") dp(56) else dp(145)
                            maxLines = 2
                            setPadding(dp(4), dp(2), dp(6), dp(2))
                        })
                    }
                    tableContainer.addView(rowView)
                }
            }
        }

        tableSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: android.widget.AdapterView<*>?, p1: View?, pos: Int, p3: Long) {
                currentTable = tables[pos]
                currentPage = 0
                renderPage()
            }
            override fun onNothingSelected(p0: android.widget.AdapterView<*>?) {}
        }
        btnSearch.setOnClickListener {
            currentSearch = etSearch.text.toString()
            currentPage = 0
            renderPage()
        }
        btnClear.setOnClickListener {
            etSearch.setText("")
            currentSearch = ""
            currentPage = 0
            renderPage()
        }
        btnPrev.setOnClickListener {
            if (currentPage > 0) {
                currentPage--
                renderPage()
            }
        }
        btnNext.setOnClickListener {
            currentPage++
            renderPage()
        }

        renderPage()
        AlertDialog.Builder(this)
            .setTitle("📊 Visor SQLite Completo (Toca fila para editar)")
            .setView(root)
            .setNegativeButton("Cerrar", null)
            .show()
    }

    private fun showStateAndDbInspectorDialog() {
        val service = svc()
        val db = service?.voiceDb ?: VoiceHistoryDb(this)
        var activeTab = 0 // 0=Variables, 1=SQLite, 2=Snapshot IA
        var selectedTable = "voice_rules"

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        val tabRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(6))
        }
        val subRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(6))
        }
        val listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply {
            addView(listBox)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(360)
            )
        }
        root.addView(tabRow)
        root.addView(subRow)
        root.addView(scroll)

        fun makeMiniBtn(label: String, onClick: () -> Unit): Button = Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 11f
            setPadding(dp(6), dp(2), dp(6), dp(2))
            setOnClickListener { onClick() }
        }

        lateinit var render: () -> Unit

        fun openVarEditor(entry: AppVarEntry) {
            if (entry.type == "bool") {
                val next = (!entry.value.toBoolean()).toString()
                applyAppVariableMutation(entry.key, next, service)
                render()
                return
            }
            val inp = EditText(this).apply { setText(entry.value) }
            AlertDialog.Builder(this)
                .setTitle("Editar ${entry.key}")
                .setView(inp)
                .setPositiveButton("Guardar") { _, _ ->
                    applyAppVariableMutation(entry.key, inp.text.toString().trim(), service)
                    render()
                }
                .setNegativeButton("Cancelar", null)
                .show()
        }

        render = {
            tabRow.removeAllViews()
            subRow.removeAllViews()
            listBox.removeAllViews()

            listOf("⚙ Vars", "🗄 SQLite", "🎬 Anims", "🧠 IA", "📖 App", "🗺 Geo", "🔌 OBD").forEachIndexed { idx, lbl ->
                tabRow.addView(
                    makeMiniBtn(if (activeTab == idx) "[$lbl]" else lbl) {
                        activeTab = idx
                        render()
                    },
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                )
            }

            when (activeTab) {
                0 -> {
                    val vars = AppStateBridge.collectLiveVariables(this, service)
                    for (v in vars) {
                        val row = LinearLayout(this).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                            setPadding(dp(4), dp(5), dp(4), dp(5))
                        }
                        val tv = TextView(this).apply {
                            text = "${v.label}\n${v.key} = ${v.value}"
                            textSize = 11.5f
                            typeface = Typeface.MONOSPACE
                            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                        }
                        row.addView(tv)
                        if (v.type != "readonly") {
                            row.addView(makeMiniBtn(if (v.type == "bool") "Toggle" else "Editar") {
                                openVarEditor(v)
                            })
                        }
                        listBox.addView(row)
                    }
                }
                1 -> {
                    subRow.visibility = View.VISIBLE
                    listBox.addView(makeMiniBtn("📊 Abrir Visor Completo (Todas las Tablas / Columnas)") {
                        showFullSqliteTableViewerDialog(selectedTable)
                    })
                    listOf("voice_rules", "voice_logs", "radio_phrases", "track_facts", "dance_rules", "app_suggestions").forEach { tbl ->
                        val short = when (tbl) {
                            "app_suggestions" -> "ideas"
                            else -> tbl.substringBefore("_")
                        }
                        subRow.addView(
                            makeMiniBtn(if (selectedTable == tbl) "[$short]" else short) {
                                selectedTable = tbl
                                render()
                            },
                            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                        )
                    }
                    when (selectedTable) {
                        "voice_rules" -> {
                            listBox.addView(makeMiniBtn("+ Crear regla") {
                                val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(8), dp(14), 0) }
                                val a = EditText(this).apply { hint = "Frase trigger" }
                                val b = EditText(this).apply { hint = "Respuesta / [CMD:...]" }
                                box.addView(a); box.addView(b)
                                AlertDialog.Builder(this).setTitle("Nueva voice_rule").setView(box)
                                    .setPositiveButton("Guardar") { _, _ ->
                                        val norm = normalize(a.text.toString())
                                        if (norm.isNotEmpty() && b.text.isNotBlank()) {
                                            db.saveVoiceRule(a.text.toString().trim(), norm, b.text.toString().trim(), "INSPECTOR")
                                            render()
                                        }
                                    }.setNegativeButton("Cancelar", null).show()
                            })
                            for (r in db.listVoiceRules(limit = 60)) {
                                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(4), 0, dp(4)) }
                                val tv = TextView(this).apply {
                                    text = "#${r.id} [${r.source}] ${r.triggerRaw}\n→ ${r.replyText}"
                                    textSize = 11f; typeface = Typeface.MONOSPACE
                                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                                }
                                row.addView(tv)
                                row.addView(makeMiniBtn("🗑") { db.deleteVoiceRule(r.id); render() })
                                listBox.addView(row)
                            }
                        }
                        "voice_logs" -> {
                            for (l in db.recent(50)) {
                                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(4), 0, dp(4)) }
                                val tv = TextView(this).apply {
                                    text = "#${l.id} [${l.source}] ${l.userText}\n→ ${l.botReply}"
                                    textSize = 11f; typeface = Typeface.MONOSPACE
                                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                                }
                                row.addView(tv)
                                row.addView(makeMiniBtn("🗑") { db.deleteVoiceLog(l.id); render() })
                                listBox.addView(row)
                            }
                        }
                        "radio_phrases" -> {
                            for (p in db.listRadioPhrases(60)) {
                                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(4), 0, dp(4)) }
                                val tv = TextView(this).apply {
                                    text = "#${p.id} [${p.category}] ${p.phrase}"
                                    textSize = 11f; typeface = Typeface.MONOSPACE
                                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                                }
                                row.addView(tv)
                                row.addView(makeMiniBtn("🗑") { db.deleteRadioPhrase(p.id); render() })
                                listBox.addView(row)
                            }
                        }
                        "track_facts" -> {
                            for (f in db.listTrackFacts(60)) {
                                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(4), 0, dp(4)) }
                                val tv = TextView(this).apply {
                                    text = "#${f.id} ${f.trackTitle}\n→ ${f.factText}"
                                    textSize = 11f; typeface = Typeface.MONOSPACE
                                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                                }
                                row.addView(tv)
                                row.addView(makeMiniBtn("🗑") { db.deleteTrackFact(f.id); render() })
                                listBox.addView(row)
                            }
                        }
                        "dance_rules" -> {
                            for (d in db.listDanceRules()) {
                                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(4), 0, dp(4)) }
                                val tv = TextView(this).apply {
                                    text = "${d.clipName} [${if (d.enabled) "ON" else "OFF"}]\n${d.genres}"
                                    textSize = 11f; typeface = Typeface.MONOSPACE
                                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                                }
                                row.addView(tv)
                                row.addView(makeMiniBtn(if (d.enabled) "OFF" else "ON") {
                                    db.updateDanceRule(d.clipName, d.genres, !d.enabled)
                                    render()
                                })
                                listBox.addView(row)
                            }
                        }
                        "app_suggestions" -> {
                            listBox.addView(makeMiniBtn("+ Nueva sugerencia") {
                                val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(8), dp(14), 0) }
                                val a = EditText(this).apply { hint = "Área (UI, CARPLAY, OBD, IA)" }
                                val b = EditText(this).apply { hint = "Sugerencia de mejora" }
                                box.addView(a); box.addView(b)
                                AlertDialog.Builder(this).setTitle("Nueva sugerencia").setView(box)
                                    .setPositiveButton("Guardar") { _, _ ->
                                        if (b.text.isNotBlank()) {
                                            db.addSuggestion(a.text.toString(), b.text.toString())
                                            render()
                                        }
                                    }.setNegativeButton("Cancelar", null).show()
                            })
                            for (s in db.listSuggestions(80)) {
                                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(4), 0, dp(4)) }
                                val tv = TextView(this).apply {
                                    text = "#${s.id} [${s.area} · ${s.status}]\n${s.suggestion}"
                                    textSize = 11f; typeface = Typeface.MONOSPACE
                                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                                }
                                val nextStatus = when (s.status) {
                                    "NUEVA" -> "VISTA"
                                    "VISTA" -> "HECHA"
                                    else -> "NUEVA"
                                }
                                row.addView(tv)
                                row.addView(makeMiniBtn(nextStatus) { db.updateSuggestionStatus(s.id, nextStatus); render() })
                                row.addView(makeMiniBtn("🗑") { db.deleteSuggestion(s.id); render() })
                                listBox.addView(row)
                            }
                        }
                    }
                }
                2 -> {
                    listBox.addView(TextView(this).apply {
                        text = "Catálogo (${db.listAnimationCatalog().size} clips) — Toca para probar:"
                        textSize = 11.5f; setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
                        setPadding(0, dp(4), 0, dp(4))
                    })
                    for (a in db.listAnimationCatalog()) {
                        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(3), 0, dp(3)) }
                        val tv = TextView(this).apply {
                            text = "[${a.animType}] ${a.clipName}\n${a.emotionTags}"
                            textSize = 11f; typeface = Typeface.MONOSPACE
                            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                        }
                        row.addView(tv)
                        row.addView(makeMiniBtn("▶") {
                            if (::invaderSkullView.isInitialized) {
                                invaderSkullView.setClipOverride(a.animType, listOf(a.clipName), "AUTO")
                                invaderSkullView.setTalking(a.animType == "talk")
                                invaderSkullView.setMusicDance(a.animType == "dance", null)
                            }
                        })
                        listBox.addView(row)
                    }
                    val sits = db.listAnimationSituations(30)
                    if (sits.isNotEmpty()) {
                        listBox.addView(TextView(this).apply {
                            text = "\nAprendido por situación / rola (${sits.size}):"
                            textSize = 11.5f; setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
                        })
                        for (s in sits) {
                            listBox.addView(TextView(this).apply {
                                text = "• ${s.situationKey} -> ${s.clipNamesCsv} [${s.zoomMode}]"
                                textSize = 11f; typeface = Typeface.MONOSPACE
                                setPadding(0, dp(2), 0, dp(2))
                            })
                        }
                    }
                }
                3 -> {
                    val snap = if (service != null) AppStateBridge.buildGeminiContextSnapshot(this, service)
                    else "Servicio no adjunto."
                    listBox.addView(makeMiniBtn("📋 Copiar Snapshot") {
                        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("LilyXM7 Snapshot", snap))
                        Toast.makeText(this, "Snapshot copiado", Toast.LENGTH_SHORT).show()
                    })
                    listBox.addView(TextView(this).apply {
                        text = snap
                        textSize = 11.5f
                        typeface = Typeface.MONOSPACE
                        setTextIsSelectable(true)
                        setPadding(0, dp(8), 0, 0)
                    })
                }
                4 -> {
                    val note = AppStateBridge.getAppOverviewNote(this)
                    val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                    btnRow.addView(makeMiniBtn("✏ Editar Nota") {
                        val inp = EditText(this).apply { setText(note) }
                        AlertDialog.Builder(this).setTitle("Editar Nota de la App").setView(inp)
                            .setPositiveButton("Guardar") { _, _ ->
                                AppStateBridge.saveAppOverviewNote(this, inp.text.toString())
                                render()
                            }.setNegativeButton("Cancelar", null).show()
                    })
                    btnRow.addView(makeMiniBtn("↺ Restaurar") {
                        AppStateBridge.saveAppOverviewNote(this, AppStateBridge.DEFAULT_APP_OVERVIEW_NOTE)
                        render()
                    })
                    listBox.addView(btnRow)
                    listBox.addView(TextView(this).apply {
                        text = note
                        textSize = 11.5f
                        typeface = Typeface.MONOSPACE
                        setTextIsSelectable(true)
                        setPadding(0, dp(8), 0, 0)
                    })
                }
                5 -> {
                    listBox.addView(TextView(this).apply {
                        text = "📍 Geo-Recuerdos (${db.listGeoMemories().size}):"
                        textSize = 11.5f; setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
                        setPadding(0, dp(4), 0, dp(4))
                    })
                    for (gm in db.listGeoMemories()) {
                        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(3), 0, dp(3)) }
                        row.addView(TextView(this).apply {
                            text = "#${gm.id} ${gm.placeLabel} (${gm.radiusM}m)\n${gm.memoryText}"
                            textSize = 11f; typeface = Typeface.MONOSPACE
                            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                        })
                        row.addView(makeMiniBtn("🗑") { db.deleteGeoMemory(gm.id); render() })
                        listBox.addView(row)
                    }
                    listBox.addView(TextView(this).apply {
                        text = "\n📓 Caja Negra — Últimos Viajes (${db.listTripLogs(10).size}):"
                        textSize = 11.5f; setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
                        setPadding(0, dp(8), 0, dp(4))
                    })
                    for (tl in db.listTripLogs(10)) {
                        val mins = ((tl.endTs - tl.startTs) / 60_000L).coerceAtLeast(1L)
                        listBox.addView(TextView(this).apply {
                            text = "• ${mins}m | Max ${tl.maxSpeed}km/h | ${tl.maxRpm}rpm | ${tl.maxCoolant}°C\n  ${tl.summary.take(120)}"
                            textSize = 10.5f; typeface = Typeface.MONOSPACE
                            setPadding(0, dp(3), 0, dp(3))
                        })
                    }
                }
                6 -> {
                    val probes = db.listObdProbes(onlyWorked = false)
                    val okCount = probes.count { it.worked }
                    listBox.addView(TextView(this).apply {
                        text = "🔌 Sondas OBD2 (${okCount} jalaron / ${probes.size} probadas):"
                        textSize = 11.5f; setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
                        setPadding(0, dp(4), 0, dp(4))
                    })
                    for (pr in probes) {
                        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(3), 0, dp(3)) }
                        row.addView(TextView(this).apply {
                            val badge = if (pr.worked) "✅" else "❌"
                            text = "$badge ${pr.pidCmd} · ${pr.description}\n  -> ${pr.lastRawReply}"
                            textSize = 10.8f; typeface = Typeface.MONOSPACE
                            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                        })
                        row.addView(makeMiniBtn("▶") {
                            service?.probeObdCommand(pr.pidCmd, pr.description) { raw, worked ->
                                showTimedObdProbePopup(pr.pidCmd, pr.description, raw, worked)
                                render()
                            }
                        })
                        row.addView(makeMiniBtn("🗑") { db.deleteObdProbe(pr.id); render() })
                        listBox.addView(row)
                    }
                }
            }
        }

        render()
        AlertDialog.Builder(this)
            .setTitle("🔎 Inspector Estado & SQLite (Bridge IA)")
            .setView(root)
            .setNegativeButton("Cerrar", null)
            .show()
    }

    private fun showSqliteCrudDialog(initialTab: Int = 0) {
        val db = svc()?.voiceDb ?: VoiceHistoryDb(this)
        var currentTab = initialTab // 0=Aprendido, 1=Radio, 2=Datos
        var learnedFilter: String? = null // null=Todos, "GEMINI", "USER"

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(6))
        }
        val btnFullViewer = Button(this).apply {
            text = "📊 Visor Completo SQLite (Todas las Tablas / Columnas)"
            isAllCaps = false
            textSize = 11.5f
            setOnClickListener { showFullSqliteTableViewerDialog("voice_rules") }
        }
        root.addView(btnFullViewer)
        val tabRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val filterRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(4), 0, dp(4))
        }
        val actionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(4), 0, dp(6))
        }
        val listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = android.widget.ScrollView(this).apply {
            addView(listBox)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(290)
            )
        }

        lateinit var renderList: () -> Unit

        fun makeTabBtn(label: String, onClick: () -> Unit): Button = Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 11f
            setOnClickListener { onClick() }
        }

        val tab0 = makeTabBtn("🧠 Aprendido") { currentTab = 0; renderList() }
        val tab1 = makeTabBtn("📻 Radio") { currentTab = 1; renderList() }
        val tab2 = makeTabBtn("🎵 Datos") { currentTab = 2; renderList() }
        val tab3 = makeTabBtn("💃 Bailes") { currentTab = 3; renderList() }
        val tab4 = makeTabBtn("📊 Vars") { currentTab = 4; renderList() }
        tabRow.addView(tab0, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        tabRow.addView(tab1, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.85f))
        tabRow.addView(tab2, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.85f))
        tabRow.addView(tab3, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.85f))
        tabRow.addView(tab4, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.85f))

        val fAll = makeTabBtn("Todos") { learnedFilter = null; renderList() }
        val fGem = makeTabBtn("Gemini") { learnedFilter = "GEMINI"; renderList() }
        val fUsr = makeTabBtn("Usuario") { learnedFilter = "USER"; renderList() }
        filterRow.addView(fAll, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        filterRow.addView(fGem, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        filterRow.addView(fUsr, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        fun openEditor(
            title: String,
            label1: String, val1: String,
            label2: String, val2: String,
            onSave: (String, String) -> Unit,
            onDelete: (() -> Unit)? = null
        ) {
            val edBox = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(10), dp(16), dp(6))
            }
            val l1 = TextView(this).apply { text = label1; textSize = 11.5f; setTypeface(null, Typeface.BOLD) }
            val e1 = EditText(this).apply { setText(val1) }
            val l2 = TextView(this).apply { text = label2; textSize = 11.5f; setTypeface(null, Typeface.BOLD) }
            val e2 = EditText(this).apply { setText(val2) }
            edBox.addView(l1); edBox.addView(e1); edBox.addView(l2); edBox.addView(e2)

            val b = AlertDialog.Builder(this)
                .setTitle(title)
                .setView(edBox)
                .setPositiveButton("Guardar") { _, _ ->
                    onSave(e1.text.toString(), e2.text.toString())
                    renderList()
                }
                .setNeutralButton("Cancelar", null)
            if (onDelete != null) {
                b.setNegativeButton("Borrar") { _, _ ->
                    onDelete()
                    renderList()
                }
            }
            b.show()
        }

        val btnAdd = makeTabBtn("+ Agregar") {
            when (currentTab) {
                0 -> openEditor("Nueva regla", "Cuando diga:", "", "Respuesta:", "", onSave = { a, b ->
                    val norm = normalize(a)
                    if (norm.isNotBlank() && b.isNotBlank()) db.saveVoiceRule(a, norm, b, "USER")
                })
                1 -> openEditor("Nueva frase radio", "Categoría (INTRO o DROP):", "DROP", "Frase (usa {title}):", "", onSave = { a, b ->
                    if (b.isNotBlank()) db.saveRadioPhrase(a, b)
                })
                2 -> openEditor("Nuevo dato de canción", "Canción:", "", "Dato:", "", onSave = { a, b ->
                    if (a.isNotBlank() && b.isNotBlank()) db.saveTrackFact(a, b)
                })
                else -> {
                    val prefs = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
                    val key = prefs.getString("gemini_api_key", "")?.trim().orEmpty()
                    if (key.isEmpty()) {
                        Toast.makeText(this, "Falta tu token en el botón IA", Toast.LENGTH_SHORT).show()
                        return@makeTabBtn
                    }
                    val model = prefs.getString("gemini_model", GeminiClient.DEFAULT_MODEL)?.trim().orEmpty()
                        .ifEmpty { GeminiClient.DEFAULT_MODEL }
                    val clipsTxt = db.listDanceRules().joinToString(", ") { "${it.clipName}(${it.genres})" }
                    val p = "Clasifica los clips de baile ($clipsTxt) por géneros musicales (rock,pop,edm,cumbia,latin,hiphop,chill) " +
                        "y di cuáles habilitar (1) o deshabilitar (0). Formato exacto 1 línea por clip: clip => generos_csv => 1_o_0"
                    Toast.makeText(this, "Etiquetando bailes con $model...", Toast.LENGTH_SHORT).show()
                    GeminiClient.askDetailed(key, p, model) { out, err ->
                        mainHandler.post {
                            if (!out.isNullOrBlank()) {
                                var upd = 0
                                out.lines().forEach { l ->
                                    val pts = l.split("=>")
                                    if (pts.size >= 3) {
                                        val cName = pts[0].trim().lowercase(Locale.ROOT)
                                        val gen = pts[1].trim().lowercase(Locale.ROOT)
                                        val en = pts[2].trim().startsWith("1")
                                        if (cName.isNotBlank()) {
                                            db.updateDanceRule(cName, gen, en)
                                            upd++
                                        }
                                    }
                                }
                                Toast.makeText(this, "Bailes actualizados por IA: $upd", Toast.LENGTH_SHORT).show()
                                renderList()
                            } else {
                                Toast.makeText(this, "Error Gemini: ${err ?: "error"}", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                }
            }
        }
        val btnInject = makeTabBtn("⚡ Inyectar IA") {
            showInjectKnowledgeDialog { renderList() }
        }
        val btnBackup = makeTabBtn("💾 Respaldo .db") {
            val f = db.exportFullSqliteBackup(this)
            Toast.makeText(this, "SQLite respaldada:\n${f.absolutePath}", Toast.LENGTH_LONG).show()
        }
        actionsRow.addView(btnAdd, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        actionsRow.addView(btnInject, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.15f))
        actionsRow.addView(btnBackup, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.15f))

        renderList = {
            filterRow.visibility = if (currentTab == 0) View.VISIBLE else View.GONE
            btnAdd.text = if (currentTab == 3) "🤖 Etiquetar IA" else "+ Agregar"
            listBox.removeAllViews()
            when (currentTab) {
                0 -> {
                    val items = db.listVoiceRules(learnedFilter)
                    if (items.isEmpty()) {
                        listBox.addView(TextView(this).apply { text = "Sin registros todavía."; setPadding(dp(8), dp(12), dp(8), dp(12)) })
                    } else {
                        for (item in items) {
                            val parsed = GeminiResponseParser.parse(item.replyText)
                            val cmdSummary = if (parsed.tags.isNotEmpty()) {
                                "\n⚡ Acciones: ${parsed.tags.joinToString(", ") { "[$it]" }}"
                            } else {
                                ""
                            }
                            val rowTv = TextView(this).apply {
                                text = "[${item.source}] \"${item.triggerRaw}\"\n→ ${parsed.cleanReply.ifBlank { "(solo acción)" }}$cmdSummary"
                                textSize = 12f
                                setPadding(dp(8), dp(8), dp(8), dp(8))
                                setOnClickListener {
                                    openEditor(
                                        "Editar regla (${item.source})",
                                        "Cuando diga:", item.triggerRaw,
                                        "Respuesta:", item.replyText,
                                        onSave = { a, b -> db.updateVoiceRule(item.id, a, normalize(a), b) },
                                        onDelete = { db.deleteVoiceRule(item.id) }
                                    )
                                }
                            }
                            listBox.addView(rowTv)
                        }
                    }
                }
                1 -> {
                    val items = db.listRadioPhrases()
                    if (items.isEmpty()) {
                        listBox.addView(TextView(this).apply { text = "Sin frases de radio."; setPadding(dp(8), dp(12), dp(8), dp(12)) })
                    } else {
                        for (item in items) {
                            val rowTv = TextView(this).apply {
                                text = "[${item.category}] ${item.phrase}"
                                textSize = 12f
                                setPadding(dp(8), dp(8), dp(8), dp(8))
                                setOnClickListener {
                                    openEditor(
                                        "Editar frase de radio",
                                        "Categoría (INTRO / DROP):", item.category,
                                        "Frase:", item.phrase,
                                        onSave = { a, b -> db.updateRadioPhrase(item.id, a, b) },
                                        onDelete = { db.deleteRadioPhrase(item.id) }
                                    )
                                }
                            }
                            listBox.addView(rowTv)
                        }
                    }
                }
                2 -> {
                    val items = db.listTrackFacts()
                    if (items.isEmpty()) {
                        listBox.addView(TextView(this).apply { text = "Sin datos de canciones guardados aún."; setPadding(dp(8), dp(12), dp(8), dp(12)) })
                    } else {
                        for (item in items) {
                            val rowTv = TextView(this).apply {
                                text = "🎵 ${item.trackTitle}\n${item.factText}"
                                textSize = 12f
                                setPadding(dp(8), dp(8), dp(8), dp(8))
                                setOnClickListener {
                                    openEditor(
                                        "Editar dato de canción",
                                        "Canción:", item.trackTitle,
                                        "Dato:", item.factText,
                                        onSave = { a, b -> db.updateTrackFact(item.id, a, b) },
                                        onDelete = { db.deleteTrackFact(item.id) }
                                    )
                                }
                            }
                            listBox.addView(rowTv)
                        }
                    }
                }
                3 -> {
                    val items = db.listDanceRules()
                    if (items.isEmpty()) {
                        listBox.addView(TextView(this).apply { text = "Sin reglas de baile."; setPadding(dp(8), dp(12), dp(8), dp(12)) })
                    } else {
                        for (item in items) {
                            val st = if (item.enabled) "✅ ACTIVO" else "⛔ DESACTIVADO"
                            val rowTv = TextView(this).apply {
                                text = "💃 ${item.clipName} [$st]\nGéneros: ${item.genres}"
                                textSize = 12f
                                setPadding(dp(8), dp(8), dp(8), dp(8))
                                setOnClickListener {
                                    openEditor(
                                        "Editar baile: ${item.clipName}",
                                        "Géneros (csv):", item.genres,
                                        "Activo (1 = sí, 0 = no):", if (item.enabled) "1" else "0",
                                        onSave = { g, en -> db.updateDanceRule(item.clipName, g, en.trim() != "0") }
                                    )
                                }
                            }
                            listBox.addView(rowTv)
                        }
                    }
                }
                else -> {
                    val service = svc()
                    val prefs = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
                    val lastGem = prefs.getString("last_gemini_summary", "")?.ifBlank { "ninguna todavía" } ?: "ninguna"
                    val recentAct = service?.getRecentActionsContext(8) ?: "ninguna"
                    listBox.addView(TextView(this).apply {
                        text = "⚡ Última acción Gemini:\n$lastGem\n\n🕒 Acciones recientes:\n$recentAct"
                        textSize = 11.5f
                        typeface = Typeface.MONOSPACE
                        setPadding(dp(8), dp(6), dp(8), dp(8))
                    })
                    listBox.addView(makeTabBtn("🔎 Abrir Inspector Completo") {
                        showStateAndDbInspectorDialog()
                    })
                    for (v in AppStateBridge.collectLiveVariables(this, service)) {
                        listBox.addView(TextView(this).apply {
                            text = "• ${v.key} = ${v.value}"
                            textSize = 11.5f
                            typeface = Typeface.MONOSPACE
                            setPadding(dp(8), dp(3), dp(8), dp(3))
                        })
                    }
                }
            }
        }

        root.addView(tabRow)
        root.addView(filterRow)
        root.addView(actionsRow)
        root.addView(scroll)
        renderList()

        AlertDialog.Builder(this)
            .setTitle("Base SQLite · CRUD (toca para editar)")
            .setView(root)
            .setNegativeButton("Cerrar", null)
            .show()
    }

    private fun showInjectKnowledgeDialog(onDone: (() -> Unit)? = null) {
        val prefs = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
        val key = prefs.getString("gemini_api_key", "")?.trim().orEmpty()
        if (key.isEmpty()) {
            Toast.makeText(this, "Configura primero tu token en el botón IA", Toast.LENGTH_SHORT).show()
            return
        }
        val model = prefs.getString("gemini_model", GeminiClient.DEFAULT_MODEL)?.trim().orEmpty()
            .ifEmpty { GeminiClient.DEFAULT_MODEL }

        val input = EditText(this).apply {
            hint = "Tema opcional (ej: carros, rock, albures suaves, Vitara)"
        }
        AlertDialog.Builder(this)
            .setTitle("⚡ Inyectar conocimiento con $model")
            .setMessage("Alice le pedirá a Gemini 8 frases y respuestas nuevas para guardarlas en SQLite.")
            .setView(input)
            .setPositiveButton("Inyectar") { _, _ ->
                val topic = input.text.toString().trim().ifEmpty { "música, manejo, tráfico, Vitara y cotorreo entre amigas" }
                Toast.makeText(this, "Inyectando conocimiento con $model...", Toast.LENGTH_SHORT).show()
                val prompt = "Genera 8 pares variados de frases que diría Lily sobre: $topic, y tu respuesta corta como Alice " +
                    "(alma atrapada en Android, mexicana, pícara, medio grosera de compas). " +
                    "Formato estricto (8 líneas, sin numerar ni markdown): frase => respuesta"
                GeminiClient.askDetailed(key, prompt, model) { out, err ->
                    mainHandler.post {
                        val service = svc()
                        val db = service?.voiceDb ?: VoiceHistoryDb(this)
                        if (!out.isNullOrBlank()) {
                            var count = 0
                            out.lines().forEach { line ->
                                val parts = line.split("=>", limit = 2)
                                if (parts.size == 2) {
                                    val q = parts[0].trim(' ', '-', '*', '"', '\'')
                                    val a = parts[1].trim(' ', '"', '\'')
                                    val qNorm = normalize(q)
                                    if (qNorm.isNotBlank() && a.isNotBlank()) {
                                        db.saveVoiceRule(q, qNorm, a, source = "GEMINI_INJECT")
                                        count++
                                    }
                                }
                            }
                            service?.logEvent("Inyección IA ($model): +$count frases sobre '$topic'")
                            Toast.makeText(this, "¡Inyectadas $count frases nuevas a SQLite!", Toast.LENGTH_LONG).show()
                            onDone?.invoke()
                        } else {
                            val errText = err ?: "error desconocido"
                            service?.logEvent("Inyección IA ERROR ($model): $errText")
                            service?.speak(spokenErrorForGemini(errText))
                            Toast.makeText(this, "Error Gemini: $errText", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun showAllMischiefActionsDialog() {
        val actions = BotMischiefEngine.allActions
        val labels = actions.map { "#${it.id + 1} · ${it.title}" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("100 acciones de la bot")
            .setItems(labels) { _, which ->
                svc()?.triggerMischief(actions[which])
            }
            .setNegativeButton("Cerrar", null)
            .show()
    }

    private fun showVoiceHistoryDialog() {
        val db = svc()?.voiceDb ?: VoiceHistoryDb(this)
        val entries = db.recent(60)
        val fmt = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())

        val bodyText = if (entries.isEmpty()) {
            "Aún no hay frases guardadas en SQLite. Usa 🎙 HABLAR para registrar."
        } else {
            entries.joinToString("\n\n") { e ->
                val tag = if (e.resolved) "✅ ${e.source}" else "⚠ ${e.source}"
                "[${fmt.format(Date(e.timestampMs))}] $tag\nTú: ${e.userText}\nBot: ${e.botReply}"
            }
        }

        val tv = TextView(this).apply {
            text = bodyText
            textSize = 11.5f
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setTextIsSelectable(true)
        }
        val scroll = android.widget.ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(360)
            )
            addView(tv)
        }

        AlertDialog.Builder(this)
            .setTitle("Historial SQLite (${db.totalCount()} registros)")
            .setView(scroll)
            .setPositiveButton("📤 Exportar CSV") { _, _ ->
                runCatching {
                    val file = db.exportCsvFile(this)
                    Toast.makeText(this, "Exportado: ${file.absolutePath}", Toast.LENGTH_LONG).show()
                    val share = Intent(Intent.ACTION_SEND).apply {
                        type = "text/csv"
                        putExtra(Intent.EXTRA_SUBJECT, "Historial de voz LilyXM7")
                        putExtra(Intent.EXTRA_TEXT, db.exportCsvString())
                    }
                    startActivity(Intent.createChooser(share, "Exportar historial CSV"))
                }.onFailure {
                    Toast.makeText(this, "Error exportando: ${it.message}", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cerrar", null)
            .show()
    }

    private fun showTracksCatalogDialog() {
        val service = svc()
        val tracks = service?.availableTracks ?: emptyList()
        if (tracks.isEmpty()) {
            Toast.makeText(this, "Sin rolas todavía (conecta CarPlay).", Toast.LENGTH_SHORT).show()
            return
        }

        val bgHex = if (isDark) "#131024" else "#F7F5FF"
        val cardHex = if (isDark) "#1B1633" else "#FFFFFF"
        val textHex = if (isDark) "#F0EDFF" else "#19142C"
        val mutedHex = if (isDark) "#9C92BD" else "#5D547A"
        val cyanHex = if (isDark) "#39E5B6" else "#0A9C6D"
        val goldHex = if (isDark) "#FFD166" else "#D97706"

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor(bgHex))
            setPadding(dp(14), dp(14), dp(14), dp(10))
        }

        val searchBox = EditText(this).apply {
            hint = "Buscar rola o género..."
            setTextColor(Color.parseColor(textHex))
            setHintTextColor(Color.parseColor(mutedHex))
            textSize = 13f
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        root.addView(searchBox)

        var activeTab = 0 // 0=Todas, 1=Top, 2=Favoritas, 3=Géneros
        val tabRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, dp(8))
        }
        val tabLabels = listOf("Todas", "🔥 Top", "★ Favs", "🎸 Géneros")
        val tabButtons = mutableListOf<Button>()

        val listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = android.widget.ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(360)
            )
            addView(listContainer)
        }

        var dialogRef: AlertDialog? = null

        fun refreshTabsStyle() {
            tabButtons.forEachIndexed { idx, btn ->
                val sel = idx == activeTab
                btn.setTextColor(Color.parseColor(if (sel) "#0E0B1A" else textHex))
                btn.setBackgroundColor(Color.parseColor(if (sel) cyanHex else cardHex))
            }
        }

        fun renderList() {
            listContainer.removeAllViews()
            val q = searchBox.text.toString().trim().lowercase()
            val counts = service?.getPlayCountsMap() ?: emptyMap()
            val favs = service?.getFavoriteTitles() ?: emptySet()
            val currentTitle = service?.currentSongTitle.orEmpty()

            val filtered = tracks.filter { t ->
                q.isEmpty() || t.title.lowercase().contains(q) || t.genre.lowercase().contains(q)
            }

            fun addTrackRow(t: CarplayTrack) {
                val plays = counts[t.title] ?: 0
                val isFav = favs.contains(t.title)
                val isCurrent = t.title.equals(currentTitle, ignoreCase = true)

                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setBackgroundColor(Color.parseColor(cardHex))
                    setPadding(dp(10), dp(8), dp(8), dp(8))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(5) }
                    setOnClickListener {
                        service?.carplayServer?.sendCommand("PLAY_INDEX:${t.pos}")
                        dialogRef?.dismiss()
                    }
                }

                val infoCol = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                val titleTv = TextView(this).apply {
                    text = if (isCurrent) "▶ ${t.title}" else t.title
                    textSize = 13f
                    setTypeface(null, if (isCurrent) Typeface.BOLD else Typeface.NORMAL)
                    setTextColor(Color.parseColor(if (isCurrent) cyanHex else textHex))
                    maxLines = 1
                }
                val genreLabel = t.genre.ifBlank { "Sin género" }
                val subTv = TextView(this).apply {
                    text = "$genreLabel  ·  ▶ $plays"
                    textSize = 10.5f
                    setTextColor(Color.parseColor(mutedHex))
                }
                infoCol.addView(titleTv)
                infoCol.addView(subTv)

                val favBtn = TextView(this).apply {
                    text = if (isFav) "★" else "☆"
                    textSize = 20f
                    setPadding(dp(10), dp(4), dp(6), dp(4))
                    setTextColor(Color.parseColor(if (isFav) goldHex else mutedHex))
                    setOnClickListener {
                        service?.toggleFavorite(t.title)
                        renderList()
                    }
                }

                row.addView(infoCol)
                row.addView(favBtn)
                listContainer.addView(row)
            }

            when (activeTab) {
                0 -> { // Todas
                    if (filtered.isEmpty()) {
                        listContainer.addView(TextView(this).apply {
                            text = "Sin coincidencias."
                            setTextColor(Color.parseColor(mutedHex))
                            setPadding(dp(8), dp(12), dp(8), dp(12))
                        })
                    } else {
                        filtered.forEach { addTrackRow(it) }
                    }
                }
                1 -> { // Top más escuchadas
                    val sorted = filtered.sortedWith(
                        compareByDescending<CarplayTrack> { counts[it.title] ?: 0 }.thenBy { it.pos }
                    )
                    sorted.forEach { addTrackRow(it) }
                }
                2 -> { // Favoritas
                    val favList = filtered.filter { favs.contains(it.title) }
                    if (favList.isEmpty()) {
                        listContainer.addView(TextView(this).apply {
                            text = "Aún no tienes favoritas. Toca ☆ en cualquier rola."
                            setTextColor(Color.parseColor(mutedHex))
                            setPadding(dp(8), dp(12), dp(8), dp(12))
                        })
                    } else {
                        favList.forEach { addTrackRow(it) }
                    }
                }
                3 -> { // Agrupadas por género
                    val groups = filtered.groupBy { it.genre.ifBlank { "Sin género" } }
                        .toSortedMap(String.CASE_INSENSITIVE_ORDER)
                    if (groups.isEmpty()) {
                        listContainer.addView(TextView(this).apply {
                            text = "Sin géneros disponibles."
                            setTextColor(Color.parseColor(mutedHex))
                            setPadding(dp(8), dp(12), dp(8), dp(12))
                        })
                    } else {
                        groups.forEach { (genre, items) ->
                            val hdr = TextView(this).apply {
                                text = "${genre.uppercase()} (${items.size})"
                                textSize = 11.5f
                                setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
                                setTextColor(Color.parseColor(cyanHex))
                                setPadding(dp(4), dp(10), dp(4), dp(4))
                            }
                            listContainer.addView(hdr)
                            items.forEach { addTrackRow(it) }
                        }
                    }
                }
            }
        }

        tabLabels.forEachIndexed { idx, label ->
            val btn = Button(this).apply {
                text = label
                textSize = 10.5f
                isAllCaps = false
                setPadding(dp(6), dp(4), dp(6), dp(4))
                layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f).apply {
                    if (idx < tabLabels.lastIndex) marginEnd = dp(4)
                }
                setOnClickListener {
                    activeTab = idx
                    refreshTabsStyle()
                    renderList()
                }
            }
            tabButtons.add(btn)
            tabRow.addView(btn)
        }

        searchBox.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { renderList() }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })

        root.addView(tabRow)
        root.addView(scroll)

        refreshTabsStyle()
        renderList()

        dialogRef = AlertDialog.Builder(this)
            .setTitle("Biblioteca en cabina (${tracks.size} rolas)")
            .setView(root)
            .setNegativeButton("Cerrar", null)
            .show()
    }

    private fun showVoicePopup(title: String, body: String, confirmTrack: CarplayTrack?) {
        voicePopup?.dismiss()
        if (confirmTrack == null && ::fallingDialogueView.isInitialized) {
            fallingDialogueView.setDarkMode(isDark)
            fallingDialogueView.bringToFront()
            if (carplayLinked && kotlin.random.Random.nextFloat() < 0.28f) {
                fallingDialogueView.launchPingPongToCarplay(title, body)
                svc()?.sendPingPongToCarplay(body)
            } else {
                fallingDialogueView.showDialogue(title, body)
            }
            return
        }
        val bgHex = if (isDark) "#0B0914" else "#F6F3FF"
        val barHex = if (isDark) "#17132B" else "#E9E3FF"
        val borderHex = if (isDark) "#39E5B6" else "#0A9C6D"
        val textHex = if (isDark) "#E9E4FF" else "#19142C"
        val accentHex = if (isDark) "#FF2A6D" else "#D91B5C"
        val promptHex = if (isDark) "#39E5B6" else "#0A9C6D"

        val termBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor(bgHex))
                setStroke(dp(2), Color.parseColor(borderHex))
                cornerRadius = dp(10).toFloat()
            }
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor(barHex))
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        val dots = TextView(this).apply {
            text = "● ● ●  "
            textSize = 11f
            setTextColor(Color.parseColor(accentHex))
        }
        val cmdTitle = TextView(this).apply {
            text = "lily@vitara:~$ ${title.lowercase(Locale.ROOT)}"
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(Color.parseColor(promptHex))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        topBar.addView(dots)
        topBar.addView(cmdTitle)
        termBox.addView(topBar)

        val fullText = "> $body"
        val tv = TextView(this).apply {
            text = "> ▌"
            textSize = 14.5f
            typeface = Typeface.MONOSPACE
            setPadding(dp(16), dp(14), dp(16), dp(14))
            setTextColor(Color.parseColor(textHex))
        }
        termBox.addView(tv)

        val btnBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(dp(12), dp(4), dp(12), dp(12))
        }

        val dlg = AlertDialog.Builder(this)
            .setView(termBox)
            .create()
        dlg.window?.setBackgroundDrawableResource(android.R.color.transparent)

        fun makeTermBtn(label: String, strokeHex: String, onClick: () -> Unit): Button {
            return Button(this).apply {
                text = "[ $label ]"
                textSize = 12f
                typeface = Typeface.MONOSPACE
                isAllCaps = false
                setTextColor(Color.parseColor(strokeHex))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor(barHex))
                    setStroke(dp(1), Color.parseColor(strokeHex))
                    cornerRadius = dp(6).toFloat()
                }
                setPadding(dp(12), dp(6), dp(12), dp(6))
                setOnClickListener {
                    dlg.dismiss()
                    onClick()
                }
            }
        }

        if (confirmTrack != null) {
            val noBtn = makeTermBtn("NO", accentHex) { pendingTrackConfirm = null }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(8) }
            }
            val yesBtn = makeTermBtn("SÍ, PONLA", promptHex) {
                pendingTrackConfirm = null
                svc()?.carplayServer?.sendCommand("PLAY_INDEX:${confirmTrack.pos}")
            }
            btnBar.addView(noBtn)
            btnBar.addView(yesBtn)
        } else {
            btnBar.addView(makeTermBtn("OK", promptHex) {})
        }
        termBox.addView(btnBar)

        voicePopup = dlg
        dlg.show()

        // Efecto typewriter progresivo en terminal
        var charIdx = 2
        val typeRunnable = object : Runnable {
            override fun run() {
                if (!dlg.isShowing) return
                if (charIdx <= fullText.length) {
                    val cursor = if (charIdx < fullText.length) "▌" else ""
                    tv.text = fullText.substring(0, charIdx) + cursor
                    charIdx += 2
                    mainHandler.postDelayed(this, 18L)
                } else {
                    tv.text = fullText
                }
            }
        }
        mainHandler.post(typeRunnable)

        if (confirmTrack == null) {
            mainHandler.postDelayed({
                if (voicePopup === dlg && dlg.isShowing) dlg.dismiss()
            }, 4200)
        }
    }

    private fun findTrackMatch(query: String, tracks: List<CarplayTrack>): CarplayTrack? {
        if (query.isBlank() || tracks.isEmpty()) return null
        val q = normalize(query)
        return tracks.firstOrNull { normalize(it.title).contains(q) }
            ?: tracks.firstOrNull { track ->
                val words = q.split(" ").filter { it.length >= 3 }
                words.isNotEmpty() && words.all { normalize(track.title).contains(it) }
            }
    }

    private fun makePillButton(label: String, onClick: (View) -> Unit): Button = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 11f
        setTypeface(null, Typeface.BOLD)
        minHeight = 0
        minimumHeight = 0
        minWidth = 0
        minimumWidth = 0
        setPadding(dp(12), dp(6), dp(12), dp(6))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        setOnClickListener(onClick)
    }

    private fun makeActionButton(label: String, onClick: (View) -> Unit): Button = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 12f
        letterSpacing = 0.04f
        setTypeface(null, Typeface.BOLD)
        setPadding(dp(8), dp(12), dp(8), dp(12))
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        setOnClickListener(onClick)
    }

    private fun makeStatCol(initial: String): TextView = TextView(this).apply {
        text = initial
        textSize = 14f
        gravity = Gravity.CENTER
        setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    }

    private fun animateTap(view: View) {
        view.animate()
            .scaleX(0.95f)
            .scaleY(0.95f)
            .setDuration(70)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                view.animate().scaleX(1f).scaleY(1f).setDuration(110).start()
            }
            .start()
    }

    private fun copyLogsToClipboard() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("LilyXM7 Logs", logText.text.toString()))
        Toast.makeText(this, "Logs copiados al portapapeles", Toast.LENGTH_SHORT).show()
    }

    private fun styleCard(view: View, fillHex: String, borderHex: String, radiusDp: Int = 0) {
        val d = TerminalBorderDrawable(Color.parseColor(fillHex), Color.parseColor(borderHex), dp(1).toFloat())
        traceableBorders.add(d)
        view.background = d
    }

    private fun styleButton(btn: Button, fillHex: String, strokeHex: String, textHex: String, radiusDp: Int = 0) {
        val shape = TerminalBorderDrawable(Color.parseColor(fillHex), Color.parseColor(strokeHex), dp(1).toFloat())
        traceableBorders.add(shape)
        val rippleColor = ColorStateList.valueOf(Color.parseColor(strokeHex))
        btn.background = RippleDrawable(rippleColor, shape, null)
        btn.setTextColor(Color.parseColor(textHex))
        btn.typeface = Typeface.MONOSPACE
    }

    private fun applyAsciiColorPalette() {
        if (!::invaderSkullView.isInitialized) return
        val savedHex = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
            .getString("custom_avatar_hex", "")?.trim().orEmpty()
        if (savedHex.isNotEmpty()) {
            runCatching {
                invaderSkullView.setCustomHexColor(savedHex)
                return
            }
        }
        when (asciiColorIdx) {
            1 -> invaderSkullView.setCustomPalette(if (isDark) "#00FF41" else "#007F24", if (isDark) "#008F11" else "#00A82D", isDark)
            2 -> invaderSkullView.setCustomPalette(if (isDark) "#FF2A6D" else "#B80D48", if (isDark) "#8A2BE2" else "#9333EA", isDark)
            3 -> invaderSkullView.setCustomPalette(if (isDark) "#2DE2E6" else "#007B8A", if (isDark) "#0575E6" else "#0097A7", isDark)
            4 -> invaderSkullView.setCustomPalette(if (isDark) "#FFB000" else "#A66300", if (isDark) "#9E6A03" else "#C98A00", isDark)
            else -> invaderSkullView.setCustomPalette(null, null, isDark)
        }
    }

    private fun stylePromptModeButton() {
        if (!::btnPromptMode.isInitialized) return
        val cardAlt = if (isDark) "#1C1638" else "#EAE4F8"
        val border = if (isDark) "#2C244F" else "#CFC6E6"
        val text = if (isDark) "#F0EDFF" else "#19142C"
        val gold = if (isDark) "#FFB000" else "#A66300"
        if (promptModeEnabled) {
            styleButton(btnPromptMode, cardAlt, gold, gold, 0)
        } else {
            styleButton(btnPromptMode, cardAlt, border, text, 0)
        }
    }

    private fun applyTheme() {
        traceableBorders.clear()
        val bg = if (isDark) "#0D0A1A" else "#F2EFFA"
        val card = if (isDark) "#141028" else "#FFFFFF"
        val cardAlt = if (isDark) "#1C1638" else "#EAE4F8"
        val border = if (isDark) "#2C244F" else "#CFC6E6"
        val text = if (isDark) "#F0EDFF" else "#19142C"
        val cyan = if (isDark) "#2DE2E6" else "#0097A7"
        val magenta = if (isDark) "#A82D6C" else "#8F265C"
        val gold = if (isDark) "#F9C80E" else "#C98A00"

        @Suppress("DEPRECATION")
        window.statusBarColor = Color.parseColor(bg)
        WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightStatusBars = !isDark

        rootFrame.setBackgroundColor(Color.parseColor(bg))
        scrollView.setBackgroundColor(Color.TRANSPARENT)
        rootLayout.setBackgroundColor(Color.TRANSPARENT)
        applyCoverTint()
        asciiBackdrop.setThemeDark(isDark)
        titleText.setTextColor(Color.parseColor(cyan))
        statusPill.setTextColor(Color.parseColor(text))
        carplayStatusText.setTextColor(Color.parseColor(cyan))
        nowPlayingText.setTextColor(Color.parseColor(text))
        timelineLabel.setTextColor(Color.parseColor(cyan))
        volumeLabel.setTextColor(Color.parseColor(cyan))
        if (::musicVisualizer.isInitialized) musicVisualizer.setThemeDark(isDark)
        if (::cyberHudView.isInitialized) cyberHudView.setThemeDark(isDark)
        thresholdText.setTextColor(Color.parseColor(text))
        rpmText.setTextColor(Color.parseColor(text))
        speedText.setTextColor(Color.parseColor(text))
        voltText.setTextColor(Color.parseColor(text))
        logTitleText.setTextColor(Color.parseColor(cyan))
        logText.setTextColor(Color.parseColor(text))
        btnTheme.text = if (isDark) "☀ LIGHT" else "☾ DARK"

        styleCard(statusPill, cardAlt, border, 0)
        styleCard(tempCard, card, border, 0)
        styleCard(statsCard, card, border, 0)
        carplayCard.background = null
        styleCard(sliderCard, card, border, 0)
        styleCard(logCard, card, border, 0)

        if (::invaderSkullView.isInitialized) {
            applyAsciiColorPalette()
            invaderOverlay.background = null
            invaderSpeechText.setTextColor(Color.parseColor(text))
            asciiDensityLabel.setTextColor(Color.parseColor(cyan))
            val tColor = if (previewTalking) cyan else border
            val tText = if (previewTalking) cyan else text
            styleButton(btnToggleTalkPreview, cardAlt, tColor, tText, 0)
            styleButton(btnAsciiDensityDown, cardAlt, border, text, 0)
            styleButton(btnAsciiDensityUp, cardAlt, border, text, 0)
            styleButton(btnAsciiColor, cardAlt, magenta, magenta, 0)
            styleButton(btnAsciiZoom, cardAlt, cyan, cyan, 0)
            styleButton(btnSendAvatarToCarplay, cardAlt, cyan, cyan, 0)
            styleButton(btnPullAvatarToScanner, cardAlt, magenta, magenta, 0)
        }
        styleButton(btnAvatarCtrl, cardAlt, magenta, magenta, 0)
        styleButton(btnConfig, cardAlt, cyan, cyan, 0)
        styleButton(btnGeminiKey, cardAlt, gold, gold, 0)
        styleButton(btnDb, cardAlt, magenta, magenta, 0)
        stylePromptModeButton()
        styleButton(btnLab, cardAlt, cyan, cyan, 0)
        if (::btnMenuDrawer.isInitialized) styleButton(btnMenuDrawer, cardAlt, cyan, cyan, 0)
        if (::btnDriveMode.isInitialized) {
            val dmColor = if (drivingModeEnabled) gold else text
            styleButton(btnDriveMode, cardAlt, dmColor, dmColor, 0)
            btnDriveMode.text = if (drivingModeEnabled) "🚗 ON" else "🚗"
        }
        btnTheme.text = if (isDark) "☀" else "☾"
        styleButton(btnTheme, cardAlt, border, text, 0)
        styleButton(btnMute, cardAlt, border, text, 0)
        styleButton(btnCopyLogs, cardAlt, cyan, cyan, 0)
        val playerBtnText = if (isDark) "#FFFFFF" else "#19142C"
        val playerBtnBorder = if (isDark) "#FFFFFF" else "#5D547A"
        val playerBtnFill = if (isDark) "#22FFFFFF" else "#FFFFFF"
        styleButton(btnPrev, playerBtnFill, playerBtnBorder, playerBtnText, 0)
        styleButton(btnTogglePlay, playerBtnFill, playerBtnBorder, playerBtnText, 0)
        styleButton(btnNext, playerBtnFill, playerBtnBorder, playerBtnText, 0)
        styleButton(btnTracks, playerBtnFill, playerBtnBorder, playerBtnText, 0)
        styleButton(btnFact, playerBtnFill, playerBtnBorder, playerBtnText, 0)
        styleButton(btnLyrics, playerBtnFill, playerBtnBorder, playerBtnText, 0)
        styleButton(btnKaraokeStyle, playerBtnFill, playerBtnBorder, playerBtnText, 0)
        styleButton(btnMic, playerBtnFill, playerBtnBorder, playerBtnText, 0)
        styleButton(btnTypeCmd, playerBtnFill, playerBtnBorder, playerBtnText, 0)
        styleButton(btnConnect, cardAlt, cyan, cyan, 10)
        styleButton(btnDisconnect, cardAlt, magenta, magenta, 10)
        styleButton(btnSim, cardAlt, gold, gold, 10)
        styleButton(btnTestVoice, cardAlt, cyan, text, 10)
        styleButton(btnStopBg, cardAlt, magenta, magenta, 10)
    }

    private fun applyDrivingModeUI() {
        val hideInDrive = if (drivingModeEnabled) View.GONE else View.VISIBLE
        listOfNotNull(
            if (::btnMenuDrawer.isInitialized) btnMenuDrawer else null,
            if (::sliderCard.isInitialized) sliderCard else null
        ).forEach { it.visibility = hideInDrive }
        if (drivingModeEnabled) {
            toolsDrawerOpen = false
            if (::toolsDrawerRow.isInitialized) toolsDrawerRow.visibility = View.GONE
            if (::btnMenuDrawer.isInitialized) btnMenuDrawer.text = "☰"
            if (::configPanel.isInitialized) configPanel.visibility = View.GONE
            if (::logCard.isInitialized) logCard.visibility = View.GONE
            restoreUiControls()
        }
        applyTheme()
    }

    private fun setAppTheme(dark: Boolean, announce: Boolean) {
        isDark = dark
        savePref { putBoolean("dark_mode", isDark) }
        applyTheme()
        svc()?.recordRecentAction("Tema -> ${if (isDark) "Oscuro" else "Claro"}")
        svc()?.notifyThemeChanged(isDark)
        if (announce) {
            svc()?.speak(if (isDark) "Modo oscuro activado." else "Modo claro activado.")
        }
    }

    private fun savePref(block: android.content.SharedPreferences.Editor.() -> Unit) {
        getSharedPreferences("lilyxm7", Context.MODE_PRIVATE).edit().apply(block).commit()
    }

    private fun populateVoiceSpinner() {
        val labels = if (spanishVoices.isEmpty()) {
            listOf("Voz del sistema por defecto")
        } else {
            spanishVoices.mapIndexed { idx, v -> "${idx + 1}. ${v.name} (${v.locale.country})" }
        }
        suppressSpinnerEvent = true
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, labels)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        voiceSpinner.adapter = adapter
        if (currentVoiceIdx in spanishVoices.indices) {
            voiceSpinner.setSelection(currentVoiceIdx, false)
        }
        suppressSpinnerEvent = false
    }

    private fun animateTempColor(targetColor: Int) {
        if (targetColor == currentTempColor) return
        val anim = ValueAnimator.ofArgb(currentTempColor, targetColor).apply {
            duration = 260
            addUpdateListener { va ->
                val col = va.animatedValue as Int
                tempText.setTextColor(col)
                zoneText.setTextColor(col)
            }
        }
        currentTempColor = targetColor
        anim.start()
    }

    private fun connectFirstUsb() {
        val list = usbManager.deviceList.values.toList()
        if (list.isEmpty()) return
        val dev = list.firstOrNull { it.vendorId == 0x0403 } ?: list.first()
        if (usbManager.hasPermission(dev)) {
            svc()?.startUsb(dev)
        } else {
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            val permIntent = Intent(ACTION_USB_PERMISSION).setPackage(packageName)
            val pi = PendingIntent.getBroadcast(this, 0, permIntent, flags)
            usbManager.requestPermission(dev, pi)
        }
    }

    private fun registerUsbReceivers() {
        val filter = IntentFilter().apply {
            addAction(ACTION_USB_PERMISSION)
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(usbReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(usbReceiver, filter)
        }
    }

    @Suppress("DEPRECATION")
    private fun getUsbDevice(intent: Intent): UsbDevice? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
        } else {
            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
        }
    }

    override fun onDestroy() {
        try { unregisterReceiver(usbReceiver) } catch (_: Exception) {}
        speechRecognizer?.destroy()
        LilyScannerService.instance?.attachListener(null)
        // NO detenemos LilyScannerService aquí para que siga leyendo la Vitara en segundo plano
        super.onDestroy()
    }
}
