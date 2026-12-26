package com.clockweathertv.app

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*
import java.util.Locale
import java.util.Date
import java.util.TimeZone
import java.text.SimpleDateFormat
import java.util.concurrent.Executors

class MainActivity : Activity() {

    private lateinit var prefs: android.content.SharedPreferences
    private lateinit var cityInput: EditText
    private lateinit var cityStatus: TextView
    private lateinit var sizeLabel: TextView

    private val executor = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private var locationManager: LocationManager? = null
    private var locationListener: LocationListener? = null
    private var waitingForOverlayPermission = false

    private val colors = intArrayOf(
        Color.WHITE,
        Color.YELLOW,
        Color.CYAN,
        Color.GREEN,
        Color.RED,
        0xFFFF9800.toInt()
    )

    private val colorNames = arrayOf(
        "Белый",
        "Жёлтый",
        "Голубой",
        "Зелёный",
        "Красный",
        "Оранжевый"
    )

    private val fontNames = arrayOf(
        "Стандартный",
        "Тонкий",
        "Жирный",
        "Классический",
        "Современный",
        "Округлый",
        "Моноширинный",
        "Узкий",
        "С засечками",
        "Рукописный"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs.get(this)
        locationManager =
            getSystemService(Context.LOCATION_SERVICE) as LocationManager
        buildInterface()
    }

    override fun onResume() {
        super.onResume()

        if (waitingForOverlayPermission) {
            waitingForOverlayPermission = false

            if (Settings.canDrawOverlays(this)) {
                prefs.edit()
                    .putBoolean("widget_enabled", true)
                    .apply()
                OverlayService.start(this)
                showMessage("Разрешение получено. Виджет запускается")
            } else {
                showMessage("Разрешение не предоставлено")
            }
        }
    }

    private fun focusOverlay(): GradientDrawable {
        return GradientDrawable().apply {
            setColor(Color.TRANSPARENT)
            setStroke(4, Color.WHITE)
            cornerRadius = 12f
        }
    }

    private fun applyFocus(view: View) {
        view.isFocusable = true
        view.isFocusableInTouchMode = true

        view.setOnFocusChangeListener { focusedView, hasFocus ->
            focusedView.foreground =
                if (hasFocus) focusOverlay() else null
        }
    }

    private fun buildInterface() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(22, 18, 22, 22)
            setBackgroundColor(Color.rgb(20, 25, 35))
            isFocusable = false
            isFocusableInTouchMode = false
            descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        }

        val scroll = ScrollView(this).apply {
            isFocusable = false
            isFocusableInTouchMode = false
            descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        }

        scroll.addView(root)

        root.addView(TextView(this).apply {
            text = "ЧАСЫ И ПОГОДА"
            textSize = 25f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(8, 12, 8, 12)
        })

        addText(root, "Настройки отображения")
        addCheckBox(root, "Показывать часы", Prefs.CLOCK, true)
        addCheckBox(root, "Показывать дату", Prefs.DATE, true)
        addCheckBox(root, "Показывать погоду и город", Prefs.WEATHER, true)
        addCheckBox(root, "Показывать скорость интернета", "show_network_speed", false)

        addText(root, "Размер виджета")
        addSizeSlider(root)

        addText(root, "Шрифт виджета")
        addSpinner(
            root,
            fontNames,
            Prefs.FONT,
            0
        )

        addText(root, "Расположение")
        addSpinner(
            root,
            arrayOf(
                "Слева вверху",
                "По центру вверху",
                "Справа вверху",
                "Слева внизу",
                "По центру снизу",
                "Справа внизу"
            ),
            Prefs.POSITION,
            0
        )

        addText(root, "Формат даты")
        val dateLocale = Locale("ru", "RU")
        val moscowTimeZone = TimeZone.getTimeZone("Europe/Moscow")
        val now = Date()

        val dateFormats = arrayOf(
            SimpleDateFormat("dd.MM.yyyy", dateLocale),
            SimpleDateFormat("dd MMMM yyyy", dateLocale),
            SimpleDateFormat("EEEE, dd MMMM", dateLocale),
            SimpleDateFormat("EEEE, dd MMMM yyyy 'г.'", dateLocale),
            SimpleDateFormat("dd-MM-yyyy", dateLocale)
        )

        dateFormats.forEach {
            it.timeZone = moscowTimeZone
        }

        val dateOptions = dateFormats.map {
            it.format(now)
        }.toTypedArray()

        addSpinner(
            root,
            dateOptions,
            Prefs.DATE_FORMAT,
            0
        )

        addText(root, "Цвет часов")
        addColorSpinner(
            root,
            Prefs.CLOCK_COLOR,
            Prefs.DEFAULT_CLOCK_COLOR
        )

        addText(root, "Цвет даты")
        addColorSpinner(
            root,
            Prefs.DATE_COLOR,
            Prefs.DEFAULT_DATE_COLOR
        )

        addText(root, "Цвет погоды")
        addColorSpinner(
            root,
            Prefs.WEATHER_COLOR,
            Prefs.DEFAULT_WEATHER_COLOR
        )

        addText(root, "Источник погоды")
        addSpinner(
            root,
            arrayOf(
                "Open-Meteo",
                "7Timer!"
            ),
            Prefs.WEATHER_SOURCE,
            0
        )

        addText(root, "Город и погода")

        cityInput = EditText(this).apply {
            hint = "Введите название города"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.LTGRAY)
            textSize = 20f
            setSingleLine(true)
            inputType =
                android.text.InputType.TYPE_CLASS_TEXT or
                    android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES

            imeOptions = EditorInfo.IME_ACTION_DONE
            setPadding(20, 20, 20, 20)
            gravity = Gravity.START or Gravity.CENTER_VERTICAL

            setBackgroundColor(Color.rgb(40, 48, 62))

            isFocusable = true
            isFocusableInTouchMode = true
            showSoftInputOnFocus = true
            setText(prefs.getString(Prefs.CITY, "") ?: "")
        }

        root.addView(
            cityInput,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                76
            ).apply {
                bottomMargin = 10
            }
        )

        addButton(root, "Ввести город / Открыть клавиатуру") {
            cityInput.requestFocus()
            cityInput.setSelection(cityInput.text.length)
            val imm = getSystemService(
                INPUT_METHOD_SERVICE
            ) as InputMethodManager

            imm.showSoftInput(
                cityInput,
                InputMethodManager.SHOW_FORCED
            )
        }

        addButton(root, "Сохранить город") {
            val city = cityInput.text.toString().trim()
            if (city.isBlank()) {
                showMessage("Введите название города")
            } else {
                prefs.edit()
                    .putString(Prefs.CITY, city)
                    .putBoolean(Prefs.AUTO_CITY, false)
                    .apply()

                cityStatus.text = "Выбран город: $city"

                sendRefresh()
                showMessage("Город сохранён")
            }
        }

        addButton(root, "Определить город автоматически") {
            startAutomaticCityDetection()
        }

        cityStatus = TextView(this).apply {
            textSize = 14f
            setTextColor(Color.LTGRAY)
            setPadding(4, 8, 4, 12)

            text = if (prefs.getBoolean(Prefs.AUTO_CITY, false)) {
                "Автоматический выбор города включён"
            } else {
                "Используется ручной выбор города"
            }
        }

        root.addView(cityStatus)
        addText(root, "Управление виджетом")

        addButton(root, "Включить виджет") {
            if (Settings.canDrawOverlays(this)) {
                prefs.edit()
                    .putBoolean("widget_enabled", true)
                    .apply()

                OverlayService.start(this)
                showMessage("Виджет запускается")
            } else {
                waitingForOverlayPermission = true
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION
                ).apply {
                    data = android.net.Uri.parse("package:$packageName")
                }

                startActivity(intent)

                showMessage(
                    "Разрешите отображение поверх других приложений"
                )
            }
        }

        addButton(root, "Выключить виджет") {
            prefs.edit()
                .putBoolean("widget_enabled", false)
                .apply()

            OverlayService.stop(this)
            showMessage("Виджет выключен")
        }

        setContentView(scroll)
    }

    private fun addSizeSlider(parent: LinearLayout) {
        sizeLabel = TextView(this).apply {
            textSize = 17f
            setTextColor(Color.WHITE)
            setPadding(4, 4, 4, 4)
        }

        parent.addView(sizeLabel)

        val slider = SeekBar(this).apply {
            max = 9
            progress = (
                prefs.getInt(Prefs.SIZE, 5) - 1
            ).coerceIn(0, 9)

            isFocusable = true
            isFocusableInTouchMode = true
        }

        fun updateLabel(value: Int) {
            sizeLabel.text = "Размер: $value из 10"
        }

        updateLabel(slider.progress + 1)
        applyFocus(slider)

        slider.setOnSeekBarChangeListener(
            object : SeekBar.OnSeekBarChangeListener {

                override fun onProgressChanged(
                    seekBar: SeekBar?,
                    progress: Int,
                    fromUser: Boolean
                ) {
                    val value = progress + 1
                    updateLabel(value)

                    if (fromUser) {
                        prefs.edit()
                            .putInt(Prefs.SIZE, value)
                            .apply()

                        sendRefresh()
                    }
                }

                override fun onStartTrackingTouch(
                    seekBar: SeekBar?
                ) {
                }

                override fun onStopTrackingTouch(
                    seekBar: SeekBar?
                ) {
                    sendRefresh()
                }
            }
        )

        parent.addView(
            slider,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                65
            )
        )
    }

    private fun addText(parent: LinearLayout, value: String) {
        parent.addView(TextView(this).apply {
            text = value
            textSize = 18f
            setTextColor(0xFF80CBC4.toInt())
            setPadding(4, 18, 4, 8)
        })
    }

    private fun addCheckBox(
        parent: LinearLayout,
        label: String,
        key: String,
        defaultValue: Boolean
    ) {
        val checkBox = CheckBox(this).apply {
            text = label
            textSize = 17f
            setTextColor(Color.WHITE)
            isChecked = prefs.getBoolean(key, defaultValue)

            setPadding(10, 10, 10, 10)
            applyFocus(this)

            setOnCheckedChangeListener { _, checked ->
                prefs.edit().putBoolean(key, checked).apply()
                sendRefresh()
            }
        }

        parent.addView(checkBox)
    }

    private fun addSpinner(
        parent: LinearLayout,
        items: Array<String>,
        key: String,
        defaultValue: Int
    ) {
        val spinner = Spinner(this)

        spinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            items
        )

        spinner.setSelection(
            prefs.getInt(key, defaultValue).coerceIn(items.indices)
        )

        applyFocus(spinner)

        spinner.onItemSelectedListener =
            object : AdapterView.OnItemSelectedListener {

                override fun onNothingSelected(parent: AdapterView<*>?) {}

                override fun onItemSelected(
                    parent: AdapterView<*>?,
                    view: View?,
                    position: Int,
                    id: Long
                ) {
                    prefs.edit().putInt(key, position).apply()
                    sendRefresh()
                }
            }

        parent.addView(
            spinner,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                65
            )
        )
    }

    private fun addColorSpinner(
        parent: LinearLayout,
        key: String,
        defaultColor: Int
    ) {
        val spinner = Spinner(this)

        spinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            colorNames
        )

        val savedColor = prefs.getInt(key, defaultColor)
        val selected = colors.indexOf(savedColor)

        spinner.setSelection(if (selected >= 0) selected else 0)

        applyFocus(spinner)

        spinner.onItemSelectedListener =
            object : AdapterView.OnItemSelectedListener {

                override fun onNothingSelected(parent: AdapterView<*>?) {}

                override fun onItemSelected(
                    parent: AdapterView<*>?,
                    view: View?,
                    position: Int,
                    id: Long
                ) {
                    prefs.edit()
                        .putInt(key, colors[position])
                        .apply()

                    sendRefresh()
                }
            }

        parent.addView(
            spinner,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                65
            )
        )
    }

    private fun addButton(
        parent: LinearLayout,
        label: String,
        action: () -> Unit
    ) {
        val button = Button(this).apply {
            text = label
            textSize = 17f
            isAllCaps = false
            isFocusable = true
            isFocusableInTouchMode = true
            setTextColor(Color.WHITE)
            setPadding(16, 14, 16, 14)

            applyFocus(this)

            setOnClickListener {
                action()
            }
        }

        parent.addView(
            button,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = 8
                bottomMargin = 8
            }
        )
    }

    private fun sendRefresh() {
        sendBroadcast(
            Intent(OverlayService.ACTION_REFRESH)
                .setPackage(packageName)
        )
    }

    private fun startAutomaticCityDetection() {
        val fineGranted =
            checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED

        val coarseGranted =
            checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED

        if (!fineGranted && !coarseGranted) {
            requestPermissions(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                ),
                LOCATION_REQUEST
            )
            return
        }

        detectCity()
    }

    private fun detectCity() {
        val manager = locationManager ?: return

        cityStatus.text = "Определяем местоположение..."

        try {
            val providers = manager.getProviders(true)
            var lastLocation: Location? = null

            for (provider in providers) {
                val location = try {
                    manager.getLastKnownLocation(provider)
                } catch (_: Exception) {
                    null
                }

                if (
                    location != null &&
                    (lastLocation == null ||
                        location.time > lastLocation.time)
                ) {
                    lastLocation = location
                }
            }

            if (lastLocation != null) {
                resolveCity(lastLocation)
                return
            }

            requestLocation(manager)
        } catch (_: Exception) {
            cityStatus.text =
                "Не удалось получить местоположение. Введите город вручную"
        }
    }

    private fun requestLocation(manager: LocationManager) {
        if (
            checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) !=
                PackageManager.PERMISSION_GRANTED &&
            checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) !=
                PackageManager.PERMISSION_GRANTED
        ) {
            cityStatus.text = "Нет разрешения на определение местоположения"
            return
        }

        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                try {
                    manager.removeUpdates(this)
                } catch (_: Exception) {
                }

                locationListener = null
                resolveCity(location)
            }
        }

        locationListener = listener

        try {
            var requested = false

            for (provider in manager.getProviders(true)) {
                try {
                    manager.requestLocationUpdates(
                        provider,
                        1000L,
                        0f,
                        listener,
                        Looper.getMainLooper()
                    )
                    requested = true
                } catch (_: Exception) {
                }
            }

            if (!requested) {
                cityStatus.text =
                    "Местоположение недоступно. Введите город вручную"
                return
            }

            handler.postDelayed({
                if (locationListener === listener) {
                    try {
                        manager.removeUpdates(listener)
                    } catch (_: Exception) {
                    }

                    locationListener = null
                    cityStatus.text =
                        "Не удалось определить город. Попробуйте ещё раз или введите его вручную"
                }
            }, 20000L)

        } catch (_: SecurityException) {
            cityStatus.text = "Нет разрешения на местоположение"
        }
    }

    private fun resolveCity(location: Location) {
        executor.execute {
            var city = ""

            try {
                if (Geocoder.isPresent()) {
                    @Suppress("DEPRECATION")
                    val addresses = Geocoder(
                        this,
                        Locale("ru", "RU")
                    ).getFromLocation(
                        location.latitude,
                        location.longitude,
                        1
                    )

                    if (!addresses.isNullOrEmpty()) {
                        val address = addresses[0]
                        city = address.locality
                            ?: address.subAdminArea
                            ?: address.adminArea
                            ?: ""
                    }
                }
            } catch (_: Exception) {
            }

            runOnUiThread {
                if (city.isNotBlank()) {
                    prefs.edit()
                        .putString(Prefs.CITY, city)
                        .putFloat(
                            Prefs.CITY_LAT,
                            location.latitude.toFloat()
                        )
                        .putFloat(
                            Prefs.CITY_LON,
                            location.longitude.toFloat()
                        )
                        .putBoolean(Prefs.AUTO_CITY, true)
                        .apply()

                    cityInput.setText(city)
                    cityStatus.text = "Автоматически выбран город: $city"

                    sendRefresh()
                    showMessage("Город определён")
                } else {
                    cityStatus.text =
                        "Не удалось определить название города. Введите город вручную"
                }
            }
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(
            requestCode,
            permissions,
            grantResults
        )

        if (requestCode == LOCATION_REQUEST) {
            if (
                grantResults.any {
                    it == PackageManager.PERMISSION_GRANTED
                }
            ) {
                detectCity()
            } else {
                cityStatus.text =
                    "Разрешение не предоставлено. Можно ввести город вручную"
            }
        }
    }

    private fun showMessage(message: String) {
        Toast.makeText(
            this,
            message,
            Toast.LENGTH_LONG
        ).show()
    }

    override fun onDestroy() {
        locationListener?.let {
            try {
                locationManager?.removeUpdates(it)
            } catch (_: Exception) {
            }
        }

        executor.shutdownNow()
        handler.removeCallbacksAndMessages(null)

        super.onDestroy()
    }

    companion object {
        private const val LOCATION_REQUEST = 100
    }
}
