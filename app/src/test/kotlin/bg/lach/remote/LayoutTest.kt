package bg.lach.remote

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import bg.lach.core.*
import bg.lach.remote.ui.LachRoot
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.nio.file.Files

/**
 * Минава през всички екрани на тесни телефони, с уголемен шрифт и с лента с три бутона долу, и търси това, което окото би видяло като счупено:
 * дума, разкъсана на няколко реда; отрязан надпис; заглавие без място; нещо, което се показва под лентата или остава скрито под нея.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class)
class LayoutTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val fake = FakeBlaster(); private val web = FakeWeb()
    private lateinit var vm: MainViewModel
    private val bad = ArrayList<String>(); private val cut = LinkedHashSet<String>()

    @Test @Config(qualifiers = "w360dp-h780dp-320dpi") fun phone() = all("360", 1f)
    @Test @Config(qualifiers = "w360dp-h780dp-320dpi") fun phoneBiggerText() = all("360+", 1.15f)
    @Test @Config(qualifiers = "w360dp-h640dp-320dpi") fun lowPhoneLargeText() = all("360x640++", 1.3f)
    @Test @Config(qualifiers = "w320dp-h640dp-320dpi") fun smallPhone() = all("320", 1f)
    @Test @Config(qualifiers = "w411dp-h891dp-320dpi") fun bigPhoneLargeText() = all("411++", 1.3f)

    private fun all(name: String, font: Float) {
        val scope = CoroutineScope(Dispatchers.IO); val assets = ui.activity.assets; val d = ui.activity.resources.displayMetrics.density
        val store = Store(File(Files.createTempDirectory("lach").toFile(), "library.json"), scope)
        vm = MainViewModel(fake, store, Databases(scope) { assets.open(it) }, Updater(ui.activity, web))
        val db = runBlocking { vm.data.codes.await() }; val ac = runBlocking { vm.data.ac.await() }; val gree = ac.candidates("Gree").first()
        fun dev(c: Category, brand: String, id: String, title: String, room: String, vararg need: Key) = db.remotes(c, brand).maxBy { r -> need.count { db.has(r, it) } * 100 + r.size.coerceAtMost(60) }.let { it.toDevice(db.buttons(it), title, room) }.copy(id = id)
        val tv = dev(Category.TV, "Sony", "tv", "Телевизор Sony", "Кухня", Key.POWER, Key.VOL_UP, Key.VOL_DOWN, Key.CH_UP, Key.CH_DOWN, Key.UP, Key.DOWN, Key.LEFT, Key.RIGHT, Key.OK, Key.N1, Key.PLAY, Key.RED)
        val led = db.brands(Category.LED).flatMap { db.remotes(Category.LED, it.name) }.maxBy { r -> listOf(Key.RED, Key.GREEN, Key.BLUE, Key.WHITE).count { db.has(r, it) } * 100 - (if (db.has(r, Key.BRIGHT_UP)) 1000 else 0) - r.size }.let { it.toDevice(db.buttons(it), "LED лента", "Хол") }.copy(id = "led")
        val fan = dev(Category.FAN, db.brands(Category.FAN).first().name, "fan", "Вентилатор в детската стая", "Детска", Key.POWER, Key.SPEED)
        val air = SavedDevice("ac", "Климатик - Работа", Category.AC, "Gree", room = "Офис", acTable = gree.id, acState = gree.fit(AcState(true, AcMode.HEAT, 25)))
        val scene = Scene("m", "Филмова вечер", "movie", listOf(SceneStep("tv", tv.powerButton!!.id), SceneStep("ac", ac = air.acState)))
        val lib = Library(devices = listOf(air, air.copy(id = "ac2", name = "Климатик - Ракитово", room = "Хол", acState = air.acState.copy(power = false)), led, tv, fan, SavedDevice("x", "Дистанционно", Category.OTHER, buttons = tv.buttons.take(1))), scenes = listOf(scene), settings = Settings(theme = ThemeMode.DARK, welcomeSeen = true, hold = HoldMode.NORMAL))
        val bars = WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, (32 * d).toInt(), 0, 0)).setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, (48 * d).toInt())).build()
        ui.setContent { DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(font) then DeviceConfigurationOverride.WindowInsets(bars)) { LachRoot(vm) } }
        val limit = ui.onAllNodes(isRoot()).onFirst().fetchSemanticsNode().size.height - 48 * d
        web.publish(99, "1.9", ByteArray(5_400_000), news = "\"По-бързо разпознаване на старо дистанционно\"")

        fun see(screen: String) { look(name, screen, limit, d); ui.onAllNodes(hasScrollAction()).fetchSemanticsNodes().indices.firstOrNull { i -> ui.onAllNodes(hasScrollAction())[i].fetchSemanticsNode().config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null }?.let { i ->
            repeat(30) { val n = ui.onAllNodes(hasScrollAction())[i]; val r = n.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]; if (r.value() < r.maxValue()) n.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 4000f) }; ui.waitForIdle() }
            look(name, "$screen, краят", limit, d) } }
        vm.update { lib }; see("начало без нова версия"); runBlocking { vm.updater.start(true) }; vm.updater.later()
        for (state in listOf(BlasterState.Unplugged, BlasterState.Failed("Предавателят не отговаря. Извади го и го включи пак."), BlasterState.Ready("Ocrustar EKX5S-T", "045C:0184", "02AA"))) {
            fake.state.value = state; val s = when (state) { is BlasterState.Ready -> "готов"; is BlasterState.Failed -> "грешка"; else -> "изключен" }
            vm.update { Library(settings = lib.settings) }; vm.home(); see("начало празно, $s")
            vm.update { lib }; vm.home(); see("начало, $s")
            for (id in listOf("tv", "ac", "led", "fan", "x")) { vm.home(Screen.Remote(id)); settle(); see("уред $id, $s") }
            vm.home(Screen.Scan(Category.TV, "Samsung")); settle(); see("търсене, $s"); vm.home(Screen.AcScan(null)); settle(); see("търсене климатик, $s"); vm.home(Screen.Identify(null)); settle(); see("познай, $s")
            vm.home(Screen.Preview(db.remotes(Category.TV, "Samsung").take(3))); settle(); see("проба, $s"); vm.home(Screen.AcPreview(ac.candidates("Gree").take(3))); settle(); see("проба климатик, $s"); vm.home(Screen.Settings); see("настройки, $s")
        }
        vm.home(Screen.Remote("tv")); settle(); ui.onNodeWithText("Цифри").performClick(); see("уред tv, цифри"); ui.onNodeWithText("Всички").performClick(); see("уред tv, всички")
        vm.home(Screen.AddDevice); see("вид"); vm.home(Screen.Method(Category.PROJECTOR)); see("начин"); vm.home(Screen.Brands(Category.TV, true)); settle(); see("марки"); vm.home(Screen.Models(Category.AC, "Gree")); settle(); see("модели")
        vm.home(Screen.Edit("tv")); see("промени"); vm.home(Screen.Edit("ac")); see("промени климатик"); vm.home(Screen.SceneEdit("m")); see("сцена"); vm.home(Screen.SceneEdit(null)); see("нова сцена")
        // изскачащите панели са отделни прозорци: главният им бутон трябва да се вижда веднага, без да се влачат нагоре
        fun sheet(at: Screen, main: String, vararg open: String) {
            vm.home(Screen.Home); ui.waitForIdle(); vm.home(at); settle()
            for (o in open) { val m = hasText(o) and hasClickAction(); if (ui.onAllNodes(m).fetchSemanticsNodes().isEmpty()) ui.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(m); ui.onAllNodes(m).onLast().performClick(); ui.waitForIdle() }
            val roots = ui.onAllNodes(isRoot()); val last = roots.fetchSemanticsNodes().lastIndex; val h = roots[last].fetchSemanticsNode().size.height
            if (System.getProperty("frames").orEmpty().isNotEmpty()) roots[last].captureRoboImage(File(System.getProperty("frames"), "$name/панел ${main.replace('/', '-')}.png").path)
            val b = ui.onAllNodes(hasText(main) and hasClickAction()).onLast().fetchSemanticsNode().let { it.positionInRoot.y + it.size.height }
            if (b > h + 1) bad += "панел: „$main“ е извън екрана"
        }
        vm.updater.open(); sheet(Screen.Home, "По-късно"); vm.updater.later()
        sheet(Screen.Preview(db.remotes(Category.TV, "Samsung").take(1)), "Запази", "Работи, запази го")
        sheet(Screen.Edit("tv"), "Изтрий бутона", "Меню"); sheet(Screen.Edit("tv"), "Отказ", "Изтрий уреда")
        sheet(Screen.SceneEdit("m"), "LED лента", "Добави стъпка"); sheet(Screen.SceneEdit("m"), "Изключи климатика", "Добави стъпка", "Климатик - Работа")
        println("[$name] съкратени с многоточие:\n  " + cut.joinToString("\n  "))
        assertTrue("[$name] ${bad.distinct().size} проблема:\n" + bad.distinct().joinToString("\n"), bad.isEmpty())
    }

    private fun settle() { ui.waitUntil(20_000) { ui.onAllNodes(hasText("Зареждане…") or hasText("Подреждам кодовете…") or hasText("Зареждане на базата…")).fetchSemanticsNodes().isEmpty() }; ui.waitForIdle() }

    private fun look(config: String, screen: String, limit: Float, d: Float) {
        ui.waitForIdle()
        if (System.getProperty("frames").orEmpty().isNotEmpty()) ui.onAllNodes(isRoot()).onFirst().captureRoboImage(File(System.getProperty("frames"), "$config/$screen.png").path)
        val nodes = ui.onAllNodes(SemanticsMatcher("всички") { true }, useUnmergedTree = true).fetchSemanticsNodes()
        val end = screen.endsWith("краят")
        for (n in nodes) {
            val t = text(n); val b = n.boundsInRoot; val seen = b.width > 0 && b.height > 0
            val what = t ?: n.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull() ?: continue
            if (seen && b.bottom > limit + 1) bad += "$screen: „$what“ е под долната лента (${((b.bottom - limit) / d).toInt()} dp)"
            if (end && n.positionInRoot.y + n.size.height > limit + 1) bad += "$screen: „$what“ не може да се види докрай"
            if (t.isNullOrBlank() || n.positionInRoot.y > limit || n.positionInRoot.y + n.size.height < 0) continue
            val r = ArrayList<TextLayoutResult>().also { n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(it) }.firstOrNull() ?: continue
            if (n.size.width < 6 * d) { bad += "$screen: „$t“ няма място"; continue }
            for (i in 0 until r.lineCount - 1) { val e = r.getLineEnd(i); if (e in 1 until t.length && t[e - 1].isLetterOrDigit() && t[e].isLetterOrDigit()) { bad += "$screen: „$t“ е разкъсано на реда"; break } }
            if (r.isLineEllipsized(r.lineCount - 1)) cut += "$screen: $t → ${t.take(r.getLineEnd(r.lineCount - 1, true))}…" else if (r.getLineRight(0) - r.getLineLeft(0) > n.size.width + 2 || r.getLineBottom(r.lineCount - 1) > n.size.height + 3) bad += "$screen: „$t“ е отрязано"
        }
    }
    private fun text(n: SemanticsNode) = n.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
}
