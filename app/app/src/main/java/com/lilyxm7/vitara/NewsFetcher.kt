package com.lilyxm7.vitara

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.concurrent.thread

/**
 * Consulta titulares recientes de Google News RSS para cualquier zona o tema.
 */
object NewsFetcher {

    fun fetchNews(zone: String, onResult: (String) -> Unit) {
        val cleanZone = zone.trim()
        if (cleanZone.isBlank()) {
            onResult("Dime de qué zona quieres saber las noticias.")
            return
        }

        thread(name = "NewsFetcher") {
            try {
                val q = URLEncoder.encode(cleanZone, "UTF-8")
                val url = "https://news.google.com/rss/search?q=$q&hl=es-419&gl=MX&ceid=MX:es-419"
                val conn = URL(url).openConnection() as HttpURLConnection
                conn.requestMethod = "GET"
                conn.connectTimeout = 5000
                conn.readTimeout = 5000
                conn.setRequestProperty("User-Agent", "LilyXM7-Vitara/2.3")
                val xml = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }

                val headlines = parseTitles(xml)
                if (headlines.isEmpty()) {
                    onResult("No encontré noticias recientes sobre $cleanZone.")
                } else {
                    val joined = headlines.take(3).joinToString(". ")
                    onResult("Noticias de $cleanZone: $joined.")
                }
            } catch (e: Exception) {
                onResult("No pude consultar las noticias de $cleanZone ahorita.")
            }
        }
    }

    private fun parseTitles(xml: String): List<String> {
        val list = mutableListOf<String>()
        val factory = XmlPullParserFactory.newInstance()
        val parser = factory.newPullParser()
        parser.setInput(StringReader(xml))
        var insideItem = false
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT && list.size < 4) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    if (parser.name == "item") insideItem = true
                    else if (insideItem && parser.name == "title") {
                        val raw = parser.nextText().trim()
                        val clean = raw.substringBeforeLast(" - ").trim()
                        if (clean.isNotBlank()) list.add(clean)
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "item") insideItem = false
                }
            }
            event = parser.next()
        }
        return list
    }
}
