```kotlin
package com.clockweathertv.app

import android.content.Context
import android.graphics.Color

object Prefs {
    private const val FILE = "clock_weather_settings"

    fun get(context: Context) =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    const val SIZE = "widget_size"
    const val FONT = "widget_font"
    const val POSITION = "widget_position"
    const val CLOCK = "show_clock"
    const val DATE = "show_date"
    const val WEATHER = "show_weather"
    const val CITY = "weather_city"
    const val CLOCK_COLOR = "clock_color"
    const val DATE_COLOR = "date_color"
    const val WEATHER_COLOR = "weather_color"
    const val DATE_FORMAT = "date_format"
    const val LANGUAGE = "app_language"
    const val AUTO_CITY = "auto_city"
    const val CITY_LAT = "city_lat"
    const val CITY_LON = "city_lon"
    const val WEATHER_SOURCE = "weather_source"

    const val DEFAULT_SIZE = 5

    val DEFAULT_CLOCK_COLOR = Color.WHITE
    val DEFAULT_DATE_COLOR = Color.YELLOW
    val DEFAULT_WEATHER_COLOR = Color.CYAN
}
```
