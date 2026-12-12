package com.baz.tweaks

import android.util.Base64

object LagFixManager {

    private const val BGMI_SAV_PATH =
        "/sdcard/Android/data/com.pubg.imobile/files/UE4Game/ShadowTrackerExtra/ShadowTrackerExtra/Saved/SaveGames/Active.sav"
    private const val BGMI_BAK_PATH = "${BGMI_SAV_PATH}.bak"

    fun applyBgmiDeviceSpoof(mode: EngineMode, enable: Boolean): String {
        if (mode != EngineMode.ROOT) return "Root access required for Device Spoofer!"
        val cmd = if (enable) {
            "if [ ! -f /data/local/tmp/baz_orig_model ]; then " +
            "  getprop ro.product.model > /data/local/tmp/baz_orig_model; " +
            "  getprop ro.product.brand > /data/local/tmp/baz_orig_brand; " +
            "  getprop ro.product.manufacturer > /data/local/tmp/baz_orig_mfg; " +
            "fi; " +
            "RP=\$(which resetprop 2>/dev/null || echo /data/adb/ksu/bin/resetprop); " +
            "[ ! -x \"\$RP\" ] && RP=/data/adb/magisk/magisk; " +
            "if [ -x \"\$RP\" ]; then " +
            "  \"\$RP\" ro.product.model ASUS_AI2401_A 2>/dev/null || resetprop ro.product.model ASUS_AI2401_A 2>/dev/null; " +
            "  \"\$RP\" ro.product.brand asus 2>/dev/null || resetprop ro.product.brand asus 2>/dev/null; " +
            "  \"\$RP\" ro.product.manufacturer asus 2>/dev/null || resetprop ro.product.manufacturer asus 2>/dev/null; " +
            "  am force-stop com.pubg.imobile 2>/dev/null || true; " +
            "  echo 'BGMI 120 FPS Spoof: ON (ROG Phone 8). Ab BGMI open karo!'; " +
            "else " +
            "  echo 'resetprop nahi mila (KernelSU/Magisk check karein).'; " +
            "fi"
        } else {
            "if [ -f /data/local/tmp/baz_orig_model ]; then " +
            "  OM=\$(cat /data/local/tmp/baz_orig_model); " +
            "  OB=\$(cat /data/local/tmp/baz_orig_brand); " +
            "  OF=\$(cat /data/local/tmp/baz_orig_mfg); " +
            "  resetprop ro.product.model \"\$OM\" 2>/dev/null || /data/adb/ksu/bin/resetprop ro.product.model \"\$OM\" 2>/dev/null; " +
            "  resetprop ro.product.brand \"\$OB\" 2>/dev/null || /data/adb/ksu/bin/resetprop ro.product.brand \"\$OB\" 2>/dev/null; " +
            "  resetprop ro.product.manufacturer \"\$OF\" 2>/dev/null || /data/adb/ksu/bin/resetprop ro.product.manufacturer \"\$OF\" 2>/dev/null; " +
            "  echo \"Device Model Restored: \$OM\"; " +
            "else " +
            "  echo 'Already on Stock Model (ya reboot karein).'; " +
            "fi"
        }
        return ShellManager.executeCommand(mode, cmd)
    }

    fun applyBgmiActiveSav120Fps(mode: EngineMode, enable: Boolean): String {
        if (mode == EngineMode.NONE || mode == EngineMode.SHIZUKU_NO_PERM) {
            return "Root ya Shizuku permission required hai!"
        }
        if (!enable) {
            val restoreCmd = "if [ -f '$BGMI_BAK_PATH' ]; then cp '$BGMI_BAK_PATH' '$BGMI_SAV_PATH' && echo 'Active.sav Restored to Backup!'; else echo 'Koi backup file nahi mili.'; fi"
            return ShellManager.executeCommand(mode, restoreCmd)
        }

        // Backup & Read Active.sav as Base64
        val readCmd = "if [ ! -f '$BGMI_SAV_PATH' ]; then echo 'NO_FILE'; else [ ! -f '$BGMI_BAK_PATH' ] && cp '$BGMI_SAV_PATH' '$BGMI_BAK_PATH'; base64 '$BGMI_SAV_PATH' | tr -d '\\n\\r'; fi"
        val b64 = ShellManager.executeCommand(mode, readCmd).trim()
        if (b64.isEmpty() || b64.contains("NO_FILE")) {
            return "BGMI Active.sav nahi mili! Pehle ek baar BGMI open karke close karein."
        }

        return try {
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            val key = "FPSLevel".toByteArray(Charsets.US_ASCII)
            val intProp = "IntProperty".toByteArray(Charsets.US_ASCII)

            var patched = false
            for (i in 0..(bytes.size - key.size - 30)) {
                var match = true
                for (j in key.indices) {
                    if (bytes[i + j] != key[j]) {
                        match = false
                        break
                    }
                }
                if (match) {
                    // Find IntProperty right after FPSLevel
                    for (k in i..(i + 40).coerceAtMost(bytes.size - intProp.size - 16)) {
                        var pMatch = true
                        for (m in intProp.indices) {
                            if (bytes[k + m] != intProp[m]) {
                                pMatch = false
                                break
                            }
                        }
                        if (pMatch) {
                            // UE4 SaveGame IntProperty value sits 13 bytes after "IntProperty\0"
                            val valIdx = k + intProp.size + 1 + 9
                            if (valIdx < bytes.size) {
                                bytes[valIdx] = 7.toByte() // 7 = 120 FPS (Ultra Extreme)
                                patched = true
                            }
                            break
                        }
                    }
                }
            }

            if (!patched) {
                return "Active.sav mein FPSLevel tag nahi mila."
            }

            val newB64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
            val writeCmd = "am force-stop com.pubg.imobile 2>/dev/null || true; " +
                "echo '$newB64' | base64 -d > '$BGMI_SAV_PATH' && echo 'BGMI 120 FPS (Active.sav) Patched! Ab BGMI open karo.'"
            ShellManager.executeCommand(mode, writeCmd)
        } catch (e: Exception) {
            "Patch Error: ${e.message}"
        }
    }

    fun applySystemFpsCapUnlock(mode: EngineMode, enable: Boolean): String {
        if (mode == EngineMode.NONE || mode == EngineMode.SHIZUKU_NO_PERM) {
            return "Root ya Shizuku permission required hai!"
        }
        val cmd = if (enable) {
            "settings put system peak_refresh_rate 120.0; " +
            "settings put system min_refresh_rate 120.0; " +
            "settings put system user_refresh_rate 120.0; " +
            "cmd game set --mode 2 --fps 120 com.pubg.imobile 2>/dev/null || true; " +
            "echo 'System 120Hz & BGMI FPS Cap Unlocked! (100% Safe, No Game File Touched)'"
        } else {
            "settings put system min_refresh_rate 60.0; " +
            "settings delete system peak_refresh_rate 2>/dev/null || true; " +
            "settings delete system user_refresh_rate 2>/dev/null || true; " +
            "cmd game reset com.pubg.imobile 2>/dev/null || true; " +
            "echo 'Refresh Rate & FPS Cap Restored to Normal'"
        }
        return ShellManager.executeCommand(mode, cmd)
    }

    fun applyBgmiInGame120Fps(mode: EngineMode, enable: Boolean): String {
        if (mode != EngineMode.ROOT) return "Root access required hai!"
        val cmd = if (enable) {
            "MOD=/data/adb/modules/tweaks_baz_120fps; " +
            "mkdir -p \$MOD && " +
            "printf 'id=tweaks_baz_120fps\\nname=Tweaks Baz 120 FPS\\nversion=1.0\\nversionCode=1\\nauthor=BAZ OP\\ndescription=BGMI In-Game 120 FPS Unlocker\\n' > \$MOD/module.prop && " +
            "printf 'ro.product.model=CPH2573\\nro.product.system.model=CPH2573\\nro.product.system_ext.model=CPH2573\\nro.product.vendor.model=CPH2573\\nro.product.odm.model=CPH2573\\nro.product.product.model=CPH2573\\nro.product.brand=OnePlus\\nro.product.manufacturer=OnePlus\\n' > \$MOD/system.prop && " +
            "rm -f \$MOD/disable \$MOD/remove && " +
            "echo 'BGMI 120 FPS Spoof READY! Ab phone REBOOT karo — BGMI settings mein Ultra Extreme (120 FPS) dikh jayega.'"
        } else {
            "rm -rf /data/adb/modules/tweaks_baz_120fps && " +
            "echo '120 FPS Spoof Removed! Stock model ke liye phone REBOOT karo.'"
        }
        return ShellManager.executeCommand(mode, cmd)
    }

    fun applyRealCpuLock(mode: EngineMode, gov: String): String {
        if (mode != EngineMode.ROOT) return "Root access required for CPU Speed Lock!"
        val cmd = when (gov) {
            "performance" -> {
                "echo 0 > /sys/kernel/fpsgo/common/fpsgo_enable 2>/dev/null || true; " +
                "for p in /sys/devices/system/cpu/cpufreq/policy*; do " +
                "  chmod 644 \$p/scaling_governor \$p/scaling_min_freq \$p/scaling_max_freq 2>/dev/null || true; " +
                "  echo performance > \$p/scaling_governor 2>/dev/null || true; " +
                "  MAXF=\$(cat \$p/cpuinfo_max_freq 2>/dev/null); " +
                "  [ -n \"\$MAXF\" ] && echo \$MAXF > \$p/scaling_max_freq 2>/dev/null && echo \$MAXF > \$p/scaling_min_freq 2>/dev/null; " +
                "done; " +
                "CUR=\$(cat /sys/devices/system/cpu/cpu6/cpufreq/scaling_cur_freq 2>/dev/null || cat /sys/devices/system/cpu/cpu0/cpufreq/scaling_cur_freq 2>/dev/null); " +
                "echo \"CPU MAX LOCKED! Live Freq: \$((CUR/1000)) MHz | FPSGO: OFF\""
            }
            "powersave" -> {
                "echo 1 > /sys/kernel/fpsgo/common/fpsgo_enable 2>/dev/null || true; " +
                "for p in /sys/devices/system/cpu/cpufreq/policy*; do " +
                "  MINF=\$(cat \$p/cpuinfo_min_freq 2>/dev/null); " +
                "  [ -n \"\$MINF\" ] && echo \$MINF > \$p/scaling_min_freq 2>/dev/null; " +
                "  echo powersave > \$p/scaling_governor 2>/dev/null || true; " +
                "done; " +
                "echo 'CPU BATTERY MODE: ON'"
            }
            else -> {
                "echo 1 > /sys/kernel/fpsgo/common/fpsgo_enable 2>/dev/null || true; " +
                "for p in /sys/devices/system/cpu/cpufreq/policy*; do " +
                "  MINF=\$(cat \$p/cpuinfo_min_freq 2>/dev/null); " +
                "  MAXF=\$(cat \$p/cpuinfo_max_freq 2>/dev/null); " +
                "  [ -n \"\$MINF\" ] && echo \$MINF > \$p/scaling_min_freq 2>/dev/null; " +
                "  [ -n \"\$MAXF\" ] && echo \$MAXF > \$p/scaling_max_freq 2>/dev/null; " +
                "  echo schedutil > \$p/scaling_governor 2>/dev/null || true; " +
                "done; " +
                "echo 'CPU NORMAL (schedutil) + FPSGO: ON'"
            }
        }
        return ShellManager.executeCommand(mode, cmd)
    }

    fun applyTouchBoost(mode: EngineMode, enable: Boolean): String {
        val cmd = if (enable) {
            "settings put system pointer_speed 7; " +
            "settings put secure long_press_timeout 250; " +
            "settings put secure multi_press_timeout 250; " +
            "echo 'Touch & Aim Boost: ON'"
        } else {
            "settings put system pointer_speed 0; " +
            "settings put secure long_press_timeout 400; " +
            "settings put secure multi_press_timeout 300; " +
            "echo 'Touch & Aim Boost: NORMAL'"
        }
        return ShellManager.executeCommand(mode, cmd)
    }

    fun applyPingStabilizer(mode: EngineMode, enable: Boolean): String {
        val rootExtra = if (mode == EngineMode.ROOT && enable) {
            "sysctl -w net.ipv4.tcp_congestion_control=bbr 2>/dev/null || true; "
        } else ""

        val cmd = if (enable) {
            "settings put global wifi_sleep_policy 2; " +
            "settings put global private_dns_mode hostname; " +
            "settings put global private_dns_specifier one.one.one.one; " +
            rootExtra +
            "echo 'Gaming DNS (1.1.1.1) & Ping Stabilizer: ON'"
        } else {
            "settings put global private_dns_mode opportunistic; " +
            "settings delete global private_dns_specifier 2>/dev/null || true; " +
            "echo 'Network & DNS: NORMAL'"
        }
        return ShellManager.executeCommand(mode, cmd)
    }

    fun applyGraphicsTweak(mode: EngineMode, enable: Boolean): String {
        val cmd = if (enable) {
            "service call SurfaceFlinger 1008 i32 1 2>/dev/null || true; " +
            "setprop debug.hwui.renderer skiagl 2>/dev/null || true; " +
            "echo 'Graphics Renderer Boost: ON'"
        } else {
            "service call SurfaceFlinger 1008 i32 0 2>/dev/null || true; " +
            "setprop debug.hwui.renderer \"\" 2>/dev/null || true; " +
            "echo 'Graphics Renderer: NORMAL'"
        }
        return ShellManager.executeCommand(mode, cmd)
    }

    fun applyOemLimiterPause(mode: EngineMode, pause: Boolean): String {
        val pkgs = "com.oplus.cosa com.oplus.athena com.xiaomi.joyose com.samsung.android.game.gos"
        val cmd = if (pause) {
            "for p in $pkgs; do pm disable-user --user 0 \$p 2>/dev/null || am force-stop \$p 2>/dev/null || true; done; " +
            "echo 'OEM FPS Limiters Paused (Gaming Ready)'"
        } else {
            "for p in $pkgs; do pm enable \$p 2>/dev/null || true; done; " +
            "echo 'OEM Services Restored to Normal'"
        }
        return ShellManager.executeCommand(mode, cmd)
    }

    fun applyGpuMaxSpeed(mode: EngineMode, max: Boolean): String {
        if (mode != EngineMode.ROOT) return "Root access required for GPU Lock!"
        val cmd = if (max) {
            "if [ -f /proc/gpufreqv2/fix_target_opp_index ]; then " +
            "  echo 0 > /proc/gpufreqv2/fix_target_opp_index 2>/dev/null; " +
            "  STAT=\$(grep -m1 -i 'freq' /proc/gpufreqv2/gpufreq_status 2>/dev/null || echo 'OPP 0 Locked'); " +
            "  echo \"MTK GPU MAX LOCKED! (\$STAT)\"; " +
            "elif [ -d /sys/class/kgsl/kgsl-3d0 ]; then " +
            "  echo 1 > /sys/class/kgsl/kgsl-3d0/force_clk_on 2>/dev/null; " +
            "  echo 1 > /sys/class/kgsl/kgsl-3d0/force_bus_on 2>/dev/null; " +
            "  echo performance > /sys/class/kgsl/kgsl-3d0/devfreq/governor 2>/dev/null; " +
            "  echo 'Snapdragon GPU MAX LOCKED!'; " +
            "else " +
            "  for g in /sys/class/devfreq/*gpu*/governor /sys/class/devfreq/*mali*/governor; do [ -f \"\$g\" ] && echo performance > \"\$g\" 2>/dev/null; done; " +
            "  echo 'Generic GPU MAX LOCKED!'; " +
            "fi"
        } else {
            "if [ -f /proc/gpufreqv2/fix_target_opp_index ]; then " +
            "  echo -1 > /proc/gpufreqv2/fix_target_opp_index 2>/dev/null; " +
            "  echo 'MTK GPU Unlocked (Dynamic Normal)'; " +
            "elif [ -d /sys/class/kgsl/kgsl-3d0 ]; then " +
            "  echo 0 > /sys/class/kgsl/kgsl-3d0/force_clk_on 2>/dev/null; " +
            "  echo 0 > /sys/class/kgsl/kgsl-3d0/force_bus_on 2>/dev/null; " +
            "  echo msm-adreno-tz > /sys/class/kgsl/kgsl-3d0/devfreq/governor 2>/dev/null; " +
            "  echo 'Snapdragon GPU Normal'; " +
            "else " +
            "  for g in /sys/class/devfreq/*gpu*/governor /sys/class/devfreq/*mali*/governor; do [ -f \"\$g\" ] && echo simple_ondemand > \"\$g\" 2>/dev/null; done; " +
            "  echo 'GPU Normal'; " +
            "fi"
        }
        return ShellManager.executeCommand(mode, cmd)
    }

    fun applyStorageBoost(mode: EngineMode, boost: Boolean): String {
        if (mode != EngineMode.ROOT) return "Root access required for Storage Boost!"
        val kb = if (boost) "2048" else "128"
        val iostat = if (boost) "0" else "1"
        val label = if (boost) "Storage & Texture Boost: ON (2048KB)" else "Storage & Texture: NORMAL (128KB)"
        val cmd = "for q in /sys/block/sda/queue /sys/block/mmcblk0/queue /sys/block/dm-*/queue; do " +
            "[ -f \"\$q/read_ahead_kb\" ] && echo $kb > \"\$q/read_ahead_kb\" 2>/dev/null; " +
            "[ -f \"\$q/iostats\" ] && echo $iostat > \"\$q/iostats\" 2>/dev/null; " +
            "done; echo '$label'"
        return ShellManager.executeCommand(mode, cmd)
    }
}
