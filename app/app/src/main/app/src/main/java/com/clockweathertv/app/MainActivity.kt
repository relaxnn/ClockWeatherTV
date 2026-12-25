
package com.clockweathertv.app

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.graphics.Color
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

    private fun dp(value: Int) =
        (value * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = Prefs.get(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(36), dp(28), dp(36), dp(28))
            setBackgroundColor(Color.rgb(17, 24, 39))
        }

        val title = TextView(this).apply {
            text = "Часы и погода"
            textSize = 30f
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, dp(8))
        }

        val subtitle = TextView(this).apply {
            text = "Настройки виджета для Android TV"
            textSize = 17f
            setTextColor(Color.LTGRAY)
            setPadding(0, 0, 0, dp(24))
        }

        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        fun heading(text: String) {
            content.addView(TextView(this).apply {
                this.text = text
                textSize = 20f
                setTextColor(Color.rgb(120, 190, 255))
                setPadding(0, dp(18), 0, dp(8))
            })
        }

        fun check(text: String, key: String, default: Boolean) {
            val item = CheckBox(this).apply {
                this.text = text
                textSize = 18f
                setTextColor(Color.WHITE)
                isChecked = prefs.getBoolean(key, default)
                isFocusable = true
                setOnCheckedChangeListener { _, checked ->
                    prefs.edit().putBoolean(key, checked).apply()
                }
            }
            content.addView(item)
        }

        heading("Отображение")
        check("Показывать часы", Prefs.CLOCK, true)
        check("Показывать дату", Prefs.DATE, true)
        check("Показывать погоду", Prefs.WEATHER, true)

        heading("Размер виджета")

        val sizeSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                sizes
            )
            setSelection(prefs.getInt(Prefs.SIZE, 2).coerceIn(0, 4))
            isFocusable = true
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: AdapterView<*>?) {}

                override fun onItemSelected(
                    parent: AdapterView<*>?,
                    view: View?,
                    position: Int,
                    id: Long
                ) {
                    prefs.edit().putInt(Prefs.SIZE, position).apply()
                    sendRefresh()
                }
            }
        }
        content.addView(sizeSpinner)

        heading("Расположение")

        val positions = listOf(
            "Слева вверху",
            "По центру вверху",
            "Справа вверху",
            "Слева внизу",
            "По центру снизу",
            "Справа внизу"
        )

        val positionSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                positions
            )
            setSelection(prefs.getInt(Prefs.POSITION, 0).coerceIn(0, 5))
            isFocusable = true
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: AdapterView<*>?) {}

                override fun onItemSelected(
                    parent: AdapterView<*>?,
                    view: View?,
                    position: Int,
                    id: Long
                ) {
                    prefs.edit().putInt(Prefs.POSITION, position).apply()
                    sendRefresh()
                }
            }
        }
        content.addView(positionSpinner)

        heading("Управление")

        val start = Button(this).apply {
            text = "Включить виджет"
            textSize = 18f
            isFocusable = true
            setOnClickListener {
                if (Settings.canDrawOverlays(this@MainActivity)) {
                    OverlayService.start(this@MainActivity)
                } else {
                    val intent = Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                    startActivity(intent)
                }
            }
        }

        val stop = Button(this).apply {
            text = "Выключить виджет"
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
        root.addView(scroll)

        setContentView(root)
    }

    private fun sendRefresh() {
        sendBroadcast(Intent("com.clockweathertv.app.REFRESH_WIDGET"))
    }
}
