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
                .setTimeout(5)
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

    fun runDiagnostic(mode: EngineMode): String {
        return when (mode) {
            EngineMode.ROOT -> {
                val idOut = Shell.cmd("id").exec().out.joinToString("\n")
                val kernel = Shell.cmd("uname -r").exec().out.joinToString("\n")
                "ROOT ENGINE OK\nUID: $idOut\nKernel: $kernel"
            }
            EngineMode.SHIZUKU -> {
                val uid = try { Shizuku.getUid() } catch (e: Exception) { -1 }
                val ver = try { Shizuku.getVersion() } catch (e: Exception) { -1 }
                "SHIZUKU ENGINE OK\nBinder UID: $uid (ADB Shell)\nAPI Version: $ver"
            }
            EngineMode.SHIZUKU_NO_PERM -> "Shizuku running hai, par permission grant karni baaki hai."
            EngineMode.NONE -> "Na Root mila, na Shizuku service active hai."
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
