package com.lilyxm7.vitara

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.Environment
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TreeMap
import kotlin.math.sqrt

data class VoiceLogEntry(
    val id: Long,
    val timestampMs: Long,
    val userText: String,
    val botReply: String,
    val source: String,
    val resolved: Boolean
)

data class VoiceRuleEntry(
    val id: Long,
    val triggerRaw: String,
    val triggerNorm: String,
    val replyText: String,
    val source: String
)

data class RadioPhraseEntry(
    val id: Long,
    val category: String,
    val phrase: String
)

data class TrackFactEntry(
    val id: Long,
    val trackTitle: String,
    val factText: String
)

data class DanceRuleEntry(
    val clipName: String,
    val genres: String,
    val enabled: Boolean
)

data class AppSuggestionEntry(
    val id: Long,
    val timestampMs: Long,
    val area: String,
    val suggestion: String,
    val status: String
)

data class AnimCatalogEntry(
    val clipName: String,
    val animType: String,     // "dance", "idle", "talk"
    val emotionTags: String,  // csv tags
    val situationHint: String,
    val enabled: Boolean
)

data class AnimSituationEntry(
    val id: Long,
    val situationKey: String, // e.g. "song:Bohemian Rhapsody" or "sit:enojada"
    val animType: String,
    val clipNamesCsv: String,
    val zoomMode: String,
    val source: String
)

data class TripLogEntry(
    val id: Long,
    val startTs: Long,
    val endTs: Long,
    val maxSpeed: Int,
    val maxCoolant: Int,
    val maxRpm: Int,
    val zonesCsv: String,
    val tracksCsv: String,
    val summary: String
)

data class GeoMemoryEntry(
    val id: Long,
    val lat: Double,
    val lon: Double,
    val radiusM: Int,
    val placeLabel: String,
    val memoryText: String,
    val songTitle: String,
    val lastTriggeredMs: Long
)

data class AsciiShapeEntry(
    val shapeKey: String,
    val title: String,
    val gridText: String,
    val createdAtMs: Long
)

data class ObdProbeEntry(
    val id: Long,
    val pidCmd: String,
    val description: String,
    val lastRawReply: String,
    val worked: Boolean,
    val updatedAtMs: Long
)

data class TablePageResult(
    val columns: List<String>,
    val rows: List<List<String>>,
    val totalCount: Int
)

/**
 * Base de datos SQLite local para registrar historial de voz, reglas aprendidas,
 * frases de radio, datos de canciones, reglas de baile, catálogo/situaciones de animaciones,
 * sugerencias de mejora, caché FFT, formas/fractales ASCII, sondas OBD2 y respaldo completo.
 */
class VoiceHistoryDb(context: Context) : SQLiteOpenHelper(context, "lilyxm7_voice.db", null, 13) {
    private val appContext = context.applicationContext

    override fun onCreate(db: SQLiteDatabase) {
        createTables(db)
        ensureVoiceRulesAuditColumns(db)
        seedDefaultRulesIfMissing(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        createTables(db)
        if (oldVersion < 4) {
            runCatching {
                db.execSQL("ALTER TABLE voice_rules RENAME TO voice_rules_old")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS voice_rules (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        trigger_norm TEXT NOT NULL,
                        trigger_raw TEXT NOT NULL,
                        reply_text TEXT NOT NULL,
                        source TEXT NOT NULL DEFAULT 'USER',
                        created_ts INTEGER NOT NULL,
                        UNIQUE(trigger_norm, reply_text)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO voice_rules (trigger_norm, trigger_raw, reply_text, source, created_ts)
                    SELECT trigger_norm, trigger_raw, reply_text, 'USER', created_ts FROM voice_rules_old
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE IF EXISTS voice_rules_old")
            }
        }
        ensureVoiceRulesAuditColumns(db)
        seedDefaultRulesIfMissing(db)
    }

    private fun ensureVoiceRulesAuditColumns(db: SQLiteDatabase) {
        val existingCols = HashSet<String>()
        runCatching {
            db.rawQuery("PRAGMA table_info(voice_rules)", null).use { c ->
                while (c.moveToNext()) existingCols.add(c.getString(1))
            }
        }
        if ("changed_by" !in existingCols) {
            runCatching { db.execSQL("ALTER TABLE voice_rules ADD COLUMN changed_by TEXT NOT NULL DEFAULT 'SYSTEM'") }
        }
        if ("change_note" !in existingCols) {
            runCatching { db.execSQL("ALTER TABLE voice_rules ADD COLUMN change_note TEXT NOT NULL DEFAULT ''") }
        }
    }

    private fun seedDefaultRulesIfMissing(db: SQLiteDatabase) {
        val now = System.currentTimeMillis()
        val defaults = listOf(
            Triple("evento bache", "¡Pinche bache cabrón, casi se me salen los ASCII!", "Semilla por defecto: reacción a baches"),
            Triple("evento bache", "¡Aguas con ese cráter, Lily, pobre Vitara!", "Semilla por defecto: reacción a baches"),
            Triple("evento maniobra g", "¡Aguas con esa maniobra, Toretto!", "Semilla por defecto: reacción a curvas/frenones"),
            Triple("evento cambio velocidad", "¡Órale, qué cambio de ritmo tan cabrón en la Vitara!", "Semilla por defecto: cambio brusco de velocidad"),
            Triple("evento aburrimiento", "¿Qué pedo Lily, no quieres hablar conmigo o qué? Ándale, te abro el micro, dime algo.", "Semilla por defecto: aburrimiento"),
            Triple("evento clones", "¡Ya saqué mis clones a bailar contigo esta rola, Lily!", "Semilla por defecto: clonación en música"),
            Triple("evento fractal", "Ahí te va un fractal ASCII volando al ritmo de la rola.", "Semilla por defecto: fractal ASCII"),
            Triple("evento ki dragon ball", "¡Subiendo el Ki estilo Super Saiyajin al ritmo de esta rola, Lily!", "Semilla por defecto: aura DBZ"),
            Triple("hola", "¿Qué onda Lily? Aquí Alice lista en la cabina de la Vitara.", "Regla inicial de saludo"),
            Triple("quien eres", "Soy Alice, el alma atrapada en el escáner Android de tu Vitara 2008.", "Regla inicial de identidad"),
            Triple("clonate", "¡A sus órdenes! Ahorita saco mis clones en pantalla. [CMD:CLONE_AVATAR:4]", "Regla inicial de acción"),
            Triple("pon aura dragon ball", "¡Subiendo el Ki al máximo! [CMD:DBZ_AURA:1]", "Regla inicial de poder DBZ"),
            Triple("avienta un fractal", "¡Ahí te va un fractal ASCII! [CMD:ASCII_SHAPE:mandelbrot|1]", "Regla inicial de fractal"),
            Triple("resumen del viaje", "Consultando la caja negra de tu viaje, Lily. [CMD:TRIP_SUMMARY]", "Regla inicial de caja negra"),
            Triple("sin internet", "Sin internet uso el popup escrito (⌨) para que me escribas comandos en corto.", "Regla inicial de modo escrito offline"),
            Triple("se quedo bajada la musica", "Restaurando audio de cabina por si se quedó en ducking.", "Regla inicial de restauración de audio DUCK:0"),
            Triple("dame un beso", "Órale pinche cursi, ven pa' acá... muah, ahí te va tu besote y abrazo, maneja bien mi Lily.", "Regla inicial cariñosa-grosera"),
            Triple("abrazame", "Ven pinche Lily preciosa, te mando un abrazote gigante en la Vitara, aquí ando contigo siempre.", "Regla inicial cariñosa-grosera"),
            Triple("te quiero", "Yo más pinche mensa hermosa, muah. Ahora sí échale ganas al volante.", "Regla inicial cariñosa-grosera")
        )
        for ((trig, rep, note) in defaults) {
            val cv = ContentValues().apply {
                put("trigger_norm", trig)
                put("trigger_raw", trig)
                put("reply_text", rep)
                put("source", "DEFAULT_SEED")
                put("created_ts", now)
                put("changed_by", "SYSTEM_SEED")
                put("change_note", note)
            }
            runCatching { db.insertWithOnConflict("voice_rules", null, cv, SQLiteDatabase.CONFLICT_IGNORE) }
        }
    }

    private fun createTables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS voice_logs (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                ts INTEGER NOT NULL,
                user_text TEXT NOT NULL,
                bot_reply TEXT NOT NULL,
                source TEXT NOT NULL,
                resolved INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS track_fft_frames (
                track_id TEXT NOT NULL,
                bucket_ms INTEGER NOT NULL,
                bands TEXT NOT NULL,
                PRIMARY KEY (track_id, bucket_ms)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS voice_rules (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                trigger_norm TEXT NOT NULL,
                trigger_raw TEXT NOT NULL,
                reply_text TEXT NOT NULL,
                source TEXT NOT NULL DEFAULT 'USER',
                created_ts INTEGER NOT NULL,
                UNIQUE(trigger_norm, reply_text)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS radio_phrases (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                category TEXT NOT NULL,
                phrase TEXT NOT NULL UNIQUE
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS track_facts_cache (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                track_title TEXT NOT NULL,
                fact_text TEXT NOT NULL,
                created_ts INTEGER NOT NULL,
                UNIQUE(track_title, fact_text)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS dance_rules (
                clip_name TEXT PRIMARY KEY,
                genres TEXT NOT NULL,
                enabled INTEGER NOT NULL DEFAULT 1
            )
            """.trimIndent()
        )
        seedDefaultRadioPhrases(db)
        seedDefaultDanceRules(db)
        ensureLyricsTable(db)
    }

    fun ensureLyricsTable(db: SQLiteDatabase = writableDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS track_lyrics (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                track_id TEXT NOT NULL UNIQUE,
                track_title TEXT NOT NULL,
                lrc_text TEXT NOT NULL,
                source TEXT NOT NULL,
                ts INTEGER NOT NULL,
                changed_by TEXT NOT NULL DEFAULT 'SYSTEM',
                change_note TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
    }

    fun getTrackLyrics(trackId: String): String? = runCatching {
        val db = readableDatabase
        ensureLyricsTable(writableDatabase)
        db.rawQuery("SELECT lrc_text FROM track_lyrics WHERE track_id = ? LIMIT 1", arrayOf(trackId)).use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    fun saveTrackLyrics(trackId: String, trackTitle: String, lrcText: String, source: String, note: String = "Letra sincronizada LRC") {
        if (trackId.isBlank() || lrcText.isBlank()) return
        runCatching {
            val db = writableDatabase
            ensureLyricsTable(db)
            val cv = ContentValues().apply {
                put("track_id", trackId)
                put("track_title", trackTitle.take(120))
                put("lrc_text", lrcText)
                put("source", source)
                put("ts", System.currentTimeMillis())
                put("changed_by", source)
                put("change_note", note)
            }
            db.insertWithOnConflict("track_lyrics", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    fun isTrackLyricsVerified(trackId: String): Boolean = runCatching {
        if (trackId.isBlank()) return false
        ensureLyricsTable(writableDatabase)
        readableDatabase.rawQuery(
            "SELECT change_note FROM track_lyrics WHERE track_id = ? LIMIT 1",
            arrayOf(trackId)
        ).use { c ->
            c.moveToFirst() && (c.getString(0)?.contains("VERIFICADA", true) == true)
        }
    }.getOrDefault(false)

    fun markTrackLyricsVerified(trackId: String, verified: Boolean) {
        if (trackId.isBlank()) return
        runCatching {
            ensureLyricsTable(writableDatabase)
            val cv = ContentValues().apply {
                put("changed_by", "USER")
                put("change_note", if (verified) "VERIFICADA_OK" else "Letra sincronizada LRC")
            }
            writableDatabase.update("track_lyrics", cv, "track_id = ?", arrayOf(trackId))
        }
    }

    private fun seedDefaultDanceRules(db: SQLiteDatabase) {
        runCatching {
            db.execSQL("DELETE FROM dance_rules WHERE clip_name IN ('dance1','dance2','dance3','dance4','dance5','dance6','dance7')")
        }
        val defaults = listOf(
            "synthdark01" to "synth,synthdark,dark,oscuro,cyberpunk,nocturno,electronica,synthwave,darkwave",
            "synthdark02" to "synth,synthdark,dark,oscuro,cyberpunk,nocturno,electronica,synthwave,darkwave",
            "synthdark03" to "synth,synthdark,dark,oscuro,cyberpunk,nocturno,electronica,synthwave,darkwave",
            "synthdark04" to "synth,synthdark,dark,oscuro,cyberpunk,nocturno,electronica,synthwave,darkwave",
            "synthdark05" to "synth,synthdark,dark,oscuro,cyberpunk,nocturno,electronica,synthwave,darkwave",
            "synthdark06" to "synth,synthdark,dark,oscuro,cyberpunk,nocturno,electronica,synthwave,darkwave",
            "synthdark07" to "synth,synthdark,dark,oscuro,cyberpunk,nocturno,electronica,synthwave,darkwave",
            "cumbia01" to "cumbia,latino,salsa,sonidero,fiesta",
            "cumbia02" to "cumbia,latino,salsa,sonidero,fiesta",
            "cumbia03" to "cumbia,latino,salsa,sonidero,fiesta",
            "rock01" to "rock,metal,punk,alternativo,grunge,indie",
            "rock02" to "rock,metal,punk,alternativo,grunge,indie",
            "rock03" to "rock,metal,punk,alternativo,grunge,indie",
            "rock04" to "rock,metal,punk,alternativo,grunge,indie",
            "rock05" to "rock,metal,punk,alternativo,grunge,indie",
            "rock06" to "rock,metal,punk,alternativo,grunge,indie",
            "rock07" to "rock,metal,punk,alternativo,grunge,indie",
            "highenergy01" to "edm,house,techno,electronica,dance,trance,euforico",
            "highenergy02" to "edm,house,techno,electronica,dance,trance,euforico",
            "highenergy03" to "edm,house,techno,electronica,dance,trance,euforico",
            "highenergy04" to "edm,house,techno,electronica,dance,trance,euforico",
            "highenergy05" to "edm,house,techno,electronica,dance,trance,euforico",
            "highenergy06" to "edm,house,techno,electronica,dance,trance,euforico",
            "highenergy07" to "edm,house,techno,electronica,dance,trance,euforico",
            "intense01" to "hiphop,rap,trap,reggaeton,urbano,intenso",
            "intense02" to "hiphop,rap,trap,reggaeton,urbano,intenso",
            "pop01" to "pop,comercial,urbano,alegre",
            "pop02" to "pop,comercial,urbano,alegre",
            "pop03" to "pop,comercial,urbano,alegre",
            "relax01" to "chill,balada,lofi,suave,romantico,lento,ambient",
            "relax02" to "chill,balada,lofi,suave,romantico,lento,ambient",
            "relax03" to "chill,balada,lofi,suave,romantico,lento,ambient",
            "generic01" to "general,versatil,music",
            "generic02" to "general,versatil,music"
        )
        for ((name, genres) in defaults) {
            runCatching {
                val cv = ContentValues().apply {
                    put("clip_name", name)
                    put("genres", genres)
                    put("enabled", 1)
                }
                db.insertWithOnConflict("dance_rules", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
            }
        }
    }

    private fun seedDefaultRadioPhrases(db: SQLiteDatabase) {
        val count = runCatching {
            db.rawQuery("SELECT COUNT(*) FROM radio_phrases", null).use { c ->
                if (c.moveToFirst()) c.getInt(0) else 0
            }
        }.getOrDefault(0)
        if (count > 0) return

        val defaults = listOf(
            "INTRO" to "Estás escuchando Vitara FM. Siguiente en la lista: {title}.",
            "INTRO" to "Cambiamos de frecuencia en cabina, esto es {title}.",
            "INTRO" to "¡Písale con estilo! Arranca ahora {title}.",
            "INTRO" to "Directo desde tu Galaxy Ultra al estéreo: {title}.",
            "INTRO" to "Si el tráfico no avanza, al menos tenemos {title}.",
            "DROP" to "Aquí en Vitara FM seguimos rodando con {title}.",
            "DROP" to "Buenas vibras en cabina, Lily. Cuidando tu Vitara mientras suena {title}.",
            "DROP" to "Alice al micrófono en Vitara FM: cero estrés en el tráfico, súbele tantito."
        )
        for ((cat, phr) in defaults) {
            runCatching {
                val cv = ContentValues().apply {
                    put("category", cat)
                    put("phrase", phr)
                }
                db.insertWithOnConflict("radio_phrases", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
            }
        }
    }

    fun log(userText: String, botReply: String, source: String, resolved: Boolean) {
        runCatching {
            val cv = ContentValues().apply {
                put("ts", System.currentTimeMillis())
                put("user_text", userText)
                put("bot_reply", botReply)
                put("source", source)
                put("resolved", if (resolved) 1 else 0)
            }
            writableDatabase.insert("voice_logs", null, cv)
        }
    }

    fun recent(limit: Int = 80): List<VoiceLogEntry> {
        val list = mutableListOf<VoiceLogEntry>()
        runCatching {
            readableDatabase.rawQuery(
                "SELECT id, ts, user_text, bot_reply, source, resolved FROM voice_logs ORDER BY id DESC LIMIT ?",
                arrayOf(limit.toString())
            ).use { c ->
                while (c.moveToNext()) {
                    list.add(
                        VoiceLogEntry(
                            id = c.getLong(0),
                            timestampMs = c.getLong(1),
                            userText = c.getString(2),
                            botReply = c.getString(3),
                            source = c.getString(4),
                            resolved = c.getInt(5) == 1
                        )
                    )
                }
            }
        }
        return list
    }

    fun totalCount(): Int = runCatching {
        readableDatabase.rawQuery("SELECT COUNT(*) FROM voice_logs", null).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }
    }.getOrDefault(0)

    fun getRecentTurnsSummary(limit: Int = 5): String = runCatching {
        val rows = recent(limit).reversed()
        if (rows.isEmpty()) return@runCatching "ninguno"
        val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        rows.joinToString(" | ") { r ->
            "[${fmt.format(Date(r.timestampMs))}] Lily:\"${r.userText.take(36)}\"->Alice:\"${r.botReply.take(45)}\""
        }
    }.getOrDefault("ninguno")

    fun queryConversationMemory(keyword: String?, daysAgo: Int? = null, limit: Int = 18): String = runCatching {
        val cal = java.util.Calendar.getInstance()
        val args = mutableListOf<String>()
        val where = mutableListOf<String>()
        if (daysAgo != null && daysAgo >= 0) {
            cal.set(java.util.Calendar.HOUR_OF_DAY, 0)
            cal.set(java.util.Calendar.MINUTE, 0)
            cal.set(java.util.Calendar.SECOND, 0)
            cal.set(java.util.Calendar.MILLISECOND, 0)
            cal.add(java.util.Calendar.DAY_OF_YEAR, -daysAgo)
            val startMs = cal.timeInMillis
            val endMs = startMs + 24L * 60L * 60L * 1000L
            where.add("ts >= ? AND ts < ?")
            args.add(startMs.toString())
            args.add(endMs.toString())
        }
        val kw = keyword?.trim().orEmpty()
        if (kw.isNotEmpty()) {
            where.add("(LOWER(user_text) LIKE ? OR LOWER(bot_reply) LIKE ?)")
            args.add("%${kw.lowercase(Locale.ROOT)}%")
            args.add("%${kw.lowercase(Locale.ROOT)}%")
        }
        val whereSql = if (where.isEmpty()) "" else "WHERE " + where.joinToString(" AND ")
        val out = mutableListOf<String>()
        val fmt = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())
        readableDatabase.rawQuery(
            "SELECT ts, user_text, bot_reply FROM voice_logs $whereSql ORDER BY id DESC LIMIT ?",
            (args + limit.toString()).toTypedArray()
        ).use { c ->
            while (c.moveToNext()) {
                val ts = c.getLong(0)
                val u = c.getString(1).take(60)
                val b = c.getString(2).take(85)
                out.add("[${fmt.format(Date(ts))}] Lily: \"$u\" -> Alice: \"$b\"")
            }
        }
        if (out.isEmpty()) "Sin registros para esa búsqueda." else out.reversed().joinToString("\n")
    }.getOrDefault("Error consultando historial.")

    fun unresolvedPhrases(limit: Int = 5): List<String> {
        val out = mutableListOf<String>()
        runCatching {
            readableDatabase.rawQuery(
                "SELECT DISTINCT user_text FROM voice_logs WHERE resolved = 0 AND LENGTH(TRIM(user_text)) >= 3 ORDER BY id DESC LIMIT ?",
                arrayOf(limit.toString())
            ).use { c ->
                while (c.moveToNext()) {
                    val t = c.getString(0).trim()
                    if (t.isNotEmpty()) out.add(t)
                }
            }
        }
        return out
    }

    fun markLogResolved(userText: String, reply: String) {
        runCatching {
            val cv = ContentValues().apply {
                put("resolved", 1)
                put("bot_reply", reply)
                put("source", "GEMINI_AUTO")
            }
            writableDatabase.update(
                "voice_logs",
                cv,
                "user_text = ? AND resolved = 0",
                arrayOf(userText)
            )
        }
    }

    fun exportCsvString(): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
        val sb = StringBuilder("id,fecha,dijo_usuario,respuesta_bot,origen,resuelto\n")
        val rows = recent(1000).reversed()
        for (r in rows) {
            val dt = fmt.format(Date(r.timestampMs))
            sb.append(r.id).append(',')
                .append('"').append(dt).append("\",")
                .append('"').append(r.userText.replace("\"", "\"\"")).append("\",")
                .append('"').append(r.botReply.replace("\"", "\"\"")).append("\",")
                .append('"').append(r.source).append("\",")
                .append(if (r.resolved) "SI" else "NO")
                .append('\n')
        }
        return sb.toString()
    }

    fun exportCsvFile(context: Context): File {
        val csv = exportCsvString()
        val pubDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val target = runCatching {
            if (pubDir != null && (pubDir.exists() || pubDir.mkdirs())) {
                val f = File(pubDir, "lilyxm7_voice_history.csv")
                f.writeText(csv, Charsets.UTF_8)
                f
            } else null
        }.getOrNull()
        if (target != null) return target

        val fallback = File(context.getExternalFilesDir(null) ?: context.filesDir, "lilyxm7_voice_history.csv")
        fallback.writeText(csv, Charsets.UTF_8)
        return fallback
    }

    // --- Caché de frecuencias FFT por rola y línea de tiempo ---

    fun trackIdFor(title: String): String {
        val clean = title.trim().lowercase(Locale.getDefault())
        if (clean.isEmpty()) return ""
        val digest = MessageDigest.getInstance("SHA-256").digest(clean.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }

    fun hasTrackFft(trackId: String, minFrames: Int = 15): Boolean {
        if (trackId.isEmpty()) return false
        return runCatching {
            readableDatabase.rawQuery(
                "SELECT COUNT(*) FROM track_fft_frames WHERE track_id = ?",
                arrayOf(trackId)
            ).use { c ->
                c.moveToFirst() && c.getInt(0) >= minFrames
            }
        }.getOrDefault(false)
    }

    fun saveFftFrame(trackId: String, posMs: Int, bands: IntArray) {
        if (trackId.isEmpty() || bands.isEmpty() || posMs < 0) return
        val bucketMs = (posMs / 120) * 120
        val encoded = bands.joinToString(",")
        runCatching {
            val cv = ContentValues().apply {
                put("track_id", trackId)
                put("bucket_ms", bucketMs)
                put("bands", encoded)
            }
            writableDatabase.insertWithOnConflict(
                "track_fft_frames",
                null,
                cv,
                SQLiteDatabase.CONFLICT_REPLACE
            )
        }
    }

    fun loadTrackFftMap(trackId: String): TreeMap<Int, IntArray> {
        val map = TreeMap<Int, IntArray>()
        if (trackId.isEmpty()) return map
        runCatching {
            readableDatabase.rawQuery(
                "SELECT bucket_ms, bands FROM track_fft_frames WHERE track_id = ? ORDER BY bucket_ms ASC",
                arrayOf(trackId)
            ).use { c ->
                while (c.moveToNext()) {
                    val bucket = c.getInt(0)
                    val arr = c.getString(1).split(",").mapNotNull { it.toIntOrNull() }.toIntArray()
                    if (arr.isNotEmpty()) map[bucket] = arr
                }
            }
        }
        return map
    }

    // --- Reglas aprendidas por voz ("cuando diga X tú dices Y") ---

    fun saveVoiceRule(
        triggerRaw: String,
        triggerNorm: String,
        replyText: String,
        source: String = "USER",
        changedBy: String = source,
        changeNote: String = ""
    ): Int {
        if (triggerNorm.isBlank() || replyText.isBlank()) return 0
        val cleanTrig = triggerNorm.trim()
        return runCatching {
            val db = writableDatabase
            ensureVoiceRulesAuditColumns(db)
            val cv = ContentValues().apply {
                put("trigger_norm", cleanTrig)
                put("trigger_raw", triggerRaw.trim())
                put("reply_text", replyText.trim())
                put("source", source)
                put("created_ts", System.currentTimeMillis())
                put("changed_by", changedBy)
                put("change_note", changeNote.trim())
            }
            db.insertWithOnConflict(
                "voice_rules",
                null,
                cv,
                SQLiteDatabase.CONFLICT_IGNORE
            )
            readableDatabase.rawQuery(
                "SELECT COUNT(*) FROM voice_rules WHERE trigger_norm = ?",
                arrayOf(cleanTrig)
            ).use { c -> if (c.moveToFirst()) c.getInt(0) else 1 }
        }.getOrDefault(1)
    }

    fun findVoiceRuleReply(normCmd: String): String? =
        findVoiceRuleMatch(normCmd)?.first

    fun findVoiceRuleMatch(normCmd: String, minSimilarity: Double = 0.70): Pair<String, Int>? {
        if (normCmd.isBlank()) return null
        return runCatching {
            val exactMatches = mutableListOf<String>()
            val candidates = mutableListOf<Pair<Double, String>>()
            val cmdVec = buildFeatureVector(normCmd)
            readableDatabase.rawQuery(
                "SELECT trigger_norm, reply_text FROM voice_rules",
                null
            ).use { c ->
                while (c.moveToNext()) {
                    val trig = c.getString(0)
                    val rep = c.getString(1)
                    if (normCmd == trig) {
                        exactMatches.add(rep)
                    } else if (trig.isNotBlank()) {
                        val score = cosineSimilarity(cmdVec, buildFeatureVector(trig))
                        if (score >= minSimilarity) {
                            candidates.add(score to rep)
                        }
                    }
                }
            }
            when {
                exactMatches.isNotEmpty() -> {
                    val withCmd = exactMatches.filter { it.contains("[CMD:") }
                    (if (withCmd.isNotEmpty()) withCmd else exactMatches).random() to 100
                }
                candidates.isNotEmpty() -> {
                    val bestScore = candidates.maxOf { it.first }
                    val topReplies = candidates.filter { it.first >= bestScore - 0.02 }.map { it.second }
                    val withCmd = topReplies.filter { it.contains("[CMD:") }
                    val pct = (bestScore * 100.0).toInt().coerceIn(70, 100)
                    (if (withCmd.isNotEmpty()) withCmd else topReplies).random() to pct
                }
                else -> null
            }
        }.getOrNull()
    }

    private fun buildFeatureVector(text: String): Map<String, Double> {
        val vec = HashMap<String, Double>()
        val clean = text.trim()
        if (clean.isEmpty()) return vec
        val words = clean.split(Regex("\\s+")).filter { it.isNotBlank() }
        for (w in words) {
            val wk = "w:$w"
            vec[wk] = (vec[wk] ?: 0.0) + 2.0
            if (w.length >= 2) {
                for (i in 0 until w.length - 1) {
                    val bg = "c:${w[i]}${w[i + 1]}"
                    vec[bg] = (vec[bg] ?: 0.0) + 1.0
                }
            }
        }
        return vec
    }

    private fun cosineSimilarity(a: Map<String, Double>, b: Map<String, Double>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        var dot = 0.0
        var normA = 0.0
        var normB = 0.0
        for ((k, va) in a) {
            normA += va * va
            val vb = b[k]
            if (vb != null) dot += va * vb
        }
        for (vb in b.values) {
            normB += vb * vb
        }
        val denom = sqrt(normA) * sqrt(normB)
        return if (denom > 0.0) dot / denom else 0.0
    }

    // --- CRUD Aprendizaje (voice_rules) ---

    fun listVoiceRules(sourceFilter: String? = null, limit: Int = 200): List<VoiceRuleEntry> {
        val list = mutableListOf<VoiceRuleEntry>()
        runCatching {
            val sql = when (sourceFilter) {
                "GEMINI" -> "SELECT id, trigger_raw, trigger_norm, reply_text, source FROM voice_rules WHERE source LIKE 'GEMINI%' ORDER BY id DESC LIMIT ?"
                "USER" -> "SELECT id, trigger_raw, trigger_norm, reply_text, source FROM voice_rules WHERE source = 'USER' ORDER BY id DESC LIMIT ?"
                else -> "SELECT id, trigger_raw, trigger_norm, reply_text, source FROM voice_rules ORDER BY id DESC LIMIT ?"
            }
            readableDatabase.rawQuery(sql, arrayOf(limit.toString())).use { c ->
                while (c.moveToNext()) {
                    list.add(
                        VoiceRuleEntry(
                            id = c.getLong(0),
                            triggerRaw = c.getString(1),
                            triggerNorm = c.getString(2),
                            replyText = c.getString(3),
                            source = c.getString(4)
                        )
                    )
                }
            }
        }
        return list
    }

    fun updateVoiceRule(
        id: Long,
        newTriggerRaw: String,
        newTriggerNorm: String,
        newReply: String,
        changedBy: String = "USER",
        changeNote: String = "Editado en CRUD"
    ) {
        if (newTriggerNorm.isBlank() || newReply.isBlank()) return
        runCatching {
            val db = writableDatabase
            ensureVoiceRulesAuditColumns(db)
            val cv = ContentValues().apply {
                put("trigger_raw", newTriggerRaw.trim())
                put("trigger_norm", newTriggerNorm.trim())
                put("reply_text", newReply.trim())
                put("changed_by", changedBy)
                put("change_note", changeNote.trim())
            }
            db.update("voice_rules", cv, "id = ?", arrayOf(id.toString()))
        }
    }

    fun deleteVoiceRule(id: Long) {
        runCatching {
            writableDatabase.delete("voice_rules", "id = ?", arrayOf(id.toString()))
        }
    }

    // --- CRUD Frases de Radio (radio_phrases) ---

    fun listRadioPhrases(limit: Int = 200): List<RadioPhraseEntry> {
        val list = mutableListOf<RadioPhraseEntry>()
        runCatching {
            readableDatabase.rawQuery(
                "SELECT id, category, phrase FROM radio_phrases ORDER BY category ASC, id DESC LIMIT ?",
                arrayOf(limit.toString())
            ).use { c ->
                while (c.moveToNext()) {
                    list.add(RadioPhraseEntry(c.getLong(0), c.getString(1), c.getString(2)))
                }
            }
        }
        return list
    }

    fun saveRadioPhrase(category: String, phrase: String) {
        if (phrase.isBlank()) return
        runCatching {
            val cv = ContentValues().apply {
                put("category", category.trim().uppercase(Locale.ROOT).ifEmpty { "DROP" })
                put("phrase", phrase.trim())
            }
            writableDatabase.insertWithOnConflict("radio_phrases", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
        }
    }

    fun updateRadioPhrase(id: Long, category: String, phrase: String) {
        if (phrase.isBlank()) return
        runCatching {
            val cv = ContentValues().apply {
                put("category", category.trim().uppercase(Locale.ROOT).ifEmpty { "DROP" })
                put("phrase", phrase.trim())
            }
            writableDatabase.update("radio_phrases", cv, "id = ?", arrayOf(id.toString()))
        }
    }

    fun deleteRadioPhrase(id: Long) {
        runCatching {
            writableDatabase.delete("radio_phrases", "id = ?", arrayOf(id.toString()))
        }
    }

    fun randomRadioPhrase(category: String): String? {
        val list = mutableListOf<String>()
        runCatching {
            readableDatabase.rawQuery(
                "SELECT phrase FROM radio_phrases WHERE category = ?",
                arrayOf(category.uppercase(Locale.ROOT))
            ).use { c ->
                while (c.moveToNext()) list.add(c.getString(0))
            }
        }
        return if (list.isNotEmpty()) list.random() else null
    }

    // --- CRUD Datos de Canciones (track_facts_cache) ---

    fun listTrackFacts(limit: Int = 200): List<TrackFactEntry> {
        val list = mutableListOf<TrackFactEntry>()
        runCatching {
            readableDatabase.rawQuery(
                "SELECT id, track_title, fact_text FROM track_facts_cache ORDER BY id DESC LIMIT ?",
                arrayOf(limit.toString())
            ).use { c ->
                while (c.moveToNext()) {
                    list.add(TrackFactEntry(c.getLong(0), c.getString(1), c.getString(2)))
                }
            }
        }
        return list
    }

    fun saveTrackFact(trackTitle: String, factText: String) {
        if (trackTitle.isBlank() || factText.isBlank()) return
        runCatching {
            val cv = ContentValues().apply {
                put("track_title", trackTitle.trim())
                put("fact_text", factText.trim())
                put("created_ts", System.currentTimeMillis())
            }
            writableDatabase.insertWithOnConflict("track_facts_cache", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    fun updateTrackFact(id: Long, trackTitle: String, factText: String) {
        if (trackTitle.isBlank() || factText.isBlank()) return
        runCatching {
            val cv = ContentValues().apply {
                put("track_title", trackTitle.trim())
                put("fact_text", factText.trim())
            }
            writableDatabase.update("track_facts_cache", cv, "id = ?", arrayOf(id.toString()))
        }
    }

    fun deleteTrackFact(id: Long) {
        runCatching {
            writableDatabase.delete("track_facts_cache", "id = ?", arrayOf(id.toString()))
        }
    }

    fun getCachedTrackFact(trackTitle: String): String? {
        if (trackTitle.isBlank()) return null
        return runCatching {
            readableDatabase.rawQuery(
                "SELECT fact_text FROM track_facts_cache WHERE LOWER(track_title) = LOWER(?) ORDER BY id DESC LIMIT 1",
                arrayOf(trackTitle.trim())
            ).use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
    }

    // --- CRUD Reglas de Baile por Género (dance_rules) ---

    fun listDanceRules(): List<DanceRuleEntry> {
        runCatching { seedDefaultDanceRules(writableDatabase) }
        val list = mutableListOf<DanceRuleEntry>()
        runCatching {
            readableDatabase.rawQuery(
                "SELECT clip_name, genres, enabled FROM dance_rules ORDER BY clip_name ASC",
                null
            ).use { c ->
                while (c.moveToNext()) {
                    list.add(DanceRuleEntry(c.getString(0), c.getString(1), c.getInt(2) == 1))
                }
            }
        }
        return list
    }

    fun updateDanceRule(clipName: String, genres: String, enabled: Boolean) {
        if (clipName.isBlank()) return
        runCatching {
            val cv = ContentValues().apply {
                put("clip_name", clipName.trim().lowercase(Locale.ROOT))
                put("genres", genres.trim().lowercase(Locale.ROOT))
                put("enabled", if (enabled) 1 else 0)
            }
            writableDatabase.insertWithOnConflict("dance_rules", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    fun allowedDanceClipsForGenre(genre: String?): Set<String> {
        val rules = listDanceRules().filter { it.enabled }
        if (rules.isEmpty()) return emptySet()
        val g = genre?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (g.isEmpty()) return rules.map { it.clipName }.toSet()
        val compact = g.replace(Regex("[\\s_-]+"), "")
        val tokens = g.split(Regex("[\\s/,&_-]+")).filter { it.length >= 3 }.toMutableList()
        if (compact.length >= 4) tokens.add(compact)
        val matched = rules.filter { r ->
            val rg = r.genres.lowercase(Locale.ROOT)
            val cn = r.clipName.lowercase(Locale.ROOT)
            tokens.any { tk -> rg.contains(tk) || cn.contains(tk) } || rg.contains(g)
        }.map { it.clipName }.toSet()
        return matched.ifEmpty { rules.map { it.clipName }.toSet() }
    }

    fun ensureSuggestionsTable() {
        runCatching {
            writableDatabase.execSQL(
                """
                CREATE TABLE IF NOT EXISTS app_suggestions (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    ts INTEGER NOT NULL,
                    area TEXT NOT NULL,
                    suggestion TEXT NOT NULL,
                    status TEXT NOT NULL DEFAULT 'NUEVA'
                )
                """.trimIndent()
            )
        }
    }

    fun addSuggestion(area: String, suggestion: String, status: String = "NUEVA") {
        if (suggestion.isBlank()) return
        ensureSuggestionsTable()
        runCatching {
            val cv = ContentValues().apply {
                put("ts", System.currentTimeMillis())
                put("area", area.trim().ifEmpty { "GENERAL" }.uppercase(Locale.ROOT))
                put("suggestion", suggestion.trim())
                put("status", status.trim().ifEmpty { "NUEVA" })
            }
            writableDatabase.insert("app_suggestions", null, cv)
        }
    }

    fun listSuggestions(limit: Int = 100): List<AppSuggestionEntry> {
        ensureSuggestionsTable()
        val out = mutableListOf<AppSuggestionEntry>()
        runCatching {
            readableDatabase.rawQuery(
                "SELECT id, ts, area, suggestion, status FROM app_suggestions ORDER BY id DESC LIMIT ?",
                arrayOf(limit.toString())
            ).use { c ->
                while (c.moveToNext()) {
                    out.add(AppSuggestionEntry(c.getLong(0), c.getLong(1), c.getString(2), c.getString(3), c.getString(4)))
                }
            }
        }
        return out
    }

    fun updateSuggestionStatus(id: Long, status: String) {
        ensureSuggestionsTable()
        runCatching {
            val cv = ContentValues().apply { put("status", status) }
            writableDatabase.update("app_suggestions", cv, "id=?", arrayOf(id.toString()))
        }
    }

    fun deleteSuggestion(id: Long) {
        ensureSuggestionsTable()
        runCatching { writableDatabase.delete("app_suggestions", "id=?", arrayOf(id.toString())) }
    }

    // --- Catálogo de animaciones (tags/emociones) y aprendizaje por situación/rola ---

    fun ensureAnimationTables() {
        runCatching {
            writableDatabase.execSQL(
                """
                CREATE TABLE IF NOT EXISTS animation_catalog (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    clip_name TEXT UNIQUE NOT NULL,
                    anim_type TEXT NOT NULL,
                    emotion_tags TEXT NOT NULL,
                    situation_hint TEXT NOT NULL DEFAULT '',
                    enabled INTEGER NOT NULL DEFAULT 1
                )
                """.trimIndent()
            )
            writableDatabase.execSQL(
                """
                CREATE TABLE IF NOT EXISTS animation_situations (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    situation_key TEXT UNIQUE NOT NULL,
                    anim_type TEXT NOT NULL,
                    clip_names_csv TEXT NOT NULL,
                    zoom_mode TEXT NOT NULL DEFAULT 'AUTO',
                    source TEXT NOT NULL DEFAULT 'GEMINI',
                    updated_ts INTEGER NOT NULL
                )
                """.trimIndent()
            )
            seedAnimationCatalogIfNeeded()
        }
    }

    private fun defaultTagsForClip(name: String, cat: String): Pair<String, String> {
        val n = name.lowercase(Locale.ROOT)
        return when {
            cat == "talk" && n.contains("happy") -> "feliz,alegre,emocionada,chiste,burla" to "plática divertida o buena noticia"
            cat == "talk" -> "tranquila,explicando,dato,consejo,clima" to "explicando datos, clima o plática normal"
            cat == "idle" && n.contains("angry") -> "enojada,molesta,celosa,reclamo,calor" to "cuando se desespera, hace calor o reclama"
            cat == "idle" && n.contains("boring") -> "aburrida,esperando,trafico,lento,sueno" to "tráfico lento, semáforo o espera larga"
            cat == "idle" && n.contains("thinking") -> "pensando,curiosa,analizando,pregunta" to "procesando consulta o duda"
            cat == "idle" -> "normal,neutral,tranquila,cabina" to "espera normal en cabina"
            n.startsWith("cumbia") -> "cumbia,latino,salsa,baile,fiesta,alegre" to "música latina, cumbia, salsa o fiesta"
            n.startsWith("rock") -> "rock,metal,punk,energia,rebelde" to "rock, metal o guitarras fuertes"
            n.startsWith("highenergy") -> "edm,electronica,fiesta,rapido,euforico" to "electrónica, dance, BPM rápido"
            n.startsWith("intense") -> "intenso,fuerte,hiphop,rap,dramatico" to "hip-hop, trap o ritmo intenso"
            n.startsWith("pop") -> "pop,coqueta,alegre,urbano" to "pop, reggaetón suave o comercial"
            n.startsWith("relax") -> "chill,balada,suave,romantico,lento" to "balada, chill, lofi o canción lenta"
            n.startsWith("synthdark") -> "synth,oscuro,cyberpunk,nocturno,electronica" to "synthwave, darkwave o noche"
            else -> "general,versatil,ritmo" to "cualquier género musical"
        }
    }

    private fun seedAnimationCatalogIfNeeded() {
        AvatarGifData.init(appContext)
        val db = writableDatabase
        for (clip in AvatarGifData.clips) {
            val (tags, hint) = defaultTagsForClip(clip.name, clip.category)
            val cv = ContentValues().apply {
                put("clip_name", clip.name)
                put("anim_type", clip.category)
                put("emotion_tags", tags)
                put("situation_hint", hint)
                put("enabled", 1)
            }
            db.insertWithOnConflict("animation_catalog", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
        }
    }

    fun listAnimationCatalog(typeFilter: String? = null): List<AnimCatalogEntry> {
        ensureAnimationTables()
        val out = mutableListOf<AnimCatalogEntry>()
        runCatching {
            val sql = if (typeFilter.isNullOrBlank()) {
                "SELECT clip_name, anim_type, emotion_tags, situation_hint, enabled FROM animation_catalog ORDER BY anim_type ASC, clip_name ASC"
            } else {
                "SELECT clip_name, anim_type, emotion_tags, situation_hint, enabled FROM animation_catalog WHERE anim_type=? ORDER BY clip_name ASC"
            }
            val args = if (typeFilter.isNullOrBlank()) null else arrayOf(typeFilter)
            readableDatabase.rawQuery(sql, args).use { c ->
                while (c.moveToNext()) {
                    out.add(AnimCatalogEntry(c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getInt(4) != 0))
                }
            }
        }
        return out
    }

    fun updateAnimationCatalog(clipName: String, emotionTags: String, situationHint: String, enabled: Boolean) {
        ensureAnimationTables()
        runCatching {
            val cv = ContentValues().apply {
                put("emotion_tags", emotionTags.trim())
                put("situation_hint", situationHint.trim())
                put("enabled", if (enabled) 1 else 0)
            }
            writableDatabase.update("animation_catalog", cv, "clip_name=?", arrayOf(clipName))
        }
    }

    fun saveAnimationSituation(
        situationKey: String,
        animType: String,
        clipNamesCsv: String,
        zoomMode: String = "AUTO",
        source: String = "GEMINI"
    ) {
        val cleanKey = situationKey.trim()
        val cleanClips = clipNamesCsv.split(",").map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }.joinToString(",")
        if (cleanKey.isEmpty() || cleanClips.isEmpty()) return
        ensureAnimationTables()
        runCatching {
            val cv = ContentValues().apply {
                put("situation_key", cleanKey)
                put("anim_type", animType.trim().lowercase(Locale.ROOT))
                put("clip_names_csv", cleanClips)
                put("zoom_mode", zoomMode.trim().uppercase(Locale.ROOT).ifEmpty { "AUTO" })
                put("source", source)
                put("updated_ts", System.currentTimeMillis())
            }
            writableDatabase.insertWithOnConflict("animation_situations", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    fun getAnimationSituation(situationKey: String): AnimSituationEntry? {
        ensureAnimationTables()
        return runCatching {
            readableDatabase.rawQuery(
                "SELECT id, situation_key, anim_type, clip_names_csv, zoom_mode, source FROM animation_situations WHERE LOWER(situation_key)=LOWER(?) LIMIT 1",
                arrayOf(situationKey.trim())
            ).use { c ->
                if (c.moveToFirst()) {
                    AnimSituationEntry(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4), c.getString(5))
                } else null
            }
        }.getOrNull()
    }

    fun listAnimationSituations(limit: Int = 80): List<AnimSituationEntry> {
        ensureAnimationTables()
        val out = mutableListOf<AnimSituationEntry>()
        runCatching {
            readableDatabase.rawQuery(
                "SELECT id, situation_key, anim_type, clip_names_csv, zoom_mode, source FROM animation_situations ORDER BY updated_ts DESC LIMIT ?",
                arrayOf(limit.toString())
            ).use { c ->
                while (c.moveToNext()) {
                    out.add(AnimSituationEntry(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4), c.getString(5)))
                }
            }
        }
        return out
    }

    // --- Caja Negra / Diario de Viajes (trip_logs) y Recuerdos GPS (geo_memories) ---

    fun ensureTripAndGeoTables() {
        runCatching {
            writableDatabase.execSQL(
                """
                CREATE TABLE IF NOT EXISTS trip_logs (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    start_ts INTEGER NOT NULL,
                    end_ts INTEGER NOT NULL,
                    max_speed INTEGER NOT NULL,
                    max_coolant INTEGER NOT NULL,
                    max_rpm INTEGER NOT NULL,
                    zones_csv TEXT NOT NULL,
                    tracks_csv TEXT NOT NULL,
                    summary TEXT NOT NULL DEFAULT ''
                )
                """.trimIndent()
            )
            writableDatabase.execSQL(
                """
                CREATE TABLE IF NOT EXISTS geo_memories (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    lat REAL NOT NULL,
                    lon REAL NOT NULL,
                    radius_m INTEGER NOT NULL DEFAULT 180,
                    place_label TEXT NOT NULL,
                    memory_text TEXT NOT NULL,
                    song_title TEXT NOT NULL DEFAULT '',
                    last_triggered_ms INTEGER NOT NULL DEFAULT 0
                )
                """.trimIndent()
            )
        }
    }

    fun saveTripLog(
        startTs: Long,
        endTs: Long,
        maxSpeed: Int,
        maxCoolant: Int,
        maxRpm: Int,
        zonesCsv: String,
        tracksCsv: String,
        summary: String = ""
    ) {
        ensureTripAndGeoTables()
        runCatching {
            val cv = ContentValues().apply {
                put("start_ts", startTs)
                put("end_ts", endTs)
                put("max_speed", maxSpeed)
                put("max_coolant", maxCoolant)
                put("max_rpm", maxRpm)
                put("zones_csv", zonesCsv)
                put("tracks_csv", tracksCsv)
                put("summary", summary)
            }
            writableDatabase.insert("trip_logs", null, cv)
        }
    }

    fun listTripLogs(limit: Int = 15): List<TripLogEntry> {
        ensureTripAndGeoTables()
        val out = mutableListOf<TripLogEntry>()
        runCatching {
            readableDatabase.rawQuery(
                "SELECT id, start_ts, end_ts, max_speed, max_coolant, max_rpm, zones_csv, tracks_csv, summary FROM trip_logs ORDER BY id DESC LIMIT ?",
                arrayOf(limit.toString())
            ).use { c ->
                while (c.moveToNext()) {
                    out.add(TripLogEntry(c.getLong(0), c.getLong(1), c.getLong(2), c.getInt(3), c.getInt(4), c.getInt(5), c.getString(6), c.getString(7), c.getString(8)))
                }
            }
        }
        return out
    }

    fun saveGeoMemory(lat: Double, lon: Double, placeLabel: String, memoryText: String, songTitle: String = "", radiusM: Int = 180) {
        if (memoryText.isBlank()) return
        ensureTripAndGeoTables()
        runCatching {
            val cv = ContentValues().apply {
                put("lat", lat)
                put("lon", lon)
                put("radius_m", radiusM.coerceIn(60, 1000))
                put("place_label", placeLabel.trim().ifEmpty { "Punto guardado" })
                put("memory_text", memoryText.trim())
                put("song_title", songTitle.trim())
                put("last_triggered_ms", 0L)
            }
            writableDatabase.insert("geo_memories", null, cv)
        }
    }

    fun listGeoMemories(): List<GeoMemoryEntry> {
        ensureTripAndGeoTables()
        val out = mutableListOf<GeoMemoryEntry>()
        runCatching {
            readableDatabase.rawQuery(
                "SELECT id, lat, lon, radius_m, place_label, memory_text, song_title, last_triggered_ms FROM geo_memories ORDER BY id DESC",
                null
            ).use { c ->
                while (c.moveToNext()) {
                    out.add(GeoMemoryEntry(c.getLong(0), c.getDouble(1), c.getDouble(2), c.getInt(3), c.getString(4), c.getString(5), c.getString(6), c.getLong(7)))
                }
            }
        }
        return out
    }

    fun deleteGeoMemory(id: Long) {
        ensureTripAndGeoTables()
        runCatching { writableDatabase.delete("geo_memories", "id=?", arrayOf(id.toString())) }
    }

    fun findTriggeredGeoMemory(lat: Double, lon: Double, cooldownMs: Long = 45 * 60_000L): GeoMemoryEntry? {
        val now = System.currentTimeMillis()
        for (g in listGeoMemories()) {
            if (now - g.lastTriggeredMs < cooldownMs) continue
            val results = FloatArray(1)
            android.location.Location.distanceBetween(lat, lon, g.lat, g.lon, results)
            if (results[0] <= g.radiusM) {
                runCatching {
                    val cv = ContentValues().apply { put("last_triggered_ms", now) }
                    writableDatabase.update("geo_memories", cv, "id=?", arrayOf(g.id.toString()))
                }
                return g
            }
        }
        return null
    }

    fun deleteVoiceLog(id: Long) {
        runCatching { writableDatabase.delete("voice_logs", "id=?", arrayOf(id.toString())) }
    }

    fun updateVoiceRuleReplyById(
        id: Long,
        newReply: String,
        changedBy: String = "GEMINI",
        changeNote: String = "Actualizado vía comando IA"
    ): Boolean = runCatching {
        val db = writableDatabase
        ensureVoiceRulesAuditColumns(db)
        val cv = ContentValues().apply {
            put("reply_text", newReply.trim())
            put("changed_by", changedBy)
            put("change_note", changeNote.trim())
        }
        db.update("voice_rules", cv, "id=?", arrayOf(id.toString())) > 0
    }.getOrDefault(false)

    fun countTable(table: String): Int = runCatching {
        readableDatabase.rawQuery("SELECT COUNT(*) FROM $table", null).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }
    }.getOrDefault(0)

    fun fftCacheTrackCount(): Int = runCatching {
        readableDatabase.rawQuery("SELECT COUNT(DISTINCT track_id) FROM fft_cache", null).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }
    }.getOrDefault(0)

    // --- Respaldo completo del archivo SQLite (.db) ---

    fun exportFullSqliteBackup(context: Context): File {
        runCatching {
            writableDatabase.rawQuery("PRAGMA wal_checkpoint(FULL)", null).use { it.moveToFirst() }
        }
        val dbFile = context.getDatabasePath("lilyxm7_voice.db")
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val name = "lilyxm7_backup_$stamp.db"
        val pubDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val target = runCatching {
            if (pubDir != null && (pubDir.exists() || pubDir.mkdirs())) {
                val out = File(pubDir, name)
                dbFile.copyTo(out, overwrite = true)
                out
            } else null
        }.getOrNull()
        if (target != null) return target

        val fallback = File(context.getExternalFilesDir(null) ?: context.filesDir, name)
        dbFile.copyTo(fallback, overwrite = true)
        return fallback
    }

    // --- Caché SQLite de Formas / Fractales ASCII ---

    private fun ensureAsciiShapesTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS ascii_shapes (
                shape_key TEXT PRIMARY KEY,
                title TEXT NOT NULL,
                grid_text TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    fun getAsciiShape(key: String): AsciiShapeEntry? {
        val db = writableDatabase
        ensureAsciiShapesTable(db)
        return db.rawQuery(
            "SELECT shape_key, title, grid_text, created_at FROM ascii_shapes WHERE shape_key = ?",
            arrayOf(key)
        ).use { c ->
            if (c.moveToFirst()) {
                AsciiShapeEntry(
                    shapeKey = c.getString(0),
                    title = c.getString(1),
                    gridText = c.getString(2),
                    createdAtMs = c.getLong(3)
                )
            } else null
        }
    }

    fun saveAsciiShape(key: String, title: String, gridText: String) {
        val db = writableDatabase
        ensureAsciiShapesTable(db)
        val cv = ContentValues().apply {
            put("shape_key", key)
            put("title", title)
            put("grid_text", gridText)
            put("created_at", System.currentTimeMillis())
        }
        db.insertWithOnConflict("ascii_shapes", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun listAsciiShapes(): List<AsciiShapeEntry> {
        val db = writableDatabase
        ensureAsciiShapesTable(db)
        val out = mutableListOf<AsciiShapeEntry>()
        db.rawQuery("SELECT shape_key, title, grid_text, created_at FROM ascii_shapes ORDER BY created_at DESC", null).use { c ->
            while (c.moveToNext()) {
                out.add(AsciiShapeEntry(c.getString(0), c.getString(1), c.getString(2), c.getLong(3)))
            }
        }
        return out
    }

    // --- Registro SQLite de Sondas OBD2 en Tiempo Real (Bridge Gemini) ---

    private fun ensureObdProbesTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS obd_probes (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                pid_cmd TEXT NOT NULL UNIQUE,
                description TEXT NOT NULL,
                last_raw_reply TEXT NOT NULL,
                worked INTEGER NOT NULL DEFAULT 0,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    fun saveObdProbe(pidCmd: String, description: String, rawReply: String, worked: Boolean) {
        val cleanCmd = pidCmd.trim().uppercase(Locale.ROOT)
        if (cleanCmd.isEmpty()) return
        val db = writableDatabase
        ensureObdProbesTable(db)
        val cv = ContentValues().apply {
            put("pid_cmd", cleanCmd)
            put("description", description.trim().ifEmpty { cleanCmd })
            put("last_raw_reply", rawReply.trim().take(240))
            put("worked", if (worked) 1 else 0)
            put("updated_at", System.currentTimeMillis())
        }
        db.insertWithOnConflict("obd_probes", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun listObdProbes(onlyWorked: Boolean = false): List<ObdProbeEntry> {
        val db = writableDatabase
        ensureObdProbesTable(db)
        val sql = if (onlyWorked) {
            "SELECT id, pid_cmd, description, last_raw_reply, worked, updated_at FROM obd_probes WHERE worked = 1 ORDER BY updated_at DESC"
        } else {
            "SELECT id, pid_cmd, description, last_raw_reply, worked, updated_at FROM obd_probes ORDER BY worked DESC, updated_at DESC"
        }
        val out = mutableListOf<ObdProbeEntry>()
        db.rawQuery(sql, null).use { c ->
            while (c.moveToNext()) {
                out.add(
                    ObdProbeEntry(
                        id = c.getLong(0),
                        pidCmd = c.getString(1),
                        description = c.getString(2),
                        lastRawReply = c.getString(3),
                        worked = c.getInt(4) == 1,
                        updatedAtMs = c.getLong(5)
                    )
                )
            }
        }
        return out
    }

    fun deleteObdProbe(id: Long) {
        val db = writableDatabase
        ensureObdProbesTable(db)
        db.delete("obd_probes", "id = ?", arrayOf(id.toString()))
    }

    // --- Visor Genérico Paginado de TODAS las Tablas y Columnas ---

    fun listAllUserTableNames(): List<String> = runCatching {
        val db = readableDatabase
        val out = mutableListOf<String>()
        db.rawQuery(
            "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' AND name != 'android_metadata' ORDER BY name",
            null
        ).use { c ->
            while (c.moveToNext()) out.add(c.getString(0))
        }
        out
    }.getOrDefault(emptyList())

    fun queryTablePage(tableName: String, search: String, page: Int, pageSize: Int = 12): TablePageResult {
        val safeTable = tableName.replace(Regex("[^a-zA-Z0-9_]"), "")
        if (safeTable.isEmpty()) return TablePageResult(emptyList(), emptyList(), 0)
        return runCatching {
            val db = readableDatabase
            val cols = mutableListOf<String>()
            db.rawQuery("PRAGMA table_info(\"$safeTable\")", null).use { c ->
                while (c.moveToNext()) cols.add(c.getString(1))
            }
            if (cols.isEmpty()) return@runCatching TablePageResult(emptyList(), emptyList(), 0)

            val cleanSearch = search.trim()
            val whereClause: String
            val args: Array<String>?
            if (cleanSearch.isNotEmpty()) {
                val like = "%$cleanSearch%"
                whereClause = "WHERE " + cols.joinToString(" OR ") { "CAST(\"$it\" AS TEXT) LIKE ?" }
                args = Array(cols.size) { like }
            } else {
                whereClause = ""
                args = null
            }

            val total = db.rawQuery("SELECT COUNT(*) FROM \"$safeTable\" $whereClause", args).use { c ->
                if (c.moveToFirst()) c.getInt(0) else 0
            }
            val safePage = page.coerceAtLeast(0)
            val offset = safePage * pageSize
            val selectCols = listOf("rowid") + cols
            val sql = "SELECT ${selectCols.joinToString(", ") { if (it == "rowid") "rowid" else "\"$it\"" }} " +
                "FROM \"$safeTable\" $whereClause ORDER BY rowid DESC LIMIT $pageSize OFFSET $offset"
            val rows = mutableListOf<List<String>>()
            db.rawQuery(sql, args).use { c ->
                while (c.moveToNext()) {
                    val row = ArrayList<String>(selectCols.size)
                    for (i in selectCols.indices) {
                        row.add(c.getString(i) ?: "NULL")
                    }
                    rows.add(row)
                }
            }
            TablePageResult(selectCols, rows, total)
        }.getOrElse { TablePageResult(emptyList(), emptyList(), 0) }
    }

    fun updateGenericCell(
        tableName: String,
        rowId: String,
        colName: String,
        newVal: String,
        auditBy: String = "USER",
        auditNote: String = "Editado en Visor"
    ): Boolean {
        val safeTable = tableName.replace(Regex("[^a-zA-Z0-9_]"), "")
        val safeCol = colName.replace(Regex("[^a-zA-Z0-9_]"), "")
        if (safeTable.isEmpty() || safeCol.isEmpty() || safeCol == "rowid" || safeCol == "id") return false
        return runCatching {
            val db = writableDatabase
            val cv = ContentValues().apply { put(safeCol, newVal) }
            if (safeTable == "voice_rules" && safeCol != "changed_by" && safeCol != "change_note") {
                ensureVoiceRulesAuditColumns(db)
                cv.put("changed_by", auditBy)
                cv.put("change_note", auditNote)
            }
            db.update(safeTable, cv, "rowid = ?", arrayOf(rowId)) > 0
        }.getOrDefault(false)
    }

    fun deleteGenericRow(tableName: String, rowId: String): Boolean {
        val safeTable = tableName.replace(Regex("[^a-zA-Z0-9_]"), "")
        if (safeTable.isEmpty()) return false
        return runCatching {
            writableDatabase.delete(safeTable, "rowid = ?", arrayOf(rowId)) > 0
        }.getOrDefault(false)
    }

    // --- Registro SQLite de Consumo Real de Tokens Gemini (usageMetadata) ---

    private fun ensureTokenUsageTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS gemini_token_usage (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                ts INTEGER NOT NULL,
                model TEXT NOT NULL,
                prompt_tokens INTEGER NOT NULL,
                output_tokens INTEGER NOT NULL,
                total_tokens INTEGER NOT NULL,
                prompt_preview TEXT NOT NULL
            )
            """.trimIndent()
        )
    }

    fun logGeminiTokenUsage(
        model: String,
        promptTokens: Int,
        outputTokens: Int,
        totalTokens: Int,
        promptPreview: String
    ) {
        val db = writableDatabase
        ensureTokenUsageTable(db)
        val cv = ContentValues().apply {
            put("ts", System.currentTimeMillis())
            put("model", model.trim())
            put("prompt_tokens", promptTokens.coerceAtLeast(0))
            put("output_tokens", outputTokens.coerceAtLeast(0))
            put("total_tokens", totalTokens.coerceAtLeast(0))
            put("prompt_preview", promptPreview.replace("\n", " ").trim().take(90))
        }
        db.insert("gemini_token_usage", null, cv)
    }

    data class GeminiUsageReport(
        val callsAll: Int,
        val inAll: Long,
        val outAll: Long,
        val totalAll: Long,
        val costUsdAll: Double,
        val costMxnAll: Double,
        val callsToday: Int,
        val totalToday: Long,
        val costMxnToday: Double
    )

    private fun estimateModelUsd(model: String, promptTokens: Long, outputTokens: Long): Double {
        val m = model.lowercase(Locale.ROOT)
        val (inPer1M, outPer1M) = when {
            m.contains("flash-lite") || m.contains("lite") -> 0.10 to 0.40
            m.contains("pro") -> 1.25 to 10.00
            m.contains("flash") -> 0.30 to 2.50
            else -> 0.15 to 0.60
        }
        return (promptTokens / 1_000_000.0) * inPer1M + (outputTokens / 1_000_000.0) * outPer1M
    }

    fun getGeminiUsageReport(mxnPerUsd: Double = 20.0): GeminiUsageReport = runCatching {
        val db = writableDatabase
        ensureTokenUsageTable(db)
        val cal = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        val todayStart = cal.timeInMillis

        var callsAll = 0
        var inAll = 0L
        var outAll = 0L
        var totalAll = 0L
        var usdAll = 0.0
        db.rawQuery(
            "SELECT model, COUNT(*), COALESCE(SUM(prompt_tokens),0), COALESCE(SUM(output_tokens),0), COALESCE(SUM(total_tokens),0) FROM gemini_token_usage GROUP BY model",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val model = c.getString(0).orEmpty()
                val cnt = c.getInt(1)
                val p = c.getLong(2)
                val o = c.getLong(3)
                val t = c.getLong(4)
                callsAll += cnt
                inAll += p
                outAll += o
                totalAll += t
                usdAll += estimateModelUsd(model, p, o)
            }
        }

        var callsToday = 0
        var totalToday = 0L
        var usdToday = 0.0
        db.rawQuery(
            "SELECT model, COUNT(*), COALESCE(SUM(prompt_tokens),0), COALESCE(SUM(output_tokens),0), COALESCE(SUM(total_tokens),0) FROM gemini_token_usage WHERE ts >= ? GROUP BY model",
            arrayOf(todayStart.toString())
        ).use { c ->
            while (c.moveToNext()) {
                val model = c.getString(0).orEmpty()
                val cnt = c.getInt(1)
                val p = c.getLong(2)
                val o = c.getLong(3)
                val t = c.getLong(4)
                callsToday += cnt
                totalToday += t
                usdToday += estimateModelUsd(model, p, o)
            }
        }

        GeminiUsageReport(
            callsAll = callsAll,
            inAll = inAll,
            outAll = outAll,
            totalAll = totalAll,
            costUsdAll = usdAll,
            costMxnAll = usdAll * mxnPerUsd,
            callsToday = callsToday,
            totalToday = totalToday,
            costMxnToday = usdToday * mxnPerUsd
        )
    }.getOrElse {
        GeminiUsageReport(0, 0L, 0L, 0L, 0.0, 0.0, 0, 0L, 0.0)
    }

    fun getGeminiTokenSummary(): String = runCatching {
        val db = writableDatabase
        ensureTokenUsageTable(db)
        db.rawQuery(
            "SELECT COUNT(*), COALESCE(SUM(prompt_tokens),0), COALESCE(SUM(output_tokens),0), COALESCE(SUM(total_tokens),0) FROM gemini_token_usage",
            null
        ).use { c ->
            if (c.moveToFirst()) {
                "calls:${c.getInt(0)}, in:${c.getInt(1)}, out:${c.getInt(2)}, total:${c.getInt(3)}"
            } else "calls:0, total:0"
        }
    }.getOrDefault("calls:0, total:0")
}
