package app.nova.player.mpv

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FontsConfTest {
    @Test fun rendersWellFormedXmlWithEveryDirectoryAndTheCache() {
        val xml = FontsConf.render(listOf("/system/fonts", "/product/fonts"), "/cache/fontconfig")
        assertTrue(xml.startsWith("<?xml version=\"1.0\"?>"))
        assertTrue("<dir>/system/fonts</dir>" in xml)
        assertTrue("<dir>/product/fonts</dir>" in xml)
        assertTrue("<cachedir>/cache/fontconfig</cachedir>" in xml)
        javax.xml.parsers.DocumentBuilderFactory.newInstance().apply {
            isValidating = false
            setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
        }.newDocumentBuilder().parse(xml.byteInputStream()) // throws when malformed
    }

    @Test fun escapesXmlCharactersInPaths() {
        val xml = FontsConf.render(listOf("/a&b/<c>"), "/x")
        assertTrue("<dir>/a&amp;b/&lt;c&gt;</dir>" in xml)
    }

    @Test fun onlyExistingFontDirectoriesAreListedAndTheFileIsWrittenOnce() {
        val root = Files.createTempDirectory("fonts").toFile()
        try {
            val conf = File(root, "conf")
            val cache = File(root, "cache")
            val exists = { d: String -> d == "/system/fonts" }
            assertTrue(FontsConf.install(conf, cache, exists))
            val text = File(conf, "fonts.conf").readText()
            assertTrue("<dir>/system/fonts</dir>" in text)
            assertFalse("/product/fonts" in text)
            assertTrue(File(cache, "fontconfig").path in text)
            val stamp = File(conf, "fonts.conf").lastModified()
            assertFalse("identical content is not rewritten", FontsConf.install(conf, cache, exists))
            assertEquals(stamp, File(conf, "fonts.conf").lastModified())
            assertTrue("a different device layout rewrites it", FontsConf.install(conf, cache) { true })
            assertFalse(File(conf, "fonts.conf.tmp").exists())
        } finally {
            root.deleteRecursively()
        }
    }
}
