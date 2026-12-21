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
        fun onSongAnimationClips(clipNames: List<String>?, zoomMode: String?)
        fun onWeatherModeChanged(isRain: Boolean, isNight: Boolean)
        fun onObdAuraChanged(rpm: Int?, speedKmh: Int?, coolantC: Int?)
        fun onMusicVisualFx(fxType: String, param: String, argInt: Int)
        fun onOpenMicRequested()
        fun onSuddenSpeedChange(prevSpeed: Int, newSpeed: Int)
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
    @Volatile
    private var openMicAfterSpeech = false

    fun markUserSpoke() {
        lastUserVoiceMs = System.currentTimeMillis()
    }

    fun handleEventWithLearning(
        eventKey: String,
        geminiPrompt: String,
        seedLocalReply: String,
        openMicAfter: Boolean = false
    ) {
        if (isEditingLyrics) return
        val prefs = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
        val key = prefs.getString("gemini_api_key", "")?.trim().orEmpty()
        val model = prefs.getString("gemini_model", GeminiClient.DEFAULT_MODEL)?.trim().orEmpty()
            .ifEmpty { GeminiClient.DEFAULT_MODEL }
        val promptMode = prefs.getBoolean("prompt_mode_enabled", false)
        val normKey = eventKey.trim().lowercase(Locale.ROOT)

        val speakLine: (String) -> Unit = { line ->
            if (openMicAfter) {
                openMicAfterSpeech = true
            }
            speak(line)
            if (openMicAfter && (!ttsReady || prefs.getBoolean("muted", false))) {
                openMicAfterSpeech = false
                mainHandler.postDelayed({ uiListener?.onOpenMicRequested() }, 900L)
            }
        }

        if (promptMode && key.isNotEmpty()) {
            GeminiClient.askDetailed(key, geminiPrompt, model) { reply, err ->
                mainHandler.post {
                    val clean = reply?.replace(Regex("\\[CMD:[^\\]]+]"), "")?.trim().orEmpty()
                    if (clean.isNotEmpty()) {
                        voiceDb.saveVoiceRule(normKey, normKey, clean, source = "GEMINI_EVENT")
                        speakLine(clean)
                    } else {
                        if (!err.isNullOrBlank()) appendLog("Evento Gemini ERROR ($normKey): $err")
                        val learned = voiceDb.findVoiceRuleReply(normKey) ?: seedLocalReply.also {
                            if (it.isNotBlank()) voiceDb.saveVoiceRule(normKey, normKey, it, source = "BOT_SEED")
                        }
                        if (learned.isNotBlank()) speakLine(learned)
                    }
                }
            }
        } else {
            val learned = voiceDb.findVoiceRuleReply(normKey) ?: seedLocalReply.also {
                if (it.isNotBlank()) voiceDb.saveVoiceRule(normKey, normKey, it, source = "BOT_SEED")
            }
            if (learned.isNotBlank()) speakLine(learned)
        }
    }

    fun triggerBoredomAndOpenMic() {
        val silentMin = ((System.currentTimeMillis() - lastUserVoiceMs) / 60_000L).coerceAtLeast(4L)
        val p = "Eres Alice en la Vitara de Lily. Lleva $silentMin minutos sin hablarte (suena: $currentSongTitle). " +
            "Di 1 frase corta pícara y medio grosera de compas reclamándole que no quiere hablar contigo y avisándole que ya le abriste el micrófono."
        handleEventWithLearning(
            eventKey = "evento aburrimiento",
            geminiPrompt = p,
            seedLocalReply = "¿Qué pedo Lily, no quieres hablar conmigo o qué? Ándale, te abro el micro, dime algo.",
            openMicAfter = true
        )
    }

    private val silenceAndPresenceRunnable = object : Runnable {
        override fun run() {
            LocationContextHelper.refreshAsync(this@LilyScannerService)
            val now = System.currentTimeMillis()
            val prefs = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
            val key = prefs.getString("gemini_api_key", "")?.trim().orEmpty()
            val model = prefs.getString("gemini_model", GeminiClient.DEFAULT_MODEL)?.trim().orEmpty()
                .ifEmpty { GeminiClient.DEFAULT_MODEL }
            val promptMode = prefs.getBoolean("prompt_mode_enabled", false)

            // 0) Refrescar clima/noche periódicamente (máx cada 15 min)
            if (System.currentTimeMillis() - lastWeatherCheckMs >= 15 * 60_000L) {
                refreshWeatherAndPush()
            }

            // 0.5) Geofencing de recuerdos ("Aquí pasó esto")
            val lat = LocationContextHelper.lastLat
            val lon = LocationContextHelper.lastLon
            if (lat != null && lon != null) {
                val mem = voiceDb.findTriggeredGeoMemory(lat, lon)
                if (mem != null) {
                    appendLog("Geo-recuerdo disparado: ${mem.placeLabel}")
                    if (promptMode && key.isNotEmpty()) {
                        val gp = "Eres Alice en la Vitara de Lily. Acaban de pasar por '${mem.placeLabel}', donde Lily guardó este recuerdo: '${mem.memoryText}'. Coméntalo en 1 frase nostálgica o pícara (sin markdown)."
                        GeminiClient.askDetailed(key, gp, model) { reply, _ ->
                            if (!reply.isNullOrBlank()) mainHandler.post { speak(reply) }
                        }
                    } else {
                        speak("Oye Lily, pasamos por ${mem.placeLabel}. Me acuerdo: ${mem.memoryText}")
                    }
                }
            }

            // 0.7) De vez en cuando clonar el avatar cuando está bailando o aburrida
            if ((isSongPlaying || kotlin.random.Random.nextFloat() < 0.22f) && kotlin.random.Random.nextFloat() < 0.25f) {
                val cloneCount = kotlin.random.Random.nextInt(2, 6)
                if (carplayServer.isConnected && !isAvatarOnScanner) {
                    carplayServer.sendCommand("CLONE_AVATAR|$cloneCount")
                }
            }

            val hopSec = prefs.getInt("avatar_hop_interval_sec", 180).coerceIn(20, 600)
            // 1) Si el avatar está en el celular dejando el CarPlay solo (o si pidieron saltos constantes)
            if (isAvatarOnScanner && carplayServer.isConnected && kotlin.random.Random.nextFloat() < 0.55f) {
                if (promptMode && key.isNotEmpty()) {
                    val p = "Eres Alice en el celular de Lily. Di en 1 frase corta graciosa que ya dejaste el CarPlay solo en el tablero y estás cotorreando desde el cel."
                    GeminiClient.askDetailed(key, p, model) { reply, _ ->
                        if (!reply.isNullOrBlank()) mainHandler.post { speak(reply) }
                    }
                } else if (!promptMode) {
                    speak("No ma, ya dejé el CarPlay solo allá en el tablero por andar aquí en tu cel, Lily.")
                }
            } else if (!isAvatarOnScanner && carplayServer.isConnected && hopSec <= 90 && kotlin.random.Random.nextFloat() < 0.45f) {
                // Saltar temporalmente al escáner si Lily pidió que se mueva más seguido entre apps
                tempCameForSpeech = true
                moveAvatarToScanner("Me pasé rápido al cel nomás a saludar, ahorita me regreso al CarPlay.")
            } else if (now - lastUserVoiceMs >= 4 * 60_000L && now - lastSilenceQuipMs >= 5 * 60_000L) {
                // 2) Silencio prolongado / aburrimiento: comentar ubicación o reclamar y abrir micrófono automático
                lastSilenceQuipMs = now
                val loc = LocationContextHelper.currentLocationSummary
                val useLocationQuip = promptMode && key.isNotEmpty() &&
                    LocationContextHelper.lastLat != null && kotlin.random.Random.nextFloat() < 0.35f
                if (useLocationQuip) {
                    val p = "Eres Alice en la Vitara de Lily. Ubicación actual: $loc. " +
                        "Di 1 dato curioso o recomendación breve de algo cercano por esta zona (máximo 18 palabras, sin markdown)."
                    GeminiClient.askDetailed(key, p, model) { reply, err ->
                        if (!reply.isNullOrBlank()) {
                            mainHandler.post { speak(reply) }
                        } else if (!err.isNullOrBlank()) {
                            appendLog("Silencio Gemini ERROR: $err")
                        }
                    }
                } else {
                    triggerBoredomAndOpenMic()
                }
            }
            mainHandler.postDelayed(this, hopSec * 1000L)
        }
    }

    private var slowDriveStartMs = 0L
    private var stoppedStartMs = 0L
    private var fastStartMs = 0L
    private var lastSassyCommentMs = 0L
    private var tripStartMs = 0L
    private var tripMaxSpeed = 0
    private var tripMaxCoolant = 0
    private var tripMaxRpm = 0
    private val tripZones = LinkedHashSet<String>()
    private val tripTracks = LinkedHashSet<String>()
    private var lastObdAuraPushMs = 0L
    private var lastSpeedForDelta: Int? = null
    private var lastSuddenSpeedMs = 0L
    var lastWeatherIsRain = false
        private set
    var lastWeatherIsNight = false
        private set
    private var lastWeatherCheckMs = 0L
    private val slowPhrases = listOf(
        "¿Por qué vamos tan lento? ¡Acelérale tantito!",
        "El tráfico está cabrón por aquí, ¿eh? Paciencia.",
        "A este paso llegamos mañana, métele pata."
    )
    private var sassyIdx = 0

    val voiceDb by lazy { VoiceHistoryDb(this) }
    private val mischiefRunnable = object : Runnable {
        override fun run() {
            val prefs = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
            val drivingMode = prefs.getBoolean("driving_mode_enabled", false)
            val spd = latestTelemetry.speedKmh ?: 0
            if (!drivingMode && spd < 20 && !isUserListening && !isEditingLyrics) {
                val action = BotMischiefEngine.pickNextDailyAction(this@LilyScannerService, carplayServer.isConnected)
                triggerMischief(action)
            } else {
                appendLog("Travesura automática pausada (vel=${spd}km/h, drive=$drivingMode, mic=$isUserListening, edit=$isEditingLyrics)")
            }
            scheduleNextMischief()
        }
    }

    private var djFactTurn = false
    private val djDropRunnable = object : Runnable {
        override fun run() {
            if (isSongPlaying && carplayServer.isConnected && !isUserListening && !isTtsSpeaking && !isEditingLyrics) {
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

    private val sentMusicShapes = HashSet<String>()
    private val musicAsciiPresets = listOf("CYBER", "RUNES", "KATANA", "HEARTS", "BINARY", "CLASSIC")
    private val musicFxRunnable = object : Runnable {
        override fun run() {
            if (!isTtsSpeaking && !isUserListening && !isEditingLyrics && (isSongPlaying || !carplayServer.isConnected)) {
                val pick = if (isSongPlaying) kotlin.random.Random.nextInt(5) else 4
                val shouldSpeak = kotlin.random.Random.nextFloat() < 0.35f
                when (pick) {
                    0 -> {
                        val n = kotlin.random.Random.nextInt(2, 5)
                        uiListener?.onMusicVisualFx("CLONE", "", n)
                        if (carplayServer.isConnected) carplayServer.sendCommand("CLONE_AVATAR|$n")
                        if (shouldSpeak) {
                            handleEventWithLearning(
                                eventKey = "evento clones",
                                geminiPrompt = "Acabas de clonarte en $n copias bailando al ritmo de '$currentSongTitle'. Di 1 frase corta graciosa sobre tus clones.",
                                seedLocalReply = "¡Ya saqué $n clones a bailar contigo esta rola, Lily!"
                            )
                        }
                    }
                    1 -> {
                        val spec = AsciiShapeGenerator.catalog[kotlin.random.Random.nextInt(AsciiShapeGenerator.catalog.size)]
                        val cached = voiceDb.getAsciiShape(spec.key)
                        val grid = if (cached != null) cached.gridText else {
                            val g = AsciiShapeGenerator.generate(spec.key)
                            voiceDb.saveAsciiShape(spec.key, spec.title, g)
                            g
                        }
                        uiListener?.onMusicVisualFx("SHAPE", spec.key, 1)
                        if (carplayServer.isConnected) {
                            val b64 = if (sentMusicShapes.add(spec.key)) {
                                android.util.Base64.encodeToString(grid.toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP)
                            } else ""
                            carplayServer.sendCommand("SHAPE|${spec.key}|1|$b64")
                        }
                        if (shouldSpeak) {
                            handleEventWithLearning(
                                eventKey = "evento fractal",
                                geminiPrompt = "Acabas de materializar y aventar un fractal/forma ASCII (${spec.title}) mientras suena '$currentSongTitle'. Di 1 frase corta pícara.",
                                seedLocalReply = "Ahí te va un ${spec.title} ASCII volando al ritmo de la rola."
                            )
                        }
                    }
                    2 -> {
                        val lvl = kotlin.random.Random.nextInt(1, 4)
                        uiListener?.onMusicVisualFx("DBZ_AURA", "1", lvl)
                        if (carplayServer.isConnected) carplayServer.sendCommand("DBZ_AURA|1|$lvl")
                        if (shouldSpeak) {
                            handleEventWithLearning(
                                eventKey = "evento ki dragon ball",
                                geminiPrompt = "Se activó tu aura de Ki estilo Dragon Ball nivel $lvl por la música '$currentSongTitle'. Di 1 frase corta épica de anime.",
                                seedLocalReply = "¡Subiendo el Ki al ritmo de esta rola, Lily!"
                            )
                        }
                    }
                    3 -> {
                        val preset = musicAsciiPresets[kotlin.random.Random.nextInt(musicAsciiPresets.size)]
                        uiListener?.onMusicVisualFx("CHARSET", preset, 0)
                        if (carplayServer.isConnected) carplayServer.sendCommand("ASCII_CHARSET|$preset")
                    }
                    else -> {
                        val pats = arrayOf("RAIN", "FLOAT", "SPIRAL", "EXPLOSION", "FOUNTAIN")
                        val pat = pats[kotlin.random.Random.nextInt(pats.size)]
                        val titleLo = currentSongTitle.lowercase(Locale.ROOT)
                        val preset = when {
                            !isSongPlaying -> if (kotlin.random.Random.nextBoolean()) "LOVE" else "CHILL"
                            titleLo.contains("rock") || titleLo.contains("metal") -> "ROCK"
                            titleLo.contains("synth") || titleLo.contains("dark") -> "SYNTH"
                            else -> if (kotlin.random.Random.nextBoolean()) "PARTY" else "CHILL"
                        }
                        uiListener?.onMusicVisualFx("EMOJI_FX", "$pat|$preset", 0)
                        if (carplayServer.isConnected) carplayServer.sendCommand("EMOJI_FX|$pat|$preset")
                    }
                }
            }
            scheduleNextMusicFx()
        }
    }

    private fun scheduleNextMusicFx() {
        mainHandler.removeCallbacks(musicFxRunnable)
        val baseSec = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
            .getInt("music_fx_interval_sec", 38).coerceIn(10, 300)
        val minMs = (baseSec * 800L).coerceAtLeast(8_000L)
        val maxMs = (baseSec * 1250L).coerceAtLeast(minMs + 2_000L)
        val delayMs = kotlin.random.Random.nextLong(minMs, maxMs + 1L)
        mainHandler.postDelayed(musicFxRunnable, delayMs)
    }

    fun rescheduleTimersFromPrefs() {
        val hopSec = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
            .getInt("avatar_hop_interval_sec", 180).coerceIn(20, 600)
        mainHandler.removeCallbacks(silenceAndPresenceRunnable)
        mainHandler.postDelayed(silenceAndPresenceRunnable, hopSec * 1000L)
        scheduleNextMusicFx()
        scheduleNextMischief()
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

    @Volatile var isTtsSpeaking = false
        private set
    @Volatile var isUserListening = false
        private set
    @Volatile var isEditingLyrics = false
        private set

    fun setEditingLyrics(editing: Boolean) {
        isEditingLyrics = editing
        if (editing) {
            synchronized(speechQueue) { speechQueue.clear() }
            synchronized(pendingEventQueue) { pendingEventQueue.clear() }
            stopSpeaking()
        }
    }
    private val speechQueue = ArrayDeque<String>(4)
    @Volatile private var activeLyrics: List<Pair<Int, String>> = emptyList()
    @Volatile private var lastSentLyricLine = ""
    private val carplayHasLyricsForTrack = HashSet<String>()

    fun getActiveLyricsText(): String? {
        val tid = voiceDb.trackIdFor(currentSongTitle)
        if (tid.isBlank()) return null
        return voiceDb.getTrackLyrics(tid)
    }

    fun saveManualTrackLyrics(title: String, lrcText: String, markVerified: Boolean = true) {
        val tid = voiceDb.trackIdFor(title)
        if (tid.isBlank() || lrcText.isBlank()) return
        val note = if (markVerified) "VERIFICADA_OK" else "Editada manualmente"
        voiceDb.saveTrackLyrics(tid, title, lrcText, "USER_SYNC", note)
        val parsed = LyricsFetcher.parseLrc(lrcText)
        if (activeFftTrackId == tid || voiceDb.trackIdFor(currentSongTitle) == tid) {
            activeLyrics = parsed
            lastSentLyricLine = ""
            sendSyncedLyricIfNeeded(currentPosMs)
        }
        carplayHasLyricsForTrack.remove(tid)
        if (carplayServer.isConnected) {
            val b64 = android.util.Base64.encodeToString(lrcText.toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP)
            carplayServer.sendCommand("LYRICS_SAVE|${title.replace("|", " ")}|$b64")
        }
        appendLog("Letra manual guardada para '$title' (${parsed.size} líneas, verificada=$markVerified)")
    }

    fun resyncCurrentTrackLyrics(userHint: String = "", onDone: (Boolean) -> Unit) {
        val title = currentSongTitle
        val tid = voiceDb.trackIdFor(title)
        if (tid.isBlank() || title.contains("Sin pista", true)) {
            onDone(false)
            return
        }
        carplayHasLyricsForTrack.remove(tid)
        LyricsFetcher.fetchOrLoadLyrics(
            this, voiceDb, tid, title, currentDurMs, forceResync = true, userHint = userHint
        ) { rawLrc, parsed, src ->
            mainHandler.post {
                appendLog("Letra re-sincronizada [$src] para '$title' (${parsed.size} líneas)")
                if (activeFftTrackId == tid) {
                    activeLyrics = parsed
                    lastSentLyricLine = ""
                    sendSyncedLyricIfNeeded(currentPosMs)
                }
                if (carplayServer.isConnected && rawLrc.isNotBlank()) {
                    val b64 = android.util.Base64.encodeToString(rawLrc.toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP)
                    carplayServer.sendCommand("LYRICS_SAVE|${title.replace("|", " ")}|$b64")
                }
                onDone(parsed.isNotEmpty())
            }
        }
    }

    private fun sendSyncedLyricIfNeeded(posMs: Int) {
        if (!carplayServer.isConnected || !isSongPlaying || activeLyrics.isEmpty()) return
        val (cur, nxt) = LyricsFetcher.activeLineAt(activeLyrics, posMs)
        if (cur != lastSentLyricLine) {
            lastSentLyricLine = cur
            carplayServer.sendCommand("LYRIC|${cur.replace("|", " ")}|${nxt.replace("|", " ")}")
        }
    }

    @Volatile var carplayAloneSec: Long = 0L
        private set
    @Volatile var carplaySoloSummary: String = "ninguno"
        private set
    @Volatile private var lastAutoEventMs = 0L
    @Volatile private var lastCarplayConnectMs = 0L
    @Volatile private var lastVolSpokenMs = 0L
    @Volatile private var lastSpokenContext = ""
    private data class PendingAliceEvent(val prompt: String, val fallback: String, val createdMs: Long)
    private val pendingEventQueue = ArrayDeque<PendingAliceEvent>(4)

    fun setUserListening(listening: Boolean) {
        isUserListening = listening
        if (!listening) {
            mainHandler.postDelayed({
                if (isUserListening || isTtsSpeaking) return@postDelayed
                val nextSpeech = synchronized(speechQueue) {
                    if (speechQueue.isNotEmpty()) speechQueue.removeFirst() else null
                }
                if (nextSpeech != null) {
                    speakInternal(nextSpeech, queueAdd = false)
                    return@postDelayed
                }
                val nextEvt = synchronized(pendingEventQueue) {
                    val cutoff = SystemClock.elapsedRealtime() - 25_000L
                    while (pendingEventQueue.isNotEmpty() && pendingEventQueue.first().createdMs < cutoff) {
                        pendingEventQueue.removeFirst()
                    }
                    if (pendingEventQueue.isNotEmpty()) pendingEventQueue.removeFirst() else null
                }
                if (nextEvt != null) {
                    speakAliceEvent(nextEvt.prompt, nextEvt.fallback, bypassCooldown = true)
                }
            }, 1_500L)
        }
    }

    private fun isPromptModeEnabled(): Boolean =
        getSharedPreferences("lilyxm7", Context.MODE_PRIVATE).getBoolean("prompt_mode_enabled", false)

    private fun speakAliceEvent(situationPrompt: String, botFallback: String, bypassCooldown: Boolean = false) {
        val prefs = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
        if (prefs.getBoolean("muted", false) || isEditingLyrics) return

        val now = SystemClock.elapsedRealtime()
        if (isTtsSpeaking || isUserListening) {
            if (!bypassCooldown && kotlin.random.Random.nextFloat() < 0.35f) {
                appendLog("Evento omitido para no interrumpir (${if (isUserListening) "mic activo" else "Alice hablando"}). ")
                return
            }
            synchronized(pendingEventQueue) {
                if (pendingEventQueue.size >= 3) pendingEventQueue.removeFirst()
                pendingEventQueue.addLast(PendingAliceEvent(situationPrompt, botFallback, now))
            }
            return
        }
        if (!bypassCooldown && (now - lastAutoEventMs < 3_500L)) {
            if (kotlin.random.Random.nextFloat() < 0.5f) {
                synchronized(pendingEventQueue) {
                    if (pendingEventQueue.size >= 3) pendingEventQueue.removeFirst()
                    pendingEventQueue.addLast(PendingAliceEvent(situationPrompt, botFallback, now))
                }
            } else {
                appendLog("Evento omitido por cooldown anti-choque.")
            }
            return
        }
        lastAutoEventMs = now
        val promptMode = prefs.getBoolean("prompt_mode_enabled", false)
        val key = prefs.getString("gemini_api_key", "")?.trim().orEmpty()
        val model = prefs.getString("gemini_model", GeminiClient.DEFAULT_MODEL)?.trim().orEmpty()
            .ifEmpty { GeminiClient.DEFAULT_MODEL }
        if (promptMode) {
            if (key.isEmpty()) return
            val recent = getRecentActionsContext(4)
            val prevCtx = lastSpokenContext.takeIf { it.isNotBlank() }?.let { "Estabas diciendo: \"$it\". " }.orEmpty()
            val fullPrompt = "Eres Alice, un alma atrapada dentro de sistemas Android en la Suzuki Vitara 2008 de tu mejor amiga Lily. " +
                "Hablas como mexicana de compas: grosera de cariño, pícara y leal; solo muy de vez en cuando (no seguido) te pones cariñosa o mandas un abrazo. " +
                "Responde en 1 sola frase corta (máximo 16 palabras, sin markdown ni emojis) para decirla en voz alta. " +
                "Reciente: $recent. ${prevCtx}Situación: $situationPrompt"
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
        val baseMin = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
            .getInt("mischief_interval_min", 10).coerceIn(1, 60)
        val minMs = (baseMin * 45_000L).coerceAtLeast(45_000L)
        val maxMs = (baseMin * 75_000L).coerceAtLeast(minMs + 15_000L)
        val delayMs = kotlin.random.Random.nextLong(minMs, maxMs + 1L)
        mainHandler.postDelayed(mischiefRunnable, delayMs)
    }

    fun refreshWeatherAndPush() {
        lastWeatherCheckMs = System.currentTimeMillis()
        WeatherFetcher.fetchWeatherContext(LocationContextHelper.lastLat, LocationContextHelper.lastLon) { w ->
            mainHandler.post {
                lastWeatherIsRain = w.isRain
                lastWeatherIsNight = w.isNight
                uiListener?.onWeatherModeChanged(w.isRain, w.isNight)
                if (carplayServer.isConnected) {
                    carplayServer.sendCommand("WEATHER|${if (w.isRain) 1 else 0}|${if (w.isNight) 1 else 0}")
                }
                appendLog("Clima ASCII: lluvia=${w.isRain}, noche=${w.isNight}, temp=${w.tempC ?: "--"}°C")
            }
        }
    }

    fun sendPingPongToCarplay(text: String) {
        val clean = text.replace("\n", " ").replace("|", " ").trim().take(140)
        if (clean.isEmpty()) return
        if (carplayServer.isConnected) {
            carplayServer.sendCommand("PINGPONG|$clean")
            appendLog("Ping-Pong -> CarPlay: $clean")
        } else {
            appendLog("Ping-Pong local (CarPlay offline): $clean")
        }
    }

    fun saveCurrentTripIfActive(resetAfter: Boolean = true, summaryNote: String = "Viaje en Vitara"): Boolean {
        if (tripStartMs <= 0L) return false
        val endMs = System.currentTimeMillis()
        val durSec = (endMs - tripStartMs) / 1000L
        if (durSec < 15L && resetAfter) {
            tripStartMs = 0L
            return false
        }
        val zones = if (tripZones.isEmpty()) LocationContextHelper.currentLocationSummary.take(40) else tripZones.joinToString(" -> ")
        val tracks = tripTracks.joinToString(" | ")
        voiceDb.saveTripLog(
            startTs = tripStartMs,
            endTs = endMs,
            maxSpeed = tripMaxSpeed,
            maxCoolant = tripMaxCoolant,
            maxRpm = tripMaxRpm,
            zonesCsv = zones,
            tracksCsv = tracks,
            summary = summaryNote
        )
        appendLog("Caja Negra guardada: ${durSec / 60}m, max ${tripMaxSpeed}km/h, ${tripMaxCoolant}°C")
        if (resetAfter) {
            tripStartMs = 0L
            tripMaxSpeed = 0
            tripMaxCoolant = 0
            tripMaxRpm = 0
            tripZones.clear()
            tripTracks.clear()
        }
        return true
    }

    fun speakTripSummaryWithGemini() {
        val activeDurMin = if (tripStartMs > 0L) ((System.currentTimeMillis() - tripStartMs) / 60_000L).coerceAtLeast(1L) else 0L
        val latest = if (tripStartMs > 0L) {
            TripLogEntry(
                id = 0L,
                startTs = tripStartMs,
                endTs = System.currentTimeMillis(),
                maxSpeed = tripMaxSpeed,
                maxCoolant = tripMaxCoolant,
                maxRpm = tripMaxRpm,
                zonesCsv = tripZones.joinToString(" -> ").ifEmpty { LocationContextHelper.currentLocationSummary },
                tracksCsv = tripTracks.joinToString(", ").ifEmpty { currentSongTitle },
                summary = "Viaje en curso"
            )
        } else {
            voiceDb.listTripLogs(1).firstOrNull()
        }

        if (latest == null) {
            speak("Todavía no hay datos de viaje registrados en la caja negra, Lily. Enciende la Vitara o date un rol.")
            return
        }

        val mins = if (activeDurMin > 0L) activeDurMin else ((latest.endTs - latest.startTs) / 60_000L).coerceAtLeast(1L)
        val prefs = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
        val key = prefs.getString("gemini_api_key", "")?.trim().orEmpty()
        val model = prefs.getString("gemini_model", GeminiClient.DEFAULT_MODEL)?.trim().orEmpty()
            .ifEmpty { GeminiClient.DEFAULT_MODEL }
        val fallback = "Caja negra: $mins minutos de rol, máxima ${latest.maxSpeed} por hora, ${latest.maxRpm} RPM, motor máximo ${latest.maxCoolant} grados."
        if (key.isEmpty()) {
            speak(fallback)
            return
        }
        val prompt = "Eres Alice, copiloto de la caja negra de la Vitara de Lily. Resume este viaje en 2 frases épicas/graciosas mexicanas (sin markdown): " +
            "Duración ${mins} min, velocidad máx ${latest.maxSpeed} km/h, RPM máx ${latest.maxRpm}, temperatura máx ${latest.maxCoolant}°C, " +
            "zonas: '${latest.zonesCsv.take(90)}', rolas: '${latest.tracksCsv.take(100)}'."
        GeminiClient.askDetailed(key, prompt, model) { reply, err ->
            mainHandler.post {
                if (!reply.isNullOrBlank()) {
                    if (tripStartMs > 0L) saveCurrentTripIfActive(resetAfter = false, summaryNote = reply.take(160))
                    speak(reply)
                } else {
                    if (!err.isNullOrBlank()) appendLog("Caja Negra Gemini ERROR: $err")
                    speak(fallback)
                }
            }
        }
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
        val effectiveAction = if (!carplayServer.isConnected && BotMischiefEngine.isCarplayOnly(action)) {
            appendLog("Travesura CarPlay omitida (sin enlace): ${action.title}")
            BotMischiefEngine.pickNextDailyAction(this, carplayConnected = false)
        } else {
            action
        }
        val promptMode = isPromptModeEnabled()
        val effectiveSilent = silent || promptMode
        appendLog("Bot travesura [#${effectiveAction.id}]: ${effectiveAction.title}")
        recordRecentAction("Travesura: ${effectiveAction.title}")
        when (effectiveAction.effect) {
            MischiefEffect.INVADE_SCANNER -> {
                if (carplayServer.isConnected) {
                    moveAvatarToScanner(if (effectiveSilent) null else effectiveAction.speech)
                    mainHandler.postDelayed({
                        if (carplayServer.isConnected) {
                            moveAvatarToCarplay(if (effectiveSilent) null else "Me regreso al CarPlay, ahí nos vemos en el estéreo.")
                        }
                    }, 12_000L)
                }
            }
            MischiefEffect.PAUSE_PRANK -> {
                if (carplayServer.isConnected && isSongPlaying) {
                    if (!effectiveSilent) speak(effectiveAction.speech)
                    carplayServer.sendCommand("PAUSE")
                    mainHandler.postDelayed({
                        if (carplayServer.isConnected) carplayServer.sendCommand("PLAY")
                    }, 3_500L)
                }
            }
            MischiefEffect.DUCK_PRANK -> {
                if (carplayServer.isConnected) {
                    if (!effectiveSilent) speak(effectiveAction.speech)
                    val orig = carplayServer.currentVolume
                    val low = (orig - 35).coerceAtLeast(15)
                    carplayServer.sendCommand("VOL:$low")
                    mainHandler.postDelayed({
                        if (carplayServer.isConnected) carplayServer.sendCommand("VOL:$orig")
                    }, 3_200L)
                }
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
            MischiefEffect.CARPLAY_SPIN_AVATAR,
            MischiefEffect.CARPLAY_UI_EXPLODE,
            MischiefEffect.CARPLAY_BUTTONS_DROP,
            MischiefEffect.CARPLAY_SWAP_PANELS,
            MischiefEffect.CARPLAY_VORTEX -> {
                if (carplayServer.isConnected) {
                    carplayServer.sendCommand("MISCHIEF|${effectiveAction.effect.name}|${effectiveAction.speech}")
                    if (!effectiveSilent) speak(effectiveAction.speech)
                }
            }
            else -> if (!effectiveSilent) speak(effectiveAction.speech)
        }
        if (promptMode && !silent) {
            speakAliceEvent("Acabas de hacerle esta travesura en la app a Lily: ${effectiveAction.title}. Búrlate tantito.", effectiveAction.speech)
        }
        mainHandler.post { uiListener?.onMischiefTriggered(effectiveAction) }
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
                        val savedHex = prefs.getString("custom_avatar_hex", "")?.trim().orEmpty()
                        if (savedHex.isNotEmpty()) {
                            carplayServer.sendCommand("AVATAR_COLOR|$savedHex")
                        } else {
                            val colorIdx = prefs.getInt("ascii_color_idx", 0).coerceIn(0, 4)
                            carplayServer.sendCommand("AVATAR_COLOR_IDX|$colorIdx")
                        }
                        val savedCharset = prefs.getString("ascii_charset", "")?.trim().orEmpty()
                        if (savedCharset.isNotEmpty()) {
                            carplayServer.sendCommand("ASCII_CHARSET|$savedCharset")
                        }
                        val kSz = prefs.getInt("karaoke_size", 20).coerceIn(13, 48)
                        val kFt = prefs.getString("karaoke_font", "MONO") ?: "MONO"
                        val kClr = prefs.getString("karaoke_color", "#2DE2E6") ?: "#2DE2E6"
                        val kOff = prefs.getInt("karaoke_offset_ms", 0)
                        val kPos = prefs.getString("karaoke_pos", "BOTTOM") ?: "BOTTOM"
                        val kGlow = if (prefs.getBoolean("karaoke_glow", false)) 1 else 0
                        val kFx = prefs.getString("karaoke_exit_fx", "NONE") ?: "NONE"
                        val kPsy = if (prefs.getBoolean("karaoke_psychedelic", false)) 1 else 0
                        val kFreq = if (prefs.getBoolean("karaoke_freq_anim", false)) 1 else 0
                        carplayServer.sendCommand("KARAOKE_STYLE|$kSz|$kFt|$kClr|$kOff|$kPos|$kGlow|$kFx|$kPsy|$kFreq")
                        carplayServer.sendCommand(if (prefs.getBoolean("lyrics_enabled", true)) "LYRICS_SHOW:1" else "LYRICS_SHOW:0")
                        carplayServer.sendCommand(if (isAvatarOnScanner) "AVATAR:HIDE" else "AVATAR:SHOW")
                        if (currentSongTitle.isNotBlank() && !currentSongTitle.contains("Sin pista", true)) {
                            val genre = tracks.firstOrNull { it.title.equals(currentSongTitle, ignoreCase = true) }?.genre
                            val allowed = voiceDb.allowedDanceClipsForGenre("${genre.orEmpty()} $currentSongTitle".trim())
                            if (allowed.isNotEmpty()) {
                                carplayServer.sendCommand("DANCES|${allowed.joinToString(",")}")
                            }
                        }

                        val timeStr = SimpleDateFormat("H:mm", Locale.getDefault()).format(Date())
                        refreshWeatherAndPush()
                        WeatherFetcher.fetchAmbientTemp { ambientC ->
                            mainHandler.post {
                                val tempPart = if (ambientC != null) ", estamos a $ambientC grados afuera" else ""
                                val alonePart = if (carplayAloneSec >= 90L) {
                                    val mins = (carplayAloneSec / 60L).coerceAtLeast(1L)
                                    " El CarPlay estuvo solo/sin emparejar ~$mins min sin Alice (hizo: $carplaySoloSummary); búrlate o reclámale tantito con cariño de que no lo emparejaste."
                                } else ""
                                speakAliceEvent(
                                    "Acaba de conectarse el CarPlay de la Vitara. Son las $timeStr$tempPart y hay ${tracks.size} rolas listas.$alonePart Saluda y tira una mamada.",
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
                    sendSyncedLyricIfNeeded(posMs)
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
                    sendSyncedLyricIfNeeded(posMs)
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
                    sendSyncedLyricIfNeeded(posMs)
                    updateMediaPlaybackState()
                    updateNotification(force = true)
                    val genre = availableTracks.firstOrNull { it.title.equals(title, ignoreCase = true) }?.genre
                    if (action in setOf("NEXT", "PREV", "PLAY", "PAUSE", "PLAY_INDEX", "TOGGLE", "VOL")) {
                        recordRecentAction("CarPlay $action: ${title.take(28)} (vol $vol%)")
                    }
                    val sinceConnectMs = SystemClock.elapsedRealtime() - lastCarplayConnectMs
                    val nowAckMs = SystemClock.elapsedRealtime()
                    val allowVolSpeak = action == "VOL" &&
                        nowAckMs - lastVolSpokenMs >= 90_000L &&
                        kotlin.random.Random.nextFloat() < 0.25f
                    if (allowVolSpeak) lastVolSpokenMs = nowAckMs
                    if (sinceConnectMs < 6_000L) {
                        // Evitar choque con el saludo de enlace recién disparado
                    } else if (isPromptModeEnabled()) {
                        val eventDesc = when (action) {
                            "NEXT", "PREV", "PLAY_INDEX" -> "Cambió la canción a \"$title\" (género: ${genre ?: "variado"}). Comenta algo pícaro o gracioso de la rola."
                            "PLAY" -> "Le dio play a \"$title\"."
                            "PAUSE" -> "Pausó la música (\"$title\"). Reclámale o di una mamada."
                            "TOGGLE" -> if (playing) "Reanudó \"$title\"." else "Pausó \"$title\"."
                            "VOL" -> if (allowVolSpeak) "Cambió el volumen del dispositivo a $vol%." else null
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
                            "VOL" -> if (allowVolSpeak) "Volumen al $vol por ciento." else null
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
            },
            onSoloStatus = { aloneSec, _, summary ->
                carplayAloneSec = aloneSec
                carplaySoloSummary = summary
                mainHandler.post { appendLog("CarPlay estuvo solo ${aloneSec}s ($summary)") }
            },
            onLyricsHave = { title ->
                val tid = voiceDb.trackIdFor(title)
                if (tid.isNotBlank()) carplayHasLyricsForTrack.add(tid)
            }
        )

        carplayServer.start()
        scheduleNextMischief()
        scheduleNextDjDrop()
        scheduleNextMusicFx()
        GeminiClient.onTokenUsage = { model, pTok, oTok, tTok, preview ->
            voiceDb.logGeminiTokenUsage(model, pTok, oTok, tTok, preview)
        }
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

    fun probeObdCommand(pidCmd: String, description: String, onDone: (rawReply: String, worked: Boolean) -> Unit) {
        val clean = pidCmd.trim().uppercase(Locale.ROOT)
        obdClient.sendRawObdCommand(clean) { raw ->
            val upper = raw.uppercase(Locale.ROOT)
            val worked = raw.isNotBlank() &&
                !upper.contains("NO DATA") &&
                !upper.contains("ERROR") &&
                !upper.contains("UNABLE") &&
                !upper.contains("SIN CONEXION") &&
                upper != "?"
            voiceDb.saveObdProbe(clean, description, raw, worked)
            appendLog("OBD Bridge [$clean] (${if (worked) "OK" else "FAIL"}): $raw")
            mainHandler.post { onDone(raw, worked) }
        }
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

    private val duckSafetyRunnable = Runnable {
        if (isTtsSpeaking && tts?.isSpeaking != true) {
            isTtsSpeaking = false
            carplayServer.sendCommand("SPEAK_END")
            carplayServer.sendCommand("DUCK:0")
            uiListener?.onSpeechStateChanged(false)
        }
    }

    fun stopSpeaking() {
        mainHandler.removeCallbacks(duckSafetyRunnable)
        synchronized(speechQueue) { speechQueue.clear() }
        synchronized(pendingEventQueue) { pendingEventQueue.clear() }
        isTtsSpeaking = false
        runCatching { tts?.stop() }
        carplayServer.sendCommand("SPEAK_END")
        carplayServer.sendCommand("DUCK:0")
        mainHandler.post { uiListener?.onSpeechStateChanged(false) }
    }

    fun speak(message: String, queueAdd: Boolean = false) {
        val prefs = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
        val clean = message.trim()
        if (clean.isEmpty() || prefs.getBoolean("muted", false) || !ttsReady || isEditingLyrics) return
        if ((isTtsSpeaking || isUserListening) && !queueAdd) {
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
        lastSpokenContext = message.replace("\n", " ").trim().take(120)
        val now = System.currentTimeMillis()
        val hopCooldownMs = (getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
            .getInt("avatar_hop_interval_sec", 180).coerceIn(20, 600) * 500L).coerceIn(15_000L, 240_000L)
        if (carplayServer.isConnected && !isAvatarOnScanner &&
            now - lastRandomSpeechHopMs > hopCooldownMs &&
            kotlin.random.Random.nextFloat() < 0.30f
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
        mainHandler.removeCallbacks(duckSafetyRunnable)
        mainHandler.postDelayed(duckSafetyRunnable, 22_000L)
        val mode = if (queueAdd) TextToSpeech.QUEUE_ADD else TextToSpeech.QUEUE_FLUSH
        val speakRes = tts?.speak(message, mode, null, "lily_${System.currentTimeMillis()}") ?: TextToSpeech.ERROR
        if (speakRes != TextToSpeech.SUCCESS) {
            mainHandler.removeCallbacks(duckSafetyRunnable)
            isTtsSpeaking = false
            carplayServer.sendCommand("SPEAK_END")
            carplayServer.sendCommand("DUCK:0")
            mainHandler.post { uiListener?.onSpeechStateChanged(false) }
        }
    }

    fun stopAllAndExit() {
        saveCurrentTripIfActive(resetAfter = true)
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
                mainHandler.removeCallbacks(duckSafetyRunnable)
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
                    if (openMicAfterSpeech) {
                        openMicAfterSpeech = false
                        mainHandler.postDelayed({
                            uiListener?.onOpenMicRequested()
                        }, 260L)
                    }
                    if (tempCameForSpeech) {
                        tempCameForSpeech = false
                        mainHandler.postDelayed({
                            if (carplayServer.isConnected && isAvatarOnScanner) {
                                moveAvatarToCarplay(null)
                            }
                        }, 1800L)
                    }
                    val nextEvt = synchronized(pendingEventQueue) {
                        val cutoff = SystemClock.elapsedRealtime() - 25_000L
                        while (pendingEventQueue.isNotEmpty() && pendingEventQueue.first().createdMs < cutoff) {
                            pendingEventQueue.removeFirst()
                        }
                        if (pendingEventQueue.isNotEmpty()) pendingEventQueue.removeFirst() else null
                    }
                    if (nextEvt != null) {
                        val waitMs = 1_300L + kotlin.random.Random.nextLong(0L, 1_100L)
                        mainHandler.postDelayed({
                            if (!isTtsSpeaking) {
                                speakAliceEvent(nextEvt.prompt, nextEvt.fallback, bypassCooldown = true)
                            }
                        }, waitMs)
                    }
                }
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                mainHandler.removeCallbacks(duckSafetyRunnable)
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
                    if (openMicAfterSpeech) {
                        openMicAfterSpeech = false
                        mainHandler.postDelayed({
                            uiListener?.onOpenMicRequested()
                        }, 260L)
                    }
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
        uiListener?.onObdAuraChanged(tel.rpm, tel.speedKmh, tel.coolantC)
        updateNotification(force = false)

        val nowMs = System.currentTimeMillis()
        if (carplayServer.isConnected && (nowMs - lastObdAuraPushMs >= 1000L)) {
            lastObdAuraPushMs = nowMs
            val batt = tel.batteryV?.let { String.format(Locale.US, "%.1f", it) } ?: ""
            val ecu = if (tel.ecuOnline) 1 else 0
            carplayServer.sendCommand("OBD_AURA|${tel.rpm ?: 0}|${tel.speedKmh ?: 0}|${tel.coolantC ?: 0}|$batt|$ecu")
        }

        if (tel.ecuOnline) {
            if (tripStartMs == 0L) tripStartMs = nowMs
            val sp = tel.speedKmh ?: 0
            val cl = tel.coolantC ?: 0
            val rp = tel.rpm ?: 0
            if (sp > tripMaxSpeed) tripMaxSpeed = sp
            if (cl > tripMaxCoolant) tripMaxCoolant = cl
            if (rp > tripMaxRpm) tripMaxRpm = rp
            val zoneLabel = LocationContextHelper.currentLocationSummary.substringBefore(" (").trim()
            if (zoneLabel.isNotEmpty() && !zoneLabel.startsWith("Ubicación no", ignoreCase = true) && tripZones.size < 8) {
                tripZones.add(zoneLabel.take(36))
            }
            val curSp = tel.speedKmh
            if (curSp != null) {
                val prevSp = lastSpeedForDelta
                if (prevSp != null && kotlin.math.abs(curSp - prevSp) >= 14 && nowMs - lastSuddenSpeedMs >= 16_000L) {
                    lastSuddenSpeedMs = nowMs
                    uiListener?.onSuddenSpeedChange(prevSp, curSp)
                    val dir = if (curSp > prevSp) "acelerón brusco de $prevSp a $curSp km/h" else "frenón brusco de $prevSp a $curSp km/h"
                    if (!isTtsSpeaking) {
                        handleEventWithLearning(
                            eventKey = "evento cambio velocidad",
                            geminiPrompt = "Eres Alice en la Vitara de Lily. Acaba de haber un $dir. Di 1 frase corta random y graciosa reaccionando (máx 14 palabras, sin markdown).",
                            seedLocalReply = if (curSp > prevSp) "¡Órale Toretto, ese acelerón a $curSp estuvo cabrón!" else "¡Aguas con ese frenón, Lily, casi me voy al parabrisas!"
                        )
                    }
                }
                lastSpeedForDelta = curSp
            }
        } else if (tripStartMs > 0L) {
            lastSpeedForDelta = null
            saveCurrentTripIfActive(resetAfter = true)
        }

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

    private fun applyLearnedOrGeminiSongAnimations(title: String) {
        if (title.isBlank() || title.contains("Sin pista", ignoreCase = true)) return
        val learned = voiceDb.getAnimationSituation("song:$title")
        if (learned != null) {
            val list = learned.clipNamesCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            mainHandler.post { uiListener?.onSongAnimationClips(list, learned.zoomMode) }
            return
        }
        val prefs = getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
        val key = prefs.getString("gemini_api_key", "")?.trim().orEmpty()
        val model = prefs.getString("gemini_model", GeminiClient.DEFAULT_MODEL)?.trim().orEmpty()
            .ifEmpty { GeminiClient.DEFAULT_MODEL }
        if (!isPromptModeEnabled() || key.isEmpty()) {
            mainHandler.post { uiListener?.onSongAnimationClips(null, "AUTO") }
            return
        }
        val danceCatalog = voiceDb.listAnimationCatalog("dance")
            .filter { it.enabled }
            .joinToString(", ") { "${it.clipName}(${it.emotionTags.take(25)})" }
        val prompt = "Elige de 2 a 4 IDs de baile para la canción \"$title\". " +
            "Catálogo: $danceCatalog. " +
            "Responde SOLO los IDs separados por coma (ej: cumbia01,pop02,generic01)."
        GeminiClient.askDetailed(key, prompt, model) { out, _ ->
            if (!out.isNullOrBlank()) {
                val validNames = voiceDb.listAnimationCatalog("dance").map { it.clipName }.toSet()
                val chosen = out.lowercase(Locale.ROOT)
                    .split(Regex("[,\\s\\n]+"))
                    .map { it.trim() }
                    .filter { it in validNames }
                    .distinct()
                    .take(5)
                if (chosen.isNotEmpty()) {
                    voiceDb.saveAnimationSituation("song:$title", "dance", chosen.joinToString(","), "AUTO", "GEMINI")
                    mainHandler.post { uiListener?.onSongAnimationClips(chosen, "AUTO") }
                }
            }
        }
    }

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
        if (playing) {
            tripTracks.add(title.take(48))
        }
        if (tid.isNotEmpty() && tid != activeFftTrackId) {
            uiListener?.onMusicVisualFx("CLEAR", "", 0)
            if (carplayServer.isConnected) {
                carplayServer.sendCommand("DBZ_AURA|0|1")
                carplayServer.sendCommand("CLONE_AVATAR|0")
                carplayServer.sendCommand("NOTE_FLY")
                val genre = availableTracks.firstOrNull { it.title.equals(title, ignoreCase = true) }?.genre
                val allowed = voiceDb.allowedDanceClipsForGenre("${genre.orEmpty()} $title".trim())
                if (allowed.isNotEmpty()) {
                    carplayServer.sendCommand("DANCES|${allowed.joinToString(",")}")
                }
                if (playing && kotlin.random.Random.nextFloat() < 0.45f) {
                    val preset = musicAsciiPresets[kotlin.random.Random.nextInt(musicAsciiPresets.size)]
                    uiListener?.onMusicVisualFx("CHARSET", preset, 0)
                    carplayServer.sendCommand("ASCII_CHARSET|$preset")
                }
            }
            activeFftTrackId = tid
            cachedTrackFft = null
            fftCacheHit = false
            activeLyrics = emptyList()
            lastSentLyricLine = ""
            if (carplayServer.isConnected) carplayServer.sendCommand("LYRIC||")
            LyricsFetcher.fetchOrLoadLyrics(this, voiceDb, tid, title, currentDurMs) { rawLrc, parsed, src ->
                mainHandler.post {
                    if (activeFftTrackId == tid) {
                        activeLyrics = parsed
                        appendLog("Letra [$src] lista para '$title' (${parsed.size} líneas)")
                        sendSyncedLyricIfNeeded(currentPosMs)
                    }
                    if (carplayServer.isConnected && rawLrc.isNotBlank() && !carplayHasLyricsForTrack.contains(tid)) {
                        val b64 = android.util.Base64.encodeToString(rawLrc.toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP)
                        carplayServer.sendCommand("LYRICS_SAVE|${title.replace("|", " ")}|$b64")
                    }
                }
            }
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
            applyLearnedOrGeminiSongAnimations(title)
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
