package org.dolphinemu.dolphinemu.wrapper

import android.content.Context
import android.widget.Toast

object WrapperHudHelper {
    fun isDynamicHud(context: Context): Boolean {
        return WrapperConfig(context).dynamicHudEnabled
    }

    fun getMenuTitle(context: Context): String {
        return if (isDynamicHud(context)) "HUD Mode: Dynamic" else "HUD Mode: Static"
    }

    fun toggleHudMode(context: Context): Boolean {
        val cfg = WrapperConfig(context)
        val next = !cfg.dynamicHudEnabled
        cfg.dynamicHudEnabled = next
        val label = if (next) "Dynamic HUD" else "Static HUD"
        Toast.makeText(context, "Switched to $label", Toast.LENGTH_SHORT).show()
        return next
    }
}
