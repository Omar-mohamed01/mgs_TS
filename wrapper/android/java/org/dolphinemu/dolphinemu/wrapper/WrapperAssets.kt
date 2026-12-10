package org.dolphinemu.dolphinemu.wrapper

import android.content.Context
import android.net.Uri
import org.dolphinemu.dolphinemu.utils.DirectoryInitialization
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipInputStream

object WrapperAssets {
    private const val ASSET_RIIVOLUTION_ROOT = "Wrapper/Riivolution"
    private const val EXTERNAL_MARKER = ".external_mod"

    private fun safeUserDir(context: Context): String? = try {
        DirectoryInitialization.getUserDirectory()
            ?: context.getExternalFilesDir(null)?.absolutePath
    } catch (_: Throwable) {
        context.getExternalFilesDir(null)?.absolutePath
    }

    fun deployRiivolutionIfNeeded(context: Context, enabled: Boolean): String {
        val userDir = safeUserDir(context) ?: return "UserDir not ready"
        val riivDir = File(userDir, "Load/Riivolution")
        val xmlDir = File(riivDir, "riivolution").apply { mkdirs() }

        val legacyXml = File(riivDir, "GGSE_AR.xml")
        val xmlTarget = File(xmlDir, "GGSE_AR.xml")
        val xmlDisabled = File(xmlDir, "GGSE_AR.xml.disabled")
        val patchDirTarget = File(riivDir, "GGSE_AR")
        val externalMarker = File(patchDirTarget, EXTERNAL_MARKER)

        if (legacyXml.exists()) {
            if (!xmlTarget.exists()) legacyXml.copyTo(xmlTarget, overwrite = true)
            legacyXml.delete()
        }

        val sysGcDir = File(context.filesDir, "Sys/GC")
        val sysFont = File(sysGcDir, "font_japanese.bin")
        val origFontBackup = File(sysGcDir, "font_japanese.bin.orig")

        if (sysFont.exists() && !origFontBackup.exists()) {
            sysFont.copyTo(origFontBackup, overwrite = false)
        }

        if (!enabled) {
            if (xmlTarget.exists()) {
                if (xmlDisabled.exists()) xmlDisabled.delete()
                xmlTarget.renameTo(xmlDisabled)
            }
            if (origFontBackup.exists()) {
                origFontBackup.copyTo(sysFont, overwrite = true)
            }
            return "Arabic Mod disabled (original font restored)"
        }

        if (!xmlTarget.exists() && xmlDisabled.exists()) {
            xmlDisabled.renameTo(xmlTarget)
        }

        if (!externalMarker.exists() && !xmlTarget.exists()) {
            copyAssetTree(context, ASSET_RIIVOLUTION_ROOT, riivDir)
            if (legacyXml.exists()) {
                legacyXml.copyTo(xmlTarget, overwrite = true)
                legacyXml.delete()
            }
        }

        val modFont = File(patchDirTarget, "font_japanese.bin")
        val fontApplied = if (modFont.exists() && modFont.length() > 0L) {
            sysGcDir.mkdirs()
            modFont.copyTo(sysFont, overwrite = true)
            true
        } else {
            false
        }

        val patchCount = patchDirTarget.listFiles()?.count { it.isFile && !it.name.startsWith(".") } ?: 0
        val mode = if (externalMarker.exists()) "External Mod" else "Bundled"
        val fontLabel = if (fontApplied) "custom font active" else "default sys font"
        return "$mode ready ($patchCount files, $fontLabel)"
    }

    fun buildLaunchTarget(context: Context, discPath: String, enabled: Boolean): String {
        if (!enabled) return discPath
        val userDir = safeUserDir(context) ?: return discPath
        val riivDir = File(userDir, "Load/Riivolution")
        val xmlTarget = File(riivDir, "riivolution/GGSE_AR.xml")
        if (!xmlTarget.exists()) return discPath

        val options = JSONArray()
            .put(JSONObject().apply {
                put("section-name", "Arabic Localization (التعريب)")
                put("option-name", "Dialogue & Subtitles (النصوص والترجمة)")
                put("choice", 1)
            })
            .put(JSONObject().apply {
                put("section-name", "Arabic Localization (التعريب)")
                put("option-name", "Arabic Font & Menu Textures (الخط والقوائم)")
                put("choice", 1)
            })

        val patchObj = JSONObject().apply {
            put("xml", xmlTarget.absolutePath)
            put("root", riivDir.absolutePath)
            put("options", options)
        }

        val rootJson = JSONObject().apply {
            put("type", "dolphin-game-mod-descriptor")
            put("version", 1)
            put("base-file", discPath)
            put("display-name", "MGS: The Twin Snakes (Arabic)")
            put("riivolution", JSONObject().apply {
                put("patches", JSONArray().put(patchObj))
            })
        }

        val descriptor = File(riivDir, "GGSE_AR_launch.json")
        descriptor.writeText(rootJson.toString(2))
        return descriptor.absolutePath
    }

    fun importModZip(context: Context, uri: Uri): Result<String> = runCatching {
        val userDir = safeUserDir(context)
            ?: error("Dolphin UserDir is not initialized yet.")
        val riivDir = File(userDir, "Load/Riivolution")
        val xmlDir = File(riivDir, "riivolution").apply { mkdirs() }
        val patchDirTarget = File(riivDir, "GGSE_AR")
        val xmlTarget = File(xmlDir, "GGSE_AR.xml")
        val xmlDisabled = File(xmlDir, "GGSE_AR.xml.disabled")

        val tempDir = File(context.cacheDir, "mod_import_tmp").apply {
            deleteRecursively()
            mkdirs()
        }

        var fileCount = 0
        context.contentResolver.openInputStream(uri)?.use { rawIn ->
            ZipInputStream(rawIn).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val safeName = entry.name.replace('\\', '/').trimStart('/')
                        if (!safeName.contains("..")) {
                            val outFile = File(tempDir, safeName)
                            outFile.parentFile?.mkdirs()
                            outFile.outputStream().use { zis.copyTo(it) }
                            fileCount++
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        } ?: error("Unable to open selected zip file.")

        if (fileCount == 0) error("Selected zip archive is empty.")

        val foundXml = tempDir.walkTopDown().firstOrNull {
            it.isFile && it.name.equals("GGSE_AR.xml", ignoreCase = true)
        }
        val foundPatchDir = tempDir.walkTopDown().firstOrNull {
            it.isDirectory && it.name.equals("GGSE_AR", ignoreCase = true)
        }
        val foundFont = tempDir.walkTopDown().firstOrNull {
            it.isFile && it.name.equals("font_japanese.bin", ignoreCase = true)
        }

        riivDir.mkdirs()
        patchDirTarget.mkdirs()
        if (xmlDisabled.exists()) xmlDisabled.delete()

        if (foundXml != null) {
            foundXml.copyTo(xmlTarget, overwrite = true)
        }
        if (foundPatchDir != null) {
            foundPatchDir.copyRecursively(patchDirTarget, overwrite = true)
        } else {
            tempDir.walkTopDown().filter { it.isFile && it.name.endsWith(".bin", ignoreCase = true) }.forEach { f ->
                f.copyTo(File(patchDirTarget, f.name), overwrite = true)
            }
        }
        if (foundFont != null) {
            foundFont.copyTo(File(patchDirTarget, "font_japanese.bin"), overwrite = true)
        }

        File(patchDirTarget, EXTERNAL_MARKER).writeText("imported")
        tempDir.deleteRecursively()

        val status = deployRiivolutionIfNeeded(context, true)
        "Imported $fileCount files -> $status"
    }

    fun getModStatusSummary(context: Context): String {
        val userDir = safeUserDir(context) ?: return "UserDir not ready"
        val riivDir = File(userDir, "Load/Riivolution")
        val xmlTarget = File(riivDir, "riivolution/GGSE_AR.xml")
        val patchDirTarget = File(riivDir, "GGSE_AR")
        val externalMarker = File(patchDirTarget, EXTERNAL_MARKER)
        val hasFont = File(patchDirTarget, "font_japanese.bin").exists()
        val count = patchDirTarget.listFiles()?.count { it.isFile && !it.name.startsWith(".") } ?: 0
        return when {
            externalMarker.exists() -> "External Mod loaded ($count files, xml=${if (xmlTarget.exists()) "YES" else "NO"}, font=${if (hasFont) "YES" else "NO"})"
            xmlTarget.exists() -> "Bundled Mod active ($count files, font=${if (hasFont) "YES" else "NO"})"
            else -> "No mod deployed yet (will auto-deploy on Play)"
        }
    }

    private fun copyAssetTree(context: Context, assetPath: String, destDir: File) {
        val children = context.assets.list(assetPath) ?: return
        if (children.isEmpty()) {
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
