package org.dolphinemu.dolphinemu.wrapper

import org.dolphinemu.dolphinemu.utils.DirectoryInitialization
import java.io.File

/**
 * Writes Wrapper graphics/overlay settings directly into Dolphin's Config/Dolphin.ini and Config/GFX.ini
 * right before EmulationActivity starts.
 */
object WrapperIniWriter {
    fun applySettings(config: WrapperConfig): String {
        val userDir = DirectoryInitialization.getUserDirectory() ?: return "UserDir not ready"
        val configDir = File(userDir, "Config")
        if (!configDir.exists()) configDir.mkdirs()

        val dolphinIni = File(configDir, "Dolphin.ini")
        val gfxIni = File(configDir, "GFX.ini")

        val backendVal = if (config.videoBackend == "OpenGL") "OGL" else "Vulkan"
        val speedVal = when (config.fpsLimit) {
            "Unlimited" -> "0.0"
            "120 FPS" -> "2.0"
            "45 FPS" -> "0.75"
            "30 FPS", "50%" -> "0.5"
            else -> "1.0"
        }
        setIniValue(dolphinIni, "Core", "GFXBackend", backendVal)
        setIniValue(dolphinIni, "Core", "EmulationSpeed", speedVal)

        val resVal = config.internalResolution.coerceIn(1, 3).toString()
        // Dolphin AspectRatio: 1 = Force 16:9, 2 = Force 4:3
        val aspectVal = if (config.aspectRatio == "4:3") "2" else "1"
        val showFpsVal = if (config.showFps) "True" else "False"
        val showPerfVal = if (config.showPerfStats) "True" else "False"

        setIniValue(gfxIni, "Settings", "InternalResolution", resVal)
        setIniValue(gfxIni, "Settings", "AspectRatio", aspectVal)
        setIniValue(gfxIni, "Settings", "ShowFPS", showFpsVal)
        setIniValue(gfxIni, "Settings", "ShowVPS", showPerfVal)
        setIniValue(gfxIni, "Settings", "ShowSpeed", showPerfVal)

        return "INI updated ($backendVal, ${resVal}x, ${config.fpsLimit}, ${config.aspectRatio})"
    }

    private fun setIniValue(file: File, section: String, key: String, value: String) {
        val lines = if (file.exists()) file.readLines().toMutableList() else mutableListOf()
        val sectionHeader = "[$section]"
        var secIdx = lines.indexOfFirst { it.trim().equals(sectionHeader, ignoreCase = true) }

        if (secIdx == -1) {
            if (lines.isNotEmpty() && lines.last().isNotBlank()) lines.add("")
            lines.add(sectionHeader)
            lines.add("$key = $value")
        } else {
            var endIdx = secIdx + 1
            var found = false
            while (endIdx < lines.size) {
                val trimmed = lines[endIdx].trim()
                if (trimmed.startsWith("[") && trimmed.endsWith("]")) break
                if (trimmed.startsWith("$key ") || trimmed.startsWith("$key=")) {
                    lines[endIdx] = "$key = $value"
                    found = true
                    break
                }
                endIdx++
            }
            if (!found) {
                lines.add(secIdx + 1, "$key = $value")
            }
        }
        file.writeText(lines.joinToString("\n") + "\n")
    }
}
