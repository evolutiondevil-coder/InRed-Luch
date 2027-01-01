package bg.lach.core

import java.io.InputStream
import java.util.zip.GZIPInputStream

/** Редът трябва да съвпада с CATS в tools/build_db.py. */
enum class Category(val bg: String, val many: String) {
    TV("Телевизор", "Телевизори"), AC("Климатик", "Климатици"), STB("Приемник", "ТВ приемници"), PROJECTOR("Проектор", "Проектори"),
    AUDIO("Аудио", "Аудио и саундбари"), FAN("Вентилатор", "Вентилатори"), LED("LED лента", "LED осветление"), DISC("DVD / Blu-ray", "DVD и Blu-ray"),
    CAMERA("Фотоапарат", "Фотоапарати"), VACUUM("Прахосмукачка", "Прахосмукачки"), HEATER("Отопление", "Печки и камини"), AIR("Пречиствател", "Пречистватели и овлажнители"),
    STREAMING("Медия плейър", "Медия плейъри"), DISPLAY("Монитор", "Монитори и дисплеи"), OTHER("Друго", "Други уреди"),
}

internal class Reader(val b: ByteArray, var at: Int = 0) {
    fun u8() = b[at++].toInt() and 0xFF
    fun num(): Long {
        var v = 0L; var shift = 0
        while (true) { val x = b[at++].toInt(); v = v or ((x and 0x7F).toLong() shl shift); if (x >= 0) return v; shift += 7 }
    }
    fun int() = num().toInt()
    fun text(): String { val n = int(); return String(b, at, n, Charsets.UTF_8).also { at += n } }
    fun texts() = List(int()) { text() }
    fun skip() { while (b[at++] < 0) Unit }
}

class DbButton(val name: String, val code: IrCode) {
    val key: Key? get() = Key.of(name)
}

class DbRemote internal constructor(val brand: String, val model: String, val category: Category, val curated: Boolean, val size: Int, internal val at: Int)

/** Дистанционни с еднакъв код за пробния бутон. */
class Candidate(val code: IrCode, val remotes: List<DbRemote>)

class BrandInfo(val name: String, val count: Int)

class Match(val remote: DbRemote, val button: String)

/** Вградената офлайн база с дистанционни (без климатичните таблици, те са в [AcDb]). */
class CodeDb(input: InputStream) {
    private val data = GZIPInputStream(input, 1 shl 16).use { it.readBytes() }
    private val strings: Array<String>
    private val keys: Array<Key?>
    private val rawAt: IntArray
    val remotes: List<DbRemote>

    init {
        val r = Reader(data, 4)
        require(String(data, 0, 4) == "LDB1") { "Повредена база" }
        strings = Array(r.int()) { r.text() }
        keys = Array(strings.size) { Key.of(strings[it]) }
        rawAt = IntArray(r.int()) {
            val at = r.at
            r.skip()
            repeat(r.int() * 2) { r.skip() }
            repeat(r.int()) { r.skip() }
            at
        }
        remotes = List(r.int()) {
            val brand = strings[r.int()]; val model = strings[r.int()]
            val cat = Category.entries[r.u8()]; val src = r.u8(); val n = r.int(); val at = r.at
            repeat(n) { r.skip(); if (r.u8() == RAW) r.skip() else { r.skip(); r.skip() } }
            DbRemote(brand, model, cat, src == 0, n, at)
        }
    }

    private fun raw(i: Int): IrCode.Raw {
        val r = Reader(data, rawAt[i])
        val freq = r.int() * 100
        val pairs = IntArray(r.int() * 2) { r.int() }
        val n = r.int()
        val out = ArrayList<Int>(n * 2)
        repeat(n) { val p = r.int(); out += pairs[2 * p]; out += pairs[2 * p + 1] }
        return IrCode.Raw(freq, out)
    }

    private inline fun each(remote: DbRemote, f: (nameIdx: Int, kind: Int, a: Long, b: Long) -> Unit) {
        val r = Reader(data, remote.at)
        repeat(remote.size) {
            val name = r.int(); val kind = r.u8()
            val a = r.num(); val b = if (kind == RAW) 0 else r.num()
            f(name, kind, a, b)
        }
    }

    private fun code(kind: Int, a: Long, b: Long): IrCode = if (kind == RAW) raw(a.toInt()) else IrCode.Parsed(Proto.entries[kind], a, b)

    fun buttons(remote: DbRemote): List<DbButton> = ArrayList<DbButton>(remote.size).also { out ->
        each(remote) { n, k, a, b -> out += DbButton(strings[n], code(k, a, b)) }
    }

    fun has(remote: DbRemote, key: Key): Boolean { each(remote) { n, _, _, _ -> if (keys[n] == key) return true }; return false }

    fun brands(category: Category): List<BrandInfo> = remotes.filter { it.category == category && it.brand.isNotEmpty() }
        .groupingBy { it.brand }.eachCount().map { BrandInfo(it.key, it.value) }.sortedBy { it.name.lowercase() }

    fun remotes(category: Category, brand: String): List<DbRemote> =
        remotes.filter { it.category == category && it.brand.equals(brand, true) }.sortedByDescending(::rank)

    /** Проверените файлове с повече бутони излизат първи. */
    private fun rank(r: DbRemote) = (if (r.curated) 1000 else 0) + r.size.coerceAtMost(80)

    fun search(query: String, limit: Int = 60): List<DbRemote> {
        val words = query.lowercase().split(' ', '-', '_').filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        return remotes.asSequence().filter { r ->
            val h = "${r.brand} ${r.model} ${r.category.bg}".lowercase()
            words.all { it in h }
        }.sortedByDescending(::rank).take(limit).toList()
    }

    /**
     * Различните кодове за [test], подредени по това колко дистанционни ги ползват.
     * Точно това се изпробва при авто-търсенето.
     */
    fun candidates(category: Category, brand: String?, test: Key = Key.POWER): List<Candidate> {
        val groups = LinkedHashMap<Triple<Int, Long, Long>, MutableList<DbRemote>>()
        val want = when (test) { Key.POWER -> listOf(Key.POWER, Key.POWER_ON, Key.POWER_OFF); else -> listOf(test) }
        for (r in remotes) {
            if (r.category != category || (brand != null && !r.brand.equals(brand, true))) continue
            val found = arrayOfNulls<Triple<Int, Long, Long>>(want.size)
            each(r) { n, k, a, b -> val i = want.indexOf(keys[n]); if (i >= 0 && found[i] == null) found[i] = Triple(k, a, b) }
            // отделен бутон за включване се пробва само ако няма общ
            val use = found[0]?.let { listOf(it) } ?: found.filterNotNull()
            for (c in use) groups.getOrPut(c) { ArrayList() } += r
        }
        return groups.entries.map { (k, v) -> Candidate(code(k.first, k.second, k.third), v.sortedByDescending(::rank)) }
            .sortedByDescending { c -> c.remotes.sumOf { if (it.curated) 4L else 1L } }
    }

    /** Варианти за дистанционно без повторения: два са еднакви, ако съвпадат основните им бутони. */
    fun variants(remotes: List<DbRemote>): List<DbRemote> {
        val seen = HashSet<Set<Triple<Int, Long, Long>>>()
        return remotes.filter { r ->
            val sig = HashSet<Triple<Int, Long, Long>>()
            each(r) { n, k, a, b -> if (keys[n] in MAIN) sig += Triple(k, a, b) }
            seen.add(sig)
        }
    }

    /** Търси дистанционни, които съдържат всички заснети кодове. */
    fun identify(codes: List<IrCode>, limit: Int = 40): List<Match> {
        if (codes.isEmpty()) return emptyList()
        val rawIds = codes.map { c -> if (c is IrCode.Raw) rawAt.indices.filter { quick(it, c) && Protocols.same(raw(it), c) }.toHashSet() else null }
        val out = ArrayList<Match>()
        for (r in remotes) {
            var hits = 0; var label = ""
            for ((i, c) in codes.withIndex()) {
                var hit = -1
                each(r) { n, k, a, b ->
                    val same = when {
                        hit >= 0 -> false
                        c is IrCode.Parsed -> k != RAW && a == c.addr && b == c.cmd && Protocols.same(IrCode.Parsed(Proto.entries[k], a, b), c)
                        else -> k == RAW && a.toInt() in rawIds[i]!!
                    }
                    if (same) hit = n
                }
                if (hit < 0) break
                hits++; label = strings[hit]
            }
            if (hits == codes.size) out += Match(r, label)
        }
        return out.sortedByDescending { rank(it.remote) + if (it.remote.category == Category.OTHER) -500 else 0 }.take(limit)
    }

    /** Бърза проверка по дължина, преди да се разпакова целият сигнал. */
    private fun quick(i: Int, c: IrCode.Raw): Boolean {
        val r = Reader(data, rawAt[i]); r.skip()
        repeat(r.int() * 2) { r.skip() }
        return r.int() * 2 >= Protocols.firstFrame(c.t).size
    }

    companion object {
        private const val RAW = 255
        private val MAIN = setOf(Key.POWER, Key.VOL_UP, Key.VOL_DOWN, Key.MUTE, Key.CH_UP, Key.MENU, Key.UP, Key.OK, Key.N1, Key.SOURCE, Key.BACK, Key.HOME, Key.PLAY, Key.SPEED, Key.LIGHT, Key.TEMP_UP)
    }
}
