package org.dolphinemu.dolphinemu.wrapper

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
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
    private lateinit var txtDiscPath: TextView
    private lateinit var txtDiagInfo: TextView
    private lateinit var txtRiivolutionStatus: TextView

    private val pickDiscLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri != null) {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
                config.disc1Path = uri.toString()
                refreshDiscStatus()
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
        txtDiscPath = findViewById(R.id.txt_disc_path)
        txtDiagInfo = findViewById(R.id.txt_diag_info)
        txtRiivolutionStatus = findViewById(R.id.txt_riivolution_status)

        setupAccordion(R.id.hdr_graphics, R.id.body_graphics, "Graphics & performance")
        setupAccordion(R.id.hdr_controls, R.id.body_controls, "Controls")
        setupAccordion(R.id.hdr_localization, R.id.body_localization, "Localization & mods")
        setupAccordion(R.id.hdr_discs, R.id.body_discs, "Discs & saves")
        setupAccordion(R.id.hdr_overlay, R.id.body_overlay, "Overlay & Dynamic HUD")
        setupAccordion(R.id.hdr_diagnostics, R.id.body_diagnostics, "Diagnostics")

        val spnBackend = findViewById<Spinner>(R.id.spn_backend)
        val backends = listOf("Vulkan", "OpenGL")
        spnBackend.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, backends)
        spnBackend.setSelection(if (config.videoBackend == "OpenGL") 1 else 0)

        val swArabic = findViewById<Switch>(R.id.sw_arabic)
        swArabic.isChecked = config.arabicEnabled
        swArabic.setOnCheckedChangeListener { _, isChecked -> config.arabicEnabled = isChecked }

        val swDynamicHud = findViewById<Switch>(R.id.sw_dynamic_hud)
        swDynamicHud.isChecked = config.dynamicHudEnabled
        swDynamicHud.setOnCheckedChangeListener { _, isChecked -> config.dynamicHudEnabled = isChecked }

        findViewById<Button>(R.id.btn_pick_disc).setOnClickListener {
            pickDiscLauncher.launch(arrayOf("*/*"))
        }

        findViewById<Button>(R.id.btn_open_dolphin).setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java))
        }

        findViewById<Button>(R.id.btn_play).setOnClickListener {
            config.videoBackend = spnBackend.selectedItem.toString()
            if (config.disc1Path.isEmpty()) {
                autoDetectDisc()
            }
            if (config.disc1Path.isEmpty()) {
                Toast.makeText(this, "Please select Disc 1 (.rvz / .iso) first.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val status = WrapperAssets.deployRiivolutionIfNeeded(this, config.arabicEnabled)
            txtRiivolutionStatus.text = status
            WrapperLaunchHelper.launchGame(this, config.disc1Path)
        }

        autoDetectDisc()
        refreshDiscStatus()
        txtDiagInfo.text = WrapperAssets.getFontDiagnostics(this)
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

    private fun autoDetectDisc() {
        if (config.disc1Path.isNotEmpty()) return
        val mgsDir = File("/sdcard/Mgs")
        val found = mgsDir.listFiles()?.firstOrNull {
            val n = it.name.lowercase()
            (n.endsWith(".rvz") || n.endsWith(".iso")) && n.contains("disc 1")
        } ?: mgsDir.listFiles()?.firstOrNull {
            val n = it.name.lowercase()
            n.endsWith(".rvz") || n.endsWith(".iso")
        }
        if (found != null && found.exists()) {
            config.disc1Path = found.absolutePath
        }
    }

    private fun refreshDiscStatus() {
        val p = config.disc1Path
        if (p.isEmpty()) {
            txtDiscStatus.text = "Disc 1 not selected — open Discs & saves to select .rvz"
            txtDiscPath.text = "No file selected"
        } else {
            val name = p.substringAfterLast('/')
            txtDiscStatus.text = "Ready: $name"
            txtDiscPath.text = p
        }
    }
}
