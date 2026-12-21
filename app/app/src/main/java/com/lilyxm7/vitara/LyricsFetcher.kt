package com.lilyxm7.vitara

import android.content.Context
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.concurrent.thread
import kotlin.math.abs

/**
 * Obtiene y sincroniza letras (LRC con timestamps):
 * 1) Primero revisa SQLite `track_lyrics` (0 red / 0 tokens).
 * 2) Luego consulta LRCLIB (API pública gratuita con timestamps LRC reales, filtrando por duración).
 * 3) Como fallback, pide a Gemini líneas con timestamps [mm:ss] y las guarda en SQLite.
 */
object LyricsFetcher {

    private val lrcRegex = Regex("\\[(\\d{1,2}):(\\d{2})(?:\\.(\\d{1,3}))?](.*)")

    fun parseLrc(lrcText: String): List<Pair<Int, String>> {
        if (lrcText.isBlank()) return emptyList()
        val out = mutableListOf<Pair<Int, String>>()
        for (rawLine in lrcText.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            val m = lrcRegex.find(line) ?: continue
            val min = m.groupValues[1].toIntOrNull() ?: 0
            val sec = m.groupValues[2].toIntOrNull() ?: 0
            val msPart = m.groupValues[3]
            val fracMs = when (msPart.length) {
                1 -> (msPart.toIntOrNull() ?: 0) * 100
                2 -> (msPart.toIntOrNull() ?: 0) * 10
                3 -> msPart.toIntOrNull() ?: 0
                else -> 0
            }
            val lyric = m.groupValues[4].trim()
            if (lyric.isNotEmpty() && !lyric.startsWith("[")) {
                out.add(((min * 60 + sec) * 1000 + fracMs) to lyric)
            }
        }
        return out.sortedBy { it.first }
    }

    fun isInstrumentalMarker(text: String): Boolean {
        val t = text.trim().lowercase(java.util.Locale.ROOT)
        return t.isEmpty() || t == "♪" || t == "♫" || t == "..." || t.contains("instrumental")
    }

    fun activeLineAt(lines: List<Pair<Int, String>>, posMs: Int): Pair<String, String> {
        if (lines.isEmpty() || posMs < 0) return "" to ""
        var curIdx = -1
        for (i in lines.indices) {
            if (lines[i].first <= posMs) curIdx = i else break
        }
        if (curIdx < 0) return "" to lines.first().second.takeUnless { isInstrumentalMarker(it) }.orEmpty()
        val rawCur = lines[curIdx].second
        if (isInstrumentalMarker(rawCur)) return "" to ""
        val nxt = lines.getOrNull(curIdx + 1)?.second?.takeUnless { isInstrumentalMarker(it) }.orEmpty()
        return rawCur to nxt
    }

    private fun spacePlainLyricsAsLrc(plain: String, durMs: Int): String {
        val lines = plain.lines().map { it.trim() }.filter { it.isNotEmpty() }.take(80)
        if (lines.isEmpty()) return ""
        val safeDur = durMs.coerceAtLeast(30_000)
        val introMs = 6_000
        val outroMs = (safeDur - 6_000).coerceAtLeast(introMs + 5_000)
        val step = (outroMs - introMs) / lines.size.coerceAtLeast(1)
        return buildString {
            append("[00:00.00]♪\n")
            lines.forEachIndexed { i, ln ->
                val ms = (introMs + i * step).coerceAtLeast(0)
                val totSec = ms / 1000
                append(String.format("[%02d:%02d.00]%s\n", totSec / 60, totSec % 60, ln))
            }
            val endSec = outroMs / 1000
            append(String.format("[%02d:%02d.00]♪", endSec / 60, endSec % 60))
        }.trim()
    }

    private fun normalizeSyncedLrc(raw: String): String {
        val cleaned = raw
            .replace(Regex("```[a-zA-Z]*"), "")
            .replace("```", "")
            .trim()
        val parsed = parseLrc(cleaned)
        if (parsed.isEmpty()) return cleaned
        val out = mutableListOf<Pair<Int, String>>()
        // Si la primera voz entra después de 2.5s y no hay marcador inicial, añadir intro instrumental
        if (parsed.first().first >= 2_500 && !isInstrumentalMarker(parsed.first().second)) {
            out.add(0 to "♪")
        }
        out.addAll(parsed)
        return out.joinToString("\n") { (ms, txt) ->
            val totSec = ms / 1000
            val cs = (ms % 1000) / 10
            String.format(java.util.Locale.US, "[%02d:%02d.%02d]%s", totSec / 60, totSec % 60, cs, txt)
        }
    }

    private fun cleanTrackQuery(rawTitle: String): String {
        return rawTitle
            .replace(Regex("\\.(mp3|m4a|flac|wav|ogg)$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("^\\d{1,3}\\s*[.\\-_]+\\s*"), "")
            .replace(Regex("\\([^)]*\\)|\\[[^\\]]*\\]"), " ")
            .replace("_", " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private data class LrclibMatch(val syncedLrc: String?, val plainLyrics: String?)

    private fun queryLrclib(urlStr: String, targetSec: Int): LrclibMatch {
        var bestSynced: String? = null
        var bestSyncedDiff = Int.MAX_VALUE
        var fallbackPlain: String? = null

        runCatching {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6000
                readTimeout = 6000
                setRequestProperty("User-Agent", "LilyXM7-Vitara/3.0")
            }
            if (conn.responseCode in 200..299) {
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val arr = JSONArray(body)
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val synced = o.optString("syncedLyrics", "").trim()
                    val itemDur = o.optInt("duration", 0)
                    if (synced.isNotEmpty()) {
                        val diff = if (targetSec > 0 && itemDur > 0) abs(itemDur - targetSec) else 0
                        if (diff < bestSyncedDiff) {
                            bestSyncedDiff = diff
                            bestSynced = synced
                        }
                    } else if (fallbackPlain == null) {
                        val plain = o.optString("plainLyrics", "").trim()
                        if (plain.isNotEmpty()) {
                            fallbackPlain = plain
                        }
                    }
                }
            }
            conn.disconnect()
        }
        return LrclibMatch(bestSynced, fallbackPlain)
    }

    fun fetchOrLoadLyrics(
        context: Context,
        db: VoiceHistoryDb,
        trackId: String,
        title: String,
        durMs: Int,
        forceResync: Boolean = false,
        userHint: String = "",
        onLoaded: (rawLrc: String, parsed: List<Pair<Int, String>>, source: String) -> Unit
    ) {
        if (trackId.isBlank() || title.isBlank() || title.contains("Sin pista", true)) return
        thread(name = "LyricsFetch") {
            val cleanHint = userHint.trim()
            val existingCached = db.getTrackLyrics(trackId)
            if (!forceResync && cleanHint.isEmpty() && !existingCached.isNullOrBlank()) {
                val parsed = parseLrc(existingCached)
                if (parsed.isNotEmpty()) {
                    onLoaded(existingCached, parsed, "CACHE")
                    return@thread
                }
            }

            val cleanTitle = cleanTrackQuery(title)
            val targetSec = if (durMs > 10_000) durMs / 1000 else 0
            var syncedFound: String? = null
            var plainFound: String? = null
            val src = "LRCLIB"

            // Si el usuario dio un prompt/pista manual, ir directo a Gemini sin usar LRCLIB
            if (cleanHint.isEmpty()) {
                if (cleanTitle.contains(" - ")) {
                    val artist = cleanTitle.substringBefore(" - ").trim()
                    val song = cleanTitle.substringAfter(" - ").trim()
                    if (artist.isNotEmpty() && song.isNotEmpty()) {
                        val u = "https://lrclib.net/api/search?artist_name=${URLEncoder.encode(artist, "UTF-8")}&track_name=${URLEncoder.encode(song, "UTF-8")}"
                        val m = queryLrclib(u, targetSec)
                        syncedFound = m.syncedLrc
                        plainFound = m.plainLyrics
                    }
                }
                if (syncedFound.isNullOrBlank()) {
                    val q = URLEncoder.encode(cleanTitle.replace(" - ", " "), "UTF-8")
                    val m = queryLrclib("https://lrclib.net/api/search?q=$q", targetSec)
                    syncedFound = m.syncedLrc
                    if (plainFound.isNullOrBlank()) plainFound = m.plainLyrics
                }

                if (!syncedFound.isNullOrBlank() && !forceResync) {
                    val norm = normalizeSyncedLrc(syncedFound)
                    val parsed = parseLrc(norm)
                    if (parsed.isNotEmpty()) {
                        db.saveTrackLyrics(trackId, title, norm, src)
                        onLoaded(norm, parsed, src)
                        return@thread
                    }
                }
            }

            // Fallback o re-sincronización con Gemini (considerando intros, puentes y solos instrumentales)
            val prefs = context.getSharedPreferences("lilyxm7", Context.MODE_PRIVATE)
            val key = prefs.getString("gemini_api_key", "")?.trim().orEmpty()
            val model = prefs.getString("gemini_model", GeminiClient.DEFAULT_MODEL)?.trim().orEmpty()
                .ifEmpty { GeminiClient.DEFAULT_MODEL }
            if (key.isEmpty()) {
                val fallbackRaw = syncedFound ?: plainFound?.let { spacePlainLyricsAsLrc(it, durMs) }
                if (!fallbackRaw.isNullOrBlank()) {
                    val norm = normalizeSyncedLrc(fallbackRaw)
                    val parsed = parseLrc(norm)
                    if (parsed.isNotEmpty()) {
                        db.saveTrackLyrics(trackId, title, norm, src)
                        onLoaded(norm, parsed, src)
                    }
                }
                return@thread
            }

            val totalSec = (durMs.coerceAtLeast(180_000) / 1000)
            val mins = totalSec / 60
            val secs = totalSec % 60
            val extra = if (forceResync) "La sincronización anterior estaba desfasada o no respetaba los tiempos musicales; re-hazla con tiempos reales. " else ""

            // Si tenemos letra plana (de LRCLIB o de caché previa sin ♪) y NO hubo prompt manual de corrección, dársela a Gemini
            val basePlain = if (cleanHint.isEmpty()) {
                plainFound?.takeIf { it.isNotBlank() }
                    ?: existingCached?.let { prev ->
                        parseLrc(prev).filter { !isInstrumentalMarker(it.second) }
                            .joinToString("\n") { it.second }
                            .takeIf { it.isNotBlank() }
                    }
            } else {
                null
            }

            val baseLyricBlock = if (!basePlain.isNullOrBlank()) {
                "\nUsa EXACTAMENTE esta letra (no inventes ni resumas líneas):\n${basePlain.lines().take(65).joinToString("\n")}\n"
            } else {
                ""
            }
            val userHintBlock = if (cleanHint.isNotEmpty()) {
                "\nINSTRUCCIÓN DEL USUARIO (PRIORIDAD MÁXIMA — corrige canción/versión/letra según esto):\n$cleanHint\n"
            } else {
                ""
            }

            val prompt = "${extra}Sincroniza la canción \"$cleanTitle\" (duración total $mins:${String.format("%02d", secs)}) en formato LRC estricto con timestamps [mm:ss.00].\n" +
                userHintBlock +
                "REGLAS IMPORTANTES DE TIEMPOS MUSICALES:\n" +
                "1) Considera la estructura musical real (intro, versos, coros, puentes, solos instrumentales y outro).\n" +
                "2) Si hay intro instrumental antes de que empiece a cantar, inicia con [00:00.00]♪ y pon la primera línea de voz en el segundo exacto en que entra el cantante.\n" +
                "3) Cuando termine una estrofa o coro y venga un puente musical, solo de guitarra/sinte o silencio > 4 segundos, inserta [mm:ss.00]♪ justo al terminar de cantar para ocultar el subtítulo mientras suena solo la música.\n" +
                "4) Si hay outro instrumental antes del final ($mins:${String.format("%02d", secs)}), pon [mm:ss.00]♪ donde deja de cantar.\n" +
                "5) Devuelve ÚNICAMENTE líneas LRC válidas [mm:ss.00]texto (sin explicaciones ni bloques markdown)." +
                baseLyricBlock

            GeminiClient.askDetailed(key, prompt, model) { reply, _ ->
                if (!reply.isNullOrBlank()) {
                    val norm = normalizeSyncedLrc(reply)
                    val parsed = parseLrc(norm)
                    if (parsed.isNotEmpty()) {
                        val gSrc = if (forceResync) "GEMINI_RESYNC" else "GEMINI"
                        db.saveTrackLyrics(trackId, title, norm, gSrc)
                        onLoaded(norm, parsed, gSrc)
                    }
                }
            }
        }
    }
}
