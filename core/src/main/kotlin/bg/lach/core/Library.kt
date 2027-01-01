package bg.lach.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID

fun newId(): String = UUID.randomUUID().toString().take(8)

@Serializable
data class SavedButton(val label: String, val code: IrCode, val key: Key? = null, val id: String = newId())

@Serializable
data class SavedDevice(
    val id: String = newId(), val name: String, val category: Category, val brand: String = "", val model: String = "", val room: String = "",
    val buttons: List<SavedButton> = emptyList(), val acTable: String? = null, val acState: AcState = AcState(), val pinned: Boolean = false,
) {
    fun button(key: Key): SavedButton? = buttons.firstOrNull { it.key == key }
    val powerButton: SavedButton? get() = button(Key.POWER) ?: button(Key.POWER_ON) ?: button(Key.POWER_OFF)
}

/** Стъпка от сцена: бутон на уред или състояние на климатик, после изчакване. */
@Serializable
data class SceneStep(val deviceId: String, val buttonId: String? = null, val ac: AcState? = null, val waitMs: Long = 500)

@Serializable
data class Scene(val id: String = newId(), val name: String, val icon: String = "movie", val steps: List<SceneStep> = emptyList())

@Serializable
enum class ThemeMode(val bg: String) { SYSTEM("Като телефона"), LIGHT("Светла"), DARK("Тъмна") }

/** Как е обърнат екранът спрямо USB порта, където е предавателят. */
@Serializable
enum class HoldMode(val bg: String) { AUTO("Автоматично"), FLIPPED("Обърнат"), NORMAL("Обикновен") }

/** Анимацията с логото при отваряне на приложението. */
@Serializable
enum class OpenStyle(val bg: String, val about: String) {
    SHOT("Изстрел", "Лещата се запалва, лъчът изстрелва нагоре и отваря приложението."),
    SONAR("Сонар", "Три импулса от лещата запалват логото, а последният открива екрана."),
    NEON("Неон", "Логото светва като неонова табела и плавно се разтваря в приложението."),
    BUILD("Сглобяване", "Частите на логото долитат, сглобяват се и отиват при заглавието."),
    DIVE("Потапяне", "Логото светва и камерата се гмурка в лъча."),
    RANDOM("Всеки път различна", "При всяко отваряне се пада една от петте."),
    NONE("Без анимация", "Приложението се отваря веднага.");

    companion object { val PLAYABLE = listOf(SHOT, SONAR, NEON, BUILD, DIVE) }
}

@Serializable
data class Settings(
    val theme: ThemeMode = ThemeMode.SYSTEM, val accent: Int = 0, val haptics: Boolean = true, val keepScreenOn: Boolean = true,
    val volumeKeys: Boolean = true, val repeatHold: Boolean = true, val welcomeSeen: Boolean = false, val hold: HoldMode = HoldMode.AUTO,
    val opening: OpenStyle = OpenStyle.NEON, val updates: Boolean = true,
)

@Serializable
data class Library(val version: Int = 1, val devices: List<SavedDevice> = emptyList(), val scenes: List<Scene> = emptyList(), val settings: Settings = Settings()) {
    val rooms: List<String> get() = devices.map { it.room }.filter { it.isNotBlank() }.distinct()

    fun device(id: String) = devices.firstOrNull { it.id == id }
    fun put(d: SavedDevice) = copy(devices = if (device(d.id) != null) devices.map { if (it.id == d.id) d else it } else devices + d)
    fun put(s: Scene) = copy(scenes = if (scenes.any { it.id == s.id }) scenes.map { if (it.id == s.id) s else it } else scenes + s)
    /** Стъпките към изтрит уред отпадат от сцените. */
    fun removeDevice(id: String) = copy(devices = devices.filter { it.id != id }, scenes = scenes.map { s -> s.copy(steps = s.steps.filter { it.deviceId != id }) })
    fun removeScene(id: String) = copy(scenes = scenes.filter { it.id != id })

    companion object {
        private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; encodeDefaults = false }
        fun parse(text: String): Library = json.decodeFromString(serializer(), text)
        fun encode(l: Library): String = json.encodeToString(serializer(), l)
    }
}

/** Прави запазено дистанционно от запис в базата, с български надписи и без повторения. */
fun DbRemote.toDevice(buttons: List<DbButton>, name: String, room: String = ""): SavedDevice {
    val used = HashSet<Key>(); val out = ArrayList<SavedButton>(); val seen = HashSet<Pair<String, IrCode>>()
    // На дистанционни на Samsung и др. цветните бутони са записани като A, B, C, D.
    val abcd = listOf("a", "b", "c", "d").zip(Key.COLORS).toMap().takeIf { m -> buttons.map { it.name.lowercase() }.containsAll(m.keys) }.orEmpty()
    for (b in buttons) {
        val k = (abcd[b.name.lowercase()] ?: b.key)?.takeIf { used.add(it) }
        val label = k?.bg ?: prettyName(b.name)
        if (seen.add(label to b.code)) out += SavedButton(label, b.code, k)
    }
    return SavedDevice(name = name, category = category, brand = brand, model = model, room = room, buttons = out)
}

/** Четене и писане на .ir файлове (форматът на Flipper Zero). */
object IrFile {
    fun parse(text: String): List<DbButton> {
        val out = ArrayList<DbButton>(); var cur = HashMap<String, String>()
        fun flush() { runCatching { button(cur) }.getOrNull()?.let { out += it }; cur = HashMap() }
        for (line in text.lineSequence()) {
            val l = line.trim(); val i = l.indexOf(':')
            if (l.startsWith("#") || i <= 0) continue
            val k = l.take(i).trim().lowercase(); val v = l.drop(i + 1).trim()
            if (k == "name") flush()
            cur[k] = if (k == "data" && k in cur) cur[k] + " " + v else v
        }
        flush()
        return out
    }

    private val names = mapOf("sirc" to Proto.SIRC12)

    private fun button(m: Map<String, String>): DbButton? {
        val name = m["name"]?.takeIf { it.isNotBlank() } ?: return null
        if (m["type"] == "raw") {
            val t = m.getValue("data").split(Regex("\\s+")).map { it.toInt() }
            if (t.size !in 6..4000 || t.any { it <= 0 }) return null
            val freq = m["frequency"]?.toInt() ?: 38_000
            if (freq !in 20_000..60_000) return null
            return DbButton(name, IrCode.Raw(freq, IrSignal(freq, t.toIntArray()).timings.toList()))
        }
        val p = m.getValue("protocol").lowercase()
        val proto = names[p] ?: Proto.entries.first { it.name.lowercase() == p }
        fun le(s: String) = s.trim().split(' ').take(4).foldIndexed(0L) { i, a, b -> a or (b.toLong(16) shl (8 * i)) }
        return DbButton(name, Protocols.canon(proto, le(m.getValue("address")), le(m.getValue("command"))))
    }

    private val flipper = mapOf(Proto.NECEXT to "NECext", Proto.NEC42EXT to "NEC42ext", Proto.SAMSUNG32 to "Samsung32", Proto.SIRC12 to "SIRC", Proto.KASEIKYO to "Kaseikyo", Proto.PIONEER to "Pioneer")

    fun write(d: SavedDevice): String = buildString {
        append("Filetype: IR signals file\nVersion: 1\n")
        for (b in d.buttons) {
            append("#\nname: ").append(b.key?.name ?: b.label).append('\n')
            when (val c = b.code) {
                is IrCode.Raw -> append("type: raw\nfrequency: ${c.freq}\nduty_cycle: 0.330000\ndata: ${c.t.joinToString(" ")}\n")
                is IrCode.Parsed -> {
                    fun le(v: Long) = (0..3).joinToString(" ") { "%02X".format((v shr (8 * it)) and 0xFF) }
                    append("type: parsed\nprotocol: ${flipper[c.proto] ?: c.proto.name}\naddress: ${le(c.addr)}\ncommand: ${le(c.cmd)}\n")
                }
            }
        }
    }
}
