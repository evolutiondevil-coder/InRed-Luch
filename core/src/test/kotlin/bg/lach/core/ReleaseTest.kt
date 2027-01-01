package bg.lach.core

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.security.MessageDigest

class ReleaseTest {
    private fun text(file: String = "Lach-1.10.apk", sha: String = "a".repeat(64), size: Long = 5_000_000, code: Int = 5) = """{"code":$code,"version":"1.10","file":"$file","size":$size,"sha256":"$sha","news":["Едно","Две"],"ново поле":1}"""

    @Test fun readsAndRejects() {
        val r = Release.parse(text()); assertEquals(5, r.code); assertEquals(listOf("Едно", "Две"), r.news); assertEquals("https://raw.githubusercontent.com/evolutiondevil-coder/InRed-Luch/main/apk/Lach-1.10.apk", r.url)
        for (bad in listOf(text(file = "../x.apk"), text(file = "https://x.bg/Lach-1.apk"), text(file = "Lach-1.apk?x=1"), text(sha = "A".repeat(64)), text(sha = ""), text(size = 0), text(size = 1_000_000_000), text(code = 0), "", "[]")) assertTrue(bad, runCatching { Release.parse(bad) }.isFailure)
    }

    /** Публикуваното описание трябва да отговаря точно на публикувания файл. */
    @Test fun publishedFileMatches() {
        val dir = File(System.getProperty("assets")).resolve("../../../../apk").canonicalFile; val j = File(dir, "posledna.json"); if (!j.exists()) return
        val r = Release.parse(j.readText()); val f = File(dir, r.file); assertEquals(r.size, f.length())
        assertEquals(r.sha256, MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString("") { "%02x".format(it) })
    }
}
