package org.dolphinemu.dolphinemu.wrapper

import android.content.Context
import android.content.SharedPreferences

class WrapperConfig(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("mgs_ts_wrapper_prefs", Context.MODE_PRIVATE)

    var disc1Path: String
        get() = prefs.getString("disc1_path", "") ?: ""
        set(value) = prefs.edit().putString("disc1_path", value).apply()

    var disc2Path: String
        get() = prefs.getString("disc2_path", "") ?: ""
        set(value) = prefs.edit().putString("disc2_path", value).apply()

    var arabicEnabled: Boolean
        get() = prefs.getBoolean("arabic_enabled", true)
        set(value) = prefs.edit().putBoolean("arabic_enabled", value).apply()

    var dynamicHudEnabled: Boolean
        get() = prefs.getBoolean("dynamic_hud_enabled", true)
        set(value) = prefs.edit().putBoolean("dynamic_hud_enabled", value).apply()

    var showFps: Boolean
        get() = prefs.getBoolean("show_fps", false)
        set(value) = prefs.edit().putBoolean("show_fps", value).apply()

    var showPerfStats: Boolean
        get() = prefs.getBoolean("show_perf_stats", false)
        set(value) = prefs.edit().putBoolean("show_perf_stats", value).apply()

    var videoBackend: String
        get() = prefs.getString("video_backend", "Vulkan") ?: "Vulkan"
        set(value) = prefs.edit().putString("video_backend", value).apply()

    var internalResolution: Int
        get() = prefs.getInt("internal_resolution", 1)
        set(value) = prefs.edit().putInt("internal_resolution", value).apply()

    var fpsLimit: String
        get() {
            val raw = prefs.getString("fps_limit", "60 FPS") ?: "60 FPS"
            return when (raw) {
                "100%" -> "60 FPS"
                "50%" -> "30 FPS"
                else -> raw
            }
        }
        set(value) = prefs.edit().putString("fps_limit", value).apply()

    var aspectRatio: String
        get() = prefs.getString("aspect_ratio", "16:9") ?: "16:9"
        set(value) = prefs.edit().putString("aspect_ratio", value).apply()

    // GGSEA4 RAM addresses (0 = unconfigured until verified)
    var addrGameState: Int
        get() = prefs.getInt("addr_game_state", 0)
        set(value) = prefs.edit().putInt("addr_game_state", value).apply()

    var addrFirstPerson: Int
        get() = prefs.getInt("addr_first_person", 0)
        set(value) = prefs.edit().putInt("addr_first_person", value).apply()

    var addrEquippedWeapon: Int
        get() = prefs.getInt("addr_equipped_weapon", 0)
        set(value) = prefs.edit().putInt("addr_equipped_weapon", value).apply()
}
