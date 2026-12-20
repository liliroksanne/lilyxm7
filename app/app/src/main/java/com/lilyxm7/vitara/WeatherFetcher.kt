package com.lilyxm7.vitara

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Calendar
import kotlin.concurrent.thread

data class AmbientWeather(
    val tempC: Int?,
    val isRain: Boolean,
    val isNight: Boolean
)

/**
 * Obtiene temperatura ambiente, si está lloviendo y si es de noche (Open-Meteo por GPS o wttr.in por IP).
 */
object WeatherFetcher {

    fun fetchAmbientTemp(onResult: (Int?) -> Unit) {
        fetchWeatherContext(null, null) { w -> onResult(w.tempC) }
    }

    fun fetchWeatherContext(lat: Double?, lon: Double?, onResult: (AmbientWeather) -> Unit) {
        thread(name = "WeatherFetcher") {
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            val fallbackNight = hour >= 19 || hour < 6
            if (lat != null && lon != null) {
                val om = runCatching {
                    val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,weather_code,is_day"
                    val conn = URL(url).openConnection() as HttpURLConnection
                    conn.requestMethod = "GET"
                    conn.connectTimeout = 3200
                    conn.readTimeout = 3200
                    val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val cur = JSONObject(body).getJSONObject("current")
                    val temp = cur.optDouble("temperature_2m", Double.NaN)
                    val code = cur.optInt("weather_code", 0)
                    val isDay = cur.optInt("is_day", if (fallbackNight) 0 else 1)
                    AmbientWeather(
                        tempC = if (temp.isNaN()) null else temp.toInt(),
                        isRain = code >= 51,
                        isNight = isDay == 0
                    )
                }.getOrNull()
                if (om != null) {
                    onResult(om)
                    return@thread
                }
            }

            val temp = runCatching {
                val conn = URL("https://wttr.in/?format=%t").openConnection() as HttpURLConnection
                conn.requestMethod = "GET"
                conn.connectTimeout = 2800
                conn.readTimeout = 2800
                conn.setRequestProperty("User-Agent", "curl/8.0")
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }.trim()
                Regex("(-?\\d+)").find(body)?.groupValues?.get(1)?.toIntOrNull()
            }.getOrNull()
            onResult(AmbientWeather(tempC = temp, isRain = false, isNight = fallbackNight))
        }
    }
}
