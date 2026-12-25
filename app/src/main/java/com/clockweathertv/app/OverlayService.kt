
```kotlin
package com.clockweathertv.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.text.SpannableStringBuilder
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class OverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var widget: LinearLayout

    private var widgetParams: WindowManager.LayoutParams? = null

    private val handler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()

    private var clockView: TextView? = null
    private var lastRenderedSignature = ""
    private var lastWeather = ""
    private var lastWeatherIcon = ""
    private var lastRequestedCity = ""

    private val prefs by lazy {
        Prefs.get(this)
    }

    private val refreshReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            lastRequestedCity = ""
            applyWidgetPosition()
            applyWidgetSize()
            updateClock()
            loadWeather()
        }
    }

    private val clockRunnable = object : Runnable {
        override fun run() {
            updateClock()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate() {
        super.onCreate()

        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }

        startForegroundServiceNotification()

        windowManager =
            getSystemService(WINDOW_SERVICE) as WindowManager

        lastWeather = prefs.getString("last_weather", "") ?: ""
        lastWeatherIcon =
            prefs.getString("last_weather_icon", "") ?: ""

        createWidget()
        registerRefreshReceiver()
        updateClock()
        loadWeather()

        handler.post(clockRunnable)
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {
        return START_STICKY
    }

    private fun startForegroundServiceNotification() {
        val channelId = "clock_weather_channel"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Часы и погода",
                NotificationManager.IMPORTANCE_LOW
            )

            val manager =
                getSystemService(NotificationManager::class.java)

            manager.createNotificationChannel(channel)
        }

        val notification =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(this, channelId)
                    .setContentTitle("Часы и погода")
                    .setContentText("Виджет работает")
                    .setSmallIcon(
                        android.R.drawable.ic_menu_recent_history
                    )
                    .build()
            } else {
                @Suppress("DEPRECATION")
                Notification.Builder(this)
                    .setContentTitle("Часы и погода")
                    .setContentText("Виджет работает")
                    .setSmallIcon(
                        android.R.drawable.ic_menu_recent_history
                    )
                    .build()
            }

        startForeground(1, notification)
    }

    private fun registerRefreshReceiver() {
        val filter = IntentFilter(ACTION_REFRESH)

        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(
                refreshReceiver,
                filter,
                RECEIVER_NOT_EXPORTED
            )
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(refreshReceiver, filter)
        }
    }

    private fun createWidget() {
        widget = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.TRANSPARENT)
            gravity = Gravity.CENTER_VERTICAL
        }

        clockView = TextView(this).apply {
            textSize = getWidgetTextSize()
            typeface = getWidgetTypeface()
            setTextColor(Color.WHITE)
            setShadowLayer(4f, 2f, 2f, Color.BLACK)
        }

        widget.addView(clockView)

        widgetParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        )

        applyWidgetPosition()

        windowManager.addView(widget, widgetParams)
    }

    private fun applyWidgetPosition() {
        val params = widgetParams ?: return

        val position = prefs.getInt(Prefs.POSITION, 0)

        params.gravity = when (position) {
            0 -> Gravity.TOP or Gravity.START
            1 -> Gravity.TOP or Gravity.CENTER_HORIZONTAL
            2 -> Gravity.TOP or Gravity.END
            3 -> Gravity.BOTTOM or Gravity.START
            4 -> Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            5 -> Gravity.BOTTOM or Gravity.END
            else -> Gravity.TOP or Gravity.START
        }

        params.x = 20
        params.y = 20

        if (::widget.isInitialized) {
            try {
                windowManager.updateViewLayout(widget, params)
            } catch (_: Exception) {
            }
        }
    }

    private fun getWidgetTextSize(): Float {
        val size = prefs.getInt(Prefs.SIZE, 5).coerceIn(1, 10)

        return 12f + (size - 1) * 3f
    }

    private fun getWidgetTypeface(): Typeface {
        val font = prefs.getInt(Prefs.FONT, 0)

        return when (font) {
            0 -> Typeface.create("sans-serif", Typeface.NORMAL)
            1 -> Typeface.create("sans-serif-thin", Typeface.NORMAL)
            2 -> Typeface.create("sans-serif-light", Typeface.NORMAL)
            3 -> Typeface.create("sans-serif-medium", Typeface.NORMAL)
            4 -> Typeface.create("sans-serif", Typeface.BOLD)
            5 -> Typeface.create("serif", Typeface.NORMAL)
            6 -> Typeface.create("monospace", Typeface.NORMAL)
            7 -> Typeface.create("sans-serif-condensed", Typeface.NORMAL)
            8 -> Typeface.create("casual", Typeface.NORMAL)
            9 -> Typeface.create("cursive", Typeface.NORMAL)
            else -> Typeface.create("sans-serif", Typeface.NORMAL)
        }
    }

    private fun applyWidgetSize() {
        clockView?.apply {
            textSize = getWidgetTextSize()
            typeface = getWidgetTypeface()
            requestLayout()
        }

        if (::widget.isInitialized && widgetParams != null) {
            try {
                windowManager.updateViewLayout(widget, widgetParams)
            } catch (_: Exception) {
            }
        }
    }

    private fun getDateLocale(): Locale {
        return Locale("ru", "RU")
    }

    private fun getDatePattern(): String {
        return when (prefs.getInt(Prefs.DATE_FORMAT, 0)) {
            0 -> "dd.MM.yyyy"
            1 -> "d MMMM yyyy"
            2 -> "EEEE, d MMMM"
            3 -> "EEEE, d MMMM yyyy 'г.'"
            4 -> "dd-MM-yyyy"
            else -> "dd.MM.yyyy"
        }
    }

    private fun updateClock() {
        val view = clockView ?: return

        val parts = mutableListOf<Pair<String, Int>>()

        if (prefs.getBoolean(Prefs.CLOCK, true)) {
            val time = SimpleDateFormat(
                "HH:mm",
                Locale.getDefault()
            ).format(Date())

            parts.add(
                time to prefs.getInt(
                    Prefs.CLOCK_COLOR,
                    Prefs.DEFAULT_CLOCK_COLOR
                )
            )
        }

        if (prefs.getBoolean(Prefs.DATE, true)) {
            val date = SimpleDateFormat(
                getDatePattern(),
                getDateLocale()
            ).format(Date())

            parts.add(
                date to prefs.getInt(
                    Prefs.DATE_COLOR,
                    Prefs.DEFAULT_DATE_COLOR
                )
            )
        }

        if (prefs.getBoolean(Prefs.WEATHER, true)) {
            val city = prefs.getString(Prefs.CITY, "") ?: ""

            if (city.isNotBlank()) {
                val weatherText = buildString {
                    append(city)

                    if (lastWeather.isNotBlank()) {
                        append(" ")
                        append(lastWeather)
                    }

                    if (lastWeatherIcon.isNotBlank()) {
                        append(" ")
                        append(lastWeatherIcon)
                    }
                }

                parts.add(
                    weatherText to prefs.getInt(
                        Prefs.WEATHER_COLOR,
                        Prefs.DEFAULT_WEATHER_COLOR
                    )
                )
            }
        }

        val signature = parts.joinToString("|") {
            it.first + it.second
        }

        if (signature == lastRenderedSignature) return

        lastRenderedSignature = signature

        val text = SpannableStringBuilder()

        parts.forEachIndexed { index, part ->
            if (index > 0) {
                text.append("     ")
            }

            val start = text.length
            text.append(part.first)
            val end = text.length

            text.setSpan(
                ForegroundColorSpan(part.second),
                start,
                end,
                SpannableStringBuilder.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }

        view.text = text
    }

    private fun loadWeather() {
        val city = prefs.getString(Prefs.CITY, "") ?: ""

        if (city.isBlank()) return
        if (city == lastRequestedCity) return

        lastRequestedCity = city

        executor.execute {
            try {
                val result = WeatherManager.getWeather(
                    this@OverlayService,
                    city
                )

                if (result != null) {
                    lastWeather = result.temperature
                    lastWeatherIcon = result.icon

                    prefs.edit()
                        .putString(
                            "last_weather",
                            result.temperature
                        )
                        .putString(
                            "last_weather_icon",
                            result.icon
                        )
                        .putString(
                            Prefs.WEATHER_SOURCE,
                            result.source
                        )
                        .putLong(
                            "last_weather_time",
                            System.currentTimeMillis()
                        )
                        .apply()

                    handler.post {
                        updateClock()
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)

        try {
            unregisterReceiver(refreshReceiver)
        } catch (_: Exception) {
        }

        if (::widget.isInitialized) {
            try {
                windowManager.removeView(widget)
            } catch (_: Exception) {
            }
        }

        widgetParams = null

        executor.shutdownNow()

        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_REFRESH =
            "com.clockweathertv.app.REFRESH"

        fun start(context: Context) {
            val intent = Intent(
                context,
                OverlayService::class.java
            )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(
                Intent(context, OverlayService::class.java)
            )
        }
    }
}
```
