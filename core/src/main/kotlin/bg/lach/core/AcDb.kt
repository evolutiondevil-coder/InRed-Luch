package bg.lach.core

import kotlinx.serialization.Serializable
import java.io.InputStream
import java.util.zip.Inflater
import kotlin.math.abs

@Serializable
enum class AcMode(val bg: String) { AUTO("Авто"), COOL("Охлаждане"), HEAT("Отопление"), DRY("Изсушаване"), FAN("Вентилатор") }

/** Пълното състояние: климатичните дистанционни пращат всичко при всяко натискане. */
@Serializable
data class AcState(val power: Boolean = false, val mode: AcMode = AcMode.COOL, val temp: Int = 24, val fan: String = "auto", val swing: String = "")

class AcMatch(val table: AcTable, val state: AcState, val exact: Boolean, internal val distance: Int)

class AcTable internal constructor(
    val id: String, val title: String, val brands: List<String>, val models: List<String>, val measured: Boolean, val freq: Int,
    val minTemp: Int, val maxTemp: Int, val modes: List<AcMode>, val fans: List<String>, val swings: List<String>, val extras: List<String>,
    private val src: ByteArray, private val at: Int, private val packed: Int, private val size: Int,
) {
    private class Body(val pairs: IntArray, val signals: Array<IntArray>, val extras: IntArray, val states: IntArray)

    @Volatile private var cache: Body? = null

    private fun load(): Body {
        cache?.let { return it }
        val buf = ByteArray(size)
        val z = Inflater(); z.setInput(src, at, packed)
        var n = 0
        while (n < size) { val k = z.inflate(buf, n, size - n); if (k == 0) break; n += k }
        z.end()
        val r = Reader(buf)
        val pairs = IntArray(r.int() * 2) { r.int() }
        val signals = Array(r.int()) { IntArray(r.int()) { r.int() } }
        val ex = IntArray(extras.size) { r.int() }
        val st = IntArray(modes.size * fans.size * swings.size * (maxTemp - minTemp + 1)) { r.int() - 1 }
        return Body(pairs, signals, ex, st)
    }

    /** Държи таблицата в паметта, докато се ползва екранът на климатика. */
    fun keep() { if (cache == null) cache = load() }
    fun release() { cache = null }

    private fun Body.signal(i: Int): IrSignal {
        val s = signals[i]
        return IrSignal(freq, IntArray(s.size * 2) { pairs[2 * s[it / 2] + it % 2] })
    }

    private fun index(m: Int, f: Int, w: Int, t: Int) = ((m * fans.size + f) * swings.size + w) * (maxTemp - minTemp + 1) + t

    fun extra(name: String): IrSignal? = extras.indexOf(name).takeIf { it >= 0 }?.let { i -> load().let { it.signal(it.extras[i]) } }

    /** Приближава състоянието до това, което този климатик поддържа. */
    fun fit(s: AcState): AcState {
        val b = load()
        val mode = s.mode.takeIf { it in modes } ?: if (AcMode.COOL in modes) AcMode.COOL else modes.first()
        val m = modes.indexOf(mode); val t = s.temp.coerceIn(minTemp, maxTemp)
        val f0 = fans.indexOf(s.fan).coerceAtLeast(0); val w0 = swings.indexOf(s.swing).coerceAtLeast(0)
        var best = -1; var cost = Int.MAX_VALUE; var res = s
        for (f in fans.indices) for (w in swings.indices) for (x in minTemp..maxTemp) {
            if (b.states[index(m, f, w, x - minTemp)] < 0) continue
            val c = abs(x - t) * 10 + abs(f - f0) * 3 + abs(w - w0)
            if (c < cost) { cost = c; best = 1; res = AcState(s.power, mode, x, fans[f], swings[w]) }
        }
        return if (best < 0) s.copy(mode = modes.first()) else res
    }

    /** Какви скорости има наистина в избрания режим. */
    fun fansFor(mode: AcMode): List<String> {
        val m = modes.indexOf(mode); if (m < 0) return fans
        val b = load()
        return fans.filterIndexed { f, _ -> swings.indices.any { w -> (0..maxTemp - minTemp).any { b.states[index(m, f, w, it)] >= 0 } } }
    }

    fun state(s: AcState): IrSignal? {
        val x = fit(s); val b = load()
        val i = b.states[index(modes.indexOf(x.mode), fans.indexOf(x.fan), swings.indexOf(x.swing), x.temp - minTemp)]
        return if (i < 0) null else b.signal(i)
    }

    /** Какво да се прати при промяна от [old] към [new]. */
    fun signals(old: AcState, new: AcState): List<IrSignal> {
        if (!new.power) return listOfNotNull(extra("off"))
        val on = if (!old.power) extra("on") else null
        return listOfNotNull(on, state(new))
    }

    internal fun match(code: IrCode): AcMatch? {
        val t = IrCodeTimings.of(code)
        val n = t.size / 2
        if (n < 20) return null
        val b = load()
        val nd = b.pairs.size / 2
        // подобие на всяка различна двойка от записа с всяка двойка в таблицата
        val seen = HashMap<Long, BooleanArray>()
        val row = Array(n) { i ->
            val m = t[2 * i]; val s = t[2 * i + 1]
            seen.getOrPut((m.toLong() shl 32) or s.toLong()) { BooleanArray(nd) { near(m, b.pairs[2 * it]) && near(s, b.pairs[2 * it + 1]) } }
        }
        if (b.signals.none { row[0][it[0]] }) return null
        var best = -1; var dist = Int.MAX_VALUE
        val limit = maxOf(2, n / 12)
        for ((i, sig) in b.signals.withIndex()) {
            val len = minOf(sig.size, n)
            if (len < 20 || (sig.size != n && !gapAt(b, sig, t, len))) continue
            var d = 0
            for (k in 0 until len - 1) if (!row[k][sig[k]] && ++d >= minOf(dist, limit + 1)) break
            if (d < dist && d <= limit) { dist = d; best = i; if (d == 0) break }
        }
        if (best < 0) return null
        val off = b.extras.indexOf(best).takeIf { it >= 0 && extras[it] == "off" }
        val at = b.states.indexOf(best)
        val span = maxTemp - minTemp + 1
        val state = if (off != null || at < 0) AcState(power = false) else AcState(
            true, modes[at / (fans.size * swings.size * span)], minTemp + at % span, fans[at / (swings.size * span) % fans.size], swings[at / span % swings.size])
        return AcMatch(this, fit(state), dist == 0, dist)
    }

    /** По-късият от двата сигнала трябва да свършва точно на пауза между кадри в другия. */
    private fun gapAt(b: Body, sig: IntArray, t: IntArray, len: Int): Boolean =
        if (sig.size > len) b.pairs[2 * sig[len - 1] + 1] > 4_000 else t[2 * len - 1] > 4_000

    private fun near(a: Int, b: Int) = abs(a - b) <= maxOf(a, b) * 0.22 + 100 || (a > 8_000 && b > 8_000)
}

private object IrCodeTimings {
    fun of(c: IrCode): IntArray = when (c) { is IrCode.Raw -> c.t.toIntArray(); is IrCode.Parsed -> Protocols.encode(c.proto, c.addr, c.cmd).timings }
}

/** Таблици за климатици: за всеки режим, градус и скорост има готов сигнал. */
class AcDb(input: InputStream) {
    val tables: List<AcTable>
    private val byId: Map<String, AcTable>

    init {
        val data = input.use { it.readBytes() }
        require(String(data, 0, 4) == "LAC1") { "Повредена база" }
        val r = Reader(data, 4)
        tables = List(r.int()) {
            val id = r.text(); val title = r.text(); val brands = r.texts(); val models = r.texts(); val measured = r.u8() == 1; val freq = r.int() * 100
            val lo = r.int(); val hi = r.int(); val modes = List(r.int()) { AcMode.entries[r.u8()] }; val fans = r.texts(); val swings = r.texts(); val extras = r.texts()
            val size = r.int(); val packed = r.int(); val at = r.at
            r.at += packed
            AcTable(id, title, brands, models, measured, freq, lo, hi, modes, fans, swings, extras, data, at, packed, size)
        }
        byId = tables.associateBy { it.id }
    }

    fun table(id: String): AcTable? = byId[id]

    fun brands(): List<BrandInfo> = tables.flatMap { it.brands.distinct() }.groupingBy { it }.eachCount()
        .map { BrandInfo(it.key, it.value) }.sortedBy { it.name.lowercase() }

    /** За марка: генерираните протоколи са най-пълни и вървят първи. Без марка: според разпространението у нас. */
    fun candidates(brand: String?): List<AcTable> {
        if (brand != null) return tables.filter { t -> t.brands.any { it.equals(brand, true) } }.sortedBy { it.measured }
        val order = COMMON.withIndex().associate { it.value to it.index }
        return tables.sortedWith(compareBy({ it.measured }, { order[it.id.substringBefore('.').drop(1)] ?: 99 }))
    }

    /** Познава климатика по едно натискане на оригиналното му дистанционно. */
    fun identify(code: IrCode, limit: Int = 12): List<AcMatch> =
        tables.mapNotNull { it.match(code) }.sortedWith(compareBy({ it.distance }, { it.table.measured }, { -it.table.modes.size * it.table.fans.size })).take(limit)

    private companion object {
        val COMMON = listOf("GREE", "COOLIX", "MIDEA", "ELECTRA_AC", "TCL112AC", "DAIKIN", "MITSUBISHI_AC", "LG2", "LG", "SAMSUNG_AC", "PANASONIC_AC", "FUJITSU_AC",
            "TOSHIBA_AC", "KELON", "HAIER_AC_YRW02", "HAIER_AC", "HAIER_AC176", "MITSUBISHI_HEAVY_152", "MITSUBISHI_HEAVY_88", "KELVINATOR", "HITACHI_AC", "HITACHI_AC1", "SHARP_AC", "BOSCH144", "WHIRLPOOL_AC", "DAIKIN2", "DAIKIN152", "DAIKIN216")
    }
}

/** Български надписи за скорости и люлеене. */
fun fanLabel(f: String): String = when (f) {
    "auto" -> "Авто"; "quiet" -> "Тиха"; "min" -> "Минимална"; "low" -> "Ниска"; "lowmid" -> "Под средна"; "medium" -> "Средна"; "midhigh" -> "Над средна"
    "high" -> "Висока"; "max" -> "Максимална"; "turbo" -> "Турбо"; "eco" -> "Еко"; "breeze" -> "Бриз"; "nature" -> "Естествена"; "comfort" -> "Комфорт"; "soft" -> "Мека"
    else -> if (f.length == 2 && f[0] == 'l' && f[1].isDigit()) "Скорост ${f[1]}" else prettyName(f)
}

fun swingLabel(s: String): String = when (s) {
    "off", "" -> "Спряно"; "on" -> "Люлеене"; "auto" -> "Авто"; "vertical" -> "Вертикално"; "horizontal" -> "Хоризонтално"; "both" -> "Навсякъде"
    "top" -> "Най-горе"; "high" -> "Горе"; "mid" -> "Среда"; "low" -> "Долу"; "bottom" -> "Най-долу"
    else -> prettyName(s)
}

fun extraLabel(e: String): String = when (e) {
    "swing" -> "Люлеене"; "turbo" -> "Турбо"; "quiet" -> "Тих режим"; "light" -> "Дисплей"; "sleep" -> "Сън"; "clean" -> "Самопочистване"; else -> prettyName(e)
}
