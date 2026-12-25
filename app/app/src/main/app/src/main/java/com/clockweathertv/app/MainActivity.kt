
package com.clockweathertv.app

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = Color.rgb(15, 20, 35)
        window.navigationBarColor = Color.rgb(15, 20, 35)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(32), dp(28), dp(32), dp(28))
            setBackgroundColor(Color.rgb(15, 20, 35))
            gravity = Gravity.CENTER_VERTICAL
        }

        val title = TextView(this).apply {
            text = "Часы и погода"
            textSize = 30f
            setTextColor(Color.WHITE)
        }

        val subtitle = TextView(this).apply {
            text = "Настройки виджета для Android TV"
            textSize = 17f
            setTextColor(Color.LTGRAY)
            setPadding(0, dp(8), 0, dp(24))
        }

        val start = Button(this).apply {
            text = "Включить виджет"
            textSize = 18f
            isFocusable = true
            setOnClickListener {
                OverlayService.start(this@MainActivity)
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

        root.addView(title)
        root.addView(subtitle)
        root.addView(start)
        root.addView(stop)

        setContentView(root)
    }
}
