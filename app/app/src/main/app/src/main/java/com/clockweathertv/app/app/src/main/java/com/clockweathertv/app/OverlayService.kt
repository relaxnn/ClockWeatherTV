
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
import android.provider.Settings
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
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
    private var isViewAdded = false

    private val handler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()

    private var lastRenderedSignature = ""
    private var lastWeather = ""
    private var lastRequestedCity = ""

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

        windowManager =
            getSystemService(WINDOW_SERVICE) as WindowManager

        val filter = IntentFilter(ACTION_REFRESH)

        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(
                refreshReceiver,
                filter,
                Context.RECEIVER_NOT_EXPORTED
            )
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(refreshReceiver, filter)
        }

        lastWeather = Prefs.get(this)
            .getString("last_weather", "") ?: ""

        createWidget()
        updateClock()

        handler.postDelayed(clockRunnable, 1000)

        loadWeather()
        handler.postDelayed(weatherRunnable, 30 * 60 * 1000L)
    }

    private fun createWidget() {
        if (clockView != null) return

        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }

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

        applyPositionAndSize()

        try {
            windowManager.addView(view, params)
            isViewAdded = true
        } catch (_: Exception) {
            clockView = null
            layoutParams = null
            isViewAdded = false
            stopSelf()
        }
    }

    private fun updateClock() {
        val prefs = Prefs.get(this)

        val language =
            prefs.getString(Prefs.LANGUAGE, "ru") ?: "ru"

        val locale = when (language) {
            "en" -> Locale.ENGLISH
            "uk" -> Locale("uk", "UA")
            "de" -> Locale.GERMAN
            "nl" -> Locale("nl")
            "fr" -> Locale.FRENCH
            "es" -> Locale("es")
            else -> Locale("ru", "RU")
        }

        val now = Date()
        val builder = SpannableStringBuilder()

        fun appendPart(value: String, color: Int) {
            if (value.isBlank()) return

            if (builder.isNotEmpty()) {
                builder.append("     ")
            }

            val start = builder.length
            builder.append(value)
            val end = builder.length

            builder.setSpan(
                ForegroundColorSpan(color),
                start,
                end,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }

        if (prefs.getBoolean(Prefs.CLOCK, true)) {
            val time = SimpleDateFormat(
                "HH:mm",
                locale
            ).format(now)

            appendPart(
                time,
                prefs.getInt(
                    Prefs.CLOCK_COLOR,
                    Prefs.DEFAULT_CLOCK_COLOR
                )
            )
        }

        if (prefs.getBoolean(Prefs.DATE, true)) {
            val formatIndex = prefs.getInt(
                Prefs.DATE_FORMAT,
                0
            ).coerceIn(0, 4)

            val formats = arrayOf(
                "dd.MM.yyyy",
                "d MMMM yyyy",
                "EEEE, d MMMM",
                "EEEE, d MMMM yyyy",
                "dd-MM-yyyy"
            )

            var dateFormat = formats[formatIndex]

            if (formatIndex == 3) {
                dateFormat = when (language) {
                    "ru" -> "EEEE, d MMMM yyyy 'г.'"
                    "uk" -> "EEEE, d MMMM yyyy 'р.'"
                    else -> "EEEE, d MMMM yyyy"
                }
            }

            val date = SimpleDateFormat(
                dateFormat,
                locale
            ).format(now)

            appendPart(
                date,
                prefs.getInt(
                    Prefs.DATE_COLOR,
                    Prefs.DEFAULT_DATE_COLOR
                )
            )
        }

        if (prefs.getBoolean(Prefs.WEATHER, true)) {
            val city = prefs.getString(
                Prefs.CITY,
                ""
            ) ?: ""

            val weatherText = when {
                city.isNotBlank() && lastWeather.isNotBlank() ->
                    "$city  $lastWeather"

                city.isNotBlank() ->
                    city

                lastWeather.isNotBlank() ->
                    lastWeather

                else -> ""
            }

            appendPart(
                weatherText,
                prefs.getInt(
                    Prefs.WEATHER_COLOR,
                    Prefs.DEFAULT_WEATHER_COLOR
                )
            )
        }

        val plainText = builder.toString()

        val signature = buildString {
            append(plainText)
            append("|")
            append(prefs.getInt(Prefs.CLOCK_COLOR, Color.WHITE))
            append("|")
            append(prefs.getInt(Prefs.DATE_COLOR, Color.YELLOW))
            append("|")
            append(prefs.getInt(Prefs.WEATHER_COLOR, Color.CYAN))
        }

        if (signature != lastRenderedSignature) {
            clockView?.text = builder
            lastRenderedSignature = signature
        }
    }

    private fun loadWeather() {
        val prefs = Prefs.get(this)

        val city = prefs.getString(
            Prefs.CITY,
            ""
        ) ?: ""

        if (city.isBlank()) {
            lastRequestedCity = ""
            return
        }

        if (city == lastRequestedCity &&
            lastWeather.isNotBlank() &&
            System.currentTimeMillis() - prefs.getLong(
                "last_weather_time",
                0L
            ) < 30 * 60 * 1000L
        ) {
            return
        }

        lastRequestedCity = city

        executor.execute {
            val result = WeatherManager.getWeather(city)

            if (result != null) {
                lastWeather = result.temperature

                prefs.edit()
                    .putString("last_weather", result.temperature)
                    .putString("last_weather_source", result.source)
                    .putLong(
                        "last_weather_time",
                        System.currentTimeMillis()
                    )
                    .apply()
            } else {
                lastWeather = prefs.getString(
                    "last_weather",
                    ""
                ) ?: ""
            }

            handler.post {
                updateClock()
            }
        }
    }

    private fun updateSettings() {
        applyPositionAndSize()

        val city = Prefs.get(this).getString(
            Prefs.CITY,
            ""
        ) ?: ""

        if (city != lastRequestedCity) {
            loadWeather()
        }

        lastRenderedSignature = ""
        updateClock()
    }

    private fun applyPositionAndSize() {
        val view = clockView ?: return
        val params = layoutParams ?: return

        val prefs = Prefs.get(this)

        val size = prefs.getInt(
            Prefs.SIZE,
            Prefs.DEFAULT_SIZE
        ).coerceIn(0, 4)

        val sizes = floatArrayOf(
            12f,
            16f,
            21f,
            27f,
            34f
        )

        view.textSize = sizes[size]

        val position = prefs.getInt(
            Prefs.POSITION,
            0
        )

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

        if (isViewAdded) {
            try {
                windowManager.updateViewLayout(view, params)
            } catch (_: Exception) {
            }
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
            Notification.Builder(
                this,
                "clock_weather_channel"
            )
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
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {
        updateSettings()
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(clockRunnable)
        handler.removeCallbacks(weatherRunnable)

        try {
            unregisterReceiver(refreshReceiver)
        } catch (_: Exception) {
        }

        if (isViewAdded) {
            clockView?.let {
                try {
                    windowManager.removeView(it)
                } catch (_: Exception) {
                }
            }
        }

        isViewAdded = false
        clockView = null
        layoutParams = null

        executor.shutdownNow()

        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_REFRESH =
            "com.clockweathertv.app.REFRESH_WIDGET"

        fun start(context: Context) {
            val intent = Intent(
                context,
                OverlayService::class.java
            )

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
