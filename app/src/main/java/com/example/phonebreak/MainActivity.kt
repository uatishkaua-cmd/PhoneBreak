package com.example.phonebreak

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var toggle: Button

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(24))
        }

        root.addView(TextView(this).apply {
            text = "Перерва від телефону"
            textSize = 26f
        })
        status = TextView(this).apply {
            textSize = 16f
            setPadding(0, dp(8), 0, dp(8))
        }
        root.addView(status)

        slider(root, { "Нагадувати кожні: ${Prefs.fmtMin(it)}" }, 1, 120, Prefs.interval(this)) {
            Prefs.setInterval(this, it)
        }
        slider(root, { "Тривалість перерви: ${Prefs.fmtMin(it)}" }, 1, 60, Prefs.breakLen(this)) {
            Prefs.setBreakLen(this, it)
        }

        root.addView(Switch(this).apply {
            text = "Дозволити кнопку «Пропустити»"
            isChecked = Prefs.allowSkip(this@MainActivity)
            setPadding(0, dp(16), 0, dp(16))
            setOnCheckedChangeListener { _, v -> Prefs.setAllowSkip(this@MainActivity, v) }
        })

        toggle = Button(this).apply { setOnClickListener { onToggle() } }
        root.addView(toggle)

        root.addView(Button(this).apply {
            text = "Дозвіл: поверх інших вікон"
            setOnClickListener {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                )
            }
        })
        root.addView(Button(this).apply {
            text = "Налаштування батареї (зняти обмеження)"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        })
        root.addView(Button(this).apply {
            text = "Тест: показати перерву зараз"
            setOnClickListener {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    Toast.makeText(this@MainActivity, "Спочатку дай дозвіл «поверх інших вікон»", Toast.LENGTH_LONG).show()
                } else {
                    startForegroundService(
                        Intent(this@MainActivity, BreakService::class.java).setAction(BreakService.ACTION_TEST)
                    )
                    Prefs.setEnabled(this@MainActivity, true)
                    refresh()
                }
            }
        })

        root.addView(TextView(this).apply {
            text = "Для Poco (HyperOS/MIUI): у налаштуваннях застосунку увімкни «Автозапуск» " +
                "і постав економію батареї «Без обмежень», інакше система може вимикати службу."
            textSize = 14f
            setPadding(0, dp(16), 0, 0)
        })

        setContentView(ScrollView(this).apply { addView(root) })
    }

    private fun slider(
        parent: LinearLayout,
        label: (Int) -> String,
        min: Int,
        max: Int,
        cur: Int,
        save: (Int) -> Unit
    ) {
        val tv = TextView(this).apply {
            textSize = 16f
            text = label(cur)
            setPadding(0, dp(16), 0, 0)
        }
        val sb = SeekBar(this).apply {
            this.max = max - min
            progress = cur - min
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    val v = p + min
                    tv.text = label(v)
                    if (fromUser) save(v)
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        parent.addView(tv)
        parent.addView(sb)
    }

    private fun onToggle() {
        if (Prefs.enabled(this)) {
            stopService(Intent(this, BreakService::class.java))
            Prefs.setEnabled(this, false)
        } else {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Спочатку дай дозвіл «поверх інших вікон»", Toast.LENGTH_LONG).show()
                return
            }
            startForegroundService(Intent(this, BreakService::class.java))
            Prefs.setEnabled(this, true)
        }
        refresh()
    }

    private fun refresh() {
        val on = Prefs.enabled(this)
        toggle.text = if (on) "Вимкнути" else "Увімкнути"
        status.text = (if (on) "Працює" else "Вимкнено") +
            if (Settings.canDrawOverlays(this)) "" else "\n⚠ Немає дозволу «поверх інших вікон»"
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }
}
