package com.example.phonebreak

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class BreakService : Service() {

    companion object {
        const val ACTION_TEST = "com.example.phonebreak.TEST"
        private const val CHANNEL = "break_channel"
        private const val NOTIF_ID = 1
    }

    private val handler = Handler(Looper.getMainLooper())
    private var usedMs = 0L            // скільки екран був увімкнений з останньої перерви
    private var lastTick = 0L
    private var screenOn = true
    private var screenOffAt = 0L
    private var overlay: View? = null
    private var countdown: TextView? = null
    private var breakEnd = 0L
    private var lastNotifText = ""
    private var receiverRegistered = false

    private val loop = object : Runnable {
        override fun run() {
            tick()
            handler.postDelayed(this, 1000)
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val now = SystemClock.elapsedRealtime()
            when (i.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    tick()
                    screenOn = false
                    screenOffAt = now
                }
                Intent.ACTION_SCREEN_ON -> {
                    // якщо екран був вимкнений не менше ніж тривалість перерви — це вже була перерва
                    if (screenOffAt > 0 && overlay == null &&
                        now - screenOffAt >= Prefs.breakLen(c) * 60_000L
                    ) {
                        usedMs = 0
                    }
                    screenOn = true
                    lastTick = now
                    tick()
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createChannel()
        val n = buildNotification("Працює")
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, n)
        }

        if (!receiverRegistered) {
            val f = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
            }
            registerReceiver(receiver, f)
            receiverRegistered = true
            val pm = getSystemService(POWER_SERVICE) as PowerManager
            screenOn = pm.isInteractive
            lastTick = SystemClock.elapsedRealtime()
            handler.post(loop)
        }

        if (intent?.action == ACTION_TEST) startBreak()
        return START_STICKY
    }

    private fun tick() {
        val now = SystemClock.elapsedRealtime()
        if (overlay != null) {
            val left = breakEnd - now
            if (left <= 0) endBreak() else countdown?.text = fmtClock(left)
        } else if (screenOn) {
            usedMs += now - lastTick
            if (usedMs >= Prefs.interval(this) * 60_000L) startBreak()
        }
        lastTick = now
        updateNotification()
    }

    private fun startBreak() {
        if (overlay != null) return
        if (!Settings.canDrawOverlays(this)) {
            usedMs = 0
            return
        }
        val dur = Prefs.breakLen(this)
        breakEnd = SystemClock.elapsedRealtime() + dur * 60_000L

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#F2101820"))
            setPadding(64, 64, 64, 64)
        }
        val title = TextView(this).apply {
            text = "Ви за телефоном понад ${Prefs.fmtMin(Prefs.interval(this@BreakService))}.\nЗробіть перерву ${Prefs.fmtMin(dur)}."
            textSize = 24f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        val timer = TextView(this).apply {
            text = fmtClock(dur * 60_000L)
            textSize = 64f
            setTextColor(Color.parseColor("#7CE0A3"))
            gravity = Gravity.CENTER
            setPadding(0, 48, 0, 48)
        }
        root.addView(title)
        root.addView(timer)
        if (Prefs.allowSkip(this)) {
            val skip = Button(this).apply {
                text = "Пропустити"
                setOnClickListener {
                    removeOverlay()
                    usedMs = 0
                }
            }
            root.addView(skip)
        }
        countdown = timer

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        try {
            (getSystemService(WINDOW_SERVICE) as WindowManager).addView(root, lp)
            overlay = root
            vibrate(400)
        } catch (e: Exception) {
            countdown = null
            usedMs = 0
        }
    }

    private fun endBreak() {
        removeOverlay()
        usedMs = 0
        vibrate(250)
    }

    private fun removeOverlay() {
        overlay?.let {
            try {
                (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(it)
            } catch (_: Exception) {
            }
        }
        overlay = null
        countdown = null
    }

    @Suppress("DEPRECATION")
    private fun vibrate(ms: Long) {
        val v = getSystemService(VIBRATOR_SERVICE) as Vibrator
        v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    private fun fmtClock(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        return "%02d:%02d".format(s / 60, s % 60)
    }

    private fun createChannel() {
        val ch = NotificationChannel(CHANNEL, "Нагадування про перерви", NotificationManager.IMPORTANCE_LOW)
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(ch)
    }

    private fun buildNotification(text: String): Notification {
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL)
            .setContentTitle("Перерва")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification() {
        val text = if (overlay != null) {
            "Триває перерва"
        } else {
            val leftMin = ((Prefs.interval(this) * 60_000L - usedMs) / 60_000L + 1).coerceAtLeast(1)
            "До перерви: ~${Prefs.fmtMin(leftMin.toInt())}"
        }
        if (text != lastNotifText) {
            lastNotifText = text
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
                .notify(NOTIF_ID, buildNotification(text))
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(loop)
        if (receiverRegistered) {
            unregisterReceiver(receiver)
            receiverRegistered = false
        }
        removeOverlay()
        super.onDestroy()
    }
}
