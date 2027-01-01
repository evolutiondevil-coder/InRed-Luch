package bg.lach.remote

import android.app.Application
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.Signature
import android.content.pm.SigningInfo
import bg.lach.core.Release
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

/** GitHub за тестовете: отговаря с подготвени файлове и помни какво е искано. */
class FakeWeb : Web {
    val files = HashMap<String, ByteArray>(); val asked = ArrayList<String>()
    override fun open(url: String): InputStream { asked += url; return ByteArrayInputStream(files[url] ?: throw IOException("няма връзка")) }

    fun publish(code: Int, version: String, apk: ByteArray, news: String = "\"По-бързо търсене на марки\"", sha: String = sha(apk), size: Int = apk.size): Release {
        val t = """{"code":$code,"version":"$version","file":"Lach-$version.apk","size":$size,"sha256":"$sha","news":[$news]}"""
        files[Release.LATEST] = t.toByteArray(); files[Release.BASE + "Lach-$version.apk"] = apk
        return Release.parse(t)
    }
    companion object { fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) } }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class UpdaterTest {
    private val app: Application get() = RuntimeEnvironment.getApplication()
    private val web = FakeWeb(); private var time = 1_000_000_000_000L
    private val apk = ByteArray(300_000) { (it * 31).toByte() }
    private val file get() = File(app.cacheDir, "update/Lach-9.9.apk")
    private fun updater(own: Int = 4) = Updater(app, web, own) { time }
    private fun signed(by: String) = Shadow.newInstanceOf(SigningInfo::class.java).also { shadowOf(it).setSignatures(arrayOf(Signature(by))) }
    private fun archive(code: Long = 9, name: String = app.packageName, by: String = "aa") =
        shadowOf(app.packageManager).setPackageArchiveInfo(file.path, PackageInfo().apply { packageName = name; longVersionCode = code; signingInfo = signed(by) })

    @Before fun own() { shadowOf(app.packageManager).getInternalMutablePackageInfo(app.packageName).signingInfo = signed("aa") }

    @Test fun findsLoadsAndOffersToInstall() = runBlocking {
        val r = web.publish(9, "9.9", apk); archive(); val u = updater()
        u.start(auto = true); assertEquals(Update.Found(r), u.state.value)
        assertTrue(u.load(r)); assertEquals(Update.Ready(r), u.state.value); assertArrayEquals(apk, file.readBytes())
        assertTrue(u.install(r))
        val i = shadowOf(app).nextStartedActivity
        assertEquals("application/vnd.android.package-archive", i.type); assertEquals("content://${app.packageName}.update/update/Lach-9.9.apk", i.dataString)
        assertTrue(i.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        // отказано в прозореца на Android: второто натискане не тегли пак
        val n = web.asked.size; assertTrue(u.load(r)); assertEquals(n, web.asked.size)
        // само двата адреса от GitHub и нищо друго
        assertEquals(setOf(Release.LATEST, Release.BASE + "Lach-9.9.apk"), web.asked.toSet())
        // новата версия вече е инсталирана: картата изчезва и файлът се изтрива
        val after = updater(own = 9); after.start(auto = true); assertEquals(Update.None, after.state.value); assertFalse(file.exists())
    }

    @Test fun rejectsWrongFiles() = runBlocking {
        suspend fun refused(r: Release, text: String) { val u = updater(); assertFalse(u.load(r)); val s = u.state.value as Update.Failed; assertTrue(s.text, text in s.text); assertFalse(file.exists()); assertFalse(u.install(r)) }
        archive(); refused(web.publish(9, "9.9", apk, sha = "0".repeat(64)), "повреден")
        refused(web.publish(9, "9.9", apk, size = apk.size - 1), "повреден"); refused(web.publish(9, "9.9", apk, size = apk.size + 1), "повреден")
        val r = web.publish(9, "9.9", apk)
        archive(by = "bb"); refused(r, "подписан от друг"); archive(name = "com.fake"); refused(r, "не е новата версия"); archive(code = 3); refused(r, "не е новата версия")
        web.files.remove(r.url); refused(r, "прекъсна")
        assertNull(shadowOf(app).nextStartedActivity)
    }

    @Test fun asksOnEveryStartAndShowsItself() = runBlocking {
        val minute = 60_000L; val hour = 60 * minute
        web.publish(4, "1.3", apk); val u = updater()
        u.start(auto = false); assertEquals(0, web.asked.size)
        u.start(auto = true); assertEquals(1, web.asked.size); assertEquals(Update.None, u.state.value); assertFalse(u.ask.value)
        // връщане в отвореното приложение: не пита през няколко секунди, но пита след 5 минути
        time += minute; u.start(auto = true); assertEquals(1, web.asked.size)
        val r = web.publish(9, "9.9", apk); time += 5 * minute; u.start(auto = true); assertEquals(2, web.asked.size); assertEquals(Update.Found(r), u.state.value); assertTrue(u.ask.value)
        // ново стартиране: пита винаги и прозорецът се отваря сам; без интернет намереното преди пак се показва
        val v = updater(); v.start(auto = true); assertEquals(3, web.asked.size); assertEquals(Update.Found(r), v.state.value); assertTrue(v.ask.value)
        val kept = HashMap(web.files); web.files.clear(); val w = updater(); w.start(auto = true); assertEquals(Update.Found(r), w.state.value); assertTrue(w.ask.value); web.files.putAll(kept)
        val x = updater(); x.start(auto = false); assertEquals(Update.None, x.state.value); assertFalse(x.ask.value)
        // „По-късно“: прозорецът се връща чак на другия ден, но редът за новата версия остава и го отваря
        w.later(); assertFalse(w.ask.value); assertEquals(Update.Found(r), w.state.value)
        time += hour; val y = updater(); y.start(auto = true); assertEquals(Update.Found(r), y.state.value); assertFalse(y.ask.value); y.open(); assertTrue(y.ask.value)
        time += 24 * hour; w.start(auto = true); assertTrue("и когато приложението не е затваряно", w.ask.value); val z = updater(); z.start(auto = true); assertTrue(z.ask.value)
        // още по-нова версия се показва веднага, въпреки „По-късно“ за предишната
        z.later(); val n = web.publish(10, "10.0", apk); val q = updater(); q.start(auto = true); assertEquals(Update.Found(n), q.state.value); assertTrue(q.ask.value)
        // версията е изтеглена обратно от GitHub
        web.publish(4, "1.3", apk); val e = updater(); e.start(auto = true); assertEquals(Update.None, e.state.value); assertFalse(e.ask.value)
    }

    /** „Обнови“, докато още се чака отговор от GitHub: закъснялата проверка не бива да върне прозореца назад. */
    @Test fun lateCheckDoesNotUndoLoading() = runBlocking {
        val r = web.publish(9, "9.9", apk); archive(); updater().start(auto = true)
        val asked = CompletableDeferred<Unit>(); val answer = java.util.concurrent.CountDownLatch(1)
        val u = Updater(app, { a -> if (a == Release.LATEST) { asked.complete(Unit); answer.await() }; web.open(a) }, 4) { time }
        val check = launch(Dispatchers.Default) { u.start(auto = true) }
        asked.await(); assertEquals(Update.Found(r), u.state.value); check.cancel()
        assertTrue(u.load(r)); answer.countDown(); check.join(); assertEquals(Update.Ready(r), u.state.value)
    }

    @Test fun staysQuietOffline() = runBlocking {
        val u = updater(); u.start(auto = true); assertEquals(Update.None, u.state.value)
        u.check(); assertTrue((u.state.value as Update.Failed).text.startsWith("Няма връзка"))
        for (bad in listOf("<html>", "{}", "{\"code\":9,\"version\":\"9.9\",\"file\":\"../../x.apk\",\"size\":5,\"sha256\":\"${"a".repeat(64)}\"}", "x".repeat(70_000))) { web.files[Release.LATEST] = bad.toByteArray(); u.check(); assertTrue(u.state.value is Update.Failed) }
        web.publish(4, "1.3", apk); u.check(); assertEquals(Update.Latest, u.state.value)
        // неуспешната проверка не се брои: щом има връзка, пита пак
        val n = web.asked.size; web.files.clear(); val v = updater(); v.start(true); v.start(true); assertEquals(n + 2, web.asked.size)
    }

    @Test fun canBeStopped() = runBlocking {
        val r = web.publish(9, "9.9", apk); archive()
        val gate = CompletableDeferred<Unit>()
        val slow = Web { u -> if (u == r.url) object : InputStream() { override fun read() = 0; override fun read(b: ByteArray, o: Int, l: Int): Int { gate.complete(Unit); Thread.sleep(5); return 100 } } else web.open(u) }
        val u = Updater(app, slow, 4) { time }; val job = launch(Dispatchers.Default) { u.load(r) }
        gate.await(); job.cancelAndJoin(); assertEquals(Update.Found(r), u.state.value); assertEquals(0, File(app.cacheDir, "update").list()!!.size)
    }
}
