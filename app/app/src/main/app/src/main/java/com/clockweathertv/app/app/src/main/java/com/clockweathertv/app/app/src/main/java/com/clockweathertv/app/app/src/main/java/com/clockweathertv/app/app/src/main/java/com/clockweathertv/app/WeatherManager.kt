
package com.clockweathertv.app

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object WeatherManager {

    data class WeatherResult(
        val temperature: String,
        val source: String
    )

    fun getWeather(city: String): WeatherResult? {
        if (city.isBlank()) return null

        return getOpenMeteo(city) ?: getWttr(city)
    }

    private fun getOpenMeteo(city: String): WeatherResult? {
        return try {
            val encoded = URLEncoder.encode(city, "UTF-8")
            val geoUrl = URL(
                "https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=1&language=ru&format=json"
            )

            val geo = JSONObject(readUrl(geoUrl))
            val results = geo.optJSONArray("results") ?: return null
            if (results.length() == 0) return null

            val place = results.getJSONObject(0)
            val lat = place.getDouble("latitude")
            val lon = place.getDouble("longitude")

            val weatherUrl = URL(
                "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m"
            )

            val weather = JSONObject(readUrl(weatherUrl))
            val current = weather.optJSONObject("current") ?: return null
            val temp = current.optDouble("temperature_2m", Double.NaN)

            if (temp.isNaN()) return null

            WeatherResult("${temp.toInt()}°C", "Open-Meteo")
        } catch (_: Exception) {
            null
        }
    }

    private fun getWttr(city: String): WeatherResult? {
        return try {
            val encoded = URLEncoder.encode(city, "UTF-8")
            val url = URL("https://wttr.in/$encoded?format=j1")
            val json = JSONObject(readUrl(url))
            val current = json.getJSONArray("current_condition")
                .getJSONObject(0)

            val temp = current.getString("temp_C")
            WeatherResult("${temp}°C", "wttr.in")
        } catch (_: Exception) {
            null
        }
    }

    private fun readUrl(url: URL): String {
        val connection = url.openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 8000
            connection.readTimeout = 8000
            connection.requestMethod = "GET"
            connection.setRequestProperty("User-Agent", "ClockWeatherTV/1.0")
            return connection.inputStream.bufferedReader().use {
                it.readText()
            }
        } finally {
            connection.disconnect()
        }
    }
}
