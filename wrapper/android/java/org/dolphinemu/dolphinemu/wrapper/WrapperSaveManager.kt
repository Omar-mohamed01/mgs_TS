package org.dolphinemu.dolphinemu.wrapper

import android.content.Context
import android.net.Uri
import org.dolphinemu.dolphinemu.utils.DirectoryInitialization
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object WrapperSaveManager {
    private const val MIN_MEMCARD_BYTES = 512 * 1024L      // 512 KB (59 blocks)
    private const val MAX_MEMCARD_BYTES = 16 * 1024 * 1024L // 16 MB (2043 blocks)
    private const val BLOCK_GRANULARITY = 128 * 1024L       // 128 KB

    fun suggestedExportFileName(): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        return "MGS_TS_MemoryCardA_$stamp.raw"
    }

    fun resolveMemoryCardFile(context: Context): File? {
        val userDirPath = DirectoryInitialization.getUserDirectory()
            ?: context.getExternalFilesDir(null)?.absolutePath
            ?: return null
        val userDir = File(userDirPath)

        // 1. Check Dolphin.ini for custom MemcardAPath if configured
        val dolphinIni = File(userDir, "Config/Dolphin.ini")
        if (dolphinIni.exists()) {
            val customPath = readIniKey(dolphinIni, "Core", "MemcardAPath")
            if (!customPath.isNullOrBlank()) {
                val customFile = File(customPath)
                if (customFile.exists() || customFile.parentFile?.exists() == true) {
                    return customFile
                }
            }
        }

        // 2. Standard Dolphin Android paths for Slot A USA raw memory card
        val candidates = listOf(
            File(userDir, "GC/MemoryCardA.USA.raw"),
            File(userDir, "GC/USA/Card A/MemoryCardA.USA.raw")
        )
        return candidates.firstOrNull { it.exists() } ?: candidates.first()
    }

    fun exportSave(context: Context, targetUri: Uri): Result<String> {
        return try {
            val sourceFile = resolveMemoryCardFile(context)
                ?: return Result.failure(IllegalStateException("Dolphin user directory is not ready."))

            if (!sourceFile.exists() || sourceFile.length() == 0L) {
                return Result.failure(
                    IllegalStateException("No save file found at ${sourceFile.name}. Play and save in-game first.")
                )
            }

            context.contentResolver.openOutputStream(targetUri)?.use { out ->
                sourceFile.inputStream().use { input ->
                    input.copyTo(out)
                }
            } ?: return Result.failure(IllegalStateException("Could not open destination file for writing."))

            Result.success("Exported ${sourceFile.name} (${sourceFile.length() / 1024} KB)")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun importSave(context: Context, sourceUri: Uri): Result<String> {
        return try {
            val destFile = resolveMemoryCardFile(context)
                ?: return Result.failure(IllegalStateException("Dolphin user directory is not ready."))

            val bytes = context.contentResolver.openInputStream(sourceUri)?.use { it.readBytes() }
                ?: return Result.failure(IllegalStateException("Could not open selected save file."))

            val size = bytes.size.toLong()
            if (size < MIN_MEMCARD_BYTES || size > MAX_MEMCARD_BYTES || size % BLOCK_GRANULARITY != 0L) {
                return Result.failure(
                    IllegalArgumentException(
                        "Invalid GameCube .raw memory card size (${size / 1024} KB). Expected 512 KB – 16 MB."
                    )
                )
            }

            destFile.parentFile?.mkdirs()

            if (destFile.exists() && destFile.length() > 0L) {
                val backupFile = File(destFile.parentFile, "${destFile.name}.bak")
                destFile.copyTo(backupFile, overwrite = true)
            }

            destFile.writeBytes(bytes)
            Result.success("Imported ${destFile.name} (${size / 1024} KB). Backup saved as .bak.")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun readIniKey(file: File, section: String, key: String): String? {
        var inSection = false
        for (line in file.readLines()) {
            val trimmed = line.trim()
            if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
                inSection = trimmed.equals("[$section]", ignoreCase = true)
                continue
            }
            if (inSection && (trimmed.startsWith("$key ") || trimmed.startsWith("$key="))) {
                return trimmed.substringAfter('=', "").trim()
            }
        }
        return null
    }
}
