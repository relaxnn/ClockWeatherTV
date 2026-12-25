
package com.clockweathertv.app

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.graphics.Color
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*

class MainActivity : Activity() {

    private val sizes = listOf(
        "Совсем маленький",
        "Маленький",
        "Средний",
        "Большой",
        "Очень большой"
    )

    private val positions = listOf(
        "Слева вверху",
        "По центру вверху",
        "Справа вверху",
        "Слева внизу",
        "По центру снизу",
        "Справа внизу"
    )

    private val languages = listOf(
        "Русский",
        "Українська",
        "English",
        "Deutsch",
        "Nederlands",
        "Français",
        "Español"
    )

    private val languageCodes =
        listOf("ru", "uk", "en", "de", "nl", "fr", "es")

    private val dateFormats = listOf(
        "24.12.2026",
        "24 декабря 2026",
        "Четверг, 24 декабря",
        "Четверг, 24 декабря 2026 г.",
        "24-12-2026"
    )

    private val colorNames = listOf(
        "Белый",
        "Жёлтый",
        "Голубой",
        "Зелёный",
        "Красный",
        "Оранжевый"
    )

    private val colors = intArrayOf(
        Color.WHITE,
        Color.YELLOW,
        Color.CYAN,
        Color.GREEN,
        Color.RED,
        0xFFFF9800.toInt()
    )

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
    }

    override fun onResume() {
        super.onResume()
        if (Settings.canDrawOverlays(this)) {
            // Разрешение проверяется перед запуском виджета
        }
    }

    private fun buildScreen() {
        val prefs = Prefs.get(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(32), dp(24), dp(32), dp(24))
            setBackgroundColor(Color.rgb(17, 24, 39))
        }

        val title = TextView(this).apply {
            text = "ЧАСЫ И ПОГОДА"
            textSize = 30f
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, dp(6))
        }

        val subtitle = TextView(this).apply {
            text = "Настройки виджета для Android TV"
            textSize = 17f
            setTextColor(Color.LTGRAY)
            setPadding(0, 0, 0, dp(18))
        }

        val scroll = ScrollView(this)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        fun heading(text: String) {
            content.addView(TextView(this).apply {
                this.text = text
                textSize = 21f
                setTextColor(Color.rgb(100, 190, 255))
                setPadding(0, dp(20), 0, dp(8))
            })
        }

        fun addSpinner(
            titleText: String,
            items: List<String>,
            selected: Int,
            onSelected: (Int) -> Unit
        ) {
            heading(titleText)

            val spinner = Spinner(this).apply {
                adapter = ArrayAdapter(
                    this@MainActivity,
                    android.R.layout.simple_spinner_dropdown_item,
                    items
                )
                setSelection(selected.coerceIn(items.indices))
                isFocusable = true
                isFocusableInTouchMode = true

                onItemSelectedListener =
                    object : AdapterView.OnItemSelectedListener {
                        override fun onNothingSelected(
                            parent: AdapterView<*>?
                        ) {}

                        override fun onItemSelected(
                            parent: AdapterView<*>?,
                            view: View?,
                            position: Int,
                            id: Long
                        ) {
                            onSelected(position)
                        }
                    }
            }

            content.addView(
                spinner,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(58)
                )
            )
        }

        fun addCheck(
            text: String,
            key: String,
            defaultValue: Boolean
        ) {
            val check = CheckBox(this).apply {
                this.text = text
                textSize = 18f
                setTextColor(Color.WHITE)
                isChecked = prefs.getBoolean(key, defaultValue)
                isFocusable = true

                setOnCheckedChangeListener { _, checked ->
                    prefs.edit().putBoolean(key, checked).apply()
                    refreshWidget()
                }
            }

            content.addView(check)
        }

        heading("Что показывать")
        addCheck("Часы", Prefs.CLOCK, true)
        addCheck("Дата", Prefs.DATE, true)
        addCheck("Погода", Prefs.WEATHER, true)

        addSpinner(
            "Размер виджета",
            sizes,
            prefs.getInt(Prefs.SIZE, 2)
        ) {
            prefs.edit().putInt(Prefs.SIZE, it).apply()
            refreshWidget()
        }

        addSpinner(
            "Расположение",
            positions,
            prefs.getInt(Prefs.POSITION, 0)
        ) {
            prefs.edit().putInt(Prefs.POSITION, it).apply()
            refreshWidget()
        }

        heading("Город")

        val cityInput = EditText(this).apply {
            hint = "Введите название города"
            textSize = 18f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.LTGRAY)
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT
            setText(prefs.getString(Prefs.CITY, "") ?: "")
            isFocusable = true
        }

        content.addView(cityInput)

        val saveCity = Button(this).apply {
            text = "Сохранить город"
            isFocusable = true

            setOnClickListener {
                val city = cityInput.text.toString().trim()

                if (city.isNotBlank()) {
                    prefs.edit()
                        .putString(Prefs.CITY, city)
                        .apply()

                    refreshWidget()
                    Toast.makeText(
                        this@MainActivity,
                        "Город сохранён",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    Toast.makeText(
                        this@MainActivity,
                        "Введите название города",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }

        content.addView(saveCity)

        addSpinner(
            "Язык",
            languages,
            languageCodes.indexOf(
                prefs.getString(Prefs.LANGUAGE, "ru")
            ).coerceAtLeast(0)
        ) {
            prefs.edit()
                .putString(Prefs.LANGUAGE, languageCodes[it])
                .apply()
            refreshWidget()
        }

        addSpinner(
            "Формат даты",
            dateFormats,
            prefs.getInt(Prefs.DATE_FORMAT, 0)
        ) {
            prefs.edit().putInt(Prefs.DATE_FORMAT, it).apply()
            refreshWidget()
        }

        fun addColorSpinner(
            titleText: String,
            key: String,
            defaultColor: Int
        ) {
            val selected = colors.indexOf(
                prefs.getInt(key, defaultColor)
            ).coerceAtLeast(0)

            addSpinner(titleText, colorNames, selected) {
                prefs.edit().putInt(key, colors[it]).apply()
                refreshWidget()
            }
        }

        heading("Цвета")

        addColorSpinner(
            "Цвет часов",
            Prefs.CLOCK_COLOR,
            Color.WHITE
        )

        addColorSpinner(
            "Цвет даты",
            Prefs.DATE_COLOR,
            Color.YELLOW
        )

        addColorSpinner(
            "Цвет погоды",
            Prefs.WEATHER_COLOR,
            Color.CYAN
        )

        heading("Управление")

        val start = Button(this).apply {
            text = "ВКЛЮЧИТЬ ВИДЖЕТ"
            textSize = 18f
            isFocusable = true

            setOnClickListener {
                if (Settings.canDrawOverlays(this@MainActivity)) {
                    OverlayService.start(this@MainActivity)
                } else {
                    try {
                        startActivity(
                            Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:$packageName")
                            )
                        )
                    } catch (_: Exception) {
                        Toast.makeText(
                            this@MainActivity,
                            "Откройте разрешение поверх других приложений в настройках",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }

        val stop = Button(this).apply {
            text = "ВЫКЛЮЧИТЬ ВИДЖЕТ"
            textSize = 18f
            isFocusable = true

            setOnClickListener {
                OverlayService.stop(this@MainActivity)
            }
        }

        content.addView(start)
        content.addView(stop)

        scroll.addView(content)

        root.addView(title)
        root.addView(subtitle)
        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        setContentView(root)
    }

    private fun refreshWidget() {
        sendBroadcast(
            Intent(OverlayService.ACTION_REFRESH)
        )
    }
}
