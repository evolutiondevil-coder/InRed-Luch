package bg.lach.core

import kotlin.math.abs

/** Обработва записан от dongle-а сигнал. */
object Learned {
    const val DEFAULT_FREQ = 38_000

    /** Времена от режим „учене“: байт × 16 µs, а 0xFF добавя 4080 µs към следващата стойност. */
    fun timings(data: ByteArray): IntArray {
        val out = ArrayList<Int>(data.size)
        var carry = 0
        for (b in data) {
            val v = b.toInt() and 0xFF
            if (v == 0xFF) carry += 0xFF0 else { out += v * 16 + carry; carry = 0 }
        }
        return out.toIntArray()
    }

    /** Превръща записа в код: познат протокол, ако може, иначе изчистен суров сигнал. Връща null при шум. */
    fun toCode(raw: IntArray, freq: Int = DEFAULT_FREQ): IrCode? {
        val t = tidy(raw) ?: return null
        val s = IrSignal(freq, t)
        Protocols.decode(s)?.let { return it }
        return IrCode.Raw(freq, s.timings.toList())
    }

    /** Маха начална тишина, слива трептенията на приемника и маха повторенията на същия кадър. */
    fun tidy(raw: IntArray): IntArray? {
        var t = raw.toList()
        if (t.isNotEmpty() && t[0] == 0) t = t.drop(2)
        val merged = ArrayList<Int>()
        for (v in t) {
            // импулс под 60 µs не може да дойде от дистанционно
            if (merged.size >= 2 && merged.last() < 60) { merged.removeAt(merged.size - 1); merged[merged.size - 1] += v } else merged += v
        }
        if (merged.size % 2 == 1) merged += IrSignal.DEFAULT_GAP
        if (merged.size < 12) return null
        if (merged.last() > 60_000 || merged.last() < 8_000) merged[merged.size - 1] = IrSignal.DEFAULT_GAP
        val frames = split(merged)
        val same = frames.size > 1 && frames.drop(1).all { alike(frames[0], it) || it.size <= 4 }
        val clean = level(if (same) frames[0] else merged)
        return clean.toIntArray()
    }

    private fun split(t: List<Int>): List<List<Int>> {
        val out = ArrayList<List<Int>>(); var from = 0
        for (i in 1 until t.size step 2) if (t[i] > 8_000) { out += t.subList(from, i + 1); from = i + 1 }
        if (from < t.size) out += t.subList(from, t.size)
        return out
    }

    private fun alike(a: List<Int>, b: List<Int>): Boolean {
        if (a.size != b.size) return false
        for (i in 0 until a.size - 1) if (abs(a[i] - b[i]) > maxOf(a[i], b[i]) * 0.3 + 120) return false
        return true
    }

    /** Изравнява близките времена: сигналът става по-чист и се компресира по-добре. */
    private fun level(t: List<Int>): List<Int> {
        fun centers(v: List<Int>): Map<Int, Int> {
            val out = HashMap<Int, Int>(); var group = ArrayList<Int>()
            fun close() { if (group.isNotEmpty()) { val c = group.sum() / group.size; group.forEach { out[it] = c } }; group = ArrayList() }
            for (x in v.sorted()) {
                if (group.isNotEmpty() && (x > group.average() * 1.18 + 30 || x > group.first() * 1.32 + 50)) close()
                group += x
            }
            close(); return out
        }
        val m = centers(t.filterIndexed { i, _ -> i % 2 == 0 }); val s = centers(t.filterIndexed { i, _ -> i % 2 == 1 })
        return t.mapIndexed { i, v -> (if (i % 2 == 0) m else s).getValue(v) }
    }
}
