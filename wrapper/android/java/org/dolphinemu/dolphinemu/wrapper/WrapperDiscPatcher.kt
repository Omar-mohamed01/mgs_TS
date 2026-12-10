package org.dolphinemu.dolphinemu.wrapper

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.provider.DocumentsContract
import org.dolphinemu.dolphinemu.NativeLibrary
import org.dolphinemu.dolphinemu.utils.DirectoryInitialization
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicBoolean

object WrapperDiscPatcher {
    private const val GC_ISO_SIZE = 1_459_978_240L
    private const val GC_MAGIC = 0xC2339F3DL
    private const val PREFS_NAME = "mgs_wrapper_patcher"
    private const val KEY_OUTPUT_DIR_PATH = "output_dir_path"
    private const val KEY_OUTPUT_TREE_URI = "output_tree_uri"

    data class PatchJob(
        val discNumber: Int, // 1 or 2
        val sourcePathOrUri: String,
        val xdeltaUri: Uri
    )

    private fun safeUserDir(context: Context): String? = try {
        DirectoryInitialization.getUserDirectory()
            ?: context.getExternalFilesDir(null)?.absolutePath
    } catch (_: Throwable) {
        context.getExternalFilesDir(null)?.absolutePath
    }

    fun getDefaultGamesDir(context: Context): File {
        val base = safeUserDir(context)?.let { File(it) }
            ?: context.getExternalFilesDir(null)
            ?: context.filesDir
        return File(base, "Games").apply { mkdirs() }
    }

    fun saveOutputFolder(context: Context, treeUri: Uri) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val resolved = resolveTreeUriToFile(treeUri)
        prefs.edit()
            .putString(KEY_OUTPUT_TREE_URI, treeUri.toString())
            .putString(KEY_OUTPUT_DIR_PATH, resolved?.absolutePath ?: "")
            .apply()
    }

    fun getSavedOutputDir(context: Context): File? {
        val path = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_OUTPUT_DIR_PATH, "")
            .orEmpty()
        if (path.isNotEmpty()) {
            val f = File(path)
            if (f.exists() && f.isDirectory) return f
        }
        return null
    }

    fun getSavedOutputTreeUri(context: Context): Uri? {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_OUTPUT_TREE_URI, "")
            .orEmpty()
        return if (raw.isNotEmpty()) Uri.parse(raw) else null
    }

    fun getOutputFolderDisplayName(context: Context): String {
        getSavedOutputDir(context)?.let { return it.absolutePath }
        getSavedOutputTreeUri(context)?.let { return Uri.decode(it.toString()).substringAfterLast(':') }
        return getDefaultGamesDir(context).absolutePath
    }

    private fun resolveTreeUriToFile(treeUri: Uri): File? {
        return runCatching {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val parts = docId.split(":", limit = 2)
            if (parts.size == 2 && parts[0].equals("primary", ignoreCase = true)) {
                val candidate = File(Environment.getExternalStorageDirectory(), parts[1])
                if (candidate.exists() && candidate.isDirectory && candidate.canWrite()) {
                    return candidate
                }
            }
            null
        }.getOrNull()
    }

    fun ensureAutoDiscChangeConfig(context: Context, extraGamesDir: File? = null) {
        val userDir = safeUserDir(context) ?: return
        val iniFile = File(userDir, "Config/Dolphin.ini")
        iniFile.parentFile?.mkdirs()

        val lines = if (iniFile.exists()) iniFile.readLines().toMutableList() else mutableListOf()
        upsertIniKey(lines, "Core", "AutoDiscChange", "True")

        val scanDirs = listOfNotNull(
            extraGamesDir?.absolutePath,
            getSavedOutputDir(context)?.absolutePath,
            getDefaultGamesDir(context).absolutePath
        ).distinct()

        val existingPaths = mutableListOf<String>()
        var inGeneral = false
        for (line in lines) {
            val t = line.trim()
            if (t.startsWith("[")) {
                inGeneral = t.equals("[General]", ignoreCase = true)
            } else if (inGeneral && t.startsWith("ISOPath", ignoreCase = true) && !t.startsWith("ISOPaths", ignoreCase = true)) {
                val value = t.substringAfter("=", "").trim()
                if (value.isNotEmpty() && !existingPaths.contains(value)) {
                    existingPaths.add(value)
                }
            }
        }
        for (dir in scanDirs.reversed()) {
            if (!existingPaths.contains(dir)) {
                existingPaths.add(0, dir)
            }
        }

        upsertIniKey(lines, "General", "ISOPaths", existingPaths.size.toString())
        existingPaths.forEachIndexed { idx, path ->
            upsertIniKey(lines, "General", "ISOPath$idx", path)
        }

        iniFile.writeText(lines.joinToString("\n") + "\n")
    }

    private fun upsertIniKey(lines: MutableList<String>, section: String, key: String, value: String) {
        val header = "[$section]"
        val secIdx = lines.indexOfFirst { it.trim().equals(header, ignoreCase = true) }
        if (secIdx == -1) {
            lines.add("")
            lines.add(header)
            lines.add("$key = $value")
            return
        }
        var insertAt = secIdx + 1
        while (insertAt < lines.size) {
            val t = lines[insertAt].trim()
            if (t.startsWith("[")) break
            if (t.startsWith("$key ", ignoreCase = true) || t.startsWith("$key=", ignoreCase = true)) {
                lines[insertAt] = "$key = $value"
                return
            }
            insertAt++
        }
        lines.add(insertAt, "$key = $value")
    }

    fun patchDiscTransactional(
        context: Context,
        job: PatchJob,
        outputTreeUri: Uri?,
        deleteOriginalOnSuccess: Boolean,
        onStage: (String, Int) -> Unit
    ): Result<String> {
        val directOutDir = outputTreeUri?.let { resolveTreeUriToFile(it) }
            ?: getSavedOutputDir(context)
            ?: getDefaultGamesDir(context)
        directOutDir.mkdirs()

        val workDir = getDefaultGamesDir(context)
        val tmpDir = File(workDir, ".patch_tmp").apply { mkdirs() }
        val createdTemps = mutableListOf<File>()

        return runCatching {
            val isRvz = isRvzSource(context, job.sourcePathOrUri)
            val neededBytes = if (isRvz) 3_100_000_000L else 1_650_000_000L
            val freeBytes = StatFs(directOutDir.absolutePath).availableBytes
            if (freeBytes < neededBytes) {
                val needGb = String.format("%.1f", neededBytes / 1_000_000_000.0)
                val freeGb = String.format("%.1f", freeBytes / 1_000_000_000.0)
                error("Not enough free storage: need ~$needGb GB, available $freeGb GB.")
            }

            val localPatch = File(tmpDir, "disc${job.discNumber}.xdelta.tmp").also { createdTemps.add(it) }
            onStage("Disc ${job.discNumber}: Reading xdelta patch...", 2)
            context.contentResolver.openInputStream(job.xdeltaUri)?.use { input ->
                localPatch.outputStream().use { output -> input.copyTo(output) }
            } ?: error("Cannot open xdelta file for Disc ${job.discNumber}.")

            val rawIsoPath: String = if (isRvz) {
                val rawIsoTmp = File(tmpDir, "disc${job.discNumber}_raw.iso.tmp").also { createdTemps.add(it) }
                onStage("Disc ${job.discNumber}: Converting RVZ to ISO...", 5)
                val ok = withReadableNativePath(context, job.sourcePathOrUri) { nativeSrc ->
                    runWithProgressPolling(
                        nativeCall = { NativeLibrary.convertRvzToIso(nativeSrc, rawIsoTmp.absolutePath) },
                        onTick = { pct -> onStage("Disc ${job.discNumber}: Converting RVZ to ISO ($pct%)...", pct) }
                    )
                }
                if (!ok) {
                    error("RVZ conversion failed: ${NativeLibrary.getDiscPatchError()}")
                }
                rawIsoTmp.absolutePath
            } else {
                job.sourcePathOrUri
            }

            val targetFileName = "MGS_TTS_Disc${job.discNumber}_AR.iso"
            val patchedTmp = File(directOutDir, "$targetFileName.tmp").also { createdTemps.add(it) }
            onStage("Disc ${job.discNumber}: Applying Arabic xdelta patch...", 0)
            val patchedOk = withReadableNativePath(context, rawIsoPath) { nativeIso ->
                runWithProgressPolling(
                    nativeCall = {
                        NativeLibrary.applyXdeltaPatch(nativeIso, localPatch.absolutePath, patchedTmp.absolutePath)
                    },
                    onTick = { pct -> onStage("Disc ${job.discNumber}: Patching ISO ($pct%)...", pct) }
                )
            }
            if (!patchedOk) {
                error("xdelta patch failed: ${NativeLibrary.getDiscPatchError()}")
            }

            onStage("Disc ${job.discNumber}: Verifying patched ISO...", 99)
            verifyGameCubeIso(patchedTmp)

            val finalLocation: String = if (outputTreeUri != null && resolveTreeUriToFile(outputTreeUri) == null) {
                val outUri = createSafDocument(context, outputTreeUri, targetFileName)
                onStage("Disc ${job.discNumber}: Saving to output folder...", 99)
                context.contentResolver.openOutputStream(outUri)?.use { outStream ->
                    patchedTmp.inputStream().use { inStream -> inStream.copyTo(outStream) }
                } ?: error("Failed writing to output folder.")
                outUri.toString()
            } else {
                val finalIso = File(directOutDir, targetFileName)
                if (finalIso.exists()) finalIso.delete()
                if (!patchedTmp.renameTo(finalIso)) {
                    error("Failed to finalize $targetFileName")
                }
                finalIso.absolutePath
            }

            createdTemps.forEach { if (it.exists() && it.absolutePath != finalLocation) it.delete() }
            tmpDir.deleteRecursively()

            if (deleteOriginalOnSuccess) {
                deleteOriginalSource(context, job.sourcePathOrUri, finalLocation)
            }

            ensureAutoDiscChangeConfig(context, directOutDir)
            finalLocation
        }.onFailure {
            createdTemps.forEach { runCatching { if (it.exists()) it.delete() } }
            runCatching { tmpDir.deleteRecursively() }
        }
    }

    private fun createSafDocument(context: Context, treeUri: Uri, fileName: String): Uri {
        val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)

        runCatching {
            context.contentResolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME
                ),
                null,
                null,
                null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    if (cursor.getString(1) == fileName) {
                        val existingUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, cursor.getString(0))
                        DocumentsContract.deleteDocument(context.contentResolver, existingUri)
                    }
                }
            }
        }

        return DocumentsContract.createDocument(
            context.contentResolver,
            parentDocUri,
            "application/octet-stream",
            fileName
        ) ?: error("Cannot create $fileName in selected folder.")
    }

    private fun <T> withReadableNativePath(context: Context, pathOrUri: String, block: (String) -> T): T {
        if (!pathOrUri.startsWith("content://")) {
            return block(pathOrUri)
        }
        val pfd = context.contentResolver.openFileDescriptor(Uri.parse(pathOrUri), "r")
            ?: error("Cannot open file descriptor for: $pathOrUri")
        return pfd.use {
            block("/proc/self/fd/${it.fd}")
        }
    }

    private fun runWithProgressPolling(nativeCall: () -> Boolean, onTick: (Int) -> Unit): Boolean {
        val running = AtomicBoolean(true)
        val poller = Thread {
            while (running.get()) {
                onTick(NativeLibrary.getDiscPatchProgress().coerceIn(0, 100))
                try {
                    Thread.sleep(250)
                } catch (_: InterruptedException) {
                    break
                }
            }
        }
        poller.start()
        return try {
            nativeCall()
        } finally {
            running.set(false)
            poller.interrupt()
        }
    }

    private fun isRvzSource(context: Context, pathOrUri: String): Boolean {
        val lower = Uri.decode(pathOrUri).lowercase()
        if (lower.endsWith(".rvz") || lower.endsWith(".wia") || lower.endsWith(".gcz")) return true
        if (lower.endsWith(".iso")) return false
        if (pathOrUri.startsWith("content://")) {
            val head = ByteArray(4)
            context.contentResolver.openInputStream(Uri.parse(pathOrUri))?.use { it.read(head) }
            val sig = String(head, Charsets.US_ASCII)
            if (sig == "RVZ\u0001" || sig == "WIA\u0001") return true
        }
        return false
    }

    private fun verifyGameCubeIso(file: File) {
        if (!file.exists() || file.length() != GC_ISO_SIZE) {
            error("Invalid patched ISO size (${file.length()} bytes; expected $GC_ISO_SIZE).")
        }
        RandomAccessFile(file, "r").use { raf ->
            val idBuf = ByteArray(6)
            raf.seek(0)
            raf.readFully(idBuf)
            val gameId = String(idBuf, Charsets.US_ASCII)
            if (!gameId.startsWith("GGSE")) {
                error("Unexpected Game ID after patch: $gameId")
            }
            raf.seek(0x1C)
            val magic = ((raf.read().toLong() and 0xFF) shl 24) or
                ((raf.read().toLong() and 0xFF) shl 16) or
                ((raf.read().toLong() and 0xFF) shl 8) or
                (raf.read().toLong() and 0xFF)
            if (magic != GC_MAGIC) {
                error("Invalid GameCube magic word in patched ISO.")
            }
        }
    }

    private fun deleteOriginalSource(context: Context, sourcePathOrUri: String, newIsoLocation: String) {
        if (sourcePathOrUri == newIsoLocation) return
        runCatching {
            if (sourcePathOrUri.startsWith("content://")) {
                DocumentsContract.deleteDocument(context.contentResolver, Uri.parse(sourcePathOrUri))
            } else {
                val f = File(sourcePathOrUri)
                if (f.exists()) f.delete()
            }
        }
    }
}