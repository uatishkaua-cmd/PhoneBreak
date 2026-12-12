package com.example.phonebreak

import android.content.Context

object Prefs {
    private fun p(c: Context) = c.getSharedPreferences("prefs", Context.MODE_PRIVATE)

    fun interval(c: Context) = p(c).getInt("interval", 45)          // хвилини, 1..120
    fun setInterval(c: Context, v: Int) = p(c).edit().putInt("interval", v).apply()

    fun breakLen(c: Context) = p(c).getInt("break", 15)             // хвилини, 1..60
    fun setBreakLen(c: Context, v: Int) = p(c).edit().putInt("break", v).apply()

    fun allowSkip(c: Context) = p(c).getBoolean("skip", true)
    fun setAllowSkip(c: Context, v: Boolean) = p(c).edit().putBoolean("skip", v).apply()

    fun enabled(c: Context) = p(c).getBoolean("enabled", false)
    fun setEnabled(c: Context, v: Boolean) = p(c).edit().putBoolean("enabled", v).apply()

    fun fmtMin(m: Int): String = when {
        m < 60 -> "$m хв"
        m % 60 == 0 -> "${m / 60} год"
        else -> "${m / 60} год ${m % 60} хв"
    }
}
