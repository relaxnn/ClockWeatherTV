
package com.clockweathertv.app

import android.app.Service
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class OverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private var clockView: TextView? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private val handler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()

    private var lastText = ""
    private var lastWeather = ""
    private var lastWeatherTime = 0L
    private var lastDate = ""

    private val refreshReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == ACTION_REFRESH) {
                updateSettings()
            }
        }
    }

    private val clockRunnable = object : Runnable {
        override fun run() {
            updateClock()
            handler.postDelayed(this, 1000)
        }
    }

    private val weatherRunnable = object : Runnable {
        override fun run() {
            loadWeather()
            handler.postDelayed(this, 30 * 60 * 1000L)
        }
    }

    override fun onCreate() {
        super.onCreate()

        createNotificationChannel()
        startForeground(1001, createNotification())

        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        val filter = IntentFilter(ACTION_REFRESH)

        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(
                refreshReceiver,
                filter,
                Context.RECEIVER_NOT_EXPORTED
            )
        } else {
            registerReceiver(refreshReceiver, filter)
        }

        createWidget()
        updateClock()

        handler.postDelayed(clockRunnable, 1000)
        loadWeather()
        handler.postDelayed(weatherRunnable, 30 * 60 * 1000L)
    }

    private fun createWidget() {
        if (clockView != null) return

        val view = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 21f
            setShadowLayer(4f, 1f, 1f, Color.BLACK)
            setPadding(8, 4, 8, 4)
            setBackgroundColor(Color.TRANSPARENT)
            gravity = Gravity.CENTER
            maxLines = 1
            includeFontPadding = false
        }

        val type = if (Build.VERSION.SDK_INT >= 26) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )

        clockView = view
        layoutParams = params

        updatePositionAndSize()

        if (android.provider.Settings.canDrawOverlays(this)) {
            windowManager.addView(view, params)
        } else {
            clockView = null
            layoutParams = null
        }
    }

    private fun updateClock() {
        val prefs = Prefs.get(this)

        val language = prefs.getString(Prefs.LANGUAGE, "ru") ?: "ru"

        val locale = when (language) {
            "en" -> Locale.ENGLISH
            "uk" -> Locale("uk")
            "de" -> Locale.GERMAN
            "nl" -> Locale("nl")
            "fr" -> Locale.FRENCH
            "es" -> Locale("es")
            else -> Locale("ru", "RU")
        }

        val now = Date()

        val parts = mutableListOf<String>()

        if (prefs.getBoolean(Prefs.CLOCK, true)) {
            parts.add(
                SimpleDateFormat("HH:mm", locale).format(now)
            )
        }

        if (prefs.getBoolean(Prefs.DATE, true)) {
            val formatIndex = prefs.getInt(Prefs.DATE_FORMAT, 0)

            val formats = arrayOf(
                "dd.MM.yyyy",
                "d MMMM yyyy",
                "EEEE, d MMMM",
                "EEEE, d MMMM yyyy 'г.'",
                "dd-MM-yyyy"
            )

            val format = formats[formatIndex.coerceIn(0, 4)]

            parts.add(
                SimpleDateFormat(format, locale).format(now)
            )
        }

        if (prefs.getBoolean(Prefs.WEATHER, true)) {
            val city = prefs.getString(Prefs.CITY, "") ?: ""

            if (city.isNotBlank()) {
                parts.add("$city $lastWeather")
            } else {
                parts.add(lastWeather)
            }
        }

        val text = parts.joinToString("     ")

        if (text != lastText) {
            clockView?.text = text
            lastText = text
        }

        val dateKey = SimpleDateFormat("yyyyMMdd", locale).format(now)

        if (dateKey != lastDate) {
            lastDate = dateKey
        }
    }

    private fun loadWeather() {
        val prefs = Prefs.get(this)
        val city = prefs.getString(Prefs.CITY, "") ?: ""

        if (city.isBlank()) return

        executor.execute {
            val result = WeatherManager.getWeather(city)

            if (result != null) {
                lastWeather = result.temperature
                lastWeatherTime = System.currentTimeMillis()

                prefs.edit()
                    .putString("last_weather", result.temperature)
                    .putString("last_weather_source", result.source)
                    .apply()
            } else {
                lastWeather = prefs.getString("last_weather", "") ?: ""
            }

            handler.post {
                updateClock()
            }
        }
    }

    private fun updateSettings() {
        updatePositionAndSize()
        updateClock()
    }

    private fun updatePositionAndSize() {
        val view = clockView ?: return
        val params = layoutParams ?: return

        val prefs = Prefs.get(this)

        val size = prefs.getInt(Prefs.SIZE, 2).coerceIn(0, 4)

        val sizes = floatArrayOf(12f, 16f, 21f, 27f, 34f)
        view.textSize = sizes[size]

        view.setTextColor(
            prefs.getInt(Prefs.CLOCK_COLOR, Color.WHITE)
        )

        val position = prefs.getInt(Prefs.POSITION, 0)

        params.gravity = when (position) {
            0 -> Gravity.TOP or Gravity.START
            1 -> Gravity.TOP or Gravity.CENTER_HORIZONTAL
            2 -> Gravity.TOP or Gravity.END
            3 -> Gravity.BOTTOM or Gravity.START
            4 -> Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            else -> Gravity.BOTTOM or Gravity.END
        }

        params.x = 24
        params.y = 24

        try {
            windowManager.updateViewLayout(view, params)
        } catch (_: Exception) {
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(
                "clock_weather_channel",
                "Часы и погода",
                NotificationManager.IMPORTANCE_LOW
            )

            val manager = getSystemService(
                Context.NOTIFICATION_SERVICE
            ) as NotificationManager

            manager.createNotificationChannel(channel)
        }
    }

    private fun createNotification(): Notification {
        return if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, "clock_weather_channel")
                .setContentTitle("Часы и погода")
                .setContentText("Виджет работает")
                .setSmallIcon(android.R.drawable.ic_menu_recent_history)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("Часы и погода")
                .setContentText("Виджет работает")
                .setSmallIcon(android.R.drawable.ic_menu_recent_history)
                .build()
        }
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(clockRunnable)
        handler.removeCallbacks(weatherRunnable)

        try {
            unregisterReceiver(refreshReceiver)
        } catch (_: Exception) {
        }

        clockView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
        }

        clockView = null
        layoutParams = null

        executor.shutdownNow()

        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_REFRESH = "com.clockweathertv.app.REFRESH_WIDGET"

        fun start(context: Context) {
            val intent = Intent(context, OverlayService::class.java)

            if (Build.VERSION.SDK_INT >= 26) {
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

