package org.dolphinemu.dolphinemu.wrapper

import android.content.Context
import org.dolphinemu.dolphinemu.R
import org.json.JSONArray
import org.json.JSONObject

object WrapperHudLayoutStore {
    enum class ControlKind {
        MAIN_STICK, C_STICK,
        A_GRAB, A_FIRE, A_OK,
        B_CQC, B_KNOCK, B_BACK,
        X_CROUCH, X_DROP,
        Y_ACTION, Y_CLIMB, Y_LOWER,
        Z_FPS, Z_EXIT,
        L_ITEM, R_WEP, L_PEEK, R_PEEK, R_ZOOM,
        LR_PULL, LR_STRETCH,
        RELOAD, WEP_UP, WEP_DOWN, ITEM_UP, ITEM_DOWN,
        CODEC, PAUSE, SKIP
    }

    data class CatalogEntry(
        val kind: ControlKind,
        val label: String,
        val defaultSizeH: Float,
        val aspect: Float,
        val defRes: Int,
        val prsRes: Int
    )

    data class ControlPlacement(
        val kind: ControlKind,
        var cxRatio: Float,
        var cyRatio: Float,
        var sizeH: Float
    )

    val catalog: List<CatalogEntry> = listOf(
        CatalogEntry(ControlKind.MAIN_STICK, "Control Stick (Move/Aim)", 0.28f, 1f, R.drawable.mgs_stick_range, R.drawable.mgs_stick_thumb_pressed),
        CatalogEntry(ControlKind.C_STICK, "C-Stick (Camera)", 0.18f, 1f, R.drawable.mgs_c_stick, R.drawable.mgs_c_stick_pressed),
        CatalogEntry(ControlKind.A_GRAB, "A - Grab / Choke", 0.145f, 1f, R.drawable.mgs_a_grab, R.drawable.mgs_a_grab_pressed),
        CatalogEntry(ControlKind.A_FIRE, "A - Fire Weapon (Big)", 0.175f, 1f, R.drawable.mgs_a_fire, R.drawable.mgs_a_fire_pressed),
        CatalogEntry(ControlKind.A_OK, "A - Confirm / OK", 0.155f, 1f, R.drawable.mgs_a_ok, R.drawable.mgs_a_ok_pressed),
        CatalogEntry(ControlKind.B_CQC, "B - CQC Punch", 0.135f, 1f, R.drawable.mgs_b_cqc, R.drawable.mgs_b_cqc_pressed),
        CatalogEntry(ControlKind.B_KNOCK, "B - Knock Wall", 0.135f, 1f, R.drawable.mgs_b_knock, R.drawable.mgs_b_knock_pressed),
        CatalogEntry(ControlKind.B_BACK, "B - Back / Cancel", 0.14f, 1f, R.drawable.mgs_b_back, R.drawable.mgs_b_back_pressed),
        CatalogEntry(ControlKind.X_CROUCH, "X - Crouch / Roll", 0.135f, 1f, R.drawable.mgs_x_crouch, R.drawable.mgs_x_crouch_pressed),
        CatalogEntry(ControlKind.X_DROP, "X - Drop Ledge", 0.145f, 1f, R.drawable.mgs_x_drop, R.drawable.mgs_x_drop_pressed),
        CatalogEntry(ControlKind.Y_ACTION, "Y - Action / Interact", 0.135f, 1f, R.drawable.mgs_y_action, R.drawable.mgs_y_action_pressed),
        CatalogEntry(ControlKind.Y_CLIMB, "Y - Climb Up", 0.145f, 1f, R.drawable.mgs_y_climb, R.drawable.mgs_y_climb_pressed),
        CatalogEntry(ControlKind.Y_LOWER, "Y - Lower Weapon", 0.135f, 1f, R.drawable.mgs_y_lower, R.drawable.mgs_y_lower_pressed),
        CatalogEntry(ControlKind.Z_FPS, "Z - 1st Person View", 0.125f, 1f, R.drawable.mgs_z_fps, R.drawable.mgs_z_fps_pressed),
        CatalogEntry(ControlKind.Z_EXIT, "Z - Exit 1st Person", 0.125f, 1f, R.drawable.mgs_z_exit, R.drawable.mgs_z_exit_pressed),
        CatalogEntry(ControlKind.L_ITEM, "L - Item Menu", 0.105f, 2.0f, R.drawable.mgs_l_item, R.drawable.mgs_l_item_pressed),
        CatalogEntry(ControlKind.R_WEP, "R - Weapon Menu", 0.105f, 2.0f, R.drawable.mgs_r_wep, R.drawable.mgs_r_wep_pressed),
        CatalogEntry(ControlKind.L_PEEK, "L - Peek Left", 0.105f, 2.0f, R.drawable.mgs_l_peek, R.drawable.mgs_l_peek_pressed),
        CatalogEntry(ControlKind.R_PEEK, "R - Peek Right", 0.105f, 2.0f, R.drawable.mgs_r_peek, R.drawable.mgs_r_peek_pressed),
        CatalogEntry(ControlKind.R_ZOOM, "R - Cutscene Zoom", 0.10f, 2.0f, R.drawable.mgs_r_zoom, R.drawable.mgs_r_zoom_pressed),
        CatalogEntry(ControlKind.LR_PULL, "L+R - Pull Up", 0.10f, 2.0f, R.drawable.mgs_lr_pull, R.drawable.mgs_lr_pull_pressed),
        CatalogEntry(ControlKind.LR_STRETCH, "L+R - Stretch Up", 0.10f, 2.0f, R.drawable.mgs_lr_stretch, R.drawable.mgs_lr_stretch_pressed),
        CatalogEntry(ControlKind.RELOAD, "Reload (2x R)", 0.125f, 1f, R.drawable.mgs_reload, R.drawable.mgs_reload_pressed),
        CatalogEntry(ControlKind.WEP_UP, "Weapon Up (▲)", 0.105f, 1f, R.drawable.mgs_wep_up, R.drawable.mgs_wep_up_pressed),
        CatalogEntry(ControlKind.WEP_DOWN, "Weapon Down (▼)", 0.105f, 1f, R.drawable.mgs_wep_down, R.drawable.mgs_wep_down_pressed),
        CatalogEntry(ControlKind.ITEM_UP, "Item Up (▲)", 0.105f, 1f, R.drawable.mgs_item_up, R.drawable.mgs_item_up_pressed),
        CatalogEntry(ControlKind.ITEM_DOWN, "Item Down (▼)", 0.105f, 1f, R.drawable.mgs_item_down, R.drawable.mgs_item_down_pressed),
        CatalogEntry(ControlKind.CODEC, "Codec (Start+A)", 0.105f, 1f, R.drawable.mgs_codec, R.drawable.mgs_codec_pressed),
        CatalogEntry(ControlKind.PAUSE, "Pause (Start+B)", 0.105f, 1f, R.drawable.mgs_pause, R.drawable.mgs_pause_pressed),
        CatalogEntry(ControlKind.SKIP, "Skip (Start)", 0.12f, 1f, R.drawable.mgs_skip, R.drawable.mgs_skip_pressed),
    )

    private val catalogMap = catalog.associateBy { it.kind }

    fun entryFor(kind: ControlKind): CatalogEntry = catalogMap.getValue(kind)

    fun defaultLayout(mode: WrapperDynamicHudController.HudMode): MutableList<ControlPlacement> {
        return when (mode) {
            WrapperDynamicHudController.HudMode.EXPLORATION,
            WrapperDynamicHudController.HudMode.STATIC -> mutableListOf(
                ControlPlacement(ControlKind.MAIN_STICK, 0.15f, 0.72f, 0.28f),
                ControlPlacement(ControlKind.C_STICK, 0.58f, 0.79f, 0.18f),
                ControlPlacement(ControlKind.A_GRAB, 0.82f, 0.74f, 0.145f),
                ControlPlacement(ControlKind.B_CQC, 0.71f, 0.79f, 0.135f),
                ControlPlacement(ControlKind.X_CROUCH, 0.92f, 0.59f, 0.135f),
                ControlPlacement(ControlKind.Y_ACTION, 0.82f, 0.50f, 0.135f),
                ControlPlacement(ControlKind.Z_FPS, 0.71f, 0.56f, 0.125f),
                ControlPlacement(ControlKind.L_ITEM, 0.10f, 0.22f, 0.105f),
                ControlPlacement(ControlKind.R_WEP, 0.90f, 0.22f, 0.105f),
                ControlPlacement(ControlKind.ITEM_UP, 0.23f, 0.16f, 0.105f),
                ControlPlacement(ControlKind.ITEM_DOWN, 0.23f, 0.31f, 0.105f),
                ControlPlacement(ControlKind.WEP_UP, 0.77f, 0.16f, 0.105f),
                ControlPlacement(ControlKind.WEP_DOWN, 0.77f, 0.31f, 0.105f),
                ControlPlacement(ControlKind.CODEC, 0.37f, 0.10f, 0.105f),
                ControlPlacement(ControlKind.PAUSE, 0.63f, 0.10f, 0.105f),
            )

            WrapperDynamicHudController.HudMode.ARMED_AIM -> mutableListOf(
                ControlPlacement(ControlKind.MAIN_STICK, 0.15f, 0.72f, 0.28f),
                ControlPlacement(ControlKind.A_FIRE, 0.83f, 0.72f, 0.175f),
                ControlPlacement(ControlKind.B_CQC, 0.70f, 0.78f, 0.13f),
                ControlPlacement(ControlKind.Y_LOWER, 0.83f, 0.48f, 0.135f),
                ControlPlacement(ControlKind.Z_EXIT, 0.71f, 0.53f, 0.125f),
                ControlPlacement(ControlKind.RELOAD, 0.93f, 0.56f, 0.125f),
                ControlPlacement(ControlKind.L_PEEK, 0.10f, 0.22f, 0.105f),
                ControlPlacement(ControlKind.R_PEEK, 0.90f, 0.22f, 0.105f),
                ControlPlacement(ControlKind.LR_STRETCH, 0.50f, 0.86f, 0.10f),
                ControlPlacement(ControlKind.ITEM_UP, 0.23f, 0.16f, 0.105f),
                ControlPlacement(ControlKind.ITEM_DOWN, 0.23f, 0.31f, 0.105f),
                ControlPlacement(ControlKind.WEP_UP, 0.77f, 0.16f, 0.105f),
                ControlPlacement(ControlKind.WEP_DOWN, 0.77f, 0.31f, 0.105f),
                ControlPlacement(ControlKind.CODEC, 0.37f, 0.10f, 0.105f),
                ControlPlacement(ControlKind.PAUSE, 0.63f, 0.10f, 0.105f),
            )

            WrapperDynamicHudController.HudMode.CONTEXT_HANG -> mutableListOf(
                ControlPlacement(ControlKind.MAIN_STICK, 0.15f, 0.72f, 0.28f),
                ControlPlacement(ControlKind.C_STICK, 0.58f, 0.79f, 0.18f),
                ControlPlacement(ControlKind.Y_CLIMB, 0.83f, 0.54f, 0.145f),
                ControlPlacement(ControlKind.X_DROP, 0.83f, 0.76f, 0.145f),
                ControlPlacement(ControlKind.B_KNOCK, 0.71f, 0.66f, 0.13f),
                ControlPlacement(ControlKind.L_PEEK, 0.10f, 0.22f, 0.105f),
                ControlPlacement(ControlKind.R_PEEK, 0.90f, 0.22f, 0.105f),
                ControlPlacement(ControlKind.LR_PULL, 0.50f, 0.86f, 0.10f),
                ControlPlacement(ControlKind.CODEC, 0.37f, 0.10f, 0.105f),
                ControlPlacement(ControlKind.PAUSE, 0.63f, 0.10f, 0.105f),
            )

            WrapperDynamicHudController.HudMode.CODEC_MENU -> mutableListOf(
                ControlPlacement(ControlKind.MAIN_STICK, 0.17f, 0.72f, 0.28f),
                ControlPlacement(ControlKind.A_OK, 0.84f, 0.73f, 0.155f),
                ControlPlacement(ControlKind.B_BACK, 0.71f, 0.77f, 0.14f),
                ControlPlacement(ControlKind.L_ITEM, 0.10f, 0.22f, 0.105f),
                ControlPlacement(ControlKind.R_WEP, 0.90f, 0.22f, 0.105f),
                ControlPlacement(ControlKind.CODEC, 0.37f, 0.10f, 0.105f),
                ControlPlacement(ControlKind.PAUSE, 0.63f, 0.10f, 0.105f),
            )

            WrapperDynamicHudController.HudMode.CUTSCENE -> mutableListOf(
                ControlPlacement(ControlKind.C_STICK, 0.15f, 0.78f, 0.18f),
                ControlPlacement(ControlKind.SKIP, 0.90f, 0.85f, 0.12f),
                ControlPlacement(ControlKind.R_ZOOM, 0.76f, 0.85f, 0.10f),
            )
        }
    }

    fun getModeLayout(context: Context, mode: WrapperDynamicHudController.HudMode): MutableList<ControlPlacement> {
        val prefs = context.getSharedPreferences("mgs_ts_wrapper_prefs", Context.MODE_PRIVATE)
        val raw = prefs.getString("hud_layout_${mode.name}", null) ?: return defaultLayout(mode)
        return try {
            val arr = JSONArray(raw)
            val list = mutableListOf<ControlPlacement>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val kind = ControlKind.valueOf(obj.getString("kind"))
                list.add(
                    ControlPlacement(
                        kind,
                        obj.getDouble("cx").toFloat().coerceIn(0.04f, 0.96f),
                        obj.getDouble("cy").toFloat().coerceIn(0.05f, 0.95f),
                        obj.getDouble("sizeH").toFloat().coerceIn(0.06f, 0.36f)
                    )
                )
            }
            list
        } catch (_: Exception) {
            defaultLayout(mode)
        }
    }

    fun saveModeLayout(context: Context, mode: WrapperDynamicHudController.HudMode, items: List<ControlPlacement>) {
        val arr = JSONArray()
        for (item in items) {
            arr.put(
                JSONObject().apply {
                    put("kind", item.kind.name)
                    put("cx", String.format("%.4f", item.cxRatio).toDouble())
                    put("cy", String.format("%.4f", item.cyRatio).toDouble())
                    put("sizeH", String.format("%.4f", item.sizeH).toDouble())
                }
            )
        }
        val prefs = context.getSharedPreferences("mgs_ts_wrapper_prefs", Context.MODE_PRIVATE)
        prefs.edit().putString("hud_layout_${mode.name}", arr.toString()).apply()
    }

    fun resetModeLayout(context: Context, mode: WrapperDynamicHudController.HudMode) {
        val prefs = context.getSharedPreferences("mgs_ts_wrapper_prefs", Context.MODE_PRIVATE)
        prefs.edit().remove("hud_layout_${mode.name}").apply()
    }

    fun exportAllLayoutsJson(context: Context): String {
        val root = JSONObject()
        val editableModes = listOf(
            WrapperDynamicHudController.HudMode.EXPLORATION,
            WrapperDynamicHudController.HudMode.ARMED_AIM,
            WrapperDynamicHudController.HudMode.CONTEXT_HANG,
            WrapperDynamicHudController.HudMode.CODEC_MENU,
            WrapperDynamicHudController.HudMode.CUTSCENE
        )
        for (mode in editableModes) {
            val arr = JSONArray()
            for (item in getModeLayout(context, mode)) {
                arr.put(
                    JSONObject().apply {
                        put("kind", item.kind.name)
                        put("cx", String.format("%.4f", item.cxRatio).toDouble())
                        put("cy", String.format("%.4f", item.cyRatio).toDouble())
                        put("sizeH", String.format("%.4f", item.sizeH).toDouble())
                    }
                )
            }
            root.put(mode.name, arr)
        }
        return root.toString(2)
    }
}
