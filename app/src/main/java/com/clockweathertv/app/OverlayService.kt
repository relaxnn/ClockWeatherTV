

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
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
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
    private var receiverRegistered = false

    private val executor: ExecutorService =
        Executors.newSingleThreadExecutor()

    private var lastRenderedSignature = ""
    private var lastWeather = ""
    private var lastWeatherIcon = ""
    private var lastRequestedCity = ""

    private val clockRunnable = object : Runnable {
        override fun run() {
            updateClock()
            handler.postDelayed(this, 1000L)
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
        lastWeatherIcon =
            prefs.getString("last_weather_icon", "") ?: ""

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

    override fun onBind(intent: Intent?): IBinder? = null

    private fun registerRefreshReceiver() {
        if (receiverRegistered) return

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

        receiverRegistered = true
    }

    private fun createWidget() {
        if (isViewAdded) return

        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }

        val textView = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 20f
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
        loadWeather()
    }

    private fun applyPositionAndSize(
        existingParams: WindowManager.LayoutParams? = null
    ) {
        val view = widgetView ?: return
        val prefs = Prefs.get(this)

        val sizes = listOf(
            12f,
            16f,
            20f,
            26f,
            32f
        )

        val sizeIndex = prefs.getInt(
            Prefs.SIZE,
            Prefs.DEFAULT_SIZE
        ).coerceIn(sizes.indices)

        view.textSize = sizes[sizeIndex]

        val positionIndex = prefs.getInt(
            Prefs.POSITION,
            0
        ).coerceIn(0, 5)

        val params = existingParams ?: run {
            view.layoutParams as? WindowManager.LayoutParams
                ?: return
        }

        val margin = 20

        when (positionIndex) {
            0 -> {
                params.gravity = Gravity.TOP or Gravity.START
                params.x = margin
                params.y = margin
            }
            1 -> {
                params.gravity =
                    Gravity.TOP or Gravity.CENTER_HORIZONTAL
                params.x = 0
                params.y = margin
            }
            2 -> {
                params.gravity = Gravity.TOP or Gravity.END
                params.x = margin
                params.y = margin
            }
            3 -> {
                params.gravity = Gravity.BOTTOM or Gravity.START
                params.x = margin
                params.y = margin
            }
            4 -> {
                params.gravity =
                    Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                params.x = 0
                params.y = margin
            }
            5 -> {
                params.gravity = Gravity.BOTTOM or Gravity.END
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

        val parts = mutableListOf<Pair<String, Int>>()

        if (showClock) {
            val time = SimpleDateFormat(
                "HH:mm",
                locale
            ).format(Date())

            parts.add(time to clockColor)
        }

        if (showDate) {
            val formats = listOf(
                "dd.MM.yyyy",
                "d MMMM yyyy",
                "EEEE, d MMMM",
                "EEEE, d MMMM yyyy 'г.'",
                "dd-MM-yyyy"
            )

            val formatIndex = prefs.getInt(
                Prefs.DATE_FORMAT,
                0
            ).coerceIn(formats.indices)

            val date = SimpleDateFormat(
                formats[formatIndex],
                locale
            ).format(Date())

            parts.add(date to dateColor)
        }

        if (showWeather) {
            val city = prefs.getString(
                Prefs.CITY,
                ""
            ) ?: ""

            if (city.isNotBlank()) {
                val weatherText = buildString {
                    append(city)

                    if (lastWeatherIcon.isNotBlank()) {
                        append(" ")
                        append(lastWeatherIcon)
                    }

                    if (lastWeather.isNotBlank()) {
                        append(" ")
                        append(lastWeather)
                    }
                }

                parts.add(weatherText to weatherColor)
            }
        }

        val builder = SpannableStringBuilder()

        parts.forEachIndexed { index, part ->
            if (index > 0) builder.append("   ")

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

        val signature = buildString {
            append(builder)
            append("|")
            append(view.textSize)
        }

        if (signature != lastRenderedSignature) {
            view.text = builder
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

        val now = System.currentTimeMillis()
        val lastUpdate = prefs.getLong(
            "last_weather_time",
            0L
        )

        if (
            city == lastRequestedCity &&
            now - lastUpdate < 30 * 60 * 1000L
        ) {
            return
        }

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

                lastWeather = result.temperature
                lastWeatherIcon = result.icon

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

        if (receiverRegistered) {
            try {
                unregisterReceiver(refreshReceiver)
            } catch (_: Exception) {
            }
            receiverRegistered = false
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
