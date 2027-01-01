package bg.lach.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Описанието на последната версия: файлът apk/posledna.json в GitHub. Пише го tools/izdanie.py. */
@Serializable
data class Release(val code: Int, val version: String, val file: String, val size: Long, val sha256: String, val minSdk: Int = 26, val news: List<String> = emptyList()) {
    val url: String get() = BASE + file

    companion object {
        /** Единственото място в интернет, с което „Лъч“ се свързва. */
        const val BASE = "https://raw.githubusercontent.com/evolutiondevil-coder/InRed-Luch/main/apk/"
        const val LATEST = BASE + "posledna.json"
        const val MAX_SIZE = 100_000_000L

        private val json = Json { ignoreUnknownKeys = true }
        private val FILE = Regex("""Lach-\d+(\.\d+)*\.apk""")
        private val SHA = Regex("[0-9a-f]{64}")

        /** Хвърля грешка, ако нещо не е наред: името не бива да води в чужда папка, а сумата и размерът са задължителни. */
        fun parse(text: String): Release = json.decodeFromString(serializer(), text).also {
            require(it.code > 0 && it.version.isNotBlank() && it.version.length <= 20) { "версия" }
            require(FILE.matches(it.file)) { "име на файл" }
            require(SHA.matches(it.sha256)) { "контролна сума" }
            require(it.size in 1..MAX_SIZE) { "размер" }
        }
    }
}
