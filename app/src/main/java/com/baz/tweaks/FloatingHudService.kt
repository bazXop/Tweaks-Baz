package com.baz.tweaks

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

class FloatingHudService : Service() {

    companion object {
        const val ACTION_TOGGLE_HIDE = "com.baz.tweaks.ACTION_TOGGLE_HIDE"
        const val ACTION_SHOW = "com.baz.tweaks.ACTION_SHOW"
        const val ACTION_HIDE = "com.baz.tweaks.ACTION_HIDE"

        @Volatile
        var isRunning: Boolean = false

        @Volatile
        var isHidden: Boolean = false
    }

    private lateinit var windowManager: WindowManager
    private var hudView: TextView? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var executor: ScheduledExecutorService? = null

    private var engineMode: EngineMode = EngineMode.NONE

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        isHidden = false
        startForegroundNotification()
        setupOverlay()
        startRealAppFpsLoop()
    }

    private fun startRealAppFpsLoop() {
        executor = Executors.newSingleThreadScheduledExecutor()
        executor?.scheduleAtFixedRate({
            if (!isRunning || isHidden) return@scheduleAtFixedRate

            if (engineMode == EngineMode.NONE || engineMode == EngineMode.SHIZUKU_NO_PERM) {
                engineMode = ShellManager.detectMode()
            }

            if (engineMode != EngineMode.ROOT && engineMode != EngineMode.SHIZUKU) {
                updateHudText("NO ROOT/SHIZUKU", Color.parseColor("#FF1744"))
                return@scheduleAtFixedRate
            }

            val fps = getForegroundAppFps(engineMode)
            val color = when {
                fps >= 55 -> Color.parseColor("#00E676") // Neon Green
                fps >= 35 -> Color.parseColor("#FFAB00") // Amber
                else -> Color.parseColor("#FF1744")      // Red
            }
            updateHudText("$fps FPS", color)
        }, 0, 1000, TimeUnit.MILLISECONDS)
    }

    private fun getForegroundAppFps(mode: EngineMode): Int {
        // 1. Find currently focused app package & its active SurfaceFlinger layer (preferring SurfaceView for games)
        val script = """
            PKG=${'$'}(dumpsys window | grep -E 'mCurrentFocus' | tail -n 1 | sed -n 's/.* \([a-zA-Z0-9_.]*\)\/.*/\1/p')
            if [ -n "${'$'}PKG" ]; then
                LAYER=${'$'}(dumpsys SurfaceFlinger --list | grep "${'$'}PKG" | grep -i "SurfaceView" | tail -n 1)
                if [ -z "${'$'}LAYER" ]; then
                    LAYER=${'$'}(dumpsys SurfaceFlinger --list | grep "${'$'}PKG" | tail -n 1)
                fi
                if [ -n "${'$'}LAYER" ]; then
                    dumpsys SurfaceFlinger --latency "${'$'}LAYER"
                fi
            fi
        """.trimIndent()

        val output = ShellManager.executeCommand(mode, script)
        val lines = output.lines()
        if (lines.size < 3) return 0

        val timestamps = ArrayList<Long>(128)
        for (i in 1 until lines.size) {
            val parts = lines[i].trim().split(Regex("\\s+"))
            if (parts.size >= 2) {
                val presentTime = parts[1].toLongOrNull() ?: continue
                if (presentTime > 0L && presentTime < Long.MAX_VALUE) {
                    timestamps.add(presentTime)
                }
            }
        }

        if (timestamps.isEmpty()) return 0

        val nowNs = System.nanoTime()
        val latestNs = timestamps.maxOrNull() ?: return 0

        // Agar app static hai aur 1.5 sec se koi naya frame render nahi hua
        if (nowNs - latestNs > 1_500_000_000L) return 0

        val windowStart = latestNs - 1_000_000_000L
        return timestamps.count { it > windowStart }
    }

    private fun updateHudText(text: String, color: Int) {
        mainHandler.post {
            hudView?.text = text
            hudView?.setTextColor(color)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_HIDE -> setHudHidden(true)
            ACTION_SHOW -> setHudHidden(false)
            ACTION_TOGGLE_HIDE -> setHudHidden(!isHidden)
        }
        return START_STICKY
    }

    private fun setHudHidden(hidden: Boolean) {
        isHidden = hidden
        hudView?.visibility = if (hidden) View.GONE else View.VISIBLE
        updateNotification()
    }

    private fun buildNotification(): Notification {
        val channelId = "tweaks_baz_hud"
        val toggleIntent = Intent(this, FloatingHudService::class.java).apply {
            action = ACTION_TOGGLE_HIDE
        }
        val pendingIntent = PendingIntent.getService(
            this,
            0,
            toggleIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val statusText = if (isHidden) "Hidden • Tap to SHOW" else "Visible • Tap to HIDE"

        return Notification.Builder(this, channelId)
            .setContentTitle("FPS Meter")
            .setContentText(statusText)
            .setSmallIcon(android.R.drawable.ic_menu_info_details)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
    }

    private fun startForegroundNotification() {
        val channelId = "tweaks_baz_hud"
        val nm = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            channelId,
            "FPS Meter Overlay",
            NotificationManager.IMPORTANCE_LOW
        )
        nm.createNotificationChannel(channel)

        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(101, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(101, notification)
        }
    }

    private fun updateNotification() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(101, buildNotification())
    }

    private fun setupOverlay() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        val tv = TextView(this).apply {
            text = "-- FPS"
            setTextColor(Color.parseColor("#00E676"))
            textSize = 13f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setPadding(24, 10, 24, 10)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#CC080A0E"))
                cornerRadius = 28f
                setStroke(2, Color.parseColor("#00E5FF"))
            }
        }
        hudView = tv

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40
            y = 120
        }

        var initX = 0
        var initY = 0
        var initTouchX = 0f
        var initTouchY = 0f

        tv.setOnTouchListener { _: View, event: MotionEvent ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initX = params.x
                    initY = params.y
                    initTouchX = event.rawX
                    initTouchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initX + (event.rawX - initTouchX).toInt()
                    params.y = initY + (event.rawY - initTouchY).toInt()
                    windowManager.updateViewLayout(tv, params)
                    true
                }
                else -> false
            }
        }

        windowManager.addView(tv, params)
    }

    override fun onDestroy() {
        isRunning = false
        isHidden = false
        executor?.shutdownNow()
        try {
            hudView?.let { windowManager.removeView(it) }
        } catch (_: Exception) {}
        hudView = null
        super.onDestroy()
    }
}
