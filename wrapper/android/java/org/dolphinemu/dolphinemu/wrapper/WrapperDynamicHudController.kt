package org.dolphinemu.dolphinemu.wrapper

import android.content.Context
import android.os.SystemClock
import org.dolphinemu.dolphinemu.NativeLibrary
import org.dolphinemu.dolphinemu.features.input.model.InputOverrider.ControlId

/**
 * Controls Dynamic HUD button visibility in InputOverlay across 5 MGS:TS gameplay modes.
 */
object WrapperDynamicHudController {
    enum class HudMode {
        STATIC,
        EXPLORATION,
        ARMED_AIM,
        CONTEXT_HANG,
        CODEC_MENU,
        CUTSCENE
    }

    private const val POLL_INTERVAL_MS = 80L

    @Volatile
    private var lastPollTimeMs = 0L

    @Volatile
    var currentMode: HudMode = HudMode.EXPLORATION
        private set

    fun tick(context: Context): Boolean {
        val config = WrapperConfig(context)
        if (!config.dynamicHudEnabled) {
            currentMode = HudMode.STATIC
            return false
        }

        val now = SystemClock.uptimeMillis()
        if (now - lastPollTimeMs < POLL_INTERVAL_MS) {
            return true
        }
        lastPollTimeMs = now

        if (!NativeLibrary.IsRunningAndUnpaused()) {
            return true
        }

        val addrState = config.addrGameState
        val addrFps = config.addrFirstPerson
        val addrWep = config.addrEquippedWeapon

        // If RAM addresses are not yet bound, stay in Exploration mode cleanly
        if (addrState == 0 && addrFps == 0 && addrWep == 0) {
            currentMode = HudMode.EXPLORATION
            return true
        }

        val gameState = if (addrState != 0) NativeLibrary.readGameMemoryU8(addrState) else 0
        val inFirstPerson = if (addrFps != 0) NativeLibrary.readGameMemoryU8(addrFps) != 0 else false
        val weaponId = if (addrWep != 0) NativeLibrary.readGameMemoryU16(addrWep) else 0

        currentMode = when {
            gameState == 3 -> HudMode.CUTSCENE
            gameState == 2 -> HudMode.CODEC_MENU
            gameState == 4 -> HudMode.CONTEXT_HANG
            inFirstPerson || weaponId > 0 -> HudMode.ARMED_AIM
            else -> HudMode.EXPLORATION
        }
        return true
    }

    fun isControlVisible(context: Context, controlId: Int): Boolean {
        if (!WrapperConfig(context).dynamicHudEnabled) return true

        return when (currentMode) {
            HudMode.STATIC -> true

            HudMode.EXPLORATION -> when (controlId) {
                ControlId.GCPAD_DPAD_UP,
                ControlId.GCPAD_DPAD_DOWN,
                ControlId.GCPAD_DPAD_LEFT,
                ControlId.GCPAD_DPAD_RIGHT -> false
                else -> true
            }

            HudMode.ARMED_AIM -> when (controlId) {
                ControlId.GCPAD_DPAD_UP,
                ControlId.GCPAD_DPAD_DOWN,
                ControlId.GCPAD_DPAD_LEFT,
                ControlId.GCPAD_DPAD_RIGHT,
                ControlId.GCPAD_Z_BUTTON -> false
                else -> true
            }

            HudMode.CONTEXT_HANG -> when (controlId) {
                ControlId.GCPAD_MAIN_STICK_X,
                ControlId.GCPAD_MAIN_STICK_Y,
                ControlId.GCPAD_A_BUTTON,
                ControlId.GCPAD_X_BUTTON,
                ControlId.GCPAD_L_DIGITAL,
                ControlId.GCPAD_R_DIGITAL,
                ControlId.GCPAD_START_BUTTON -> true
                else -> false
            }

            HudMode.CODEC_MENU -> when (controlId) {
                ControlId.GCPAD_DPAD_UP,
                ControlId.GCPAD_DPAD_DOWN,
                ControlId.GCPAD_DPAD_LEFT,
                ControlId.GCPAD_DPAD_RIGHT,
                ControlId.GCPAD_MAIN_STICK_X,
                ControlId.GCPAD_MAIN_STICK_Y,
                ControlId.GCPAD_A_BUTTON,
                ControlId.GCPAD_B_BUTTON,
                ControlId.GCPAD_L_DIGITAL,
                ControlId.GCPAD_R_DIGITAL,
                ControlId.GCPAD_START_BUTTON -> true
                else -> false
            }

            HudMode.CUTSCENE -> controlId == ControlId.GCPAD_START_BUTTON
        }
    }
}
