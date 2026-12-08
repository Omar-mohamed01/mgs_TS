package org.dolphinemu.dolphinemu.wrapper

import android.app.AlertDialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import org.dolphinemu.dolphinemu.R
import org.dolphinemu.dolphinemu.wrapper.WrapperDynamicHudController.HudMode
import org.dolphinemu.dolphinemu.wrapper.WrapperHudLayoutStore.ControlKind
import org.dolphinemu.dolphinemu.wrapper.WrapperHudLayoutStore.ControlPlacement
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class WrapperHudEditorActivity : AppCompatActivity() {
    private val editableModes = listOf(
        HudMode.EXPLORATION,
        HudMode.ARMED_AIM,
        HudMode.CONTEXT_HANG,
        HudMode.CODEC_MENU,
        HudMode.CUTSCENE
    )
    private val modeLabels = listOf(
        "1) Exploration",
        "2) Armed / 1st-P",
        "3) Wall / Hang",
        "4) Codec / Menus",
        "5) Cutscene"
    )

    private var currentMode: HudMode = HudMode.EXPLORATION
    private var currentItems: MutableList<ControlPlacement> = mutableListOf()
    private var selectedIndex: Int = -1

    private lateinit var canvasView: HudEditorCanvasView
    private lateinit var seekSize: SeekBar
    private lateinit var txtSelected: TextView

    private val exportLayoutLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri != null) {
                try {
                    val json = WrapperHudLayoutStore.exportAllLayoutsJson(this)
                    contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                    Toast.makeText(this, "Exported HUD layout JSON!", Toast.LENGTH_LONG).show()
                } catch (e: Exception) {
                    Toast.makeText(this, "Export failed: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#111316"))
        }

        canvasView = HudEditorCanvasView(this)
        root.addView(
            canvasView,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )

        // Compact top toolbar
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#CC111316"))
            setPadding(16, 10, 16, 10)
        }

        val spnMode = Spinner(this).apply {
            adapter = ArrayAdapter(this@WrapperHudEditorActivity, android.R.layout.simple_spinner_dropdown_item, modeLabels)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                    saveCurrent()
                    loadMode(editableModes[pos])
                }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        }
        bar.addView(spnMode, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f))

        fun mkBtn(label: String, bgHex: String, onClick: () -> Unit): Button {
            return Button(this).apply {
                text = label
                textSize = 11f
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor(bgHex))
                setPadding(14, 6, 14, 6)
                setOnClickListener { onClick() }
            }
        }

        val lpBtn = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginStart = 8
        }

        bar.addView(mkBtn("+ Add", "#232830") { showAddDialog() }, lpBtn)
        bar.addView(mkBtn("Delete", "#8B1A24") { deleteSelected() }, lpBtn)
        bar.addView(mkBtn("Reset", "#232830") {
            WrapperHudLayoutStore.resetModeLayout(this, currentMode)
            loadMode(currentMode)
            Toast.makeText(this, "Mode reset to default", Toast.LENGTH_SHORT).show()
        }, lpBtn)
        bar.addView(mkBtn("Export Layout", "#232830") { exportLayout() }, lpBtn)
        bar.addView(mkBtn("Save & Exit", "#C91E2B") {
            saveCurrent()
            WrapperMgsHudOverlay.invalidateLayout()
            finish()
        }, lpBtn)

        root.addView(
            bar,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP)
        )

        // Bottom size bar for selected button
        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#CC111316"))
            setPadding(20, 8, 20, 8)
        }
        txtSelected = TextView(this).apply {
            text = "Tap a button to drag or resize"
            setTextColor(Color.parseColor("#F2F4F7"))
            textSize = 12f
        }
        seekSize = SeekBar(this).apply {
            max = 30 // maps 0.06..0.36
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser && selectedIndex in currentItems.indices) {
                        currentItems[selectedIndex].sizeH = 0.06f + progress * 0.01f
                        canvasView.invalidate()
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) { saveCurrent() }
            })
        }
        bottomBar.addView(txtSelected, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bottomBar.addView(seekSize, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f))

        root.addView(
            bottomBar,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM)
        )

        setContentView(root)
        loadMode(HudMode.EXPLORATION)
    }

    private fun loadMode(mode: HudMode) {
        currentMode = mode
        currentItems = WrapperHudLayoutStore.getModeLayout(this, mode)
        selectedIndex = if (currentItems.isNotEmpty()) 0 else -1
        updateSelectionUi()
        canvasView.invalidate()
    }

    private fun saveCurrent() {
        if (currentItems.isNotEmpty()) {
            WrapperHudLayoutStore.saveModeLayout(this, currentMode, currentItems)
        }
    }

    private fun updateSelectionUi() {
        if (selectedIndex in currentItems.indices) {
            val item = currentItems[selectedIndex]
            val entry = WrapperHudLayoutStore.entryFor(item.kind)
            txtSelected.text = "Selected: ${entry.label}"
            seekSize.progress = ((item.sizeH - 0.06f) / 0.01f).toInt().coerceIn(0, 30)
        } else {
            txtSelected.text = "No button selected"
        }
    }

    private fun deleteSelected() {
        if (selectedIndex !in currentItems.indices) return
        val removed = currentItems.removeAt(selectedIndex)
        selectedIndex = if (currentItems.isNotEmpty()) (selectedIndex - 1).coerceAtLeast(0) else -1
        saveCurrent()
        updateSelectionUi()
        canvasView.invalidate()
        Toast.makeText(this, "Removed ${WrapperHudLayoutStore.entryFor(removed.kind).label}", Toast.LENGTH_SHORT).show()
    }

    private fun showAddDialog() {
        val entries = WrapperHudLayoutStore.catalog
        val names = entries.map { it.label }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Add Button to Mode")
            .setItems(names) { _, which ->
                val chosen = entries[which]
                currentItems.add(ControlPlacement(chosen.kind, 0.50f, 0.50f, chosen.defaultSizeH))
                selectedIndex = currentItems.lastIndex
                saveCurrent()
                updateSelectionUi()
                canvasView.invalidate()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun exportLayout() {
        saveCurrent()
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        exportLayoutLauncher.launch("mgs_hud_layout_$stamp.json")
    }

    private inner class HudEditorCanvasView(context: Context) : View(context) {
        private val bmpCache = HashMap<Int, Bitmap>()
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val gridPaint = Paint().apply {
            color = Color.parseColor("#22FFFFFF")
            strokeWidth = 2f
        }
        private val selPaint = Paint().apply {
            color = Color.parseColor("#C91E2B")
            style = Paint.Style.STROKE
            strokeWidth = 5f
        }
        private var dragging = false

        private fun getBmp(resId: Int): Bitmap {
            return bmpCache.getOrPut(resId) { BitmapFactory.decodeResource(resources, resId) }
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            for (i in 1..9) {
                canvas.drawLine(w * i / 10f, 0f, w * i / 10f, h, gridPaint)
                canvas.drawLine(0f, h * i / 10f, w, h * i / 10f, gridPaint)
            }

            currentItems.forEachIndexed { idx, item ->
                val entry = WrapperHudLayoutStore.entryFor(item.kind)
                val bh = item.sizeH * h
                val bw = bh * entry.aspect
                val cx = item.cxRatio * w
                val cy = item.cyRatio * h
                val rect = RectF(cx - bw / 2f, cy - bh / 2f, cx + bw / 2f, cy + bh / 2f)

                canvas.drawBitmap(getBmp(entry.defRes), null, rect, paint)
                if (item.kind == ControlKind.MAIN_STICK) {
                    val tr = bw * 0.25f
                    val thumbRect = RectF(cx - tr, cy - tr, cx + tr, cy + tr)
                    canvas.drawBitmap(getBmp(R.drawable.mgs_stick_thumb), null, thumbRect, paint)
                }
                if (idx == selectedIndex) {
                    canvas.drawRect(rect, selPaint)
                }
            }
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            val w = width.toFloat().coerceAtLeast(1f)
            val h = height.toFloat().coerceAtLeast(1f)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    for (i in currentItems.indices.reversed()) {
                        val item = currentItems[i]
                        val entry = WrapperHudLayoutStore.entryFor(item.kind)
                        val bh = item.sizeH * h
                        val bw = bh * entry.aspect
                        val cx = item.cxRatio * w
                        val cy = item.cyRatio * h
                        val rect = RectF(cx - bw / 2f, cy - bh / 2f, cx + bw / 2f, cy + bh / 2f)
                        if (rect.contains(event.x, event.y)) {
                            selectedIndex = i
                            dragging = true
                            updateSelectionUi()
                            invalidate()
                            return true
                        }
                    }
                    dragging = false
                }

                MotionEvent.ACTION_MOVE -> {
                    if (dragging && selectedIndex in currentItems.indices) {
                        currentItems[selectedIndex].cxRatio = (event.x / w).coerceIn(0.04f, 0.96f)
                        currentItems[selectedIndex].cyRatio = (event.y / h).coerceIn(0.05f, 0.95f)
                        invalidate()
                        return true
                    }
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (dragging) {
                        dragging = false
                        saveCurrent()
                        return true
                    }
                }
            }
            return true
        }
    }
}
