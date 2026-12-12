package com.baz.tweaks

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager

data class InstalledAppItem(
    val name: String,
    val packageName: String
)

object GameHelper {
    private const val PREF_NAME = "tweaks_baz_app_profiles"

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

    fun getSavedProfile(context: Context, packageName: String): String {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return prefs.getString(packageName, "STOCK") ?: "STOCK"
    }

    fun getAllSavedProfiles(context: Context): Map<String, String> {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return prefs.all.mapValues { it.value?.toString() ?: "STOCK" }
    }

    fun applyAppProfile(context: Context, mode: EngineMode, packageName: String, profile: String): String {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(packageName, profile).apply()

        val cmd = when (profile) {
            "BALANCED" -> {
                "cmd game mode performance $packageName 2>/dev/null; " +
                "cmd game set --mode 2 --downscale 0.85 $packageName 2>/dev/null || true"
            }
            "MAX_FPS" -> {
                "am kill-all && " +
                "cmd game mode performance $packageName 2>/dev/null; " +
                "cmd game set --mode 2 --downscale 0.7 $packageName 2>/dev/null || true"
            }
            else -> {
                "cmd game reset $packageName 2>/dev/null; " +
                "cmd game mode standard $packageName 2>/dev/null || true"
            }
        }

        val res = ShellManager.executeCommand(mode, cmd)
        if (profile == "MAX_FPS" && mode == EngineMode.ROOT) {
            ShellManager.dropKernelCaches(mode)
        }
        return "[$profile] Applied to $packageName\n$res"
    }

    fun boostGame(context: Context, mode: EngineMode, packageName: String): String {
        val profile = getSavedProfile(context, packageName)
        return applyAppProfile(context, mode, packageName, profile)
    }
}
