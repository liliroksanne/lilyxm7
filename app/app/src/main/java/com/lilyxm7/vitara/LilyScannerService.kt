package com.lilyxm7.vitara

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationCompat
import androidx.media.app.NotificationCompat.MediaStyle
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TreeMap
import java.util.concurrent.Executors
import kotlin.concurrent.thread

class LilyScannerService : Service(), TextToSpeech.OnInitListener {

    interface UiListener {
        fun onTelemetryChanged(tel: VitaraTelemetry)
        fun onCarplayPhaseChanged(phase: LinkPhase, label: String)
        fun onCarplayTrackState(playing: Boolean, vol: Int, title: String)
        fun onCarplayPosition(posMs: Int, durMs: Int)
        fun onCarplayCover(bmp: Bitmap?)
        fun onVoicesLoaded(voices: List<Voice>, selectedIdx: Int)
        fun onLogsChanged(logsText: String)
        fun onMischiefTriggered(action: MischiefAction)
        fun onCarplayFft(bands: IntArray)
        fun onSpeechStateChanged(speaking: Boolean)
        fun onCarplayCoverGallery(bitmaps: List<Bitmap>)
        fun onAvatarLocationChanged(onScanner: Boolean, reasonPhrase: String?)
    }

    companion object {
        private const val CHANNEL_ID = "lilyxm7_live_channel"
        private const val NOTIF_ID = 1007
        const val ACTION_PREV = "com.lilyxm7.vitara.ACTION_PREV"
        const val ACTION_TOGGLE = "com.lilyxm7.vitara.ACTION_TOGGLE"
        const val ACTION_NEXT = "com.lilyxm7.vitara.ACTION_NEXT"
        const val ACTION_STOP = "com.lilyxm7.vitara.ACTION_STOP"

        @Volatile
        var instance: LilyScannerService? = null
            private set
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var usbManager: UsbManager
    private lateinit var obdClient: VitaraObdClient
    lateinit var carplayServer: CarplayLinkServer
        private set
    private lateinit var mediaSession: MediaSessionCompat

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    var spanishVoices: List<Voice> = emptyList()
        private set
    var currentVoiceIdx = 0
        private set

    var latestTelemetry = VitaraTelemetry()
        private set
    var availableTracks: List<CarplayTrack> = emptyList()
        private set
    var carplayLabel = "CARPLAY: ESPERANDO CONEXIÓN (8790)"
        private set
    var carplayPhase = LinkPhase.WAITING
        private set
    var currentSongTitle = "Sin pista reproduciendo"
        private set
    var isSongPlaying = false
        private set
    var currentPosMs = 0
        private set
    var currentDurMs = 0
        private set
    var currentCover: Bitmap? = null
        private set
    var currentAsciiNotifCover: Bitmap? = null
        private set
    var currentCoverGallery: List<Bitmap> = emptyList()
        private set
    var isAvatarOnScanner: Boolean = true
        private set
    private var rawCover: Bitmap? = null
    private var currentCoverTrack: String? = null
    private var lastCountedTrack: String? = null

    private val fftDbExecutor = Executors.newSingleThreadExecutor()
    private var lastFftLogMs = 0L
    @Volatile
    var logsEnabled: Boolean = true
        private set
    @Volatile
    private var activeFftTrackId: String = ""
    @Volatile
    private var fftCacheHit: Boolean = false
    private var cachedTrackFft: TreeMap<Int, IntArray>? = null
    private var lastSyncedPosMs: Int = 0
    private var lastPosSyncElapsedMs: Long = 0L
    private var fftTickerRunning = false
    private val fftPlaybackTick = object : Runnable {
        override fun run() {
            if (!fftCacheHit || !isSongPlaying || cachedTrackFft.isNullOrEmpty()) {
                fftTickerRunning = false
                return
            }
            val map = cachedTrackFft ?: return
            val elapsed = (SystemClock.elapsedRealtime() - lastPosSyncElapsedMs).toInt().coerceAtLeast(0)
            val estPos = (lastSyncedPosMs + elapsed).coerceAtLeast(0)
            val entry = map.floorEntry(estPos) ?: map.firstEntry()
            if (entry != null) {
                uiListener?.onCarplayFft(entry.value)
            }
            mainHandler.postDelayed(this, 110L)
        }
    }

    private var spokenWaiting = false
    private var spokenOnline = false
    private var fanAlertActive = false
    private var highAlertSpoken = false
    private var lastDangerSpokenMs = 0L
    private var wasCarplayConnected = false
    private var tempCameForSpeech = false
    private var lastRandomSpeechHopMs = 0L
    private var lastUserVoiceMs = System.currentTimeMillis()
    private var lastSilenceQuipMs = 0L

    fun markUserSpoke() {
        lastUserVoiceMs = System.currentTimeMillis()
    }

    private val silenceAndPresenceRunnable = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            val prefs = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
            val key = prefs.getString("gemini_api_key", "")?.trim().orEmpty()
            val model = prefs.getString("gemini_model", GeminiClient.DEFAULT_MODEL)?.trim().orEmpty()
                .ifEmpty { GeminiClient.DEFAULT_MODEL }
            val promptMode = prefs.getBoolean("prompt_mode_enabled", false)

            // 1) Si el avatar está en el celular dejando el CarPlay solo
            if (isAvatarOnScanner && carplayServer.isConnected && kotlin.random.Random.nextFloat() < 0.55f) {
                if (promptMode && key.isNotEmpty()) {
                    val p = "Eres Alice en el celular de Lily. Di en 1 frase corta graciosa que ya dejaste el CarPlay solo en el tablero y estás cotorreando desde el cel."
                    GeminiClient.askDetailed(key, p, model) { reply, _ ->
                        if (!reply.isNullOrBlank()) mainHandler.post { speak(reply) }
                    }
                } else if (!promptMode) {
                    speak("No ma, ya dejé el CarPlay solo allá en el tablero por andar aquí en tu cel, Lily.")
                }
            } else if (promptMode && key.isNotEmpty() && now - lastUserVoiceMs >= 4 * 60_000L && now - lastSilenceQuipMs >= 5 * 60_000L) {
                // 2) Modo Prompt ON + silencio prolongado: contar minutos y tirarle carrilla con Gemini
                lastSilenceQuipMs = now
                val silentMin = ((now - lastUserVoiceMs) / 60_000L).coerceAtLeast(4L)
                val p = "Llevas $silentMin minutos en silencio sin que tu mejor amiga Lily te hable en la Vitara (suena: $currentSongTitle). " +
                    "Di 1 frase corta pícara y medio grosera de compas reclamando por qué está tan callada."
                GeminiClient.askDetailed(key, p, model) { reply, err ->
                    if (!reply.isNullOrBlank()) {
                        mainHandler.post { speak(reply) }
                    } else if (!err.isNullOrBlank()) {
                        appendLog("Silencio Gemini ERROR: $err")
                    }
                }
            }
            mainHandler.postDelayed(this, 3 * 60_000L)
        }
    }

    private var slowDriveStartMs = 0L
    private var stoppedStartMs = 0L
    private var fastStartMs = 0L
    private var lastSassyCommentMs = 0L
    private val slowPhrases = listOf(
        "¿Por qué vamos tan lento? ¡Acelérale tantito!",
        "El tráfico está cabrón por aquí, ¿eh? Paciencia.",
        "A este paso llegamos mañana, métele pata."
    )
    private var sassyIdx = 0

    val voiceDb by lazy { VoiceHistoryDb(this) }
    private val mischiefRunnable = object : Runnable {
        override fun run() {
            val action = BotMischiefEngine.pickNextDailyAction(this@LilyScannerService)
            triggerMischief(action)
            scheduleNextMischief()
        }
    }

    private var djFactTurn = false
    private val djDropRunnable = object : Runnable {
        override fun run() {
            if (isSongPlaying && carplayServer.isConnected) {
                triggerDjDropNow()
            }
            scheduleNextDjDrop()
        }
    }

    private fun scheduleNextDjDrop() {
        mainHandler.removeCallbacks(djDropRunnable)
        val delayMs = kotlin.random.Random.nextLong(6 * 60_000L, 8 * 60_000L + 1L)
        mainHandler.postDelayed(djDropRunnable, delayMs)
    }

    private val recentActionsLock = Any()
    private val recentActionContext = ArrayDeque<String>(10)

    fun recordRecentAction(summary: String) {
        val clean = summary.replace("\n", " ").trim().take(70)
        if (clean.isEmpty()) return
        val stamp = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
        val entry = "[$stamp] $clean"
        synchronized(recentActionsLock) {
            if (recentActionContext.size >= 8) recentActionContext.removeFirst()
            recentActionContext.addLast(entry)
            getSharedPreferences("lilyxm7", Context.MODE_PRIVATE).edit()
                .putString("recent_actions_ctx", recentActionContext.joinToString("\n"))
                .apply()
        }
    }

    fun getRecentActionsContext(maxItems: Int = 6): String {
        synchronized(recentActionsLock) {
            if (recentActionContext.isEmpty()) {
                val saved = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
                    .getString("recent_actions_ctx", "")?.trim().orEmpty()
                if (saved.isNotEmpty()) {
                    saved.lines().takeLast(8).forEach { recentActionContext.addLast(it) }
                }
            }
            if (recentActionContext.isEmpty()) return "ninguna"
            return recentActionContext.takeLast(maxItems).joinToString(" | ")
        }
    }

    @Volatile private var isTtsSpeaking = false
    private val speechQueue = ArrayDeque<String>(4)
    @Volatile private var lastAutoEventMs = 0L
    @Volatile private var lastCarplayConnectMs = 0L

    private fun isPromptModeEnabled(): Boolean =
        getSharedPreferences("lilyxm7", Context.MODE_PRIVATE).getBoolean("prompt_mode_enabled", false)

    private fun speakAliceEvent(situationPrompt: String, botFallback: String, bypassCooldown: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        if (!bypassCooldown && (now - lastAutoEventMs < 3_500L)) {
            appendLog("Evento omitido por cooldown anti-choque.")
            return
        }
        lastAutoEventMs = now
        val prefs = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
        val promptMode = prefs.getBoolean("prompt_mode_enabled", false)
        val key = prefs.getString("gemini_api_key", "")?.trim().orEmpty()
        val model = prefs.getString("gemini_model", GeminiClient.DEFAULT_MODEL)?.trim().orEmpty()
            .ifEmpty { GeminiClient.DEFAULT_MODEL }
        if (promptMode) {
            if (key.isEmpty()) return
            val recent = getRecentActionsContext(4)
            val fullPrompt = "Eres Alice, un alma atrapada dentro de sistemas Android en la Suzuki Vitara 2008 de tu mejor amiga Lily. " +
                "Hablas como mexicana de compas: pícara, sarcástica, medio grosera de cariño. " +
                "Responde en 1 sola frase corta (máximo 16 palabras, sin markdown ni emojis) para decirla en voz alta. " +
                "Reciente: $recent. Situación: $situationPrompt"
            GeminiClient.askDetailed(key, fullPrompt, model) { reply, err ->
                if (!reply.isNullOrBlank()) {
                    val clean = GeminiResponseParser.parse(reply).cleanReply.ifBlank { reply.trim() }
                    mainHandler.post { speak(clean) }
                } else if (!err.isNullOrBlank()) {
                    mainHandler.post { appendLog("Alice Evento Gemini ERROR: $err") }
                }
            }
        } else {
            if (botFallback.isNotBlank()) speak(botFallback)
        }
    }

    fun triggerDjDropNow() {
        djFactTurn = !djFactTurn
        val title = currentSongTitle
        val prefs = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
        val key = prefs.getString("gemini_api_key", "")?.trim().orEmpty()
        val model = prefs.getString("gemini_model", GeminiClient.DEFAULT_MODEL)?.trim().orEmpty()
            .ifEmpty { GeminiClient.DEFAULT_MODEL }
        val promptMode = isPromptModeEnabled()
        if (djFactTurn && title.isNotBlank() && !title.contains("Sin pista", ignoreCase = true) && key.isNotEmpty()) {
            val cached = voiceDb.getCachedTrackFact(title)
            if (!cached.isNullOrBlank()) {
                appendLog("Vitara FM (Dato caché): $cached")
                speak("Dato de cabina: $cached")
            } else {
                val p = "Dame 1 dato curioso breve (máximo 2 frases) de la canción o artista: $title"
                GeminiClient.askDetailed(key, p, model) { fact, _ ->
                    if (!fact.isNullOrBlank()) {
                        voiceDb.saveTrackFact(title, fact)
                        mainHandler.post {
                            appendLog("Vitara FM (Dato Gemini): $fact")
                            speak("Dato de cabina: $fact")
                        }
                    } else if (!promptMode) {
                        mainHandler.post {
                            val drop = RadioDjEngine.pickRandomDjDrop(title, latestTelemetry.speedKmh, latestTelemetry.coolantC)
                            appendLog("Vitara FM: $drop")
                            speak(drop)
                        }
                    }
                }
            }
        } else if (promptMode) {
            speakAliceEvent(
                "Eres locutora loca de Vitara FM; suena \"$title\", velocidad ${latestTelemetry.speedKmh ?: 0} km/h, motor ${latestTelemetry.coolantC ?: "--"}°C. Tira una mamada de radio.",
                ""
            )
        } else {
            val drop = RadioDjEngine.pickRandomDjDrop(title, latestTelemetry.speedKmh, latestTelemetry.coolantC)
            appendLog("Vitara FM: $drop")
            speak(drop)
        }
    }

    private fun scheduleNextMischief() {
        mainHandler.removeCallbacks(mischiefRunnable)
        val delayMs = kotlin.random.Random.nextLong(8 * 60_000L, 14 * 60_000L + 1L)
        mainHandler.postDelayed(mischiefRunnable, delayMs)
    }

    fun moveAvatarToCarplay(phrase: String? = "Me regreso al CarPlay, ahí nos vemos en el estéreo.") {
        isAvatarOnScanner = false
        recordRecentAction("Avatar -> CarPlay")
        carplayServer.sendCommand("AVATAR:SHOW")
        mainHandler.post { uiListener?.onAvatarLocationChanged(false, phrase) }
        if (!phrase.isNullOrBlank()) {
            val prefs = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
            val promptMode = prefs.getBoolean("prompt_mode_enabled", false)
            val key = prefs.getString("gemini_api_key", "")?.trim().orEmpty()
            val model = prefs.getString("gemini_model", GeminiClient.DEFAULT_MODEL)?.trim().orEmpty()
                .ifEmpty { GeminiClient.DEFAULT_MODEL }
            if (promptMode && key.isNotEmpty() && phrase.startsWith("Me regreso al CarPlay")) {
                GeminiClient.askDetailed(key, "Di en 1 frase corta de Alice que te regresas a la pantalla del CarPlay en el estéreo.", model) { r, _ ->
                    mainHandler.post { speak(r ?: phrase) }
                }
            } else {
                speak(phrase)
            }
        }
    }

    fun moveAvatarToScanner(phrase: String? = "¡Ya llegué a tu Galaxy Ultra! Dejé el estéreo solo un rato.") {
        isAvatarOnScanner = true
        recordRecentAction("Avatar -> Celular")
        carplayServer.sendCommand("AVATAR:HIDE")
        mainHandler.post { uiListener?.onAvatarLocationChanged(true, phrase) }
        if (!phrase.isNullOrBlank()) {
            val prefs = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
            val promptMode = prefs.getBoolean("prompt_mode_enabled", false)
            val key = prefs.getString("gemini_api_key", "")?.trim().orEmpty()
            val model = prefs.getString("gemini_model", GeminiClient.DEFAULT_MODEL)?.trim().orEmpty()
                .ifEmpty { GeminiClient.DEFAULT_MODEL }
            if (promptMode && key.isNotEmpty() && phrase.contains("Galaxy Ultra")) {
                GeminiClient.askDetailed(key, "Di en 1 frase corta de Alice que dejaste el CarPlay solo y te pasaste al celular de Lily.", model) { r, _ ->
                    mainHandler.post { speak(r ?: phrase) }
                }
            } else {
                speak(phrase)
            }
        }
    }

    fun triggerMischief(action: MischiefAction, silent: Boolean = false) {
        val promptMode = isPromptModeEnabled()
        val effectiveSilent = silent || promptMode
        appendLog("Bot travesura [#${action.id}]: ${action.title}")
        recordRecentAction("Travesura: ${action.title}")
        when (action.effect) {
            MischiefEffect.INVADE_SCANNER -> {
                moveAvatarToScanner(if (effectiveSilent) null else action.speech)
                mainHandler.postDelayed({
                    if (carplayServer.isConnected) {
                        moveAvatarToCarplay(if (effectiveSilent) null else "Me regreso al CarPlay, ahí nos vemos en el estéreo.")
                    }
                }, 12_000L)
            }
            MischiefEffect.PAUSE_PRANK -> {
                if (!effectiveSilent) speak(action.speech)
                if (isSongPlaying) {
                    carplayServer.sendCommand("PAUSE")
                    mainHandler.postDelayed({
                        carplayServer.sendCommand("PLAY")
                    }, 3_500L)
                }
            }
            MischiefEffect.DUCK_PRANK -> {
                if (!effectiveSilent) speak(action.speech)
                val orig = carplayServer.currentVolume
                val low = (orig - 35).coerceAtLeast(15)
                carplayServer.sendCommand("VOL:$low")
                mainHandler.postDelayed({
                    carplayServer.sendCommand("VOL:$orig")
                }, 3_200L)
            }
            MischiefEffect.CARPLAY_GLITCH,
            MischiefEffect.CARPLAY_PULSE,
            MischiefEffect.CARPLAY_COLOR_FLASH,
            MischiefEffect.CARPLAY_ROLL,
            MischiefEffect.CARPLAY_GRAVITY,
            MischiefEffect.CARPLAY_TINY,
            MischiefEffect.CARPLAY_UPSIDE_DOWN,
            MischiefEffect.CARPLAY_MIRROR,
            MischiefEffect.CARPLAY_BOUNCE,
            MischiefEffect.CARPLAY_GHOST,
            MischiefEffect.CARPLAY_TILT,
            MischiefEffect.CARPLAY_SPIN_AVATAR -> {
                if (carplayServer.isConnected) {
                    carplayServer.sendCommand("MISCHIEF|${action.effect.name}|${action.speech}")
                }
                if (!effectiveSilent) speak(action.speech)
            }
            else -> if (!effectiveSilent) speak(action.speech)
        }
        if (promptMode && !silent) {
            speakAliceEvent("Acabas de hacerle esta travesura en la app a Lily: ${action.title}. Búrlate tantito.", action.speech)
        }
        mainHandler.post { uiListener?.onMischiefTriggered(action) }
    }

    private val logLines = ArrayDeque<String>(40)
    private var uiListener: UiListener? = null
    private var lastNotifUpdateMs = 0L

    override fun onCreate() {
        super.onCreate()
        instance = this
        usbManager = getSystemService(Context.USB_SERVICE) as UsbManager
        logsEnabled = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE).getBoolean("logs_enabled", true)
        createNotificationChannel()
        initMediaSession()
        tts = TextToSpeech(this, this)

        obdClient = VitaraObdClient(
            onUpdate = { tel ->
                mainHandler.post { handleTelemetry(tel) }
            },
            onLog = { msg ->
                mainHandler.post { appendLog(msg) }
            }
        )

        carplayServer = CarplayLinkServer(
            onPhase = { phase, label ->
                mainHandler.post {
                    val prev = carplayPhase
                    carplayPhase = phase
                    carplayLabel = "● $label"
                    if (phase != LinkPhase.CONNECTED) {
                        isSongPlaying = false
                        syncFftCacheTicker()
                        uiListener?.onCarplayTrackState(false, carplayServer.currentVolume, currentSongTitle)
                        if (phase == LinkPhase.WAITING) {
                            if (!isAvatarOnScanner) {
                                moveAvatarToScanner(null)
                            } else {
                                uiListener?.onAvatarLocationChanged(true, null)
                            }
                            if (wasCarplayConnected && prev != LinkPhase.WAITING) {
                                speakAliceEvent(
                                    "Se acaba de perder la conexión con el CarPlay del estéreo y ya regresaste al celular de Lily. Di algo corto y pícaro.",
                                    "Se perdió la conexión con CarPlay, ya regresé al escáner."
                                )
                            }
                        }
                    }
                    uiListener?.onCarplayPhaseChanged(phase, carplayLabel)
                    if (phase == LinkPhase.WAITING && wasCarplayConnected && prev != LinkPhase.WAITING) {
                        wasCarplayConnected = false
                    }
                    updateNotification(force = true)
                }
            },
            onTracksUpdated = { tracks, firstConnect ->
                mainHandler.post {
                    availableTracks = tracks
                    if (firstConnect) {
                        lastCarplayConnectMs = SystemClock.elapsedRealtime()
                        wasCarplayConnected = true
                        val prefs = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
                        val dark = prefs.getBoolean("dark_mode", false)
                        carplayServer.sendCommand(if (dark) "THEME:DARK" else "THEME:LIGHT")

                        val timeStr = SimpleDateFormat("H:mm", Locale.getDefault()).format(Date())
                        WeatherFetcher.fetchAmbientTemp { ambientC ->
                            mainHandler.post {
                                val tempPart = if (ambientC != null) ", estamos a $ambientC grados afuera" else ""
                                speakAliceEvent(
                                    "Acaba de conectarse el CarPlay de la Vitara. Son las $timeStr$tempPart y hay ${tracks.size} rolas listas. Saluda y tira una mamada.",
                                    "CarPlay listo. Son las $timeStr$tempPart y tenemos ${tracks.size} rolas en cabina."
                                )
                                mainHandler.postDelayed({
                                    if (carplayServer.isConnected && isAvatarOnScanner) {
                                        moveAvatarToCarplay(null)
                                    }
                                }, 4_500L)
                            }
                        }
                    }
                }
            },
            onState = { playing, vol, posMs, durMs, title ->
                mainHandler.post {
                    isSongPlaying = playing
                    currentSongTitle = title
                    currentPosMs = posMs
                    currentDurMs = durMs
                    lastSyncedPosMs = posMs
                    lastPosSyncElapsedMs = SystemClock.elapsedRealtime()
                    handleTrackUpdate(title, playing)
                    syncFftCacheTicker()
                    uiListener?.onCarplayTrackState(playing, vol, title)
                    uiListener?.onCarplayPosition(posMs, durMs)
                    updateMediaPlaybackState()
                    updateNotification(force = true)
                }
            },
            onPosition = { posMs, durMs ->
                mainHandler.post {
                    currentPosMs = posMs
                    currentDurMs = durMs
                    lastSyncedPosMs = posMs
                    lastPosSyncElapsedMs = SystemClock.elapsedRealtime()
                    uiListener?.onCarplayPosition(posMs, durMs)
                    updateMediaPlaybackState()
                }
            },
            onCover = { bmp ->
                mainHandler.post {
                    currentCover = bmp
                    uiListener?.onCarplayCover(bmp)
                    updateMediaPlaybackState()
                    updateNotification(force = true)
                }
            },
            onAck = { action, title, playing, vol, posMs, durMs ->
                mainHandler.post {
                    isSongPlaying = playing
                    currentSongTitle = title
                    currentPosMs = posMs
                    currentDurMs = durMs
                    lastSyncedPosMs = posMs
                    lastPosSyncElapsedMs = SystemClock.elapsedRealtime()
                    handleTrackUpdate(title, playing)
                    syncFftCacheTicker()
                    uiListener?.onCarplayTrackState(playing, vol, title)
                    uiListener?.onCarplayPosition(posMs, durMs)
                    updateMediaPlaybackState()
                    updateNotification(force = true)
                    val genre = availableTracks.firstOrNull { it.title.equals(title, ignoreCase = true) }?.genre
                    if (action in setOf("NEXT", "PREV", "PLAY", "PAUSE", "PLAY_INDEX", "TOGGLE", "VOL")) {
                        recordRecentAction("CarPlay $action: ${title.take(28)} (vol $vol%)")
                    }
                    val sinceConnectMs = SystemClock.elapsedRealtime() - lastCarplayConnectMs
                    if (sinceConnectMs < 6_000L) {
                        // Evitar choque con el saludo de enlace recién disparado
                    } else if (isPromptModeEnabled()) {
                        val eventDesc = when (action) {
                            "NEXT", "PREV", "PLAY_INDEX" -> "Cambió la canción a \"$title\" (género: ${genre ?: "variado"}). Comenta algo pícaro o gracioso de la rola."
                            "PLAY" -> "Le dio play a \"$title\"."
                            "PAUSE" -> "Pausó la música (\"$title\"). Reclámale o di una mamada."
                            "TOGGLE" -> if (playing) "Reanudó \"$title\"." else "Pausó \"$title\"."
                            "VOL" -> "Cambió el volumen del CarPlay a $vol%."
                            else -> null
                        }
                        if (eventDesc != null) {
                            speakAliceEvent(eventDesc, "")
                        }
                    } else {
                        val msg = when (action) {
                            "NEXT", "PREV", "PLAY", "PAUSE", "PLAY_INDEX" ->
                                RadioDjEngine.introForTrack(action, title, genre)
                            "TOGGLE" ->
                                RadioDjEngine.introForTrack(if (playing) "PLAY" else "PAUSE", title, genre)
                            "VOL" -> "Volumen al $vol por ciento."
                            else -> null
                        }
                        if (msg != null) speak(msg)
                    }
                }
            },
            onLog = { msg -> mainHandler.post { appendLog(msg) } },
            onFft = { posMs, bands ->
                val now = SystemClock.elapsedRealtime()
                if (now - lastFftLogMs > 2500L) {
                    lastFftLogMs = now
                    val maxB = bands.maxOrNull() ?: 0
                    appendLog("FFT rx pos=${posMs}ms max=$maxB cacheHit=$fftCacheHit")
                }
                if (!fftCacheHit && activeFftTrackId.isNotEmpty()) {
                    val savePos = if (posMs >= 0) posMs else currentPosMs
                    val tid = activeFftTrackId
                    val copy = bands.copyOf()
                    fftDbExecutor.execute { voiceDb.saveFftFrame(tid, savePos, copy) }
                }
                mainHandler.post { uiListener?.onCarplayFft(bands) }
            }
        )

        carplayServer.start()
        scheduleNextMischief()
        scheduleNextDjDrop()
        mainHandler.removeCallbacks(silenceAndPresenceRunnable)
        mainHandler.postDelayed(silenceAndPresenceRunnable, 3 * 60_000L)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIF_ID, buildNotification())
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PREV -> carplayServer.sendCommand("PREV")
            ACTION_TOGGLE -> carplayServer.sendCommand("TOGGLE")
            ACTION_NEXT -> carplayServer.sendCommand("NEXT")
            ACTION_STOP -> {
                stopAllAndExit()
                return START_NOT_STICKY
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    fun attachListener(listener: UiListener?) {
        uiListener = listener
        if (listener != null) {
            listener.onTelemetryChanged(latestTelemetry)
            listener.onCarplayPhaseChanged(carplayPhase, carplayLabel)
            listener.onCarplayTrackState(isSongPlaying, carplayServer.currentVolume, currentSongTitle)
            listener.onCarplayPosition(currentPosMs, currentDurMs)
            listener.onCarplayCover(currentCover)
            if (currentCoverGallery.isNotEmpty()) listener.onCarplayCoverGallery(currentCoverGallery)
            listener.onAvatarLocationChanged(isAvatarOnScanner, null)
            listener.onVoicesLoaded(spanishVoices, currentVoiceIdx)
            listener.onLogsChanged(getLogsText())
        }
    }

    fun startUsb(device: UsbDevice) {
        obdClient.startUsb(usbManager, device)
    }

    fun startSimulator() {
        obdClient.startSimulator()
    }

    fun stopObd() {
        obdClient.stop()
        spokenWaiting = false
        spokenOnline = false
        fanAlertActive = false
        highAlertSpoken = false
    }

    fun selectVoice(index: Int, announce: Boolean = false) {
        if (index !in spanishVoices.indices) return
        if (index == currentVoiceIdx && !announce) return
        currentVoiceIdx = index
        val chosen = spanishVoices[index]
        tts?.voice = chosen
        getSharedPreferences("lilyxm7", Context.MODE_PRIVATE).edit()
            .putString("voice_name", chosen.name)
            .apply()
        appendLog("Voz elegida: ${chosen.name}")
        if (announce) speak("Voz de cabina actualizada.")
    }

    fun stopSpeaking() {
        synchronized(speechQueue) { speechQueue.clear() }
        isTtsSpeaking = false
        runCatching { tts?.stop() }
    }

    fun speak(message: String, queueAdd: Boolean = false) {
        val prefs = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
        val clean = message.trim()
        if (clean.isEmpty() || prefs.getBoolean("muted", false) || !ttsReady) return
        if (isTtsSpeaking && !queueAdd) {
            synchronized(speechQueue) {
                if (speechQueue.size < 2 && speechQueue.lastOrNull() != clean) {
                    speechQueue.addLast(clean)
                }
            }
            return
        }
        speakInternal(clean, queueAdd)
    }

    private fun speakInternal(message: String, queueAdd: Boolean = false) {
        val now = System.currentTimeMillis()
        if (carplayServer.isConnected && !isAvatarOnScanner &&
            now - lastRandomSpeechHopMs > 90_000L &&
            kotlin.random.Random.nextFloat() < 0.25f
        ) {
            lastRandomSpeechHopMs = now
            tempCameForSpeech = true
            moveAvatarToScanner(null)
        }
        if (carplayServer.isConnected) {
            val shortMsg = message.replace("\n", " ").trim().take(140)
            carplayServer.sendCommand("DUCK:1")
            carplayServer.sendCommand("SPEAK:$shortMsg")
        }
        isTtsSpeaking = true
        val mode = if (queueAdd) TextToSpeech.QUEUE_ADD else TextToSpeech.QUEUE_FLUSH
        tts?.speak(message, mode, null, "lily_${System.currentTimeMillis()}")
    }

    fun stopAllAndExit() {
        obdClient.stop()
        carplayServer.stop()
        tts?.stop()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        val res = tts?.setLanguage(Locale("es", "MX"))
        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
            tts?.setLanguage(Locale("es", "ES"))
        }
        spanishVoices = tts?.voices
            ?.filter { it.locale.language == "es" && !it.isNetworkConnectionRequired }
            ?.sortedBy { it.name }
            ?: emptyList()

        val prefs = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
        val savedName = prefs.getString("voice_name", null)
        val savedIdx = if (savedName != null) spanishVoices.indexOfFirst { it.name == savedName } else -1

        if (savedIdx >= 0) {
            currentVoiceIdx = savedIdx
            tts?.voice = spanishVoices[savedIdx]
        } else {
            val femaleIdx = spanishVoices.indexOfFirst { v ->
                v.name.contains("female", true) ||
                    v.name.contains("_f", true) ||
                    v.name.contains("sfb", true) ||
                    v.name.contains("eef", true)
            }
            if (femaleIdx >= 0) {
                currentVoiceIdx = femaleIdx
                tts?.voice = spanishVoices[femaleIdx]
            }
        }

        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                isTtsSpeaking = true
                carplayServer.sendCommand("DUCK:1")
                carplayServer.sendCommand("SPEAK_ON")
                mainHandler.post { uiListener?.onSpeechStateChanged(true) }
            }
            override fun onDone(utteranceId: String?) {
                isTtsSpeaking = false
                val nextMsg = synchronized(speechQueue) {
                    if (speechQueue.isNotEmpty()) speechQueue.removeFirst() else null
                }
                if (nextMsg != null) {
                    mainHandler.postDelayed({ speakInternal(nextMsg, queueAdd = false) }, 180L)
                    return
                }
                carplayServer.sendCommand("SPEAK_END")
                carplayServer.sendCommand("DUCK:0")
                mainHandler.post {
                    uiListener?.onSpeechStateChanged(false)
                    if (tempCameForSpeech) {
                        tempCameForSpeech = false
                        mainHandler.postDelayed({
                            if (carplayServer.isConnected && isAvatarOnScanner) {
                                moveAvatarToCarplay(null)
                            }
                        }, 1800L)
                    }
                }
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                isTtsSpeaking = false
                val nextMsg = synchronized(speechQueue) {
                    if (speechQueue.isNotEmpty()) speechQueue.removeFirst() else null
                }
                if (nextMsg != null) {
                    mainHandler.postDelayed({ speakInternal(nextMsg, queueAdd = false) }, 180L)
                    return
                }
                carplayServer.sendCommand("SPEAK_END")
                carplayServer.sendCommand("DUCK:0")
                mainHandler.post {
                    uiListener?.onSpeechStateChanged(false)
                    if (tempCameForSpeech) {
                        tempCameForSpeech = false
                        mainHandler.postDelayed({
                            if (carplayServer.isConnected && isAvatarOnScanner) {
                                moveAvatarToCarplay(null)
                            }
                        }, 1500L)
                    }
                }
            }
        })

        if (spanishVoices.isNotEmpty()) {
            appendLog("Voces ES (${spanishVoices.size}): ${spanishVoices[currentVoiceIdx].name}")
        }
        uiListener?.onVoicesLoaded(spanishVoices, currentVoiceIdx)
        tts?.setPitch(1.12f)
        tts?.setSpeechRate(1.02f)
        ttsReady = true
        speakAliceEvent(
            "Acabas de arrancar en segundo plano dentro del escáner de la Vitara de Lily. Di un saludo corto de arranque.",
            "Cabina Lily X M 7 al aire en segundo plano."
        )
    }

    private fun handleTelemetry(tel: VitaraTelemetry) {
        latestTelemetry = tel
        uiListener?.onTelemetryChanged(tel)
        updateNotification(force = false)

        val prefs = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
        val fanAlertThreshold = prefs.getInt("fan_alert_threshold", 87).coerceIn(78, 100)
        val fanOffThreshold = (fanAlertThreshold - 7).coerceAtLeast(70)

        val c = tel.coolantC
        if (tel.connected && !tel.ecuOnline && !spokenWaiting) {
            spokenWaiting = true
            spokenOnline = false
            speakAliceEvent(
                "El escáner OBD está conectado pero el carro todavía no enciende. Tírale carrilla a Lily.",
                "Esperando que encienda el carro."
            )
        } else if (tel.ecuOnline && !spokenOnline && c != null) {
            spokenOnline = true
            spokenWaiting = false
            speakAliceEvent(
                "El motor de la Vitara acaba de encender, temperatura actual $c grados. Saluda lista para rodar.",
                "Motor en línea. Temperatura actual $c grados."
            )
        }

        if (tel.ecuOnline && c != null) {
            val now = System.currentTimeMillis()
            if (c >= 105 && now - lastDangerSpokenMs > 25_000) {
                fanAlertActive = true
                highAlertSpoken = true
                lastDangerSpokenMs = now
                speak("Peligro, $c grados. Enciende el ventilador ya.")
            } else if (c >= 98 && !highAlertSpoken) {
                fanAlertActive = true
                highAlertSpoken = true
                speak("Temperatura en $c grados. Conviene encender el ventilador.")
            } else if (c >= fanAlertThreshold && !fanAlertActive) {
                fanAlertActive = true
                speak("$c grados. Deberías encender el ventilador.")
            } else if (fanAlertActive && c <= fanOffThreshold) {
                fanAlertActive = false
                highAlertSpoken = false
                speak("Temperatura en $c grados. Ya puedes apagar el ventilador.")
            }
        }

        // Comentarios pícaros según velocidad / tráfico (bot local o Gemini según Modo Prompt)
        val speed = tel.speedKmh
        val rpm = tel.rpm ?: 0
        if (tel.ecuOnline && speed != null && rpm > 450) {
            val now = System.currentTimeMillis()
            if (speed in 1..18) {
                if (slowDriveStartMs == 0L) slowDriveStartMs = now
                stoppedStartMs = 0L
                fastStartMs = 0L
                if (now - slowDriveStartMs > 45_000 && now - lastSassyCommentMs > 240_000) {
                    lastSassyCommentMs = now
                    val phrase = slowPhrases[sassyIdx % slowPhrases.size]
                    sassyIdx++
                    speakAliceEvent("Llevan rato avanzando lentísimo a $speed km/h en tráfico pesado. Quéjate o búrlate.", phrase)
                }
            } else if (speed == 0) {
                if (stoppedStartMs == 0L) stoppedStartMs = now
                slowDriveStartMs = 0L
                fastStartMs = 0L
                if (now - stoppedStartMs > 60_000 && now - lastSassyCommentMs > 240_000) {
                    lastSassyCommentMs = now
                    speakAliceEvent("Llevan más de un minuto parados a 0 km/h con el motor encendido. Tira un chiste del semáforo.", "¿Semáforo eterno o ya nos estacionamos?")
                }
            } else if (speed >= 95) {
                if (fastStartMs == 0L) fastStartMs = now
                slowDriveStartMs = 0L
                stoppedStartMs = 0L
                if (now - fastStartMs > 35_000 && now - lastSassyCommentMs > 240_000) {
                    lastSassyCommentMs = now
                    speakAliceEvent("Van tendidos en la Vitara a $speed km/h. Di algo pícaro de copiloto.", "¡Aguas! Ya vamos tendidos a $speed kilómetros por hora.")
                }
            } else {
                slowDriveStartMs = 0L
                stoppedStartMs = 0L
                fastStartMs = 0L
            }
        }
    }

    private fun initMediaSession() {
        mediaSession = MediaSessionCompat(this, "LilyXM7VitaraMedia").apply {
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() { carplayServer.sendCommand("PLAY") }
                override fun onPause() { carplayServer.sendCommand("PAUSE") }
                override fun onSkipToNext() { carplayServer.sendCommand("NEXT") }
                override fun onSkipToPrevious() { carplayServer.sendCommand("PREV") }
                override fun onSeekTo(pos: Long) { carplayServer.sendCommand("SEEK:$pos") }
            })
            isActive = true
        }
        updateMediaPlaybackState()
    }

    private fun updateMediaPlaybackState() {
        val state = if (isSongPlaying) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED
        val pb = PlaybackStateCompat.Builder()
            .setActions(
                PlaybackStateCompat.ACTION_PLAY or
                    PlaybackStateCompat.ACTION_PAUSE or
                    PlaybackStateCompat.ACTION_PLAY_PAUSE or
                    PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
                    PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS or
                    PlaybackStateCompat.ACTION_SEEK_TO
            )
            .setState(state, currentPosMs.toLong(), if (isSongPlaying) 1f else 0f)
            .build()
        mediaSession.setPlaybackState(pb)

        val tempStr = latestTelemetry.coolantC?.let { "$it °C" } ?: "-- °C"
        val metaBuilder = MediaMetadataCompat.Builder()
            .putString(MediaMetadataCompat.METADATA_KEY_TITLE, "$tempStr · $currentSongTitle")
            .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, "Vitara 2008 · ${latestTelemetry.rpm ?: "--"} RPM")
            .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, currentDurMs.toLong().coerceAtLeast(0L))
        (currentAsciiNotifCover ?: currentCover)?.let { metaBuilder.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, it) }
        mediaSession.setMetadata(metaBuilder.build())
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "LilyXM7 Vitara & CarPlay",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Temperatura en vivo y controles de música CarPlay"
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(ch)
        }
    }

    private fun serviceAction(action: String, reqCode: Int): PendingIntent {
        val intent = Intent(this, LilyScannerService::class.java).setAction(action)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
        return PendingIntent.getService(this, reqCode, intent, flags)
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPi = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
        )

        val c = latestTelemetry.coolantC
        val prefs = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
        val thresh = prefs.getInt("fan_alert_threshold", 87)
        val zone = when {
            c == null -> "SIN SEÑAL"
            c <= 59 -> "FRÍO"
            c <= 79 -> "CALENTANDO"
            c < thresh -> "ÓPTIMO"
            c < 105 -> "PRENDER VENTILADOR"
            else -> "PELIGRO"
        }
        val title = if (c != null) {
            "$c °C ($zone) · ${latestTelemetry.rpm ?: "--"} RPM"
        } else {
            latestTelemetry.statusText
        }
        val subtitle = "${if (isSongPlaying) "▶" else "⏸"} $currentSongTitle"
        val playPauseIcon = if (isSongPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        val playPauseLabel = if (isSongPlaying) "Pausa" else "Play"
        val largeIcon = currentAsciiNotifCover ?: currentCover ?: BitmapFactory.decodeResource(resources, R.mipmap.ic_launcher)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_lily)
            .setLargeIcon(largeIcon)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setSubText(if (carplayServer.isConnected) "CarPlay OK" else "Sin CarPlay")
            .setContentIntent(openPi)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(android.R.drawable.ic_media_previous, "Anterior", serviceAction(ACTION_PREV, 1))
            .addAction(playPauseIcon, playPauseLabel, serviceAction(ACTION_TOGGLE, 2))
            .addAction(android.R.drawable.ic_media_next, "Siguiente", serviceAction(ACTION_NEXT, 3))
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Salir", serviceAction(ACTION_STOP, 4))
            .setStyle(
                MediaStyle()
                    .setMediaSession(mediaSession.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )
            .build()
    }

    private fun updateNotification(force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastNotifUpdateMs < 1500) return
        lastNotifUpdateMs = now
        updateMediaPlaybackState()
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIF_ID, buildNotification())
    }

    fun logEvent(msg: String) {
        mainHandler.post { appendLog(msg) }
    }

    private fun appendLog(msg: String) {
        if (!logsEnabled) return
        val ts = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        if (logLines.size >= 150) logLines.removeFirst()
        logLines.addLast("[$ts] $msg")
        uiListener?.onLogsChanged(getLogsText())
    }

    fun setLogsEnabled(enabled: Boolean) {
        logsEnabled = enabled
        getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("logs_enabled", enabled)
            .apply()
        if (enabled) {
            appendLog("Logs activados.")
        } else {
            uiListener?.onLogsChanged(getLogsText() + "\n[Logs pausados para evitar saturación]")
        }
    }

    fun clearLogs() {
        logLines.clear()
        uiListener?.onLogsChanged(getLogsText())
    }

    fun exportLogsFile(): java.io.File {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val name = "lilyxm7_logs_$stamp.txt"
        val text = getLogsText()
        val pubDir = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)
        val target = runCatching {
            if (pubDir != null && (pubDir.exists() || pubDir.mkdirs())) {
                val f = java.io.File(pubDir, name)
                f.writeText(text, Charsets.UTF_8)
                f
            } else null
        }.getOrNull()
        if (target != null) return target
        val fallback = java.io.File(getExternalFilesDir(null) ?: filesDir, name)
        fallback.writeText(text, Charsets.UTF_8)
        return fallback
    }

    fun getLogsText(): String =
        if (logLines.isEmpty()) "Logs listos.\n" else logLines.joinToString("\n")

    private fun syncFftCacheTicker() {
        if (fftCacheHit && isSongPlaying && !cachedTrackFft.isNullOrEmpty()) {
            if (!fftTickerRunning) {
                fftTickerRunning = true
                mainHandler.post(fftPlaybackTick)
            }
        } else {
            fftTickerRunning = false
            mainHandler.removeCallbacks(fftPlaybackTick)
        }
    }

    private fun handleTrackUpdate(title: String, playing: Boolean) {
        val valid = title.isNotBlank() &&
            !title.equals("Sin pista", ignoreCase = true) &&
            !title.equals("Sin pista reproduciendo", ignoreCase = true)
        if (!valid) return

        val tid = voiceDb.trackIdFor(title)
        if (tid.isNotEmpty() && tid != activeFftTrackId) {
            if (carplayServer.isConnected) {
                val genre = availableTracks.firstOrNull { it.title.equals(title, ignoreCase = true) }?.genre
                val allowed = voiceDb.allowedDanceClipsForGenre(genre)
                if (allowed.isNotEmpty()) {
                    carplayServer.sendCommand("DANCES|${allowed.joinToString(",")}")
                }
            }
            activeFftTrackId = tid
            cachedTrackFft = null
            fftCacheHit = false
            syncFftCacheTicker()
            fftDbExecutor.execute {
                val hasCache = voiceDb.hasTrackFft(tid)
                val map = if (hasCache) voiceDb.loadTrackFftMap(tid) else null
                mainHandler.post {
                    if (activeFftTrackId != tid) return@post
                    if (map != null && map.isNotEmpty()) {
                        cachedTrackFft = map
                        fftCacheHit = true
                        carplayServer.sendCommand("FFT_STREAM:0")
                        appendLog("FFT desde SQLite (${map.size} frames) -> CarPlay stream OFF")
                        syncFftCacheTicker()
                    } else {
                        cachedTrackFft = null
                        fftCacheHit = false
                        carplayServer.sendCommand("FFT_STREAM:1")
                        appendLog("FFT sin caché para '$title' -> CarPlay stream ON")
                    }
                }
            }
        }

        if (playing && title != lastCountedTrack) {
            lastCountedTrack = title
            incrementPlayCount(title)
        }

        if (title != currentCoverTrack) {
            currentCoverTrack = title
            AlbumCoverFetcher.fetchCoverGallery(this, title) { gallery ->
                val primary = gallery.firstOrNull()
                val asciiNotif = primary?.let { AlbumCoverFetcher.toAsciiNotificationBitmap(it) }
                mainHandler.post {
                    if (currentCoverTrack == title) {
                        rawCover = primary
                        currentCover = primary
                        currentAsciiNotifCover = asciiNotif
                        currentCoverGallery = gallery
                        uiListener?.onCarplayCover(primary)
                        uiListener?.onCarplayCoverGallery(gallery)
                        updateMediaPlaybackState()
                        updateNotification(force = true)
                        sendFilteredCoverToCarplay()
                    }
                }
            }
        }
    }

    fun sendFilteredCoverToCarplay() {
        if (!carplayServer.isConnected) return
        val raw = rawCover
        val dark = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE).getBoolean("dark_mode", false)
        if (raw == null) {
            carplayServer.sendCommand("ART_BG|")
            mainHandler.post { appendLog("ART_BG enviado (vacío, sin portada)") }
            return
        }
        thread(name = "FilterAndSendArt") {
            runCatching {
                val filtered = AlbumCoverFetcher.applyThemeFilter(raw, dark)
                val b64 = AlbumCoverFetcher.encodeBase64(filtered)
                filtered.recycle()
                carplayServer.sendCommand("ART_BG|$b64")
                mainHandler.post { appendLog("ART_BG enviado (${b64.length / 1024} KB, dark=$dark)") }
            }.onFailure {
                mainHandler.post { appendLog("ART_BG error: ${it.message}") }
            }
        }
    }

    fun notifyThemeChanged(dark: Boolean) {
        carplayServer.sendCommand(if (dark) "THEME:DARK" else "THEME:LIGHT")
        sendFilteredCoverToCarplay()
    }

    private fun incrementPlayCount(title: String) {
        val prefs = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
        val obj = runCatching { JSONObject(prefs.getString("track_play_counts", "{}") ?: "{}") }
            .getOrElse { JSONObject() }
        obj.put(title, obj.optInt(title, 0) + 1)
        prefs.edit().putString("track_play_counts", obj.toString()).apply()
    }

    fun getPlayCountsMap(): Map<String, Int> {
        val prefs = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
        val obj = runCatching { JSONObject(prefs.getString("track_play_counts", "{}") ?: "{}") }
            .getOrElse { JSONObject() }
        val map = HashMap<String, Int>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            map[k] = obj.optInt(k, 0)
        }
        return map
    }

    fun getFavoriteTitles(): Set<String> {
        val prefs = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
        return prefs.getStringSet("fav_tracks", emptySet())?.toSet() ?: emptySet()
    }

    fun isFavorite(title: String): Boolean = getFavoriteTitles().contains(title)

    fun toggleFavorite(title: String): Boolean {
        val prefs = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
        val set = getFavoriteTitles().toMutableSet()
        val nowFav = if (set.contains(title)) {
            set.remove(title)
            false
        } else {
            set.add(title)
            true
        }
        prefs.edit().putStringSet("fav_tracks", set).apply()
        return nowFav
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(mischiefRunnable)
        mainHandler.removeCallbacks(djDropRunnable)
        instance = null
        obdClient.stop()
        carplayServer.stop()
        mediaSession.release()
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
