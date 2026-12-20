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

/**
 * Base de datos SQLite local para registrar historial de voz, reglas aprendidas,
 * frases de radio, datos de canciones, reglas de baile, sugerencias de mejora, caché FFT y respaldo completo.
 */
class VoiceHistoryDb(context: Context) : SQLiteOpenHelper(context, "lilyxm7_voice.db", null, 7) {

    override fun onCreate(db: SQLiteDatabase) {
        createTables(db)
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
    }

    private fun seedDefaultDanceRules(db: SQLiteDatabase) {
        val count = runCatching {
            db.rawQuery("SELECT COUNT(*) FROM dance_rules", null).use { c ->
                if (c.moveToFirst()) c.getInt(0) else 0
            }
        }.getOrDefault(0)
        if (count > 0) return

        val defaults = listOf(
            "dance1" to "pop,latin,cumbia,rock,edm,hiphop,chill",
            "dance2" to "pop,latin,cumbia",
            "dance3" to "rock,metal,punk,pop",
            "dance4" to "edm,house,techno,electronica",
            "dance5" to "hiphop,rap,trap,reggaeton,urbano",
            "dance6" to "cumbia,salsa,latin,pop",
            "dance7" to "chill,balada,pop,rock"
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

    fun saveVoiceRule(triggerRaw: String, triggerNorm: String, replyText: String, source: String = "USER"): Int {
        if (triggerNorm.isBlank() || replyText.isBlank()) return 0
        val cleanTrig = triggerNorm.trim()
        return runCatching {
            val cv = ContentValues().apply {
                put("trigger_norm", cleanTrig)
                put("trigger_raw", triggerRaw.trim())
                put("reply_text", replyText.trim())
                put("source", source)
                put("created_ts", System.currentTimeMillis())
            }
            writableDatabase.insertWithOnConflict(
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

    fun updateVoiceRule(id: Long, newTriggerRaw: String, newTriggerNorm: String, newReply: String) {
        if (newTriggerNorm.isBlank() || newReply.isBlank()) return
        runCatching {
            val cv = ContentValues().apply {
                put("trigger_raw", newTriggerRaw.trim())
                put("trigger_norm", newTriggerNorm.trim())
                put("reply_text", newReply.trim())
            }
            writableDatabase.update("voice_rules", cv, "id = ?", arrayOf(id.toString()))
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
        val tokens = g.split(Regex("[\\s/,&_-]+")).filter { it.length >= 2 }
        val matched = rules.filter { r ->
            val rg = r.genres.lowercase(Locale.ROOT)
            tokens.any { tk -> rg.contains(tk) } || rg.contains(g)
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

    fun deleteVoiceLog(id: Long) {
        runCatching { writableDatabase.delete("voice_logs", "id=?", arrayOf(id.toString())) }
    }

    fun updateVoiceRuleReplyById(id: Long, newReply: String): Boolean = runCatching {
        val cv = ContentValues().apply { put("reply_text", newReply.trim()) }
        writableDatabase.update("voice_rules", cv, "id=?", arrayOf(id.toString())) > 0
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
}
