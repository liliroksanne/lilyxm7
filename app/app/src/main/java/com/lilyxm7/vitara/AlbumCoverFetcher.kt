package com.lilyxm7.vitara

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.Base64
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.concurrent.thread

/**
 * Busca la carátula del álbum desde el escáner (S25 Ultra), la cachea en disco,
 * aplica un filtro acorde a Dark/Light mode y la codifica en Base64 para enviarla al CarPlay.
 */
object AlbumCoverFetcher {

    private fun cleanQuery(rawTitle: String): String {
        return rawTitle
            .replace(Regex("\\.(mp3|flac|wav|m4a|ogg)$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\([^)]*\\)|\\[[^]]*]"), " ")
            .replace('_', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun fetchCover(context: Context, rawTitle: String, onReady: (Bitmap?) -> Unit) {
        val clean = cleanQuery(rawTitle)
        if (clean.isBlank() || clean.equals("Sin pista", ignoreCase = true)) {
            onReady(null)
            return
        }
        thread(name = "FetchAlbumCover") {
            val dir = File(context.cacheDir, "covers").apply { mkdirs() }
            val cacheFile = File(dir, "cov_${clean.lowercase().hashCode()}.jpg")
            if (cacheFile.isFile && cacheFile.length() > 500L) {
                val cached = BitmapFactory.decodeFile(cacheFile.absolutePath)
                if (cached != null) {
                    onReady(cached)
                    return@thread
                }
            }

            val downloaded = runCatching {
                val q = URLEncoder.encode(clean, "UTF-8")
                val conn = (URL("https://itunes.apple.com/search?term=$q&entity=song&limit=1").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 4500
                    readTimeout = 4500
                    setRequestProperty("User-Agent", "LilyXM7/2.5")
                }
                val jsonStr = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()
                val arr = JSONObject(jsonStr).optJSONArray("results") ?: return@runCatching null
                if (arr.length() == 0) return@runCatching null
                val art100 = arr.getJSONObject(0).optString("artworkUrl100", "")
                if (art100.isBlank()) return@runCatching null
                val artUrl = art100.replace("100x100bb", "300x300bb").replace("100x100", "300x300")

                val imgConn = (URL(artUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 5000
                    readTimeout = 5000
                }
                val bytes = imgConn.inputStream.use { it.readBytes() }
                imgConn.disconnect()
                if (bytes.isEmpty()) return@runCatching null
                runCatching { cacheFile.writeBytes(bytes) }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }.getOrNull()

            onReady(downloaded)
        }
    }

    /**
     * Descarga hasta 7 portadas/fotos distintas del artista y álbum (iTunes + Deezer)
     * para intercalarlas como video musical en el fondo ASCII.
     */
    fun fetchCoverGallery(context: Context, rawTitle: String, onReady: (List<Bitmap>) -> Unit) {
        val clean = cleanQuery(rawTitle)
        if (clean.isBlank() || clean.equals("Sin pista", ignoreCase = true)) {
            onReady(emptyList())
            return
        }
        thread(name = "FetchAlbumGallery") {
            val dir = File(context.cacheDir, "covers").apply { mkdirs() }
            val result = mutableListOf<Bitmap>()
            val seenUrls = mutableSetOf<String>()

            fun downloadOrCache(imgUrl: String): Bitmap? {
                if (imgUrl.isBlank() || !seenUrls.add(imgUrl)) return null
                val cacheFile = File(dir, "cov_${imgUrl.hashCode()}.jpg")
                return if (cacheFile.isFile && cacheFile.length() > 500L) {
                    BitmapFactory.decodeFile(cacheFile.absolutePath)
                } else {
                    runCatching {
                        val imgConn = (URL(imgUrl).openConnection() as HttpURLConnection).apply {
                            connectTimeout = 4000
                            readTimeout = 4000
                        }
                        val bytes = imgConn.inputStream.use { it.readBytes() }
                        imgConn.disconnect()
                        if (bytes.isNotEmpty()) {
                            runCatching { cacheFile.writeBytes(bytes) }
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        } else null
                    }.getOrNull()
                }
            }

            // 1. iTunes Search (canciones/álbumes)
            runCatching {
                val q = URLEncoder.encode(clean, "UTF-8")
                val conn = (URL("https://itunes.apple.com/search?term=$q&entity=song&limit=10").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 4500
                    readTimeout = 4500
                    setRequestProperty("User-Agent", "LilyXM7/2.30")
                }
                val jsonStr = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()
                val arr = JSONObject(jsonStr).optJSONArray("results") ?: return@runCatching
                for (i in 0 until arr.length()) {
                    if (result.size >= 5) break
                    val art100 = arr.getJSONObject(i).optString("artworkUrl100", "")
                    if (art100.isBlank()) continue
                    val artUrl = art100.replace("100x100bb", "300x300bb").replace("100x100", "300x300")
                    downloadOrCache(artUrl)?.let { result.add(it) }
                }
            }

            // 2. Deezer Search (fotos reales del artista + más portadas de álbumes)
            runCatching {
                val artistQuery = clean.substringBefore(" - ").trim().ifBlank { clean }
                val q = URLEncoder.encode(artistQuery, "UTF-8")
                val conn = (URL("https://api.deezer.com/search?q=$q&limit=8").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 4500
                    readTimeout = 4500
                    setRequestProperty("User-Agent", "LilyXM7/2.30")
                }
                val jsonStr = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()
                val data = JSONObject(jsonStr).optJSONArray("data") ?: return@runCatching
                for (i in 0 until data.length()) {
                    if (result.size >= 7) break
                    val item = data.getJSONObject(i)
                    val artistPic = item.optJSONObject("artist")?.optString("picture_medium", "").orEmpty()
                    if (artistPic.isNotBlank()) downloadOrCache(artistPic)?.let { result.add(it) }
                    if (result.size >= 7) break
                    val albumPic = item.optJSONObject("album")?.optString("cover_medium", "").orEmpty()
                    if (albumPic.isNotBlank()) downloadOrCache(albumPic)?.let { result.add(it) }
                }
            }

            onReady(result)
        }
    }

    /**
     * Convierte una carátula en una imagen estilo arte ASCII magenta/cyan sobre fondo oscuro
     * para mostrarla en la notificación MediaStyle.
     */
    fun toAsciiNotificationBitmap(raw: Bitmap, widthPx: Int = 384, heightPx: Int = 240): Bitmap {
        val out = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.parseColor("#0D0A1A"))

        val cols = 44
        val rows = 24
        val small = Bitmap.createScaledBitmap(raw, cols, rows, true)
        val ramp = " .:-=+*#%@"
        val cellW = widthPx / cols.toFloat()
        val cellH = heightPx / rows.toFloat()
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = android.graphics.Typeface.MONOSPACE
            textSize = (cellH * 0.96f)
        }
        val chArr = CharArray(1)
        for (y in 0 until rows) {
            val baseY = y * cellH + cellH * 0.85f
            for (x in 0 until cols) {
                val px = small.getPixel(x, y)
                val r = (px shr 16) and 0xFF
                val g = (px shr 8) and 0xFF
                val b = px and 0xFF
                val gray = (r * 77 + g * 150 + b * 29) shr 8
                val ch = ramp[(gray * (ramp.length - 1)) / 255]
                if (ch != ' ') {
                    chArr[0] = ch
                    // Boost saturation/brightness slightly so ASCII art pops on dark notification card
                    val br = (r + 35).coerceAtMost(255)
                    val bg = (g + 25).coerceAtMost(255)
                    val bb = (b + 45).coerceAtMost(255)
                    p.color = Color.rgb(br, bg, bb)
                    canvas.drawText(chArr, 0, 1, 2f + x * cellW, baseY, p)
                }
            }
        }
        if (small !== raw && !small.isRecycled) small.recycle()
        return out
    }

    /**
     * Genera una versión filtrada de 220x220 lista para usar como fondo en CarPlay
     * según el modo Dark o Light activo.
     */
    fun applyThemeFilter(raw: Bitmap, isDark: Boolean): Bitmap {
        val size = 220
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val scaled = Bitmap.createScaledBitmap(raw, size, size, true)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(scaled, 0f, 0f, paint)
        if (scaled !== raw) scaled.recycle()

        val overlayPaint = Paint().apply {
            color = if (isDark) Color.parseColor("#80080D1A") else Color.parseColor("#8CEEF3FA")
        }
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), overlayPaint)
        return out
    }

    fun encodeBase64(bmp: Bitmap): String {
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 70, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }
}
