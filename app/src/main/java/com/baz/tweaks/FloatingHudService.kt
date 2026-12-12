package com.baz.tweaks

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import kotlinx.coroutines.*

class FloatingHudService : Service() {

    companion object {
        const val ACTION_SHOW = "com.baz.tweaks.ACTION_SHOW_HUD"
        const val ACTION_HIDE = "com.baz.tweaks.ACTION_HIDE_HUD"
        const val ACTION_TOGGLE = "com.baz.tweaks.ACTION_TOGGLE_HUD"
        private const val CHANNEL_ID = "tweaks_baz_fps_hud"
        private const val NOTIF_ID = 101

        @Volatile var isRunning: Boolean = false
        @Volatile var isHidden: Boolean = false
    }

    private var windowManager: WindowManager? = null
    private var hudView: TextView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var fpsJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        createNotificationChannel()
        startForeground(NOTIF_ID, buildNotification())
        setupOverlay()
        startRealFpsLoop()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_HIDE -> setHudVisibility(false)
            ACTION_SHOW -> setHudVisibility(true)
            ACTION_TOGGLE -> setHudVisibility(isHidden)
        }
        return START_STICKY
    }

    private fun setHudVisibility(show: Boolean) {
        isHidden = !show
        hudView?.post {
            hudView?.visibility = if (show) View.VISIBLE else View.GONE
        }
    }

    private fun setupOverlay() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        val tv = TextView(this).apply {
            text = "FPS: --"
            textSize = 13f
            setTextColor(Color.parseColor("#00E676"))
            setPadding(24, 10, 24, 10)
            typeface = android.graphics.Typeface.MONOSPACE
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#CC0A0D12"))
                cornerRadius = 24f
                setStroke(2, Color.parseColor("#00E5FF"))
            }
        }

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40
            y = 140
        }

        tv.setOnTouchListener(object : View.OnTouchListener {
            private var initX = 0
            private var initY = 0
            private var touchX = 0f
            private var touchY = 0f

            override fun onTouch(v: View?, event: MotionEvent): Boolean {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initX = params.x
                        initY = params.y
                        touchX = event.rawX
                        touchY = event.rawY
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        params.x = initX + (event.rawX - touchX).toInt()
                        params.y = initY + (event.rawY - touchY).toInt()
                        windowManager?.updateViewLayout(tv, params)
                        return true
                    }
                }
                return false
            }
        })

        hudView = tv
        layoutParams = params
        windowManager?.addView(tv, params)
    }

    private fun readSurfaceFlingerFrames(mode: EngineMode): Long? {
        val out = ShellManager.executeCommand(mode, "service call SurfaceFlinger 1013")
        val match = Regex("Parcel\\(\\s*([0-9a-fA-F]+)\\s+([0-9a-fA-F]+)").find(out)
        val hex = match?.groupValues?.getOrNull(2) ?: return null
        return hex.toLongOrNull(16)
    }

    private fun startRealFpsLoop() {
        fpsJob?.cancel()
        fpsJob = serviceScope.launch {
            val mode = ShellManager.detectMode()
            var lastFrames: Long? = null
            var lastTime = System.currentTimeMillis()

            while (isActive) {
                if (!isHidden && mode != EngineMode.NONE) {
                    val now = System.currentTimeMillis()
                    val currFrames = readSurfaceFlingerFrames(mode)

                    if (currFrames != null && lastFrames != null) {
                        val dt = (now - lastTime).coerceAtLeast(1L)
                        val df = (currFrames - lastFrames).coerceAtLeast(0L)
                        val realFps = ((df * 1000L) / dt).toInt().coerceIn(0, 144)

                        withContext(Dispatchers.Main) {
                            hudView?.text = "FPS: $realFps"
                            val color = when {
                                realFps >= 55 -> "#00E676"
                                realFps >= 40 -> "#FFAB00"
                                else -> "#FF1744"
                            }
                            hudView?.setTextColor(Color.parseColor(color))
                        }
                    }
                    lastFrames = currFrames
                    lastTime = now
                }
                delay(1000)
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Tweaks Baz FPS Meter",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(ch)
        }
    }

    private fun buildNotification(): Notification {
        val toggleIntent = Intent(this, FloatingHudService::class.java).apply {
            action = ACTION_TOGGLE
        }
        val pi = PendingIntent.getService(
            this, 0, toggleIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        return builder
            .setContentTitle("Tweaks Baz Real FPS Meter")
            .setContentText("Tap to Hide / Show FPS overlay")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        super.onDestroy()
        isRunning = false
        isHidden = false
        fpsJob?.cancel()
        serviceScope.cancel()
        hudView?.let {
            try { windowManager?.removeView(it) } catch (_: Exception) {}
        }
    }
}
