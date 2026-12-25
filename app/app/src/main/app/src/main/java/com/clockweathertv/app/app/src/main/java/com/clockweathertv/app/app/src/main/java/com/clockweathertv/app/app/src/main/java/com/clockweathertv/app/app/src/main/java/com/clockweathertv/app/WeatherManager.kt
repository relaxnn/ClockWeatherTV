
package com.clockweathertv.app

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

object WeatherManager {

    data class WeatherResult(
        val temperature: String,
        val source: String
    )

    fun getWeather(
        context: Context,
        city: String
    ): WeatherResult? {
        if (city.isBlank()) return null

        val prefs = Prefs.get(context)

        val autoCity = prefs.getBoolean(
            Prefs.AUTO_CITY,
            false
        )

        val latitude = prefs.getFloat(
            Prefs.CITY_LAT,
            0f
        ).toDouble()

        val longitude = prefs.getFloat(
            Prefs.CITY_LON,
            0f
        ).toDouble()

        if (
            autoCity &&
            latitude in -90.0..90.0 &&
            longitude in -180.0..180.0 &&
            (latitude != 0.0 || longitude != 0.0)
        ) {
            val result = getOpenMeteo(latitude, longitude)

            if (result != null) return result
        }

        return getOpenMeteo(city) ?: getWttr(city)
    }

    private fun getOpenMeteo(
        latitude: Double,
        longitude: Double
    ): WeatherResult? {
        return try {
            val url = URL(
                "https://api.open-meteo.com/v1/forecast" +
                    "?latitude=$latitude" +
                    "&longitude=$longitude" +
                    "&current=temperature_2m"
            )

            val json = JSONObject(readUrl(url))
            val current = json.optJSONObject("current")
                ?: return null

            val temperature = current.optDouble(
                "temperature_2m",
                Double.NaN
            )

            if (!temperature.isFinite()) return null

            WeatherResult(
                "${temperature.toInt()}°C",
                "Open-Meteo"
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun getOpenMeteo(city: String): WeatherResult? {
        return try {
            val encoded = URLEncoder.encode(
                city,
                "UTF-8"
            )

            val geoUrl = URL(
                "https://geocoding-api.open-meteo.com/v1/search" +
                    "?name=$encoded" +
                    "&count=1" +
                    "&language=ru" +
                    "&format=json"
            )

            val geo = JSONObject(readUrl(geoUrl))
            val results = geo.optJSONArray("results")
                ?: return null

            if (results.length() == 0) return null

            val place = results.getJSONObject(0)

            val latitude = place.getDouble("latitude")
            val longitude = place.getDouble("longitude")

            getOpenMeteo(latitude, longitude)
        } catch (_: Exception) {
            null
        }
    }

    private fun getWttr(city: String): WeatherResult? {
        return try {
            val encoded = URLEncoder.encode(
                city,
                "UTF-8"
            )

            val url = URL(
                "https://wttr.in/$encoded?format=j1"
            )

            val json = JSONObject(readUrl(url))

            val current = json
                .getJSONArray("current_condition")
                .getJSONObject(0)

            val temperature = current.getString("temp_C")

            WeatherResult(
                "${temperature}°C",
                "wttr.in"
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun readUrl(url: URL): String {
        val connection =
            url.openConnection() as HttpURLConnection

        try {
            connection.connectTimeout = 8000
            connection.readTimeout = 8000
            connection.requestMethod = "GET"

            connection.setRequestProperty(
                "User-Agent",
                "ClockWeatherTV/1.0"
            )

            val responseCode = connection.responseCode

            if (responseCode !in 200..299) {
                throw Exception("HTTP error: $responseCode")
            }

            return connection.inputStream
                .bufferedReader()
                .use { it.readText() }

        } finally {
            connection.disconnect()
        }
    }
}
