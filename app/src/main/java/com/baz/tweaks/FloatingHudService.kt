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
import android.view.Choreographer
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView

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
    private val handler = Handler(Looper.getMainLooper())

    private var frameCount = 0
    private var lastFpsTime = System.nanoTime()
    private var currentFps = 0

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!isRunning) return
            frameCount++
            val elapsed = frameTimeNanos - lastFpsTime
            if (elapsed >= 1_000_000_000L) {
                currentFps = (frameCount * 1_000_000_000L / elapsed).toInt()
                frameCount = 0
                lastFpsTime = frameTimeNanos
            }
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private val updateRunnable = object : Runnable {
        override fun run() {
            if (!isRunning) return
            if (!isHidden) {
                val t = ShellManager.getTelemetry(this@FloatingHudService)
                val ramPct = if (t.ramTotalMb > 0) (t.ramUsedMb * 100 / t.ramTotalMb).toInt() else 0
                hudView?.text = "FPS: $currentFps  |  ${t.batteryTempC}°C  |  RAM: $ramPct%"
            }
            handler.postDelayed(this, 1000)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        isHidden = false
        startForegroundNotification()
        setupOverlay()
        Choreographer.getInstance().postFrameCallback(frameCallback)
        handler.post(updateRunnable)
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

        val statusText = if (isHidden) "HUD Hidden • Tap to SHOW" else "HUD Visible • Tap to HIDE"

        return Notification.Builder(this, channelId)
            .setContentTitle("Tweaks Baz HUD")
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
            "Tweaks Baz Floating HUD",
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
            text = "FPS: --  |  --°C  |  RAM: --%"
            setTextColor(Color.parseColor("#00E676"))
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setPadding(24, 12, 24, 12)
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
        handler.removeCallbacks(updateRunnable)
        Choreographer.getInstance().removeFrameCallback(frameCallback)
        try {
            hudView?.let { windowManager.removeView(it) }
        } catch (_: Exception) {}
        hudView = null
        super.onDestroy()
    }
}
