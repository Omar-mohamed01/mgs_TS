package org.dolphinemu.dolphinemu.wrapper

import android.content.Context
import org.dolphinemu.dolphinemu.utils.DirectoryInitialization
import java.io.File
import java.util.zip.CRC32

object WrapperAssets {
    private const val ASSET_RIIVOLUTION_ROOT = "Wrapper/Riivolution"

    fun deployRiivolutionIfNeeded(context: Context, enabled: Boolean): String {
        val userDir = DirectoryInitialization.getUserDirectory() ?: return "UserDir not ready"
        val riivDir = File(userDir, "Load/Riivolution")
        if (!riivDir.exists()) riivDir.mkdirs()

        val xmlTarget = File(riivDir, "GGSE_AR.xml")
        val patchDirTarget = File(riivDir, "GGSE_AR")

        if (!enabled) {
            if (xmlTarget.exists()) xmlTarget.delete()
            return "Arabic Riivolution disabled"
        }

        copyAssetTree(context, ASSET_RIIVOLUTION_ROOT, riivDir)
        return "Deployed GGSE_AR to ${riivDir.absolutePath}"
    }

    private fun copyAssetTree(context: Context, assetPath: String, destDir: File) {
        val children = context.assets.list(assetPath) ?: return
        if (children.isEmpty()) {
            // It's a file
            destDir.parentFile?.mkdirs()
            context.assets.open(assetPath).use { input ->
                destDir.outputStream().use { output -> input.copyTo(output) }
            }
            return
        }
        if (!destDir.exists()) destDir.mkdirs()
        for (child in children) {
            copyAssetTree(context, "$assetPath/$child", File(destDir, child))
        }
    }

    fun getFontDiagnostics(context: Context): String {
        val sysFont = File(context.filesDir, "Sys/GC/font_japanese.bin")
        if (!sysFont.exists()) return "Missing: ${sysFont.absolutePath}"
        val crc = CRC32()
        sysFont.inputStream().use { input ->
            val buf = ByteArray(8192)
            var read: Int
            while (input.read(buf).also { read = it } != -1) crc.update(buf, 0, read)
        }
        return "Sys font: ${sysFont.length()} B, CRC32=0x${crc.value.toString(16)}"
    }
}
