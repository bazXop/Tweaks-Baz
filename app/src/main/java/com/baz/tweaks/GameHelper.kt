package com.baz.tweaks

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager

data class InstalledAppItem(
    val name: String,
    val packageName: String
)

object GameHelper {
    fun getInstalledUserApps(context: Context): List<InstalledAppItem> {
        val pm = context.packageManager
        val apps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
        return apps.filter { app ->
            (app.flags and ApplicationInfo.FLAG_SYSTEM) == 0 &&
            app.packageName != context.packageName &&
            pm.getLaunchIntentForPackage(app.packageName) != null
        }.map { app ->
            InstalledAppItem(
                name = pm.getApplicationLabel(app).toString(),
                packageName = app.packageName
            )
        }.sortedBy { it.name.lowercase() }
    }

    fun boostGame(mode: EngineMode, packageName: String): String {
        val cmd = "am kill-all && cmd game mode performance $packageName 2>/dev/null || true"
        val res = ShellManager.executeCommand(mode, cmd)
        if (mode == EngineMode.ROOT) {
            ShellManager.dropKernelCaches(mode)
        }
        return "Boosted $packageName\n$res"
    }
}
