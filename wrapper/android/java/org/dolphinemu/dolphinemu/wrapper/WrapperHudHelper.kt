package org.dolphinemu.dolphinemu.wrapper

import android.app.Activity
import android.content.Context
import android.widget.Toast
import org.dolphinemu.dolphinemu.NativeLibrary
import org.dolphinemu.dolphinemu.utils.DirectoryInitialization
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object WrapperHudHelper {
    fun isDynamicHud(context: Context): Boolean {
        return WrapperConfig(context).dynamicHudEnabled
    }

    fun getMenuTitle(context: Context): String {
        return if (isDynamicHud(context)) "HUD Mode: Dynamic" else "HUD Mode: Static"
    }

    fun toggleHudMode(context: Context): Boolean {
        val cfg = WrapperConfig(context)
        val next = !cfg.dynamicHudEnabled
        cfg.dynamicHudEnabled = next
        val label = if (next) "Dynamic HUD" else "Static HUD"
        Toast.makeText(context, "Switched to $label", Toast.LENGTH_SHORT).show()
        return next
    }

    fun dumpRamSnapshot(context: Context) {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val downloadDir = File("/sdcard/Download")
        val targetDir = if (downloadDir.exists() && downloadDir.canWrite()) {
            downloadDir
        } else {
            File(DirectoryInitialization.getUserDirectory() ?: context.filesDir.absolutePath, "Dump").apply {
                mkdirs()
            }
        }
        val outFile = File(targetDir, "mgs_ram_$stamp.bin")
        Toast.makeText(context, "Dumping MEM1 RAM...", Toast.LENGTH_SHORT).show()

        Thread {
            val ok = NativeLibrary.dumpGameMemory(outFile.absolutePath)
            val msg = if (ok && outFile.exists()) {
                "RAM saved: ${outFile.absolutePath} (${outFile.length() / (1024 * 1024)} MB)"
            } else {
                "RAM dump failed (is game running?)"
            }
            (context as? Activity)?.runOnUiThread {
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            }
        }.start()
    }
}
