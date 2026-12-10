package org.dolphinemu.dolphinemu.wrapper

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import org.dolphinemu.dolphinemu.NativeLibrary
import org.dolphinemu.dolphinemu.R
import org.dolphinemu.dolphinemu.ui.main.MainActivity
import org.dolphinemu.dolphinemu.utils.DirectoryInitialization
import org.dolphinemu.dolphinemu.utils.PermissionsHandler
import java.io.File
import kotlin.concurrent.thread

class WrapperLauncherActivity : AppCompatActivity() {
    private lateinit var config: WrapperConfig
    private lateinit var txtDiscStatus: TextView
    private lateinit var txtDisc1Path: TextView
    private lateinit var txtDisc2Path: TextView
    private lateinit var txtDiagInfo: TextView
    private lateinit var txtRiivolutionStatus: TextView
    private lateinit var swDynamicHud: Switch

    private var disc1XdeltaUri: Uri? = null
    private var disc2XdeltaUri: Uri? = null
    private var outputFolderUri: Uri? = null
    private lateinit var txtXdeltaStatus: TextView

    private fun takeReadWritePermission(uri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        try {
            contentResolver.takePersistableUriPermission(uri, flags)
        } catch (_: SecurityException) {
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) {}
        }
    }

    private val pickDisc1Launcher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri != null) {
                takeReadWritePermission(uri)
                config.disc1Path = uri.toString()
                refreshDiscStatus()
                refreshXdeltaSummary()
            }
        }

    private val pickDisc2Launcher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri != null) {
                takeReadWritePermission(uri)
                config.disc2Path = uri.toString()
                refreshDiscStatus()
                refreshXdeltaSummary()
            }
        }

    private val pickDisc1XdeltaLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri != null) {
                disc1XdeltaUri = uri
                refreshXdeltaSummary()
            }
        }

    private val pickDisc2XdeltaLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri != null) {
                disc2XdeltaUri = uri
                refreshXdeltaSummary()
            }
        }

    private val pickOutputFolderLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
            if (uri != null) {
                takeReadWritePermission(uri)
                outputFolderUri = uri
                WrapperDiscPatcher.saveOutputFolder(this, uri)
                refreshXdeltaSummary()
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
        outputFolderUri = WrapperDiscPatcher.getSavedOutputTreeUri(this)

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

        setupLocalizationModButtons()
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
            WrapperDiscPatcher.ensureAutoDiscChangeConfig(this)
            val status = WrapperAssets.deployRiivolutionIfNeeded(this, config.arabicEnabled)
            txtRiivolutionStatus.text = status
            val useRiivolution = config.arabicEnabled && !isPatchedArIso(config.disc1Path)
            val launchPath = WrapperAssets.buildLaunchTarget(this, config.disc1Path, useRiivolution)
            WrapperLaunchHelper.launchGame(this, launchPath)
        }

        autoDetectDiscs()
        refreshDiscStatus()
        refreshXdeltaSummary()
        txtDiagInfo.text = WrapperAssets.getFontDiagnostics(this)
    }

    private fun setupLocalizationModButtons() {
        val locBody = findViewById<ViewGroup>(R.id.body_localization)

        val btnImportMod = Button(this).apply {
            text = "Import External Mod (.zip)"
            setOnClickListener {
                importModLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
            }
        }
        locBody.addView(btnImportMod)

        txtXdeltaStatus = TextView(this).apply {
            setPadding(0, 16, 0, 8)
            textSize = 12f
        }
        locBody.addView(txtXdeltaStatus)

        val btnPickPatch1 = Button(this).apply {
            text = "1. Select Disc1arabic.xdelta"
            setOnClickListener { pickDisc1XdeltaLauncher.launch(arrayOf("*/*")) }
        }
        locBody.addView(btnPickPatch1)

        val btnPickPatch2 = Button(this).apply {
            text = "2. Select Disc2arabic.xdelta"
            setOnClickListener { pickDisc2XdeltaLauncher.launch(arrayOf("*/*")) }
        }
        locBody.addView(btnPickPatch2)

        val btnPickGame1 = Button(this).apply {
            text = "3a. Select Game Disc 1 (.rvz / .iso)"
            setOnClickListener { pickDisc1Launcher.launch(arrayOf("*/*")) }
        }
        locBody.addView(btnPickGame1)

        val btnPickGame2 = Button(this).apply {
            text = "3b. Select Game Disc 2 (.rvz / .iso)"
            setOnClickListener { pickDisc2Launcher.launch(arrayOf("*/*")) }
        }
        locBody.addView(btnPickGame2)

        val btnPickOutFolder = Button(this).apply {
            text = "4. Select Output Folder"
            setOnClickListener { pickOutputFolderLauncher.launch(outputFolderUri) }
        }
        locBody.addView(btnPickOutFolder)

        val btnApplyMod = Button(this).apply {
            text = "Apply Mod (Disc 1 & Disc 2)"
            setOnClickListener { startBatchXdeltaFlow() }
        }
        locBody.addView(btnApplyMod)
    }

    private fun refreshXdeltaSummary() {
        if (!::txtXdeltaStatus.isInitialized) return
        val p1 = disc1XdeltaUri?.let { cleanDisplayName(it.toString()) } ?: "Not selected"
        val p2 = disc2XdeltaUri?.let { cleanDisplayName(it.toString()) } ?: "Not selected"
        val g1 = if (config.disc1Path.isEmpty()) "Not selected" else cleanDisplayName(config.disc1Path)
        val g2 = if (config.disc2Path.isEmpty()) "Not selected" else cleanDisplayName(config.disc2Path)
        val outDir = WrapperDiscPatcher.getOutputFolderDisplayName(this)
        txtXdeltaStatus.text =
            "xdelta Patcher:\n" +
            "• Patch 1: $p1\n" +
            "• Patch 2: $p2\n" +
            "• Game Disc 1: $g1\n" +
            "• Game Disc 2: $g2\n" +
            "• Output Folder: $outDir"
    }

    private fun startBatchXdeltaFlow() {
        val jobs = mutableListOf<WrapperDiscPatcher.PatchJob>()
        if (disc1XdeltaUri != null) {
            if (config.disc1Path.isEmpty()) {
                Toast.makeText(this, "Select Game Disc 1 (.rvz / .iso) first.", Toast.LENGTH_SHORT).show()
                return
            }
            jobs.add(WrapperDiscPatcher.PatchJob(1, config.disc1Path, disc1XdeltaUri!!))
        }
        if (disc2XdeltaUri != null) {
            if (config.disc2Path.isEmpty()) {
                Toast.makeText(this, "Select Game Disc 2 (.rvz / .iso) first.", Toast.LENGTH_SHORT).show()
                return
            }
            jobs.add(WrapperDiscPatcher.PatchJob(2, config.disc2Path, disc2XdeltaUri!!))
        }
        if (jobs.isEmpty()) {
            Toast.makeText(this, "Select Disc1arabic.xdelta and/or Disc2arabic.xdelta first.", Toast.LENGTH_SHORT).show()
            return
        }

        val chkDeleteOrig = CheckBox(this).apply {
            text = "Delete original RVZ/ISO files after each disc succeeds"
            isChecked = true
        }

        AlertDialog.Builder(this)
            .setTitle("Apply Mod (${jobs.size} Disc${if (jobs.size > 1) "s" else ""})")
            .setMessage(
                "Output folder:\n${WrapperDiscPatcher.getOutputFolderDisplayName(this)}\n\n" +
                "Each disc will be converted (if RVZ), patched, verified, and auto-assigned with Auto Disc Change enabled."
            )
            .setView(chkDeleteOrig)
            .setPositiveButton("Apply Mod") { _, _ ->
                executeBatchXdelta(jobs, chkDeleteOrig.isChecked)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun executeBatchXdelta(jobs: List<WrapperDiscPatcher.PatchJob>, deleteOriginal: Boolean) {
        val statusText = TextView(this).apply {
            text = "Starting..."
            setPadding(48, 32, 48, 16)
        }
        val progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            setPadding(48, 8, 48, 24)
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(statusText)
            addView(progressBar)
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle("Applying Arabic Mod")
            .setView(container)
            .setCancelable(false)
            .setNegativeButton("Cancel") { _, _ ->
                NativeLibrary.cancelDiscPatch()
                statusText.text = "Cancelling & cleaning up..."
            }
            .show()

        thread {
            var errorMsg: String? = null
            for ((idx, job) in jobs.withIndex()) {
                val res = WrapperDiscPatcher.patchDiscTransactional(
                    context = this,
                    job = job,
                    outputTreeUri = outputFolderUri,
                    deleteOriginalOnSuccess = deleteOriginal,
                    onStage = { msg, pct ->
                        runOnUiThread {
                            statusText.text = "[${idx + 1}/${jobs.size}] $msg"
                            progressBar.progress = pct
                        }
                    }
                )
                val path = res.getOrElse {
                    errorMsg = it.stackTraceToString().take(1500)
                    it.message?.let { m -> errorMsg = "$m\n\n---\n${it.stackTraceToString().take(800)}" }
                    break
                }
                if (job.discNumber == 1) config.disc1Path = path else config.disc2Path = path
            }

            runOnUiThread {
                dialog.dismiss()
                refreshDiscStatus()
                refreshXdeltaSummary()
                if (errorMsg == null) {
                    AlertDialog.Builder(this)
                        .setTitle("Success")
                        .setMessage("Mod applied! Disc 1 & Disc 2 are ready with Auto Disc Change enabled.")
                        .setPositiveButton("OK", null)
                        .show()
                } else {
                    val fullErr = errorMsg!!
                    runCatching { File("/sdcard/Download/mgs_patch_error.txt").writeText(fullErr) }
                    AlertDialog.Builder(this)
                        .setTitle("Patch Failed")
                        .setMessage(fullErr)
                        .setPositiveButton("Copy Error") { _, _ ->
                            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("MGS Patch Error", fullErr))
                            Toast.makeText(this, "Copied to clipboard", Toast.LENGTH_SHORT).show()
                        }
                        .setNegativeButton("Close", null)
                        .show()
                }
            }
        }
    }

    private fun isPatchedArIso(pathOrUri: String): Boolean =
        Uri.decode(pathOrUri).lowercase().endsWith("_ar.iso")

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
        val searchDirs = listOfNotNull(
            WrapperDiscPatcher.getSavedOutputDir(this),
            WrapperDiscPatcher.getDefaultGamesDir(this),
            File("/sdcard/Mgs")
        )
        val candidates = searchDirs.flatMap { it.listFiles()?.toList().orEmpty() }
            .filter {
                val n = it.name.lowercase()
                n.endsWith(".rvz") || n.endsWith(".iso")
            }
        if (candidates.isEmpty()) return

        if (config.disc1Path.isEmpty()) {
            val d1 = candidates.firstOrNull { isPatchedArIso(it.name) && it.name.lowercase().contains("disc1") }
                ?: candidates.firstOrNull { it.name.lowercase().contains("disc1") || it.name.lowercase().contains("disc 1") }
                ?: candidates.firstOrNull()
            if (d1 != null) config.disc1Path = d1.absolutePath
        }
        if (config.disc2Path.isEmpty()) {
            val d2 = candidates.firstOrNull { isPatchedArIso(it.name) && it.name.lowercase().contains("disc2") }
                ?: candidates.firstOrNull { it.name.lowercase().contains("disc2") || it.name.lowercase().contains("disc 2") }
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