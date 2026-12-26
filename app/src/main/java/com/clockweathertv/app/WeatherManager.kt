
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
        val icon: String,
        val source: String
    )

    fun getWeather(context: Context, city: String): WeatherResult? {
        if (city.isBlank()) return null

        val source = Prefs.get(context)
            .getInt(Prefs.WEATHER_SOURCE, 0)

        val coordinates = getCoordinates(city) ?: return null

        return when (source) {
            1 -> get7Timer(coordinates.first, coordinates.second)
            else -> getOpenMeteo(coordinates.first, coordinates.second)
        }
    }

    private fun getCoordinates(city: String): Pair<Double, Double>? {
        return try {
            val encodedCity = URLEncoder.encode(city, "UTF-8")

            val url = URL(
                "https://geocoding-api.open-meteo.com/v1/search" +
                    "?name=$encodedCity&count=1&language=ru&format=json"
            )

            val json = request(url) ?: return null
            val results = json.optJSONArray("results") ?: return null

            if (results.length() == 0) return null

            val place = results.getJSONObject(0)

            val latitude = place.optDouble("latitude", Double.NaN)
            val longitude = place.optDouble("longitude", Double.NaN)

            if (latitude.isNaN() || longitude.isNaN()) {
                return null
            }

            Pair(latitude, longitude)
        } catch (_: Exception) {
            null
        }
    }

    private fun getOpenMeteo(
        latitude: Double,
        longitude: Double
    ): WeatherResult? {
        return try {
            val lat = String.format(Locale.US, "%.4f", latitude)
            val lon = String.format(Locale.US, "%.4f", longitude)

            val url = URL(
                "https://api.open-meteo.com/v1/forecast" +
                    "?latitude=$lat" +
                    "&longitude=$lon" +
                    "&current=temperature_2m,weather_code"
            )

            val json = request(url) ?: return null
            val current = json.optJSONObject("current") ?: return null

            val temp = current.optDouble("temperature_2m", Double.NaN)
            if (temp.isNaN()) return null

            val code = current.optInt("weather_code", -1)

            WeatherResult(
                temperature = "${temp.toInt()}°",
                icon = openMeteoIcon(code),
                source = "Open-Meteo"
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun get7Timer(
        latitude: Double,
        longitude: Double
    ): WeatherResult? {
        return try {
            val lat = String.format(Locale.US, "%.3f", latitude)
            val lon = String.format(Locale.US, "%.3f", longitude)

            val url = URL(
                "https://www.7timer.info/bin/api.pl" +
                    "?lon=$lon&lat=$lat&product=civil&output=json"
            )

            val json = request(url) ?: return null
            val series = json.optJSONArray("dataseries")
                ?: return null

            if (series.length() == 0) return null

            val forecast = series.getJSONObject(0)
            val temp = forecast.optInt("temp2m", Int.MIN_VALUE)

            if (temp == Int.MIN_VALUE) return null

            val weather = forecast.optString("weather", "")

            WeatherResult(
                temperature = "${temp}°",
                icon = timerIcon(weather),
                source = "7Timer!"
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun openMeteoIcon(code: Int): String {
        return when (code) {
            0 -> "☀️"
            1, 2 -> "🌤️"
            3 -> "☁️"
            45, 48 -> "🌫️"
            51, 53, 55, 56, 57 -> "🌦️"
            61, 63, 65, 66, 67, 80, 81, 82 -> "🌧️"
            71, 73, 75, 77, 85, 86 -> "❄️"
            95, 96, 99 -> "⛈️"
            else -> "🌡️"
        }
    }

    private fun timerIcon(weather: String): String {
        val condition = weather.lowercase(Locale.ROOT)

        return when {
            condition.startsWith("rainsnow") -> "❄️"
            condition.startsWith("lightsnow") -> "❄️"
            condition.startsWith("snow") -> "❄️"

            condition.startsWith("tsrain") -> "⛈️"
            condition.startsWith("ts") -> "⛈️"

            condition.startsWith("lightrain") -> "🌦️"
            condition.startsWith("oshower") -> "🌦️"
            condition.startsWith("ishower") -> "🌦️"
            condition.startsWith("rain") -> "🌧️"

            condition.startsWith("clear") -> "☀️"
            condition.startsWith("pcloudy") -> "🌤️"
            condition.startsWith("mcloudy") -> "⛅"
            condition.startsWith("cloudy") -> "☁️"
            condition.startsWith("humid") -> "🌫️"

            else -> "🌡️"
        }
    }

    private fun request(url: URL): JSONObject? {
        var connection: HttpURLConnection? = null

        return try {
            connection = url.openConnection() as HttpURLConnection
            connection.connectTimeout = 15000
            connection.readTimeout = 15000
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
