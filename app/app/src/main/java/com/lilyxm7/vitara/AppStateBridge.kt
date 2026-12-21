package com.lilyxm7.vitara

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AppVarEntry(
    val key: String,
    val label: String,
    val value: String,
    val type: String // "bool", "int", "string", "readonly"
)

/**
 * Puente centralizado de estado vivo + SQLite para el Inspector UI y Gemini:
 * - Expone todas las variables de la app, telemetría OBD, enlace CarPlay y conteos/muestras SQLite.
 * - Ejecuta mutaciones de variables y CRUD completo en SQLite cuando lo ordena Gemini o el Inspector.
 */
object AppStateBridge {

    val DEFAULT_APP_OVERVIEW_NOTE = """
        LILYXM7 + MONCARPLAY — ECOSISTEMA DE CABINA (SUZUKI VITARA 2008)
        
        1. PROPÓSITO GENERAL:
        - LilyXM7 (celular Samsung Galaxy S25 Ultra de Lily) funciona como escáner OBD2 en tiempo real (VLinker FS USB OTG) + servidor TCP (puerto 8790) + cerebro de voz/IA (Alice).
        - MonCarPlay (pantalla del estéreo/tablet en el tablero, conectada por hotspot) reproduce la música local MP3, muestra el arte de álbum en ruido ASCII, barras FFT magenta/cyan y el avatar ASCII de Alice.
        
        2. PERSONALIDAD, VOZ Y MODOS DE ENTRADA:
        - Alice es un alma atrapada en sistemas Android dentro de la Vitara de su mejor amiga Lily: mexicana, pícara, sarcástica pero leal y útil.
        - MODO PROMPT ON (Full Gemini): Gemini controla voz, saludos, cambios de rola, locución Vitara FM, comentarios de tráfico, travesuras, variables y CRUD SQLite.
        - MODO PROMPT OFF (Modo Bot local): usa reglas aprendidas en SQLite (similitud >= 70%), comandos locales, locutor RadioDjEngine y contexto en vivo (CarPlay, volumen, rola, avatar, OBD) sin llamar a Gemini (salvo botón DATO).
        - MODO ESCRITO OFFLINE (⌨): si no hay internet o falla el reconocimiento de voz por red, se abre un popup terminal para escribir comandos/mensajes; también disponible siempre con el botón ⌨ o manteniendo presionado HABLAR.
        - SÍMBOLOS ASCII VARIADOS Y EMOJIS: [CMD:ASCII_CHARSET:CLASSIC|CYBER|RUNES|KATANA|HEARTS|BINARY|chars] cambia caracteres del avatar/álbum/formas; [CMD:EMOJI_FX:RAIN|EXPLOSION|FOUNTAIN|SPIRAL|FLOAT|LOVE|PARTY|SYNTH|ROCK|CHILL|emojis] lanza lluvia o explosión no invasiva de emojis en cel + CarPlay.
        - REGLA DE AUDIO DUCKING: al hablar Alice (TTS) o abrir micrófono, envía DUCK:1 para bajar suavemente la música (no al mínimo) y DEBE restaurar con DUCK:0. Volumen controlado por dispositivo (STREAM_MUSIC); al mover la barra de volumen Alice solo opina ocasionalmente.
        
        3. AVATAR ASCII Y VISUALES:
        - Avatar ASCII basado en clips/poses reales (idle, talk, dance), con zoom dinámico, cámara lateral, lluvia ASCII de materialización, fantasmas de transición y transferencia entre CarPlay ↔ Celular.
        - Tema Light/Dark sincronizado entre celular y CarPlay, diálogos flotantes sobre ondas con letras que caen rotando al azar, y fondo de álbum/ruido ASCII.
        
        4. BASE DE DATOS SQLITE (lilyxm7_voice.db):
        - voice_logs: historial de voz y respuestas (consultable con [CMD:QUERY_MEMORY:...]).
        - voice_rules: respuestas aprendidas (usuario, Gemini y eventos: bache, velocidad, aburrimiento, clones, fractales, ki).
        - radio_phrases: frases INTRO/DROP de cabina.
        - track_facts & track_lyrics: datos curiosos y letras sincronizadas (LRC vía LRCLIB/Gemini) cacheadas por canción.
        - dance_rules & animation_catalog: qué bailes/clips corresponden a cada género y situación.
        - fft_cache: espectros FFT cacheados por canción.
        - ascii_shapes: fractales/formas geométricas ASCII cacheadas (sierpinski, mandelbrot, koch_star, spiral_galaxy, cube_3d, torus, diamond, sacred_hex).
        - obd_probes: puente OBD2 en tiempo real para PIDs/AT extra investigados por Gemini ([CMD:OBD_PROBE:pid|desc]).
        - trip_logs & geo_memories: caja negra de viajes y geo-recuerdos GPS ("Aquí pasó esto").
        - app_suggestions: sugerencias de automejora que Alice/Gemini propone y registra ([CMD:DB_ADD_SUGGESTION:area|idea]).
        
        5. PODERES, FÍSICA Y TRAVESURAS (CEL + CARPLAY):
        - Aura OBD2 automática: >=55 km/h o >=2600 RPM (Warp Turbo), >=87°C (Fuego + angry).
        - Aura Dragon Ball (SSJ 1-3, duración random 30-90s), Clones (CLONE_AVATAR / CLONE_GUESS "adivina quién soy"), Fractales ASCII lanzables.
        - Colores libres (#RRGGBB) para Avatar ([CMD:AVATAR_COLOR:#hex]) y flashes temporales en ambas UIs ([CMD:UI_COLOR:#hex|ms], reactivo FFT).
        - Fuerzas G / baches / cambios bruscos de velocidad: 7 efectos random de UI en cel + CarPlay + reacciones aprendidas.
        - Ping-Pong Dual-Screen con camuflaje ASCII, explosiones MIDI + vibración controlable (intensidad/duración).
        - Clima/noche ASCII en fondo, aburrimiento con apertura automática de micrófono.
        - REGLA DE DENSIDAD/DETALLE ASCII: escala 1..10 donde 10 = máximo detalle (default) y 1 = menos detalle. La IA puede jugar temporalmente con [CMD:AVATAR_DENSITY:nivel] solo bajando hasta 3 puntos respecto al valor guardado y regresando automáticamente al valor guardado (sin sobrescribirlo).
        - MODO CONDUCCIÓN Y SEGURIDAD (>=20 km/h): el botón 🚗 activa Modo Conducción (UI limpia con telemetría, música y voz). Arriba de 20 km/h o en Modo Conducción se pausan travesuras y caos de UI que muevan/tapen controles.
        - VOLUMEN BIDIRECCIONAL: la barra controla STREAM_MUSIC del dispositivo y también se actualiza si cambian los botones físicos del estéreo/volante.
        - HUD OBD2 Y LETRAS EN CARPLAY: cuando Alice pasa al celular, MonCarPlay muestra HUD OBD2 animado (velocímetro, RPM, temp, batería) y letras sincronizadas LRC (`LYRIC|...`) respetando el tema Light/Dark.
        - REGLA DE TRAVESURAS CARPLAY: nunca ejecutar travesuras de CarPlay cuando carplay_connected=false.
    """.trimIndent()

    fun getAppOverviewNote(context: Context): String {
        val prefs = context.getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
        return prefs.getString("app_overview_note", "")?.takeIf { it.isNotBlank() } ?: DEFAULT_APP_OVERVIEW_NOTE
    }

    fun saveAppOverviewNote(context: Context, note: String) {
        val clean = note.trim()
        context.getSharedPreferences("lilyxm7", Context.MODE_PRIVATE).edit()
            .putString("app_overview_note", clean)
            .commit()
    }

    fun collectLiveVariables(context: Context, service: LilyScannerService?): List<AppVarEntry> {
        val prefs = context.getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
        val tel = service?.latestTelemetry ?: VitaraTelemetry()
        val server = service?.carplayServer
        val fanThresh = prefs.getInt("fan_alert_threshold", 87).coerceIn(78, 100)
        return listOf(
            AppVarEntry("dark_mode", "Tema oscuro (dark_mode)", prefs.getBoolean("dark_mode", false).toString(), "bool"),
            AppVarEntry("prompt_mode_enabled", "Modo Prompt Gemini", prefs.getBoolean("prompt_mode_enabled", false).toString(), "bool"),
            AppVarEntry("muted", "Voz silenciada (muted)", prefs.getBoolean("muted", false).toString(), "bool"),
            AppVarEntry("logs_enabled", "Logs activos (logs_enabled)", prefs.getBoolean("logs_enabled", true).toString(), "bool"),
            AppVarEntry("fan_alert_threshold", "Umbral ventilador °C", fanThresh.toString(), "int"),
            AppVarEntry("ascii_density", "Densidad ASCII (1-10)", prefs.getInt("ascii_density", 10).coerceIn(1, 10).toString(), "int"),
            AppVarEntry("ascii_color_idx", "Color ASCII (0-4)", prefs.getInt("ascii_color_idx", 0).coerceIn(0, 4).toString(), "int"),
            AppVarEntry("ascii_zoom_idx", "Zoom ASCII (0-4)", prefs.getInt("ascii_zoom_idx", 0).coerceIn(0, 4).toString(), "int"),
            AppVarEntry("vib_intensity", "Intensidad Vibración (10-100%)", prefs.getInt("vib_intensity", 85).coerceIn(10, 100).toString(), "int"),
            AppVarEntry("vib_duration_scale", "Duración Vibración (50-250%)", prefs.getInt("vib_duration_scale", 120).coerceIn(50, 250).toString(), "int"),
            AppVarEntry("karaoke_size", "Tamaño Karaoke (13-36 sp)", prefs.getInt("karaoke_size", 20).coerceIn(13, 36).toString(), "int"),
            AppVarEntry("karaoke_font", "Fuente Karaoke", prefs.getString("karaoke_font", "MONO") ?: "MONO", "string"),
            AppVarEntry("karaoke_color", "Color Karaoke (#RRGGBB)", prefs.getString("karaoke_color", "#2DE2E6") ?: "#2DE2E6", "string"),
            AppVarEntry("freq_ui_colors_enabled", "Flashes UI por Frecuencias", prefs.getBoolean("freq_ui_colors_enabled", true).toString(), "bool"),
            AppVarEntry("gforce_live_enabled", "Sensor Fuerzas G en Vivo", prefs.getBoolean("gforce_live_enabled", true).toString(), "bool"),
            AppVarEntry("ui_flash_cooldown_sec", "Cooldown Flashes UI (seg)", prefs.getInt("ui_flash_cooldown_sec", 3).coerceIn(1, 120).toString(), "int"),
            AppVarEntry("avatar_hop_interval_sec", "Ritmo Saltos Avatar Cel<->CarPlay (seg)", prefs.getInt("avatar_hop_interval_sec", 180).coerceIn(20, 600).toString(), "int"),
            AppVarEntry("music_fx_interval_sec", "Ritmo Efectos Música (seg)", prefs.getInt("music_fx_interval_sec", 38).coerceIn(10, 300).toString(), "int"),
            AppVarEntry("mischief_interval_min", "Ritmo Travesuras Random (min)", prefs.getInt("mischief_interval_min", 10).coerceIn(1, 60).toString(), "int"),
            AppVarEntry("gemini_model", "Modelo Gemini", prefs.getString("gemini_model", GeminiClient.DEFAULT_MODEL) ?: GeminiClient.DEFAULT_MODEL, "string"),
            AppVarEntry("carplay_connected", "CarPlay enlazado", (server?.isConnected == true).toString(), "readonly"),
            AppVarEntry("carplay_vol", "Volumen CarPlay %", (server?.currentVolume ?: 0).toString(), "readonly"),
            AppVarEntry("carplay_tracks", "Rolas disponibles", (service?.availableTracks?.size ?: 0).toString(), "readonly"),
            AppVarEntry("current_song", "Rola actual", service?.currentSongTitle ?: "Sin pista", "readonly"),
            AppVarEntry("is_song_playing", "Reproduciendo", (service?.isSongPlaying == true).toString(), "readonly"),
            AppVarEntry("avatar_on_scanner", "Avatar en celular", (service?.isAvatarOnScanner == true).toString(), "readonly"),
            AppVarEntry("obd_ecu_online", "ECU Vitara en línea", tel.ecuOnline.toString(), "readonly"),
            AppVarEntry("obd_coolant_c", "Temperatura motor °C", tel.coolantC?.toString() ?: "--", "readonly"),
            AppVarEntry("obd_rpm", "RPM motor", tel.rpm?.toString() ?: "--", "readonly"),
            AppVarEntry("obd_speed_kmh", "Velocidad km/h", tel.speedKmh?.toString() ?: "--", "readonly"),
            AppVarEntry("obd_battery_v", "Batería V", tel.batteryV?.toString() ?: "--", "readonly"),
            AppVarEntry("mischief_today", "Travesuras hoy", "${BotMischiefEngine.getTodayUsedCount(context)}/100", "readonly")
        )
    }

    fun buildGeminiContextSnapshot(context: Context, service: LilyScannerService): String {
        val prefs = context.getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
        val db = service.voiceDb
        val tel = service.latestTelemetry
        val server = service.carplayServer
        val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())

        val varsCompact = buildString {
            append("dark=${prefs.getBoolean("dark_mode", false)}, ")
            append("prompt=${prefs.getBoolean("prompt_mode_enabled", false)}, ")
            append("muted=${prefs.getBoolean("muted", false)}, ")
            append("logs=${prefs.getBoolean("logs_enabled", true)}, ")
            append("fan=${prefs.getInt("fan_alert_threshold", 87)}°C, ")
            append("ascii=(dens:${prefs.getInt("ascii_density", 10)},clr:${prefs.getInt("ascii_color_idx", 0)},zoom:${prefs.getInt("ascii_zoom_idx", 0)}), ")
            append("avatarEn=${if (service.isAvatarOnScanner) "CELULAR" else "CARPLAY"}, ")
            append("travesurasHoy=${BotMischiefEngine.getTodayUsedCount(context)}/100")
        }

        val obdCompact = "ecu=${tel.ecuOnline}, temp=${tel.coolantC ?: "--"}°C, rpm=${tel.rpm ?: "--"}, vel=${tel.speedKmh ?: 0}km/h, bat=${tel.batteryV ?: "--"}V"
        val carplayCompact = if (server.isConnected) {
            "ENLAZADO(vol=${server.currentVolume}%, rolas=${service.availableTracks.size}, play=${service.isSongPlaying}, rola=${service.currentSongTitle}, soloPrev=${service.carplayAloneSec}s[${service.carplaySoloSummary}])"
        } else {
            "DESCONECTADO"
        }

        val rulesCount = db.countTable("voice_rules")
        val logsCount = db.countTable("voice_logs")
        val radioCount = db.countTable("radio_phrases")
        val factsCount = db.countTable("track_facts")
        val danceCount = db.countTable("dance_rules")
        val animCatalog = db.listAnimationCatalog().filter { it.enabled }
        val animByCat = listOf("dance", "idle", "talk").joinToString(" | ") { cat ->
            val names = animCatalog.filter { it.animType == cat }.joinToString(",") { it.clipName }
            "$cat=[$names]"
        }
        val suggList = db.listSuggestions(limit = 3)
        val fftCount = db.fftCacheTrackCount()

        val recentRules = db.listVoiceRules(limit = 5)
            .joinToString(" ; ") { "#${it.id}:${it.triggerRaw.take(20)}=>${it.replyText.take(28)}" }
            .ifEmpty { "vacío" }
        val recentRadio = db.listRadioPhrases(limit = 4)
            .joinToString(" ; ") { "#${it.id}[${it.category}]:${it.phrase.take(26)}" }
            .ifEmpty { "vacío" }
        val recentFacts = db.listTrackFacts(limit = 3)
            .joinToString(" ; ") { "#${it.id}:${it.trackTitle.take(18)}=>${it.factText.take(26)}" }
            .ifEmpty { "vacío" }
        val recentSugg = suggList
            .joinToString(" ; ") { "#${it.id}[${it.area}/${it.status}]:${it.suggestion.take(30)}" }
            .ifEmpty { "vacío" }
        val workedProbes = db.listObdProbes(onlyWorked = true).take(6)
            .joinToString(" ; ") { "${it.pidCmd}(${it.description.take(18)})=${it.lastRawReply.take(16)}" }
            .ifEmpty { "ninguna aún" }
        val appNotesCompact = getAppOverviewNote(context).replace("\n", " ").take(650)

        return "App=LilyXM7(OBD2 Vitara 2008 + VLinker FS) <-> MonCarPlay(puerto 8790, música MP3, FFT, avatar ASCII)\n" +
            "NotasApp=[$appNotesCompact]\n" +
            "Hora=$timeStr | Ubicación=${LocationContextHelper.currentLocationSummary} | Clima=(lluvia=${service.lastWeatherIsRain},noche=${service.lastWeatherIsNight}) | Vars=[$varsCompact, freqUi=${prefs.getBoolean("freq_ui_colors_enabled", true)}, gForce=${prefs.getBoolean("gforce_live_enabled", true)}, vib=${prefs.getInt("vib_intensity", 85)}%/${prefs.getInt("vib_duration_scale", 120)}%, ritmo=(uiFlash:${prefs.getInt("ui_flash_cooldown_sec", 3)}s, hop:${prefs.getInt("avatar_hop_interval_sec", 180)}s, musicFx:${prefs.getInt("music_fx_interval_sec", 38)}s, mischief:${prefs.getInt("mischief_interval_min", 10)}m)] | OBD=[$obdCompact] | CarPlay=[$carplayCompact]\n" +
            "SQLite=[voice_rules:$rulesCount, voice_logs:$logsCount, radio_phrases:$radioCount, track_facts:$factsCount, dance_rules:$danceCount, app_suggestions:${suggList.size}+, fft_tracks:$fftCount, trips:${db.listTripLogs(20).size}, geo:${db.listGeoMemories().size}, shapes:${db.listAsciiShapes().size}] | TokensGemini=[${db.getGeminiTokenSummary()}]\n" +
            "OBD_PIDs_extra_OK: $workedProbes\n" +
            "Últimos turnos hoy: ${db.getRecentTurnsSummary(4)}\n" +
            "Muestra voice_rules: $recentRules\n" +
            "Muestra radio_phrases: $recentRadio\n" +
            "Muestra track_facts: $recentFacts\n" +
            "Muestra app_suggestions: $recentSugg\n" +
            "Catálogo Animaciones (cuerpo completo, puedes usar zoom AUTO/FULL/MEDIUM/FACE): $animByCat\n" +
            "Acciones recientes: ${service.getRecentActionsContext(6)}"
    }
}
