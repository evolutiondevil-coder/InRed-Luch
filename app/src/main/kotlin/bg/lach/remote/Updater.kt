package bg.lach.remote

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.FileProvider
import androidx.core.content.edit
import androidx.core.content.pm.PackageInfoCompat
import bg.lach.core.Release
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection
import kotlin.math.abs

/** Докъде е стигнало обновяването. [release] е версията, за която се показва карта. */
sealed interface Update {
    val release: Release? get() = null
    data object None : Update
    data object Checking : Update
    data object Latest : Update
    data class Found(override val release: Release) : Update
    data class Loading(override val release: Release, val part: Float) : Update
    data class Ready(override val release: Release) : Update
    data class Failed(override val release: Release?, val text: String) : Update
}

fun interface Web { @Throws(IOException::class) fun open(url: String): InputStream }

/** Само https и само за четене. Не се праща нищо освен самия адрес. */
object GitHub : Web {
    override fun open(url: String): InputStream {
        val c = URL(url).openConnection() as HttpsURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 15_000; c.instanceFollowRedirects = false; c.useCaches = false
        c.setRequestProperty("User-Agent", "Lach") // иначе Android добавя модела на телефона
        if (c.responseCode != 200) { c.disconnect(); throw IOException("HTTP ${c.responseCode}") }
        return c.inputStream
    }
}

/**
 * Обновяване от GitHub. Сваленият файл се приема само ако размерът, SHA-256, името на пакета, номерът и подписът съвпадат.
 * Последната дума е на Android: той не слага върху приложението файл с друг подпис и пита потребителя.
 */
class Updater(private val ctx: Context, private val web: Web = GitHub, private val own: Int = BuildConfig.VERSION_CODE, private val now: () -> Long = System::currentTimeMillis) {
    private val current = MutableStateFlow<Update>(Update.None)
    val state: StateFlow<Update> = current
    private val prefs by lazy { ctx.getSharedPreferences("update", Context.MODE_PRIVATE) }
    private val dir get() = File(ctx.cacheDir, "update")
    private val asking = MutableStateFlow(false)
    /** Дали прозорецът с новата версия трябва да е отворен. */
    val ask: StateFlow<Boolean> = asking
    private var last = 0L

    /**
     * При всяко отваряне на приложението. Намерената преди версия се показва веднага, а GitHub се пита отново:
     * винаги при ново стартиране, а при връщане в отвореното приложение най-много на 5 минути. Без връзка мълчи.
     */
    suspend fun start(auto: Boolean) = withContext(Dispatchers.IO) {
        if (current.value is Update.Loading || current.value is Update.Ready) return@withContext
        val known = prefs.getString("found", null)?.let { runCatching { Release.parse(it) }.getOrNull() }?.takeIf { it.code > own }
        if (known == null) dir.deleteRecursively() // остатък от вече инсталирана версия
        if (!auto) return@withContext
        if (known != null && current.value == Update.None) offer(known)
        if (abs(now() - last) < PAUSE) return@withContext
        val r = try { look() } catch (e: CancellationException) { throw e } catch (_: Exception) { return@withContext }
        ensureActive() // междувременно може да е натиснато „Обнови“
        if (r == null) { current.value = Update.None; asking.value = false } else if (r != current.value.release || current.value is Update.Found) offer(r)
    }

    /** Показва версията; прозорецът се отваря сам, освен ако за нея вече е натиснато „По-късно“ през последния ден. */
    private fun offer(r: Release) { current.value = Update.Found(r); if (prefs.getInt("later", 0) != r.code || abs(now() - prefs.getLong("laterAt", 0)) >= DAY) asking.value = true }

    /** Отваря прозореца с новата версия. */
    fun open() { asking.value = true }

    /** Бутонът „Провери сега“. */
    suspend fun check() = withContext(Dispatchers.IO) {
        current.value = Update.Checking
        current.value = try { look()?.let { asking.value = true; Update.Found(it) } ?: Update.Latest } catch (e: CancellationException) { current.value = Update.None; throw e } catch (_: Exception) {
            Update.Failed(null, "Няма връзка с GitHub. Виж дали телефонът има интернет и опитай пак.")
        }
    }

    private fun look(): Release? {
        val text = web.open(Release.LATEST).use { it.readNBytesCompat(64_000) }.decodeToString()
        val r = Release.parse(text).takeIf { it.code > own && it.minSdk <= Build.VERSION.SDK_INT }
        last = now(); prefs.edit { remove("checked"); if (r != null) putString("found", text) else remove("found") }
        return r
    }

    /** Затваря прозореца. За същата версия се отваря сам чак на другия ден, а дотогава остава само редът на началния екран. */
    fun later() { asking.value = false; current.value.release?.let { r -> prefs.edit { putInt("later", r.code); putLong("laterAt", now()) } } }

    /** Тегли и проверява файла. Връща true, когато е готов за инсталиране. */
    suspend fun load(r: Release): Boolean = withContext(Dispatchers.IO) {
        val f = File(dir, r.file); val tmp = File(dir, "part")
        try {
            dir.mkdirs(); current.value = Update.Loading(r, 0f)
            if (f.length() != r.size || f.inputStream().use { sha(it) } != r.sha256) {
                f.delete(); web.open(r.url).use { copy(it, tmp, r) }
                if (!tmp.renameTo(f)) throw IOException("rename")
            }
            val bad = wrong(f, r)
            if (bad != null) { f.delete(); current.value = Update.Failed(r, bad); false } else { current.value = Update.Ready(r); true }
        } catch (e: CancellationException) { tmp.delete(); current.value = Update.Found(r); throw e
        } catch (_: Damaged) { tmp.delete(); current.value = Update.Failed(r, "Файлът пристигна повреден и го изтрих. Опитай пак.")
            false
        } catch (_: IOException) { tmp.delete(); current.value = Update.Failed(r, "Тегленето прекъсна. Виж дали телефонът има интернет и свободно място, и опитай пак.")
            false
        }
    }

    private class Damaged : Exception()

    private suspend fun copy(from: InputStream, to: File, r: Release) {
        val md = MessageDigest.getInstance("SHA-256"); val buf = ByteArray(64 * 1024); var n = 0L; var shown = 0
        to.outputStream().use { out ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val k = from.read(buf); if (k < 0) break
                n += k; if (n > r.size) throw Damaged()
                out.write(buf, 0, k); md.update(buf, 0, k)
                val p = (n * 100 / r.size).toInt(); if (p != shown) { shown = p; current.value = Update.Loading(r, p / 100f) }
            }
        }
        if (n != r.size || hex(md.digest()) != r.sha256) throw Damaged()
    }

    /** Какво не е наред с файла, или null. */
    private fun wrong(f: File, r: Release): String? {
        val pm = ctx.packageManager
        val p = pm.getPackageArchiveInfo(f.path, FLAGS) ?: return "Телефонът не разпознава файла. Опитай пак по-късно."
        if (p.packageName != ctx.packageName || PackageInfoCompat.getLongVersionCode(p) != r.code.toLong()) return "Файлът в GitHub не е новата версия на „Лъч“. Не го инсталирам."
        val a = signers(p); val b = signers(pm.getPackageInfo(ctx.packageName, FLAGS))
        // някои по-стари телефони не показват подписа на файл; тогава го проверява само самият Android
        if (a.isNotEmpty() && b.isNotEmpty() && a != b) return "Файлът в GitHub е подписан от друг. Не го инсталирам."
        return null
    }

    /** Отваря прозореца на Android за инсталиране. Връща false, ако файлът вече го няма. */
    fun install(r: Release): Boolean {
        val f = File(dir, r.file); if (!f.isFile) return false
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".update", f)
        try { ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch (_: ActivityNotFoundException) { current.value = Update.Failed(r, "Телефонът не позволява инсталиране на файлове.") }
        return true
    }

    private companion object {
        const val DAY = 20 * 3600_000L
        const val PAUSE = 5 * 60_000L // толкова пази файла и самият GitHub
        @Suppress("DEPRECATION") val FLAGS = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES

        @Suppress("DEPRECATION")
        fun signers(p: PackageInfo): Set<String> = (if (Build.VERSION.SDK_INT >= 28) p.signingInfo?.apkContentsSigners else p.signatures).orEmpty().map { it.toCharsString() }.toSet()
        fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
        fun sha(s: InputStream): String { val md = MessageDigest.getInstance("SHA-256"); val buf = ByteArray(64 * 1024); while (true) { val k = s.read(buf); if (k < 0) break; md.update(buf, 0, k) }; return hex(md.digest()) }
        /** Не повече от [max] байта, за да не може чужд отговор да запълни паметта. */
        fun InputStream.readNBytesCompat(max: Int): ByteArray { val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(8192); while (true) { val k = read(buf); if (k < 0) break; out.write(buf, 0, k); if (out.size() > max) throw IOException("твърде дълъг отговор") }; return out.toByteArray() }
    }
}
