package com.lilyxm7.vitara

import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/**
 * Obtiene la temperatura ambiente actual aproximada (sin GPS, vía IP) para el saludo de cabina.
 */
object WeatherFetcher {

    fun fetchAmbientTemp(onResult: (Int?) -> Unit) {
        thread(name = "WeatherFetcher") {
            val temp = runCatching {
                val conn = URL("https://wttr.in/?format=%t").openConnection() as HttpURLConnection
                conn.requestMethod = "GET"
                conn.connectTimeout = 2800
                conn.readTimeout = 2800
                conn.setRequestProperty("User-Agent", "curl/8.0")
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }.trim()
                Regex("(-?\\d+)").find(body)?.groupValues?.get(1)?.toIntOrNull()
            }.getOrNull()
            onResult(temp)
        }
    }
}
