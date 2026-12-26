package com.clockweathertv.app

import android.animation.ValueAnimator
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.text.SpannableStringBuilder
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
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
    private var weatherView: TextView? = null
    private var weatherRow: LinearLayout? = null
    private var networkView: TextView? = null
    private var loadingSpinner: LoadingSpinnerView? = null

    private var lastRenderedSignature = ""

    @Volatile
    private var lastWeather = ""

    @Volatile
    private var lastWeatherIcon = ""

    private var lastRequestedCity = ""
    private var isWeatherLoading = false

    private var previousInterface = ""
    private var previousRxBytes = TrafficStats.UNSUPPORTED.toLong()
    private var previousTxBytes = TrafficStats.UNSUPPORTED.toLong()
    private var previousNetworkSampleTime = 0L

    private val prefs by lazy {
        Prefs.get(this)
    }

    private val refreshReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            lastRequestedCity = ""
            applyWidgetPosition()
            applyWidgetSize()
            updateClock()
            updateNetworkSpeed()
            loadWeather()
        }
    }

    private val clockRunnable = object : Runnable {
        override fun run() {
            updateClock()
            handler.postDelayed(this, 1000)
        }
    }

    private val networkRunnable = object : Runnable {
        override fun run() {
            updateNetworkSpeed()
            handler.postDelayed(this, 1000)
        }
    }

    private val weatherRefreshRunnable = object : Runnable {
        override fun run() {
            lastRequestedCity = ""
            loadWeather()
            handler.postDelayed(this, 30 * 60 * 1000L)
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
        updateNetworkSpeed()
        loadWeather()

        handler.post(clockRunnable)
        handler.post(networkRunnable)
        handler.postDelayed(
            weatherRefreshRunnable,
            30 * 60 * 1000L
        )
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
            gravity = Gravity.CENTER_VERTICAL
        }

        widget.addView(
            clockView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = dp(12)
            }
        )

        weatherRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.TRANSPARENT)
        }

        loadingSpinner = LoadingSpinnerView(this).apply {
            visibility = View.GONE
        }

        weatherRow?.addView(
            loadingSpinner,
            LinearLayout.LayoutParams(
                dp(24),
                dp(24)
            ).apply {
                marginEnd = dp(7)
            }
        )

        weatherView = TextView(this).apply {
            textSize = getWidgetTextSize()
            typeface = getWidgetTypeface()
            setTextColor(Color.WHITE)
            setShadowLayer(4f, 2f, 2f, Color.BLACK)
            gravity = Gravity.CENTER_VERTICAL
        }

        weatherRow?.addView(
            weatherView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        widget.addView(weatherRow)

        networkView = TextView(this).apply {
            textSize = getWidgetTextSize()
            typeface = getWidgetTypeface()
            setTextColor(Color.WHITE)
            setShadowLayer(4f, 2f, 2f, Color.BLACK)
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
        }

        widget.addView(
            networkView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = dp(14)
            }
        )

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

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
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
        params.y = if (position in 0..2) 10 else 20

        if (::widget.isInitialized) {
            try {
                windowManager.updateViewLayout(widget, params)
            } catch (_: Exception) {
            }
        }
    }

    private fun getWidgetTextSize(): Float {
        val size = prefs.getInt(Prefs.SIZE, 5).coerceIn(1, 10)
        return 9f + (size - 1) * 2.2f
    }

    private fun getWidgetTypeface(): Typeface {
        return when (prefs.getInt(Prefs.FONT, 0).coerceIn(0, 9)) {
            0 -> Typeface.DEFAULT
            1 -> Typeface.create("sans-serif-thin", Typeface.NORMAL)
            2 -> Typeface.DEFAULT_BOLD
            3 -> Typeface.create("serif", Typeface.NORMAL)
            4 -> Typeface.create("sans-serif-medium", Typeface.NORMAL)
            5 -> Typeface.create("sans-serif-rounded", Typeface.NORMAL)
            6 -> Typeface.MONOSPACE
            7 -> Typeface.create("sans-serif-condensed", Typeface.NORMAL)
            8 -> Typeface.create("casual", Typeface.NORMAL)
            9 -> Typeface.create("cursive", Typeface.NORMAL)
            else -> Typeface.DEFAULT
        }
    }

    private fun applyWidgetSize() {
        clockView?.apply {
            textSize = getWidgetTextSize()
            typeface = getWidgetTypeface()
            requestLayout()
        }

        weatherView?.apply {
            textSize = getWidgetTextSize()
            typeface = getWidgetTypeface()
            requestLayout()
        }

        networkView?.apply {
            textSize = getWidgetTextSize()
            typeface = getWidgetTypeface()
            requestLayout()
        }

        widgetParams?.let {
            try {
                windowManager.updateViewLayout(widget, it)
            } catch (_: Exception) {
            }
        }
    }

    private fun updateNetworkSpeed() {
        val view = networkView ?: return

        if (!prefs.getBoolean("show_network_speed", false)) {
            view.visibility = View.GONE
            resetNetworkCounters()
            return
        }

        try {
            val connectivityManager =
                getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

            val network = connectivityManager.activeNetwork
            if (network == null) {
                view.visibility = View.GONE
                resetNetworkCounters()
                return
            }

            val capabilities =
                connectivityManager.getNetworkCapabilities(network)

            val networkName = when {
                capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true ->
                    "Wi-Fi"

                capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true ->
                    "Ethernet"

                else -> {
                    view.visibility = View.GONE
                    resetNetworkCounters()
                    return
                }
            }

            val properties = connectivityManager.getLinkProperties(network)
            val interfaceName = properties?.interfaceName

            if (interfaceName.isNullOrBlank()) {
                view.text = "$networkName  ↓ —  ↑ — Мбит/с"
                view.visibility = View.VISIBLE
                resetNetworkCounters()
                return
            }

            val rxBytes = TrafficStats.getRxBytes(interfaceName)
            val txBytes = TrafficStats.getTxBytes(interfaceName)
            val now = System.currentTimeMillis()

            if (rxBytes == TrafficStats.UNSUPPORTED.toLong() ||
                txBytes == TrafficStats.UNSUPPORTED.toLong()
            ) {
                view.text = "$networkName  ↓ —  ↑ — Мбит/с"
                view.visibility = View.VISIBLE
                resetNetworkCounters()
                return
            }

            if (interfaceName != previousInterface ||
                previousRxBytes == TrafficStats.UNSUPPORTED.toLong() ||
                previousTxBytes == TrafficStats.UNSUPPORTED.toLong() ||
                previousNetworkSampleTime == 0L
            ) {
                previousInterface = interfaceName
                previousRxBytes = rxBytes
                previousTxBytes = txBytes
                previousNetworkSampleTime = now
                view.text = "$networkName  ↓ 0,0  ↑ 0,0 Мбит/с"
                view.visibility = View.VISIBLE
                return
            }

            val elapsedSeconds =
                ((now - previousNetworkSampleTime).coerceAtLeast(1L)) / 1000.0

            val downloadMbps =
                ((rxBytes - previousRxBytes).coerceAtLeast(0L) * 8.0) /
                    elapsedSeconds / 1_000_000.0

            val uploadMbps =
                ((txBytes - previousTxBytes).coerceAtLeast(0L) * 8.0) /
                    elapsedSeconds / 1_000_000.0

            previousInterface = interfaceName
            previousRxBytes = rxBytes
            previousTxBytes = txBytes
            previousNetworkSampleTime = now

            val symbols = DecimalFormatSymbols(Locale("ru", "RU"))
            val numberFormat = DecimalFormat("0.0", symbols)

            view.text =
                "$networkName  ↓ ${numberFormat.format(downloadMbps)}  " +
                    "↑ ${numberFormat.format(uploadMbps)} Мбит/с"
            view.visibility = View.VISIBLE
        } catch (_: Exception) {
            view.visibility = View.GONE
            resetNetworkCounters()
        }
    }

    private fun resetNetworkCounters() {
        previousInterface = ""
        previousRxBytes = TrafficStats.UNSUPPORTED.toLong()
        previousTxBytes = TrafficStats.UNSUPPORTED.toLong()
        previousNetworkSampleTime = 0L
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

        val signature = parts.joinToString("|") {
            it.first + it.second
        }

        if (signature != lastRenderedSignature) {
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

        view.visibility =
            if (parts.isEmpty()) View.GONE else View.VISIBLE

        updateWeatherRow()
    }

    private fun updateWeatherRow() {
        val row = weatherRow ?: return
        val view = weatherView ?: return

        val showWeather = prefs.getBoolean(Prefs.WEATHER, true)
        val city = prefs.getString(Prefs.CITY, "") ?: ""

        if (!showWeather || city.isBlank()) {
            row.visibility = View.GONE
            loadingSpinner?.setLoading(false)
            return
        }

        row.visibility = View.VISIBLE

        loadingSpinner?.setLoading(isWeatherLoading)

        val text = SpannableStringBuilder()

        if (!isWeatherLoading) {
            text.append(city)
        }

        if (lastWeather.isNotBlank()) {
            if (text.isNotEmpty()) {
                text.append("  ")
            }
            text.append(lastWeather)
        }

        if (lastWeatherIcon.isNotBlank()) {
            if (text.isNotEmpty()) text.append(" ")
            text.append(lastWeatherIcon)
        }

        val color = prefs.getInt(
            Prefs.WEATHER_COLOR,
            Prefs.DEFAULT_WEATHER_COLOR
        )

        if (text.isNotEmpty()) {
            text.setSpan(
                ForegroundColorSpan(color),
                0,
                text.length,
                SpannableStringBuilder.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }

        view.text = text
    }

    private fun loadWeather() {
        val city = prefs.getString(Prefs.CITY, "") ?: ""

        if (city.isBlank()) return
        if (isWeatherLoading) return
        if (city == lastRequestedCity) return

        lastRequestedCity = city
        isWeatherLoading = true
        updateClock()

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
                            "last_weather_source",
                            result.source
                        )
                        .putLong(
                            "last_weather_time",
                            System.currentTimeMillis()
                        )
                        .apply()
                }
            } catch (_: Exception) {
            } finally {
                handler.post {
                    isWeatherLoading = false
                    updateClock()
                }
            }
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)

        loadingSpinner?.setLoading(false)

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

private class LoadingSpinnerView(
    context: Context
) : View(context) {

    private val density =
        resources.displayMetrics.density

    private val strokeWidth = 3.5f * density

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(165, 255, 255, 255)
        style = Paint.Style.STROKE
        strokeWidth = this@LoadingSpinnerView.strokeWidth
        strokeCap = Paint.Cap.ROUND
    }

    private val rect = RectF()
    private var rotationAngle = 0f
    private var animator: ValueAnimator? = null

    fun setLoading(loading: Boolean) {
        visibility = if (loading) VISIBLE else GONE

        if (loading) {
            if (animator == null) {
                val newAnimator = ValueAnimator.ofFloat(0f, 360f).apply {
                    duration = 900L
                    repeatCount = ValueAnimator.INFINITE
                    interpolator = LinearInterpolator()

                    addUpdateListener {
                        rotationAngle = it.animatedValue as Float
                        invalidate()
                    }
                }

                animator = newAnimator
                newAnimator.start()
            }
        } else {
            animator?.cancel()
            animator = null
            rotationAngle = 0f
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val inset = strokeWidth / 2f + 1f

        rect.set(
            inset,
            inset,
            width - inset,
            height - inset
        )

        canvas.drawArc(
            rect,
            rotationAngle,
            285f,
            false,
            paint
        )
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }
}
