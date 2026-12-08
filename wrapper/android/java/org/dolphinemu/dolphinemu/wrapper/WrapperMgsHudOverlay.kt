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
import kotlin.math.hypot

/**
 * Renders and handles multi-touch for the 6-mode MGS1 Tactical Vector Mobile-Port HUD.
 * Active when Dynamic HUD is enabled and InputOverlay is not in Edit Layout mode.
 */
object WrapperMgsHudOverlay {
    private enum class Action {
        A, B, X, Y, Z, L, R, START,
        CODEC, PAUSE, RELOAD, LR_MACRO,
        UP_DPAD, DOWN_DPAD
    }

    private data class HudButton(
        val id: String,
        val action: Action,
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

    private data class HudStick(
        val id: String,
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

    private val bitmapCache = HashMap<Int, Bitmap>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private val mainStick = HudStick(
        "main_stick",
        ControlId.GCPAD_MAIN_STICK_X, ControlId.GCPAD_MAIN_STICK_Y,
        0.15f, 0.72f, 0.14f,
        R.drawable.mgs_stick_thumb, R.drawable.mgs_stick_thumb_pressed
    )

    private val cStick = HudStick(
        "c_stick",
        ControlId.GCPAD_C_STICK_X, ControlId.GCPAD_C_STICK_Y,
        0.58f, 0.79f, 0.09f,
        R.drawable.mgs_c_stick, R.drawable.mgs_c_stick_pressed
    )

    private var lHeld = false
    private var rHeld = false
    private var lastMode: WrapperDynamicHudController.HudMode? = null
    private var activeButtons: List<HudButton> = emptyList()
    private var activeSticks: List<HudStick> = emptyList()

    private fun bmp(context: Context, resId: Int): Bitmap {
        return bitmapCache.getOrPut(resId) {
            BitmapFactory.decodeResource(context.resources, resId)
        }
    }

    private fun buildLayoutForMode(mode: WrapperDynamicHudController.HudMode) {
        val codecBtn = HudButton("codec", Action.CODEC, 0.37f, 0.10f, 0.105f, 1f, R.drawable.mgs_codec, R.drawable.mgs_codec_pressed)
        val pauseBtn = HudButton("pause", Action.PAUSE, 0.63f, 0.10f, 0.105f, 1f, R.drawable.mgs_pause, R.drawable.mgs_pause_pressed)
        val lItem = HudButton("l_item", Action.L, 0.10f, 0.22f, 0.105f, 2.0f, R.drawable.mgs_l_item, R.drawable.mgs_l_item_pressed)
        val rWep = HudButton("r_wep", Action.R, 0.90f, 0.22f, 0.105f, 2.0f, R.drawable.mgs_r_wep, R.drawable.mgs_r_wep_pressed)
        val itemUp = HudButton("item_up", Action.UP_DPAD, 0.23f, 0.16f, 0.105f, 1f, R.drawable.mgs_item_up, R.drawable.mgs_item_up_pressed)
        val itemDn = HudButton("item_dn", Action.DOWN_DPAD, 0.23f, 0.31f, 0.105f, 1f, R.drawable.mgs_item_down, R.drawable.mgs_item_down_pressed)
        val wepUp = HudButton("wep_up", Action.UP_DPAD, 0.77f, 0.16f, 0.105f, 1f, R.drawable.mgs_wep_up, R.drawable.mgs_wep_up_pressed)
        val wepDn = HudButton("wep_dn", Action.DOWN_DPAD, 0.77f, 0.31f, 0.105f, 1f, R.drawable.mgs_wep_down, R.drawable.mgs_wep_down_pressed)

        val list = mutableListOf<HudButton>()
        val sticks = mutableListOf<HudStick>()

        when (mode) {
            WrapperDynamicHudController.HudMode.EXPLORATION,
            WrapperDynamicHudController.HudMode.STATIC -> {
                sticks.add(mainStick)
                sticks.add(cStick)
                list.add(HudButton("a_grab", Action.A, 0.82f, 0.74f, 0.145f, 1f, R.drawable.mgs_a_grab, R.drawable.mgs_a_grab_pressed))
                list.add(HudButton("b_cqc", Action.B, 0.71f, 0.79f, 0.135f, 1f, R.drawable.mgs_b_cqc, R.drawable.mgs_b_cqc_pressed))
                list.add(HudButton("x_crouch", Action.X, 0.92f, 0.59f, 0.135f, 1f, R.drawable.mgs_x_crouch, R.drawable.mgs_x_crouch_pressed))
                list.add(HudButton("y_act", Action.Y, 0.82f, 0.50f, 0.135f, 1f, R.drawable.mgs_y_action, R.drawable.mgs_y_action_pressed))
                list.add(HudButton("z_fps", Action.Z, 0.71f, 0.56f, 0.125f, 1f, R.drawable.mgs_z_fps, R.drawable.mgs_z_fps_pressed))
                list.add(lItem); list.add(rWep)
                if (lHeld) { list.add(itemUp); list.add(itemDn) }
                if (rHeld) { list.add(wepUp); list.add(wepDn) }
                list.add(codecBtn); list.add(pauseBtn)
            }

            WrapperDynamicHudController.HudMode.ARMED_AIM -> {
                // If in First-Person View (Z active), show First-Person / Hold-Up controls
                sticks.add(mainStick)
                list.add(HudButton("a_fire", Action.A, 0.83f, 0.72f, 0.175f, 1f, R.drawable.mgs_a_fire, R.drawable.mgs_a_fire_pressed))
                list.add(HudButton("b_cqc", Action.B, 0.70f, 0.78f, 0.13f, 1f, R.drawable.mgs_b_cqc, R.drawable.mgs_b_cqc_pressed))
                list.add(HudButton("y_lower", Action.Y, 0.83f, 0.48f, 0.135f, 1f, R.drawable.mgs_y_lower, R.drawable.mgs_y_lower_pressed))
                list.add(HudButton("z_exit", Action.Z, 0.71f, 0.53f, 0.125f, 1f, R.drawable.mgs_z_exit, R.drawable.mgs_z_exit_pressed))
                list.add(HudButton("reload", Action.RELOAD, 0.93f, 0.56f, 0.125f, 1f, R.drawable.mgs_reload, R.drawable.mgs_reload_pressed))
                list.add(HudButton("l_peek", Action.L, 0.10f, 0.22f, 0.105f, 2.0f, R.drawable.mgs_l_peek, R.drawable.mgs_l_peek_pressed))
                list.add(HudButton("r_peek", Action.R, 0.90f, 0.22f, 0.105f, 2.0f, R.drawable.mgs_r_peek, R.drawable.mgs_r_peek_pressed))
                list.add(HudButton("lr_stretch", Action.LR_MACRO, 0.50f, 0.86f, 0.10f, 2.0f, R.drawable.mgs_lr_stretch, R.drawable.mgs_lr_stretch_pressed))
                if (lHeld) { list.add(itemUp); list.add(itemDn) }
                if (rHeld) { list.add(wepUp); list.add(wepDn) }
                list.add(codecBtn); list.add(pauseBtn)
            }

            WrapperDynamicHudController.HudMode.CONTEXT_HANG -> {
                sticks.add(mainStick)
                sticks.add(cStick)
                list.add(HudButton("y_climb", Action.Y, 0.83f, 0.54f, 0.145f, 1f, R.drawable.mgs_y_climb, R.drawable.mgs_y_climb_pressed))
                list.add(HudButton("x_drop", Action.X, 0.83f, 0.76f, 0.145f, 1f, R.drawable.mgs_x_drop, R.drawable.mgs_x_drop_pressed))
                list.add(HudButton("b_knock", Action.B, 0.71f, 0.66f, 0.13f, 1f, R.drawable.mgs_b_knock, R.drawable.mgs_b_knock_pressed))
                list.add(HudButton("l_peek", Action.L, 0.10f, 0.22f, 0.105f, 2.0f, R.drawable.mgs_l_peek, R.drawable.mgs_l_peek_pressed))
                list.add(HudButton("r_peek", Action.R, 0.90f, 0.22f, 0.105f, 2.0f, R.drawable.mgs_r_peek, R.drawable.mgs_r_peek_pressed))
                list.add(HudButton("lr_pull", Action.LR_MACRO, 0.50f, 0.86f, 0.10f, 2.0f, R.drawable.mgs_lr_pull, R.drawable.mgs_lr_pull_pressed))
                list.add(codecBtn); list.add(pauseBtn)
            }

            WrapperDynamicHudController.HudMode.CODEC_MENU -> {
                sticks.add(mainStick)
                list.add(HudButton("a_ok", Action.A, 0.84f, 0.73f, 0.155f, 1f, R.drawable.mgs_a_ok, R.drawable.mgs_a_ok_pressed))
                list.add(HudButton("b_back", Action.B, 0.71f, 0.77f, 0.14f, 1f, R.drawable.mgs_b_back, R.drawable.mgs_b_back_pressed))
                list.add(lItem); list.add(rWep)
                list.add(codecBtn); list.add(pauseBtn)
            }

            WrapperDynamicHudController.HudMode.CUTSCENE -> {
                sticks.add(cStick)
                list.add(HudButton("skip", Action.START, 0.90f, 0.85f, 0.12f, 1f, R.drawable.mgs_skip, R.drawable.mgs_skip_pressed))
                list.add(HudButton("r_zoom", Action.R, 0.77f, 0.85f, 0.10f, 2.0f, R.drawable.mgs_r_zoom, R.drawable.mgs_r_zoom_pressed))
            }
        }

        activeButtons = list
        activeSticks = sticks
    }

    fun onDraw(context: Context, canvas: Canvas, width: Int, height: Int) {
        WrapperDynamicHudController.tick(context)
        val mode = WrapperDynamicHudController.currentMode
        if (mode != lastMode || activeButtons.isEmpty()) {
            lastMode = mode
            buildLayoutForMode(mode)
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

        for (btn in activeButtons) {
            val bh = btn.sizeH * h
            val bw = bh * btn.aspect
            val bx = btn.cxRatio * w
            val by = btn.cyRatio * h
            btn.rect.set(bx - bw / 2f, by - bh / 2f, bx + bw / 2f, by + bh / 2f)
            val res = if (btn.pointerId != -1) btn.prsRes else btn.defRes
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
                    if (btn.pointerId == -1 && btn.rect.contains(x, y)) {
                        btn.pointerId = pointerId
                        setButtonState(controllerIndex, btn.action, true)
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
                    for (stick in activeSticks) {
                        if (stick.pointerId == id) {
                            updateStick(controllerIndex, stick, mx, my)
                        }
                    }
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                for (btn in activeButtons) {
                    if (btn.pointerId == pointerId) {
                        btn.pointerId = -1
                        setButtonState(controllerIndex, btn.action, false)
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
                        setButtonState(controllerIndex, btn.action, false)
                    }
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

    private fun updateStick(controllerIndex: Int, stick: HudStick, x: Float, y: Float) {
        val dx = x - stick.cx
        val dy = y - stick.cy
        val dist = hypot(dx, dy).coerceAtLeast(0.001f)
        val clamped = (dist / stick.radius).coerceAtMost(1f)
        stick.xVal = (dx / dist) * clamped
        stick.yVal = (dy / dist) * clamped
        InputOverrider.setControlState(controllerIndex, stick.xControl, stick.xVal.toDouble())
        InputOverrider.setControlState(controllerIndex, stick.yControl, -stick.yVal.toDouble())
    }

    private fun setButtonState(controllerIndex: Int, action: Action, down: Boolean) {
        val v = if (down) 1.0 else 0.0
        when (action) {
            Action.A -> InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_A_BUTTON, v)
            Action.B -> InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_B_BUTTON, v)
            Action.X -> InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_X_BUTTON, v)
            Action.Y -> InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_Y_BUTTON, v)
            Action.Z -> InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_Z_BUTTON, v)
            Action.START -> InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_START_BUTTON, v)
            Action.UP_DPAD -> InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_DPAD_UP, v)
            Action.DOWN_DPAD -> InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_DPAD_DOWN, v)

            Action.L -> {
                lHeld = down
                InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_L_DIGITAL, v)
                InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_L_ANALOG, v)
                buildLayoutForMode(WrapperDynamicHudController.currentMode)
            }

            Action.R -> {
                rHeld = down
                InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_R_DIGITAL, v)
                InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_R_ANALOG, v)
                buildLayoutForMode(WrapperDynamicHudController.currentMode)
            }

            Action.CODEC -> {
                InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_START_BUTTON, v)
                InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_A_BUTTON, v)
            }

            Action.PAUSE -> {
                InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_START_BUTTON, v)
                InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_B_BUTTON, v)
            }

            Action.LR_MACRO -> {
                InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_L_DIGITAL, v)
                InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_L_ANALOG, v)
                InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_R_DIGITAL, v)
                InputOverrider.setControlState(controllerIndex, ControlId.GCPAD_R_ANALOG, v)
            }

            Action.RELOAD -> {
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
        }
    }
}
