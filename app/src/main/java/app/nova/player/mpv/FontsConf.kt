package app.nova.player.mpv

import java.io.File

/**
 * mpv hands `<config-dir>/fonts.conf` to libass, which uses it to configure fontconfig. Android
 * has no system fontconfig setup, so without this file subtitles can only use the one font mpv
 * ships and every other font (CJK, Arabic, ...) shows as boxes.
 */
object FontsConf {
    const val FILE_NAME = "fonts.conf"

    /** Where Android keeps its fonts; only the ones that exist on the device are listed. */
    val SYSTEM_FONT_DIRS = listOf("/system/fonts", "/product/fonts", "/system_ext/fonts", "/vendor/fonts")

    fun render(fontDirs: List<String>, cacheDir: String): String = buildString {
        append("<?xml version=\"1.0\"?>\n")
        append("<!DOCTYPE fontconfig SYSTEM \"fonts.dtd\">\n")
        append("<fontconfig>\n")
        for (dir in fontDirs) append("  <dir>").append(escape(dir)).append("</dir>\n")
        append("  <cachedir>").append(escape(cacheDir)).append("</cachedir>\n")
        append("</fontconfig>\n")
    }

    /**
     * Writes the file into [configDir] unless it is already up to date.
     * @return true when a file was written.
     */
    fun install(
        configDir: File,
        cacheDir: File,
        dirExists: (String) -> Boolean = { File(it).isDirectory },
    ): Boolean {
        configDir.mkdirs()
        val dirs = SYSTEM_FONT_DIRS.filter(dirExists)
        val text = render(dirs, File(cacheDir, "fontconfig").path)
        val target = File(configDir, FILE_NAME)
        if (target.isFile && target.readText() == text) return false
        // Write beside and rename, so that mpv never reads a half-written file.
        val temp = File(configDir, "$FILE_NAME.tmp")
        temp.writeText(text)
        if (!temp.renameTo(target)) {
            target.writeText(text)
            temp.delete()
        }
        return true
    }

    private fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
}
