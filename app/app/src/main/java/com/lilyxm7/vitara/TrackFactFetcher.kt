package com.lilyxm7.vitara

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.concurrent.thread

/**
 * Busca en la web un dato curioso de la canción/artista actual,
 * tomando preferentemente el 2.º resultado/párrafo para variar la información.
 */
object TrackFactFetcher {

    fun fetchFact(rawTitle: String, onResult: (String) -> Unit) {
        val cleanTitle = rawTitle
            .replace(Regex("\\([^)]*\\)|\\[[^]]*\\]"), "")
            .replace(Regex("\\.(mp3|wav|m4a|flac)$", RegexOption.IGNORE_CASE), "")
            .replace("_", " ")
            .trim()

        if (cleanTitle.isBlank() || cleanTitle.equals("Sin pista", true) || cleanTitle.contains("Sin pista", true)) {
            onResult("No hay ninguna canción sonando ahorita para buscar su dato.")
            return
        }

        thread(name = "TrackFactFetcher") {
            val cached = LilyScannerService.instance?.voiceDb?.getCachedTrackFact(cleanTitle)
            if (!cached.isNullOrBlank()) {
                onResult(cached)
                return@thread
            }
            try {
                val query = URLEncoder.encode("$cleanTitle canción", "UTF-8")
                val searchUrl =
                    "https://es.wikipedia.org/w/api.php?action=query&list=search&srsearch=$query&format=json&utf8=1&srlimit=5"
                val searchJson = JSONObject(httpGet(searchUrl))
                val results = searchJson.getJSONObject("query").getJSONArray("search")
                if (results.length() == 0) {
                    onResult("No encontré información en la web sobre $cleanTitle.")
                    return@thread
                }

                // Toma al menos el 2.º resultado si existe, en lugar de siempre el 1.º
                val pickIdx = if (results.length() >= 2) 1 else 0
                val pageTitle = results.getJSONObject(pickIdx).getString("title")
                val encodedPage = URLEncoder.encode(pageTitle, "UTF-8")
                val summaryUrl =
                    "https://es.wikipedia.org/w/api.php?action=query&prop=extracts&exintro=1&explaintext=1&titles=$encodedPage&format=json&utf8=1"
                val summaryJson = JSONObject(httpGet(summaryUrl))
                val pages = summaryJson.getJSONObject("query").getJSONObject("pages")
                val firstKey = pages.keys().next()
                val extract = pages.getJSONObject(firstKey).optString("extract", "").trim()

                if (extract.isBlank()) {
                    onResult("Encontré «$pageTitle», pero sin resumen disponible.")
                    return@thread
                }

                // Toma un resumen corto (hasta 2 oraciones)
                val sentences = extract.split(Regex("(?<=[.!?])\\s+")).filter { it.isNotBlank() }
                val summary = sentences.take(2).joinToString(" ").take(280)
                val result = "Dato sobre $pageTitle: $summary"
                LilyScannerService.instance?.voiceDb?.saveTrackFact(cleanTitle, result)
                onResult(result)
            } catch (e: Exception) {
                onResult("No pude consultar la web ahorita (${e.message}).")
            }
        }
    }

    private fun httpGet(urlStr: String): String {
        val conn = URL(urlStr).openConnection() as HttpURLConnection
        conn.requestMethod = "GET"
        conn.connectTimeout = 4500
        conn.readTimeout = 4500
        conn.setRequestProperty("User-Agent", "LilyXM7-Vitara/2.2")
        return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }
}
