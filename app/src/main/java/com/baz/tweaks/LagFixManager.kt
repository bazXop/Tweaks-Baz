package com.baz.tweaks

object LagFixManager {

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
            "echo 1 > /sys/module/ged/parameters/gx_force_cpu_boost 2>/dev/null || true; " +
            "echo 1 > /sys/module/ged/parameters/boost_gpu_enable 2>/dev/null || true; " +
            "echo 1 > /sys/class/kgsl/kgsl-3d0/force_clk_on 2>/dev/null || true; " +
            "echo 1 > /sys/class/kgsl/kgsl-3d0/force_bus_on 2>/dev/null || true; " +
            "echo performance > /sys/class/kgsl/kgsl-3d0/devfreq/governor 2>/dev/null || true; " +
            "for g in /sys/class/devfreq/*gpu*/governor /sys/class/devfreq/*mali*/governor; do [ -f \"\$g\" ] && echo performance > \"\$g\" 2>/dev/null; done; " +
            "echo 'GPU Max Speed Lock: ON'"
        } else {
            "echo 0 > /sys/module/ged/parameters/gx_force_cpu_boost 2>/dev/null || true; " +
            "echo 0 > /sys/module/ged/parameters/boost_gpu_enable 2>/dev/null || true; " +
            "echo 0 > /sys/class/kgsl/kgsl-3d0/force_clk_on 2>/dev/null || true; " +
            "echo 0 > /sys/class/kgsl/kgsl-3d0/force_bus_on 2>/dev/null || true; " +
            "echo msm-adreno-tz > /sys/class/kgsl/kgsl-3d0/devfreq/governor 2>/dev/null || true; " +
            "for g in /sys/class/devfreq/*gpu*/governor /sys/class/devfreq/*mali*/governor; do [ -f \"\$g\" ] && echo simple_ondemand > \"\$g\" 2>/dev/null; done; " +
            "echo 'GPU Speed: NORMAL'"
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
