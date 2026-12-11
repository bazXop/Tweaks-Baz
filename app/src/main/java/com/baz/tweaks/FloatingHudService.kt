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
import kotlin.math.roundToInt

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
    private var timeStatsEnabled = false

    // Fallback (Android 8-10)
    private var lastFlipCount: Long = -1L
    private var lastTimeMs: Long = 0L

    private val avgFpsRegex = Regex("averageFPS\\s*=\\s*([0-9]+(?:\\.[0-9]+)?)")
    private val parcelRegex = Regex("Parcel\\(([^)]+)\\)")
    private val hexTokenRegex = Regex("\\b[0-9a-fA-F]{8}\\b")

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        isHidden = false
        startForegroundNotification()
        setupOverlay()
        startRealFpsLoop()
    }

    private fun startRealFpsLoop() {
        executor = Executors.newSingleThreadScheduledExecutor()
        executor?.scheduleAtFixedRate({
            if (!isRunning || isHidden) return@scheduleAtFixedRate

            if (engineMode == EngineMode.NONE || engineMode == EngineMode.SHIZUKU_NO_PERM) {
                engineMode = ShellManager.detectMode()
            }

            if (engineMode != EngineMode.ROOT && engineMode != EngineMode.SHIZUKU) {
                updateHudText("NO ENGINE", Color.parseColor("#FF1744"))
                return@scheduleAtFixedRate
            }

            // Enable SurfaceFlinger timestats once
            if (!timeStatsEnabled) {
                ShellManager.executeCommand(engineMode, "dumpsys SurfaceFlinger --timestats -clear -enable")
                timeStatsEnabled = true
                return@scheduleAtFixedRate
            }

            // Method 1: Android 11-17 official SurfaceFlinger timestats
            val statsOut = ShellManager.executeCommand(
                engineMode,
                "dumpsys SurfaceFlinger --timestats -dump -clear | grep -m 1 'averageFPS'"
            )
            val fpsMatch = avgFpsRegex.find(statsOut)

            val fps: Int? = if (fpsMatch != null) {
                fpsMatch.groupValues[1].toFloatOrNull()?.roundToInt()?.coerceIn(0, 240)
            } else {
                // Method 2: Fallback for older Android 8-10
                readFallbackFlipFps(engineMode)
            }

            if (fps != null) {
                val color = when {
                    fps >= 55 -> Color.parseColor("#00E676") // Neon Green
                    fps >= 35 -> Color.parseColor("#FFAB00") // Amber
                    else -> Color.parseColor("#FF1744")      // Red
                }
                updateHudText("$fps FPS", color)
            }
        }, 0, 1000, TimeUnit.MILLISECONDS)
    }

    private fun readFallbackFlipFps(mode: EngineMode): Int? {
        val output = ShellManager.executeCommand(mode, "service call SurfaceFlinger 1013")
        val nowMs = System.currentTimeMillis()
        val insideParcel = parcelRegex.find(output)?.groupValues?.get(1) ?: return null
        val tokens = hexTokenRegex.findAll(insideParcel).map { it.value }.toList()
        if (tokens.isEmpty()) return null
        val targetHex = if (tokens.size >= 2 && tokens[0] == "00000000") tokens[1] else tokens[0]
        val flipCount = targetHex.toLongOrNull(16) ?: return null

        var calculated: Int? = null
        if (lastFlipCount >= 0L && nowMs > lastTimeMs) {
            val deltaFrames = flipCount - lastFlipCount
            val deltaMs = nowMs - lastTimeMs
            if (deltaFrames >= 0L) {
                calculated = ((deltaFrames * 1000L) / deltaMs).toInt().coerceIn(0, 240)
            }
        }
        lastFlipCount = flipCount
        lastTimeMs = nowMs
        return calculated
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
        if (!hidden) {
            timeStatsEnabled = false
            lastFlipCount = -1L
        }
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
