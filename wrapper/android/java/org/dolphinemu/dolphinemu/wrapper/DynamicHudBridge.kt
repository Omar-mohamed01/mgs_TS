package org.dolphinemu.dolphinemu.wrapper

/**
 * Phase 3-ready Dynamic HUD contract.
 * In Phase 1, state defaults to NORMAL (0).
 * In Phase 3, C++ JNI reads GGSEA4 RAM pointers and returns the active state code.
 */
object DynamicHudBridge {
    enum class HudState(val code: Int) {
        NORMAL(0),
        UNARMED_CQC(1),
        SOCOM(2),
        FAMAS(3),
        SNIPER(4),
        CARDBOARD_BOX(5),
        CODEC_OPEN(6);

        companion object {
            fun fromCode(code: Int): HudState = entries.firstOrNull { it.code == code } ?: NORMAL
        }
    }

    fun pollCurrentState(enabled: Boolean): HudState {
        if (!enabled) return HudState.NORMAL
        // Phase 3 hook: will invoke NativeLibrary / JNI memory reader
        return HudState.NORMAL
    }
}
