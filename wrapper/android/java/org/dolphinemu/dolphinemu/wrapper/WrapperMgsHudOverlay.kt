package org.dolphinemu.dolphinemu.wrapper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import org.dolphinemu.dolphinemu.R
import org.dolphinemu.dolphinemu.features.input.model.InputOverrider
import org.dolphinemu.dolphinemu.features.input.model.InputOverrider.ControlId
import org.dolphinemu.dolphinemu.wrapper.WrapperHudLayoutStore.ControlKind
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Renders and handles multi-touch for the MGS1 Tactical Vector Mobile-Port HUD,
 * including 4-way D-Pad in Codec/Menus and Crouch->Stand icon toggling.
 */
object WrapperMgsHudOverlay {
    private data class LiveButton(
        val kind: ControlKind,
        val cxRatio: Float,
        val cyRatio: Float,
        val sizeH: Float,
        val aspect: Float,
        val defRes: Int,
        val prsRes: Int
    ) {
        val rect = RectF()
        var pointerId: Int = -1
    }

    private data class LiveStick(
        val kind: ControlKind,
        val xControl: Int,
        val yControl: Int,
        val cxRatio: Float,
        val cyRatio: Float,
        val radiusH: Float,
        val thumbRes: Int,
        val thumbPrsRes: Int
    ) {
        var cx = 0f
        var cy = 0f
        var radius = 0f
        var xVal = 0f
        var yVal = 0f
        var pointerId = -1
    }

    private data class LiveDpad(
        val cxRatio: Float,
        val cyRatio: Float,
        val sizeH: Float
    ) {
        val rect = RectF()
        var pointerId = -1
        var activeDir = "" // "", "UP", "DOWN", "LEFT", "RIGHT"
    }

    private val bitmapCache = HashMap<Int, Bitmap>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private var lHeld = false
    private var rHeld = false
    private var isCrouched = false
    private var zToggled = false
    private var lastMode: WrapperDynamicHudController.HudMode? = null
    private var activeButtons: List<LiveButton> = emptyList()
    private var activeSticks: List<LiveStick> = emptyList()
    private var activeDpad: LiveDpad? = null

    fun invalidateLayout() {
        lastMode = null
        activeButtons = emptyList()
        activeSticks = emptyList()
        activeDpad = null
    }

    private fun bmp(context: Context, resId: Int): Bitmap {
        return bitmapCache.getOrPut(resId) {
            BitmapFactory.decodeResource(context.resources, resId)
        }
    }

    private fun rebuildFromStore(context: Context, mode: WrapperDynamicHudController.HudMode) {
        val prevButtons = activeButtons.filter { it.pointerId != -1 }
        val prevSticks = activeSticks.filter { it.pointerId != -1 }
        val prevDpad = activeDpad

        val placements = WrapperHudLayoutStore.getModeLayout(context, mode)
        val btns = mutableListOf<LiveButton>()
        val sticks = mutableListOf<LiveStick>()
        var dpad: LiveDpad? = null

        for (p in placements) {
            val entry = WrapperHudLayoutStore.entryFor(p.kind)
            when (p.kind) {
                ControlKind.MAIN_STICK -> sticks.add(
                    LiveStick(
                        p.kind, ControlId.GCPAD_MAIN_STICK_X, ControlId.GCPAD_MAIN_STICK_Y,
                        p.cxRatio, p.cyRatio, p.sizeH / 2f,
                        R.drawable.mgs_stick_thumb, R.drawable.mgs_stick_thumb_pressed
                    )
                )
                ControlKind.C_STICK -> sticks.add(
                    LiveStick(
                        p.kind, ControlId.GCPAD_C_STICK_X, ControlId.GCPAD_C_STICK_Y,
                        p.cxRatio, p.cyRatio, p.sizeH / 2f,
                        R.drawable.mgs_c_stick, R.drawable.mgs_c_stick_pressed
                    )
                )
                ControlKind.DPAD -> dpad = LiveDpad(p.cxRatio, p.cyRatio, p.sizeH)
                else -> btns.add(
                    LiveButton(p.kind, p.cxRatio, p.cyRatio, p.sizeH, entry.aspect, entry.defRes, entry.prsRes)
                )
            }
        }

        // Preserve held pointerIds across mode switches; release any orphaned controls so nothing sticks
        for (oldBtn in prevButtons) {
            val matched = btns.firstOrNull { it.kind == oldBtn.kind && it.pointerId == -1 }
            if (matched != null) {
                matched.pointerId = oldBtn.pointerId
            } else {
                setButtonState(0, oldBtn.kind, false)
            }
        }

        for (oldStick in prevSticks) {
            val matched = sticks.firstOrNull { it.kind == oldStick.kind && it.pointerId == -1 }
            if (matched != null) {
                matched.pointerId = oldStick.pointerId
                matched.xVal = oldStick.xVal
                matched.yVal = oldStick.yVal
            } else {
                InputOverrider.setControlState(0, oldStick.xControl, 0.0)
                InputOverrider.setControlState(0, oldStick.yControl, 0.0)
            }
        }

        if (prevDpad != null && prevDpad.pointerId != -1) {
            if (dpad != null) {
                dpad.pointerId = prevDpad.pointerId
                dpad.activeDir = prevDpad.activeDir
            } else {
                clearDpad(0, prevDpad)
            }
        }

        activeButtons = btns
        activeSticks = sticks
        activeDpad = dpad
    }

    private fun isVisibleNow(kind: ControlKind): Boolean {
        return when (kind) {
            ControlKind.ITEM_UP, ControlKind.ITEM_DOWN -> lHeld
            ControlKind.WEP_UP, ControlKind.WEP_DOWN -> rHeld
            else -> true
        }
    }

    fun onDraw(context: Context, canvas: Canvas, width: Int, height: Int) {
        WrapperDynamicHudController.tick(context)
        val mode = WrapperDynamicHudController.currentMode
        if (mode != lastMode || (activeButtons.isEmpty() && activeSticks.isEmpty() && activeDpad == null)) {
            if (mode == WrapperDynamicHudController.HudMode.CODEC_MENU || mode == WrapperDynamicHudController.HudMode.CUTSCENE) {
                isCrouched = false
                if (zToggled) {
                    zToggled = false
                    InputOverrider.setControlState(0, ControlId.GCPAD_Z_BUTTON, 0.0)
                }
            }
            lastMode = mode
            rebuildFromStore(context, mode)
        }

        val w = width.toFloat()
        val h = height.toFloat()

        for (stick in activeSticks) {
            stick.cx = stick.cxRatio * w
            stick.cy = stick.cyRatio * h
            stick.radius = stick.radiusH * h
            val rangeRect = RectF(
                stick.cx - stick.radius,
                stick.cy - stick.radius,
                stick.cx + stick.radius,
                stick.cy + stick.radius
            )
            canvas.drawBitmap(bmp(context, R.drawable.mgs_stick_range), null, rangeRect, paint)

            val thumbR = stick.radius * 0.46f
            val tx = stick.cx + stick.xVal * (stick.radius * 0.58f)
            val ty = stick.cy + stick.yVal * (stick.radius * 0.58f)
            val thumbRect = RectF(tx - thumbR, ty - thumbR, tx + thumbR, ty + thumbR)
            val tRes = if (stick.pointerId != -1) stick.thumbPrsRes else stick.thumbRes
            canvas.drawBitmap(bmp(context, tRes), null, thumbRect, paint)
        }

        activeDpad?.let { dp ->
            val sz = dp.sizeH * h
            val cx = dp.cxRatio * w
            val cy = dp.cyRatio * h
            dp.rect.set(cx - sz / 2f, cy - sz / 2f, cx + sz / 2f, cy + sz / 2f)
            val dRes = when (dp.activeDir) {
                "UP" -> R.drawable.mgs_dpad_up
                "DOWN" -> R.drawable.mgs_dpad_down
                "LEFT" -> R.drawable.mgs_dpad_left
                "RIGHT" -> R.drawable.mgs_dpad_right
                else -> R.drawable.mgs_dpad
            }
            canvas.drawBitmap(bmp(context, dRes), null, dp.rect, paint)
        }

        for (btn in activeButtons) {
            if (!isVisibleNow(btn.kind)) continue
            val bh = btn.sizeH * h
            val bw = bh * btn.aspect
            val bx = btn.cxRatio * w
            val by = btn.cyRatio * h
            btn.rect.set(bx - bw / 2f, by - bh / 2f, bx + bw / 2f, by + bh / 2f)

            val pressed = (btn.pointerId != -1) || ((btn.kind == ControlKind.Z_FPS || btn.kind == ControlKind.Z_EXIT) && zToggled)
            val res = if (btn.kind == ControlKind.X_CROUCH && isCrouched) {
                if (pressed) R.drawable.mgs_x_stand_pressed else R.drawable.mgs_x_stand
            } else {
                if (pressed) btn.prsRes else btn.defRes
            }
            canvas.drawBitmap(bmp(context, res), null, btn.rect, paint)
        }
    }

    fun onTouch(context: Context, event: MotionEvent, controllerIndex: Int, width: Int, height: Int) {
        val actionMasked = event.actionMasked
        val pIdx = if (actionMasked == MotionEvent.ACTION_POINTER_DOWN || actionMasked == MotionEvent.ACTION_POINTER_UP) {
            event.actionIndex
        } else {
            0
        }
        val pointerId = event.getPointerId(pIdx)
        val x = event.getX(pIdx)
        val y = event.getY(pIdx)

        when (actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                for (btn in activeButtons) {
                    if (!isVisibleNow(btn.kind)) continue
                    if (btn.pointerId == -1 && btn.rect.contains(x, y)) {
                        btn.pointerId = pointerId
                        setButtonState(controllerIndex, btn.kind, true)
                        return
                    }
                }
                activeDpad?.let { dp ->
                    if (dp.pointerId == -1 && dp.rect.contains(x, y)) {
                        dp.pointerId = pointerId
                        updateDpad(controllerIndex, dp, x, y)
                        return
                    }
                }
                for (stick in activeSticks) {
                    if (stick.pointerId == -1 && hypot(x - stick.cx, y - stick.cy) <= stick.radius * 1.25f) {
                        stick.pointerId = pointerId
                        updateStick(controllerIndex, stick, x, y)
                        return
                    }
                }
            }

            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until event.pointerCount) {
                    val id = event.getPointerId(i)
                    val mx = event.getX(i)
                    val my = event.getY(i)
                    activeDpad?.let { dp ->
                        if (dp.pointerId == id) updateDpad(controllerIndex, dp, mx, my)
                    }
                    for (stick in activeSticks) {
                        if (stick.pointerId == id) updateStick(controllerIndex, stick, mx, my)
                    }
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                for (btn in activeButtons) {
                    if (btn.pointerId == pointerId) {
                        btn.pointerId = -1
                        setButtonState(controllerIndex, btn.kind, false)
                    }
                }
                activeDpad?.let { dp ->
                    if (dp.pointerId == pointerId) {
                        dp.pointerId = -1
                        clearDpad(controllerIndex, dp)
                    }
                }
                for (stick in activeSticks) {
                    if (stick.pointerId == pointerId) {
                        stick.pointerId = -1
                        stick.xVal = 0f
                        stick.yVal = 0f
                        InputOverrider.setControlState(controllerIndex, stick.xControl, 0.0)
                        InputOverrider.setControlState(controllerIndex, stick.yControl, 0.0)
                    }
                }
            }

            MotionEvent.ACTION_CANCEL -> {
                for (btn in activeButtons) {
                    if (btn.pointerId != -1) {
                        btn.pointerId = -1
                        setButtonState(controllerIndex, btn.kind, false)
                    }
                }
                activeDpad?.let { dp ->
                    dp.pointerId = -1
                    clearDpad(controllerIndex, dp)
                }
                for (stick in activeSticks) {
                    stick.pointerId = -1
                    stick.xVal = 0f
                    stick.yVal = 0f
                    InputOverrider.setControlState(controllerIndex, stick.xControl, 0.0)
                    InputOverrider.setControlState(controllerIndex, stick.yControl, 0.0)
                }
            }
        }
    }

    private fun updateDpad(controllerIndex: Int, dp: LiveDpad, x: Float, y: Float) {
        val dx = x - dp.rect.centerX()
        val dy = y - dp.rect.centerY()
        val dir = if (abs(dx) > abs(dy)) {
            if (dx < 0) "LEFT" else "RIGHT"
        } else {
            if (dy < 0) "UP" else "DOWN"
        }
        if (dir != dp.activeDir) {
            clearDpad(controllerIndex, dp)
            dp.activeDir = dir
            val ctrl = when (dir) {
                "UP" -> ControlId.GCPAD_DPAD_UP
                "DOWN" -> ControlId.GCPAD_DPAD_DOWN
                "LEFT" -> ControlId.GCPAD_DPAD_LEFT
                else -> ControlId.GCPAD_DPAD_RIGHT
            }
            InputOverrider.setControlState(controllerIndex, ctrl, 1.0)
        }
    }

    private fun clearDpad(controllerIndex: Int, dp: LiveDpad) {
        dp.activeDir = ""
        InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_DPAD_UP, 0.0)
        InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_DPAD_DOWN, 0.0)
        InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_DPAD_LEFT, 0.0)
        InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_DPAD_RIGHT, 0.0)
    }

    private fun updateStick(controllerIndex: Int, stick: LiveStick, x: Float, y: Float) {
        val dx = x - stick.cx
        val dy = y - stick.cy
        val dist = hypot(dx, dy).coerceAtLeast(0.001f)
        val clamped = (dist / stick.radius).coerceAtMost(1f)
        stick.xVal = (dx / dist) * clamped
        stick.yVal = (dy / dist) * clamped
        InputOverrider.setControlState(controllerIndex, stick.xControl, stick.xVal.toDouble())
        InputOverrider.setControlState(controllerIndex, stick.yControl, -stick.yVal.toDouble())
    }

    private fun setButtonState(controllerIndex: Int, kind: ControlKind, down: Boolean) {
        val v = if (down) 1.0 else 0.0
        when (kind) {
            ControlKind.A_GRAB, ControlKind.A_FIRE, ControlKind.A_OK ->
                InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_A_BUTTON, v)
            ControlKind.B_CQC, ControlKind.B_KNOCK, ControlKind.B_BACK ->
                InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_B_BUTTON, v)
            ControlKind.X_CROUCH -> {
                if (down) isCrouched = !isCrouched
                InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_X_BUTTON, v)
            }
            ControlKind.X_STAND, ControlKind.X_DROP ->
                InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_X_BUTTON, v)
            ControlKind.Y_ACTION, ControlKind.Y_CLIMB, ControlKind.Y_LOWER, ControlKind.Y_SKIP_CALL ->
                InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_Y_BUTTON, v)
            ControlKind.Z_FPS, ControlKind.Z_EXIT -> {
                if (down) {
                    zToggled = !zToggled
                    InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_Z_BUTTON, if (zToggled) 1.0 else 0.0)
                }
            }
            ControlKind.SKIP ->
                InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_START_BUTTON, v)
            ControlKind.WEP_UP, ControlKind.ITEM_UP ->
                InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_DPAD_UP, v)
            ControlKind.WEP_DOWN, ControlKind.ITEM_DOWN ->
                InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_DPAD_DOWN, v)

            ControlKind.L_ITEM, ControlKind.L_PEEK -> {
                lHeld = down
                InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_L_DIGITAL, v)
                InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_L_ANALOG, v)
                if (!down) {
                    releaseWheelButtons(controllerIndex, ControlKind.ITEM_UP, ControlKind.ITEM_DOWN)
                }
            }

            ControlKind.R_WEP, ControlKind.R_PEEK, ControlKind.R_ZOOM -> {
                rHeld = down
                InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_R_DIGITAL, v)
                InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_R_ANALOG, v)
                if (!down) {
                    releaseWheelButtons(controllerIndex, ControlKind.WEP_UP, ControlKind.WEP_DOWN)
                }
            }

            ControlKind.CODEC -> {
                InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_START_BUTTON, v)
                InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_A_BUTTON, v)
            }

            ControlKind.PAUSE -> {
                InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_START_BUTTON, v)
                InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_B_BUTTON, v)
            }

            ControlKind.LR_PULL, ControlKind.LR_STRETCH -> {
                InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_L_DIGITAL, v)
                InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_L_ANALOG, v)
                InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_R_DIGITAL, v)
                InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_R_ANALOG, v)
            }

            ControlKind.RELOAD -> {
                if (down) {
                    Thread {
                        try {
                            InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_R_DIGITAL, 1.0)
                            InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_R_ANALOG, 1.0)
                            Thread.sleep(55)
                            InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_R_DIGITAL, 0.0)
                            InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_R_ANALOG, 0.0)
                            Thread.sleep(75)
                            InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_R_DIGITAL, 1.0)
                            InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_R_ANALOG, 1.0)
                            Thread.sleep(55)
                            InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_R_DIGITAL, 0.0)
                            InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_R_ANALOG, 0.0)
                        } catch (_: InterruptedException) {}
                    }.start()
                }
            }

            else -> {}
        }
    }

    private fun releaseWheelButtons(controllerIndex: Int, upKind: ControlKind, downKind: ControlKind) {
        for (btn in activeButtons) {
            if (btn.kind == upKind || btn.kind == downKind) {
                btn.pointerId = -1
            }
        }
        InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_DPAD_UP, 0.0)
        InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_DPAD_DOWN, 0.0)
    }
}