package com.baz.tweaks

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import com.topjohnwu.superuser.Shell
import rikka.shizuku.Shizuku
import java.io.BufferedReader
import java.io.InputStreamReader

enum class EngineMode {
    ROOT,
    SHIZUKU,
    SHIZUKU_NO_PERM,
    NONE
}

data class SystemTelemetry(
    val deviceModel: String,
    val hardware: String,
    val androidVersion: String,
    val kernelVersion: String,
    val ramUsedMb: Long,
    val ramTotalMb: Long,
    val batteryTempC: Float,
    val batteryPercent: Int
)

object ShellManager {

    init {
        Shell.enableVerboseLogging = false
        Shell.setDefaultBuilder(
            Shell.Builder.create()
                .setFlags(Shell.FLAG_REDIRECT_STDERR)
                .setTimeout(10)
        )
    }

    fun detectMode(): EngineMode {
        val isRoot = try {
            Shell.getShell().isRoot
        } catch (e: Exception) {
            false
        }
        if (isRoot) return EngineMode.ROOT

        val shizukuRunning = try {
            Shizuku.pingBinder()
        } catch (e: Exception) {
            false
        }

        if (shizukuRunning) {
            return if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                EngineMode.SHIZUKU
            } else {
                EngineMode.SHIZUKU_NO_PERM
            }
        }

        return EngineMode.NONE
    }

    fun executeCommand(mode: EngineMode, command: String): String {
        return when (mode) {
            EngineMode.ROOT -> {
                val res = Shell.cmd(command).exec()
                val out = res.out.joinToString("\n").trim()
                if (res.isSuccess) {
                    if (out.isNotEmpty()) out else "OK (Root executed)"
                } else {
                    "ERR (Code ${res.code}): $out"
                }
            }
            EngineMode.SHIZUKU -> executeShizukuCommand(command)
            EngineMode.SHIZUKU_NO_PERM -> "Error: Shizuku permission grant karo."
            EngineMode.NONE -> "Error: Root ya Shizuku active nahi hai."
        }
    }

    private fun executeShizukuCommand(command: String): String {
        return try {
            val method = Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java
            )
            method.isAccessible = true
            val process = method.invoke(null, arrayOf("sh", "-c", command), null, null) as Process
            val stdout = BufferedReader(InputStreamReader(process.inputStream)).readText().trim()
            val stderr = BufferedReader(InputStreamReader(process.errorStream)).readText().trim()
            val exitCode = process.waitFor()
            if (exitCode == 0) {
                if (stdout.isNotEmpty()) stdout else "OK (Shizuku executed)"
            } else {
                "ERR (Code $exitCode): ${stderr.ifEmpty { stdout }}"
            }
        } catch (e: Exception) {
            "Shizuku Exec Error: ${e.message}"
        }
    }

    fun applyAnimationScale(mode: EngineMode, scale: String): String {
        val cmd = "settings put global window_animation_scale $scale && " +
                  "settings put global transition_animation_scale $scale && " +
                  "settings put global animator_duration_scale $scale"
        return executeCommand(mode, cmd)
    }

    fun cleanRamAndCache(mode: EngineMode): String {
        val cmd = "am kill-all && pm trim-caches 2048M"
        return executeCommand(mode, cmd)
    }

    fun applyResolutionScale(mode: EngineMode, percent: Int): String {
        if (percent == 100) {
            return executeCommand(mode, "wm size reset")
        }
        val sizeOut = executeCommand(mode, "wm size")
        val regex = Regex("Physical size:\\s*(\\d+)x(\\d+)")
        val match = regex.find(sizeOut) ?: return "Could not read screen size:\n$sizeOut"
        val origW = match.groupValues[1].toInt()
        val origH = match.groupValues[2].toInt()
        val newW = (origW * percent / 100) / 2 * 2
        val newH = (origH * percent / 100) / 2 * 2
        val res = executeCommand(mode, "wm size ${newW}x${newH}")
        return "Scaled to ${newW}x${newH} ($percent%)\n$res"
    }

    fun compilePackageSpeed(mode: EngineMode, packageName: String): String {
        val cleanPkg = packageName.trim()
        if (cleanPkg.isEmpty()) return "Package name khali hai!"
        return executeCommand(mode, "cmd package compile -m speed -f $cleanPkg")
    }

    fun applyProfile(mode: EngineMode, profile: String): String {
        return when (profile) {
            "BALANCED" -> {
                executeCommand(mode, "wm size reset && settings put global window_animation_scale 1.0 && settings put global transition_animation_scale 1.0 && settings put global animator_duration_scale 1.0")
                "Balanced (Stock) Profile Applied"
            }
            "GAMING" -> {
                executeCommand(mode, "settings put global window_animation_scale 0.5 && settings put global transition_animation_scale 0.5 && settings put global animator_duration_scale 0.5 && am kill-all && pm trim-caches 1024M")
                "Gaming Boost Profile Applied (0.5x Anim + RAM/Cache Clean)"
            }
            "ULTRA" -> {
                executeCommand(mode, "settings put global window_animation_scale 0.0 && settings put global transition_animation_scale 0.0 && settings put global animator_duration_scale 0.0 && am kill-all && pm trim-caches 2048M")
                "Ultra Performance Applied (0x Anim + Deep Clean)"
            }
            else -> "Unknown Profile"
        }
    }

    fun getTelemetry(context: Context): SystemTelemetry {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)

        val totalMb = memInfo.totalMem / (1024 * 1024)
        val availMb = memInfo.availMem / (1024 * 1024)
        val usedMb = totalMb - availMb

        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val batteryPct = if (level >= 0 && scale > 0) (level * 100) / scale else 0

        val kernel = System.getProperty("os.version") ?: "Unknown"

        return SystemTelemetry(
            deviceModel = "${Build.MANUFACTURER.uppercase()} ${Build.MODEL}",
            hardware = "${Build.HARDWARE.uppercase()} (${Build.SOC_MODEL})",
            androidVersion = "Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})",
            kernelVersion = kernel,
            ramUsedMb = usedMb,
            ramTotalMb = totalMb,
            batteryTempC = tempTenths / 10f,
            batteryPercent = batteryPct
        )
    }
}
