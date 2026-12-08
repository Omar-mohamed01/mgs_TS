package org.dolphinemu.dolphinemu.wrapper

import android.content.Context
import android.os.SystemClock
import org.dolphinemu.dolphinemu.NativeLibrary
import org.dolphinemu.dolphinemu.features.input.model.InputOverrider.ControlId

/**
 * Controls Dynamic HUD button visibility in InputOverlay across 5 MGS:TS gameplay modes
 * using verified GGSEA4 RAM addresses.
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

        val playerPtr = NativeLibrary.readGameMemoryU32(config.addrPlayerPtr)
        if (playerPtr == 0) {
            // Main Menu / Title Screen
            currentMode = HudMode.CODEC_MENU
            return true
        }

        val maxOxygen = NativeLibrary.readGameMemoryU16(config.addrMaxOxygenState)
        if (maxOxygen == 0x07D0) {
            // Cutscene (Player pointer active, gameplay oxygen 0x0DAC not active)
            currentMode = HudMode.CUTSCENE
            return true
        }

        val codecActive = NativeLibrary.readGameMemoryU8(config.addrCodecActive) != 0
        if (codecActive) {
            currentMode = HudMode.CODEC_MENU
            return true
        }

        val inFirstPerson = NativeLibrary.readGameMemoryU16(config.addrFirstPerson) != 0
        val weaponId = if (config.addrEquippedWeapon != 0) {
            NativeLibrary.readGameMemoryU16(config.addrEquippedWeapon)
        } else {
            0
        }

        currentMode = if (inFirstPerson || weaponId > 0) {
            HudMode.ARMED_AIM
        } else {
            HudMode.EXPLORATION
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
