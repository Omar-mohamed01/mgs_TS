package org.dolphinemu.dolphinemu.wrapper

import android.content.Context
import android.content.SharedPreferences

class WrapperConfig(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("mgs_ts_wrapper_prefs", Context.MODE_PRIVATE)

    var disc1Path: String
        get() = prefs.getString("disc1_path", "") ?: ""
        set(value) = prefs.edit().putString("disc1_path", value).apply()

    var arabicEnabled: Boolean
        get() = prefs.getBoolean("arabic_enabled", true)
        set(value) = prefs.edit().putBoolean("arabic_enabled", value).apply()

    var dynamicHudEnabled: Boolean
        get() = prefs.getBoolean("dynamic_hud_enabled", true)
        set(value) = prefs.edit().putBoolean("dynamic_hud_enabled", value).apply()

    var videoBackend: String
        get() = prefs.getString("video_backend", "Vulkan") ?: "Vulkan"
        set(value) = prefs.edit().putString("video_backend", value).apply()
}
