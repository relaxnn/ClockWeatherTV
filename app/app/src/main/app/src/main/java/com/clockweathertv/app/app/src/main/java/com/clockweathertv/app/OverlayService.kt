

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
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class OverlayService : Service() {

    companion object {
        const val ACTION_REFRESH =
            "com.clockweathertv.app.ACTION_REFRESH"

        private const val CHANNEL_ID = "clock_weather_channel"
        private const val NOTIFICATION_ID = 1001

        fun start(context: Context) {
            val intent = Intent(context, OverlayService::class.java)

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

    private lateinit var windowManager: WindowManager
    private lateinit var handler: Handler

    private var widgetView: TextView? = null
    private var isViewAdded = false

    private val executor: ExecutorService =
        Executors.newSingleThreadExecutor()

    private var lastRenderedText = ""
    private var lastRenderedSignature = ""

    private var lastWeather = ""
    private var lastRequestedCity = ""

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

    private val refreshReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == ACTION_REFRESH) {
                updateSettings()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()

        windowManager =
            getSystemService(WINDOW_SERVICE) as WindowManager

        handler = Handler(Looper.getMainLooper())

        createNotificationChannel()
        registerRefreshReceiver()

        val prefs = Prefs.get(this)
        lastWeather = prefs.getString("last_weather", "") ?: ""

        handler.post(clockRunnable)
        handler.post(weatherRunnable)
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {

        startForeground(
            NOTIFICATION_ID,
            createNotification()
        )

        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        updateSettings()

        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }

    private fun registerRefreshReceiver() {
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
    }

    private fun createWidget() {
        if (isViewAdded) return

        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }

        val textView = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 18f
            setPadding(12, 6, 12, 6)
            setBackgroundColor(Color.TRANSPARENT)
            maxLines = 1
            includeFontPadding = false
        }

        widgetView = textView

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )

        params.gravity = Gravity.TOP or Gravity.START
        params.x = 20
        params.y = 20

        applyPositionAndSize(params)

        try {
            windowManager.addView(textView, params)
            isViewAdded = true
        } catch (_: Exception) {
            widgetView = null
            isViewAdded = false
            stopSelf()
        }
    }

    private fun updateSettings() {
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }

        if (!isViewAdded) {
            createWidget()
        } else {
            applyPositionAndSize()
        }

        updateClock()

        val city = Prefs.get(this)
            .getString(Prefs.CITY, "") ?: ""

        if (city != lastRequestedCity) {
            loadWeather()
        }
    }

    private fun applyPositionAndSize(
        existingParams: WindowManager.LayoutParams? = null
    ) {
        val view = widgetView ?: return

        val prefs = Prefs.get(this)

        val sizeIndex = prefs.getInt(
            Prefs.SIZE,
            Prefs.DEFAULT_SIZE
        )

        val sizes = listOf(
            12f,
            16f,
            20f,
            26f,
            32f
        )

        val safeSize = sizeIndex.coerceIn(sizes.indices)

        view.textSize = sizes[safeSize]

        val position = prefs.getString(
            Prefs.POSITION,
            "top_left"
        ) ?: "top_left"

        val params = existingParams ?: run {
            view.layoutParams as? WindowManager.LayoutParams
                ?: return
        }

        val margin = 20

        when (position) {
            "top_left" -> {
                params.gravity = Gravity.TOP or Gravity.START
                params.x = margin
                params.y = margin
            }

            "top_center" -> {
                params.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                params.x = 0
                params.y = margin
            }

            "top_right" -> {
                params.gravity = Gravity.TOP or Gravity.END
                params.x = margin
                params.y = margin
            }

            "bottom_left" -> {
                params.gravity = Gravity.BOTTOM or Gravity.START
                params.x = margin
                params.y = margin
            }

            "bottom_center" -> {
                params.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                params.x = 0
                params.y = margin
            }

            "bottom_right" -> {
                params.gravity = Gravity.BOTTOM or Gravity.END
                params.x = margin
                params.y = margin
            }

            else -> {
                params.gravity = Gravity.TOP or Gravity.START
                params.x = margin
                params.y = margin
            }
        }

        if (isViewAdded && existingParams == null) {
            try {
                windowManager.updateViewLayout(view, params)
            } catch (_: Exception) {
            }
        }
    }

    private fun updateClock() {
        val view = widgetView ?: return

        val prefs = Prefs.get(this)

        val showClock = prefs.getBoolean(Prefs.CLOCK, true)
        val showDate = prefs.getBoolean(Prefs.DATE, true)
        val showWeather = prefs.getBoolean(Prefs.WEATHER, true)

        val language = prefs.getString(
            Prefs.LANGUAGE,
            "ru"
        ) ?: "ru"

        val locale = when (language) {
            "uk" -> Locale("uk", "UA")
            "en" -> Locale.ENGLISH
            "de" -> Locale.GERMAN
            "nl" -> Locale("nl", "NL")
            "fr" -> Locale.FRENCH
            "es" -> Locale("es", "ES")
            else -> Locale("ru", "RU")
        }

        val clockColor = prefs.getInt(
            Prefs.CLOCK_COLOR,
            Prefs.DEFAULT_CLOCK_COLOR
        )

        val dateColor = prefs.getInt(
            Prefs.DATE_COLOR,
            Prefs.DEFAULT_DATE_COLOR
        )

        val weatherColor = prefs.getInt(
            Prefs.WEATHER_COLOR,
            Prefs.DEFAULT_WEATHER_COLOR
        )

        val parts = mutableListOf<Triple<String, Int, Int>>()

        if (showClock) {
            val time = SimpleDateFormat(
                "HH:mm",
                locale
            ).format(Date())

            parts.add(
                Triple(time, clockColor, 0)
            )
        }

        if (showDate) {
            val formatIndex = prefs.getInt(
                Prefs.DATE_FORMAT,
                0
            )

            val formats = listOf(
                "d MMMM yyyy",
                "dd.MM.yyyy",
                "dd/MM/yyyy",
                "EEEE, d MMMM",
                "d MMM"
            )

            val safeFormat = formatIndex.coerceIn(
                formats.indices
            )

            val date = SimpleDateFormat(
                formats[safeFormat],
                locale
            ).format(Date())

            parts.add(
                Triple(date, dateColor, 1)
            )
        }

        if (showWeather) {
            val city = prefs.getString(
                Prefs.CITY,
                ""
            ) ?: ""

            val weatherText = buildString {
                if (city.isNotBlank()) {
                    append(city)
                    append(" ")
                }

                append(
                    if (lastWeather.isNotBlank()) {
                        lastWeather
                    } else {
                        "…"
                    }
                )
            }

            if (weatherText.isNotBlank()) {
                parts.add(
                    Triple(weatherText, weatherColor, 2)
                )
            }
        }

        val builder = SpannableStringBuilder()

        parts.forEachIndexed { index, part ->
            if (index > 0) {
                builder.append("   ")
            }

            val start = builder.length
            builder.append(part.first)
            val end = builder.length

            builder.setSpan(
                ForegroundColorSpan(part.second),
                start,
                end,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }

        val newText = builder.toString()

        val signature = buildString {
            append(newText)
            append("|")
            append(clockColor)
            append("|")
            append(dateColor)
            append("|")
            append(weatherColor)
            append("|")
            append(view.textSize)
        }

        if (signature != lastRenderedSignature) {
            view.text = builder
            lastRenderedText = newText
            lastRenderedSignature = signature
        }
    }

    private fun loadWeather() {
        val prefs = Prefs.get(this)

        val city = prefs.getString(
            Prefs.CITY,
            ""
        ) ?: ""

        if (city.isBlank()) return

        if (city == lastRequestedCity) return

        lastRequestedCity = city

        executor.execute {
            val result = try {
                WeatherManager.getWeather(
                    this@OverlayService,
                    city
                )
            } catch (_: Exception) {
                null
            }

            if (result != null) {
                lastWeather = result.temperature

                prefs.edit()
                    .putString(
                        "last_weather",
                        result.temperature
                    )
                    .putString(
                        Prefs.WEATHER_SOURCE,
                        result.source
                    )
                    .apply()

                handler.post {
                    updateClock()
                }
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Часы и погода",
                NotificationManager.IMPORTANCE_LOW
            )

            val manager =
                getSystemService(NotificationManager::class.java)

            manager.createNotificationChannel(channel)
        }
    }

    private fun createNotification(): Notification {
        val builder =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(this, CHANNEL_ID)
            } else {
                @Suppress("DEPRECATION")
                Notification.Builder(this)
            }

        return builder
            .setContentTitle("Часы и погода")
            .setContentText("Виджет работает поверх приложений")
            .setSmallIcon(android.R.drawable.ic_menu_recent_history)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)

        try {
            unregisterReceiver(refreshReceiver)
        } catch (_: Exception) {
        }

        if (isViewAdded) {
            try {
                widgetView?.let {
                    windowManager.removeView(it)
                }
            } catch (_: Exception) {
            }
        }

        widgetView = null
        isViewAdded = false

        executor.shutdownNow()

        super.onDestroy()
    }
}
