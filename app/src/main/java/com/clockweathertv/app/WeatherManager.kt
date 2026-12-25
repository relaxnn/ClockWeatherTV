
package com.clockweathertv.app

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object WeatherManager {

    data class WeatherResult(
        val temperature: String,
        val source: String
    )

    fun getWeather(context: Context, city: String): WeatherResult? {
        if (city.isBlank()) return null

        return getOpenMeteo(city) ?: getWttr(city)
    }

    private fun getOpenMeteo(city: String): WeatherResult? {
        return try {
            val encodedCity = URLEncoder.encode(city, "UTF-8")

            val geoUrl = URL(
                "https://geocoding-api.open-meteo.com/v1/search" +
                    "?name=$encodedCity&count=1&language=ru&format=json"
            )

            val geoJson = request(geoUrl) ?: return null
            val results = geoJson.optJSONArray("results") ?: return null

            if (results.length() == 0) return null

            val place = results.getJSONObject(0)
            val latitude = place.getDouble("latitude")
            val longitude = place.getDouble("longitude")

            val weatherUrl = URL(
                "https://api.open-meteo.com/v1/forecast" +
                    "?latitude=$latitude" +
                    "&longitude=$longitude" +
                    "&current=temperature_2m"
            )

            val weatherJson = request(weatherUrl) ?: return null
            val current = weatherJson.optJSONObject("current") ?: return null

            val temp = current.optDouble("temperature_2m", Double.NaN)
            if (temp.isNaN()) return null

            val rounded = temp.toInt()

            WeatherResult(
                temperature = "${rounded}°C",
                source = "Open-Meteo"
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun getWttr(city: String): WeatherResult? {
        return try {
            val encodedCity = URLEncoder.encode(city, "UTF-8")

            val url = URL(
                "https://wttr.in/$encodedCity?format=j1"
            )

            val json = request(url) ?: return null

            val conditions = json.optJSONArray("current_condition")
                ?: return null

            if (conditions.length() == 0) return null

            val current = conditions.getJSONObject(0)
            val temp = current.optString("temp_C", "")

            if (temp.isBlank()) return null

            WeatherResult(
                temperature = "${temp}°C",
                source = "wttr.in"
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun request(url: URL): JSONObject? {
        var connection: HttpURLConnection? = null

        return try {
            connection = url.openConnection() as HttpURLConnection
            connection.connectTimeout = 10000
            connection.readTimeout = 10000
            connection.requestMethod = "GET"
            connection.setRequestProperty(
                "User-Agent",
                "ClockWeatherTV/1.0"
            )

            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                return null
            }

            val response = connection.inputStream
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }

            JSONObject(response)
        } catch (_: Exception) {
            null
        } finally {
            connection?.disconnect()
        }
    }
}
