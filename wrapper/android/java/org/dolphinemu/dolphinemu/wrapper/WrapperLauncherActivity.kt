package org.dolphinemu.dolphinemu.wrapper

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import org.dolphinemu.dolphinemu.R
import org.dolphinemu.dolphinemu.ui.main.MainActivity
import org.dolphinemu.dolphinemu.utils.DirectoryInitialization
import org.dolphinemu.dolphinemu.utils.PermissionsHandler
import java.io.File

class WrapperLauncherActivity : AppCompatActivity() {
    private lateinit var config: WrapperConfig
    private lateinit var txtDiscStatus: TextView
    private lateinit var txtDisc1Path: TextView
    private lateinit var txtDisc2Path: TextView
    private lateinit var txtDiagInfo: TextView
    private lateinit var txtRiivolutionStatus: TextView
    private lateinit var swDynamicHud: Switch

    private val pickDisc1Launcher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri != null) {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                config.disc1Path = uri.toString()
                refreshDiscStatus()
            }
        }

    private val pickDisc2Launcher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri != null) {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                config.disc2Path = uri.toString()
                refreshDiscStatus()
            }
        }

    private val exportSaveLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri: Uri? ->
            if (uri != null) {
                val result = WrapperSaveManager.exportSave(this, uri)
                val msg = result.getOrElse { it.message ?: "Export failed." }
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            }
        }

    private val importSaveLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri != null) {
                val result = WrapperSaveManager.importSave(this, uri)
                val msg = result.getOrElse { it.message ?: "Import failed." }
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            }
        }

    private val importModLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri != null) {
                val result = WrapperAssets.importModZip(this, uri)
                val msg = result.getOrElse { it.message ?: "Mod import failed." }
                txtRiivolutionStatus.text = WrapperAssets.getModStatusSummary(this)
        txtRiivolutionStatus.postDelayed({ txtRiivolutionStatus.text = WrapperAssets.getModStatusSummary(this) }, 1000)
                txtDiagInfo.text = WrapperAssets.getFontDiagnostics(this)
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        Thread.setDefaultUncaughtExceptionHandler { _, e ->
            try { File(filesDir, "crash.txt").writeText(e.stackTraceToString()) } catch (_: Exception) {}
            try { File("/sdcard/Download/mgs_wrapper_crash.txt").writeText(e.stackTraceToString()) } catch (_: Exception) {}
        }
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_wrapper_launcher)
        config = WrapperConfig(this)

        if (!PermissionsHandler.hasWriteAccess(this)) {
            PermissionsHandler.requestWritePermission(this)
        }
        DirectoryInitialization.start(this)

        txtDiscStatus = findViewById(R.id.txt_disc_status)
        txtDisc1Path = findViewById(R.id.txt_disc1_path)
        txtDisc2Path = findViewById(R.id.txt_disc2_path)
        txtDiagInfo = findViewById(R.id.txt_diag_info)
        txtRiivolutionStatus = findViewById(R.id.txt_riivolution_status)

        setupAccordion(R.id.hdr_graphics, R.id.body_graphics, "Graphics & performance")
        setupAccordion(R.id.hdr_controls, R.id.body_controls, "Controls")
        setupAccordion(R.id.hdr_overlay, R.id.body_overlay, "Overlay")
        setupAccordion(R.id.hdr_localization, R.id.body_localization, "Localization & mods")
        setupAccordion(R.id.hdr_discs, R.id.body_discs, "Discs & saves")
        setupAccordion(R.id.hdr_diagnostics, R.id.body_diagnostics, "Diagnostics")

        setupGraphicsSpinners()

        swDynamicHud = findViewById(R.id.sw_dynamic_hud)
        swDynamicHud.isChecked = config.dynamicHudEnabled
        swDynamicHud.setOnCheckedChangeListener { _, isChecked -> config.dynamicHudEnabled = isChecked }

        findViewById<Button>(R.id.btn_customize_hud).setOnClickListener {
            startActivity(Intent(this, WrapperHudEditorActivity::class.java))
        }

        val swShowFps = findViewById<Switch>(R.id.sw_show_fps)
        swShowFps.isChecked = config.showFps
        swShowFps.setOnCheckedChangeListener { _, isChecked -> config.showFps = isChecked }

        val swPerfStats = findViewById<Switch>(R.id.sw_perf_stats)
        swPerfStats.isChecked = config.showPerfStats
        swPerfStats.setOnCheckedChangeListener { _, isChecked -> config.showPerfStats = isChecked }

        val swArabic = findViewById<Switch>(R.id.sw_arabic)
        swArabic.isChecked = config.arabicEnabled
        swArabic.setOnCheckedChangeListener { _, isChecked ->
            config.arabicEnabled = isChecked
            txtRiivolutionStatus.text = WrapperAssets.deployRiivolutionIfNeeded(this, isChecked)
            txtDiagInfo.text = WrapperAssets.getFontDiagnostics(this)
        }

        val locBody = findViewById<ViewGroup>(R.id.body_localization)
        val btnImportMod = Button(this).apply {
            text = "Import External Mod (.zip)"
            setOnClickListener {
                importModLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
            }
        }
        locBody.addView(btnImportMod)
        txtRiivolutionStatus.text = WrapperAssets.getModStatusSummary(this)


        findViewById<Button>(R.id.btn_gpu_driver).setOnClickListener {
            WrapperGpuDriverHelper.openGpuDriverSettings(this)
        }

        findViewById<Button>(R.id.btn_pick_disc1).setOnClickListener {
            pickDisc1Launcher.launch(arrayOf("*/*"))
        }

        findViewById<Button>(R.id.btn_pick_disc2).setOnClickListener {
            pickDisc2Launcher.launch(arrayOf("*/*"))
        }

        findViewById<Button>(R.id.btn_export_save).setOnClickListener {
            exportSaveLauncher.launch(WrapperSaveManager.suggestedExportFileName())
        }

        findViewById<Button>(R.id.btn_import_save).setOnClickListener {
            importSaveLauncher.launch(arrayOf("*/*"))
        }

        findViewById<Button>(R.id.btn_open_dolphin).setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java))
        }

        findViewById<Button>(R.id.btn_play).setOnClickListener {
            if (config.disc1Path.isEmpty()) autoDetectDiscs()
            if (config.disc1Path.isEmpty()) {
                Toast.makeText(this, "Please select Disc 1 (.rvz / .iso) first.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            WrapperIniWriter.applySettings(config)
            val status = WrapperAssets.deployRiivolutionIfNeeded(this, config.arabicEnabled)
            txtRiivolutionStatus.text = status
            val launchPath = WrapperAssets.buildLaunchTarget(this, config.disc1Path, config.arabicEnabled)
            WrapperLaunchHelper.launchGame(this, launchPath)
        }

        autoDetectDiscs()
        refreshDiscStatus()
        txtDiagInfo.text = WrapperAssets.getFontDiagnostics(this)
    }

    override fun onResume() {
        super.onResume()
        if (::swDynamicHud.isInitialized) {
            swDynamicHud.isChecked = config.dynamicHudEnabled
        }
        if (::txtRiivolutionStatus.isInitialized) {
            txtRiivolutionStatus.text = WrapperAssets.getModStatusSummary(this)
        }
    }

    private fun setupGraphicsSpinners() {
        val backends = listOf("Vulkan", "OpenGL")
        val spnBackend = findViewById<Spinner>(R.id.spn_backend)
        spnBackend.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, backends)
        spnBackend.setSelection(if (config.videoBackend == "OpenGL") 1 else 0)
        spnBackend.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                config.videoBackend = backends[pos]
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }

        val resolutions = listOf("1x Native (480p)", "2x (720p)", "3x (1080p)")
        val spnRes = findViewById<Spinner>(R.id.spn_resolution)
        spnRes.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, resolutions)
        spnRes.setSelection((config.internalResolution - 1).coerceIn(0, 2))
        spnRes.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                config.internalResolution = pos + 1
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }

        val fpsOpts = listOf("60 FPS", "45 FPS", "30 FPS", "120 FPS", "Unlimited")
        val spnFps = findViewById<Spinner>(R.id.spn_fps_limit)
        spnFps.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, fpsOpts)
        spnFps.setSelection(fpsOpts.indexOf(config.fpsLimit).coerceAtLeast(0))
        spnFps.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                config.fpsLimit = fpsOpts[pos]
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }

        val aspects = listOf("16:9", "4:3")
        val spnAspect = findViewById<Spinner>(R.id.spn_aspect)
        spnAspect.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, aspects)
        spnAspect.setSelection(if (config.aspectRatio == "4:3") 1 else 0)
        spnAspect.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                config.aspectRatio = aspects[pos]
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
    }

    private fun setupAccordion(headerId: Int, bodyId: Int, title: String) {
        val header = findViewById<TextView>(headerId)
        val body = findViewById<View>(bodyId)
        header.setOnClickListener {
            val open = body.visibility == View.VISIBLE
            body.visibility = if (open) View.GONE else View.VISIBLE
            header.text = (if (open) "+  " else "-  ") + title
        }
    }

    private fun autoDetectDiscs() {
        val mgsDir = File("/sdcard/Mgs")
        val list = mgsDir.listFiles()?.filter {
            val n = it.name.lowercase()
            n.endsWith(".rvz") || n.endsWith(".iso")
        } ?: return

        if (config.disc1Path.isEmpty()) {
            val d1 = list.firstOrNull { it.name.lowercase().contains("disc 1") } ?: list.firstOrNull()
            if (d1 != null) config.disc1Path = d1.absolutePath
        }
        if (config.disc2Path.isEmpty()) {
            val d2 = list.firstOrNull { it.name.lowercase().contains("disc 2") }
            if (d2 != null) config.disc2Path = d2.absolutePath
        }
    }

    private fun cleanDisplayName(rawPath: String): String {
        val decoded = Uri.decode(rawPath)
        return decoded.substringAfterLast('/').substringAfterLast(':')
    }

    private fun refreshDiscStatus() {
        val p1 = config.disc1Path
        val p2 = config.disc2Path
        if (p1.isEmpty()) {
            txtDiscStatus.text = "Disc 1 not selected — open Discs & saves"
            txtDisc1Path.text = "Disc 1: Not selected"
        } else {
            val name1 = cleanDisplayName(p1)
            txtDiscStatus.text = "Ready: $name1"
            txtDisc1Path.text = "Disc 1: $name1"
        }
        txtDisc2Path.text = if (p2.isEmpty()) "Disc 2: Not selected" else "Disc 2: ${cleanDisplayName(p2)}"
    }
}
