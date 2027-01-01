package bg.lach.core

import kotlinx.serialization.Serializable
import kotlin.math.abs

/** Редът трябва да съвпада с PROTOS в tools/build_db.py. */
@Serializable
enum class Proto(val title: String, val freq: Int, val minRepeats: Int = 1) {
    NEC("NEC", 38_000), NECEXT("NEC ext", 38_000), NEC42("NEC42", 38_000), NEC42EXT("NEC42 ext", 38_000),
    SAMSUNG32("Samsung", 38_000), RC5("RC5", 36_000), RC5X("RC5X", 36_000), RC6("RC6", 36_000),
    SIRC12("Sony 12", 40_000, 3), SIRC15("Sony 15", 40_000, 3), SIRC20("Sony 20", 40_000, 3),
    KASEIKYO("Kaseikyo", 37_000), RCA("RCA", 38_000), PIONEER("Pioneer", 40_000, 2),
}

object Protocols {
    // ------------------------------------------------------------ кодиране

    fun encode(proto: Proto, addr: Long, cmd: Long, toggle: Boolean = false): IrSignal {
        val a = addr; val c = cmd
        return when (proto) {
            Proto.NEC -> nec(byteBits(a, a.inv(), c, c.inv()), 32)
            Proto.NECEXT -> nec((a and 0xFFFF) or ((c and 0xFFFF) shl 16), 32)
            Proto.NEC42 -> {
                val a13 = a and 0x1FFF
                nec(a13 or ((a13.inv() and 0x1FFF) shl 13) or ((c and 0xFF) shl 26) or ((c.inv() and 0xFF) shl 34), 42)
            }
            Proto.NEC42EXT -> nec((a and 0x3FFFFFF) or ((c and 0xFFFF) shl 26), 42)
            Proto.SAMSUNG32 -> distance(proto, 4500, 4500, 550, 550, 1650, byteBits(a, a, c, c.inv()), 32, 108_000)
            Proto.PIONEER -> distance(proto, 8500, 4225, 500, 500, 1500, byteBits(a, a.inv(), c, c.inv()), 32, 0, 26_500)
            Proto.RCA -> {
                val v = (a and 0xF) or ((c and 0xFF) shl 4) or ((a.inv() and 0xF) shl 12) or ((c.inv() and 0xFF) shl 16)
                distance(proto, 4000, 4000, 500, 1000, 2000, v, 24, 64_000)
            }
            Proto.KASEIKYO -> distance(proto, 3456, 1728, 432, 432, 1296, kaseikyoBits(a, c), 48, 130_000)
            Proto.SIRC12 -> sirc(proto, (c and 0x7F) or ((a and 0x1F) shl 7), 12)
            Proto.SIRC15 -> sirc(proto, (c and 0x7F) or ((a and 0xFF) shl 7), 15)
            Proto.SIRC20 -> sirc(proto, (c and 0x7F) or ((a and 0x1FFF) shl 7), 20)
            Proto.RC5, Proto.RC5X -> rc5(proto, a, c, toggle)
            Proto.RC6 -> rc6(a, c, toggle)
        }
    }

    /**
     * Един и същ сигнал винаги става един и същ запис: излишните битове отпадат.
     * В старите бази командите на RC5 са 7-битови: седмият бит се предава обърнат на мястото на втория стартов бит, а това е RC5X.
     * Същото прави canon в tools/build_db.py.
     */
    fun canon(proto: Proto, addr: Long, cmd: Long): IrCode.Parsed {
        val p = if (proto == Proto.RC5 && cmd and 0x40 != 0L) Proto.RC5X else proto
        val (a, c) = when (p) {
            Proto.NEC, Proto.SAMSUNG32, Proto.RC6, Proto.PIONEER -> 0xFFL to 0xFFL
            Proto.NECEXT -> 0xFFFFL to 0xFFFFL
            Proto.NEC42 -> 0x1FFFL to 0xFFL
            Proto.NEC42EXT -> 0x3FFFFFFL to 0xFFFFL
            Proto.RC5, Proto.RC5X -> 0x1FL to 0x3FL
            Proto.SIRC12 -> 0x1FL to 0x7FL
            Proto.SIRC15 -> 0xFFL to 0x7FL
            Proto.SIRC20 -> 0x1FFFL to 0x7FL
            Proto.KASEIKYO -> 0x3FFFFFFL to 0x3FFL
            Proto.RCA -> 0xFL to 0xFFL
        }
        return IrCode.Parsed(p, addr and a, cmd and c)
    }

    private fun byteBits(vararg b: Long): Long = b.foldIndexed(0L) { i, acc, v -> acc or ((v and 0xFF) shl (8 * i)) }

    private fun kaseikyoBits(a: Long, c: Long): Long {
        val v0 = (a shr 8) and 0xFF; val v1 = (a shr 16) and 0xFF
        val x = v0 xor v1
        val parity = (x and 0xF) xor (x shr 4)
        val b2 = parity or (((a shr 4) and 0xF) shl 4)
        val b3 = (a and 0xF) or ((c and 0xF) shl 4)
        val b4 = (((a shr 24) and 3) shl 6) or ((c shr 4) and 0x3F)
        return byteBits(v0, v1, b2, b3, b4, b2 xor b3 xor b4)
    }

    private fun nec(bits: Long, n: Int) = distance(Proto.NEC, 9000, 4500, 560, 560, 1690, bits, n, 110_000)

    private fun distance(p: Proto, hm: Int, hs: Int, m: Int, zero: Int, one: Int, bits: Long, n: Int, period: Int, gap: Int = 0): IrSignal {
        val t = IntArray(2 + 2 * n + 2)
        t[0] = hm; t[1] = hs
        for (i in 0 until n) { t[2 + 2 * i] = m; t[3 + 2 * i] = if ((bits shr i) and 1L == 1L) one else zero }
        t[2 + 2 * n] = m
        t[3 + 2 * n] = if (gap > 0) gap else (period - t.sum()).coerceAtLeast(20_000)
        return IrSignal(p.freq, t)
    }

    private fun sirc(p: Proto, bits: Long, n: Int): IrSignal {
        val t = IntArray(2 + 2 * n)
        t[0] = 2400; t[1] = 600
        for (i in 0 until n) { t[2 + 2 * i] = if ((bits shr i) and 1L == 1L) 1200 else 600; t[3 + 2 * i] = 600 }
        t[t.size - 1] = 0
        t[t.size - 1] = 45_000 - t.sum()
        return IrSignal(p.freq, t)
    }

    /** Слива половин-битове (true = импулс) в редуващи се импулси и паузи. */
    private fun runs(half: List<Boolean>, unit: Int, prefix: List<Int> = emptyList(), period: Int): IntArray {
        val out = prefix.toMutableList()
        var i = half.indexOf(true)
        if (prefix.isNotEmpty()) i = 0
        while (i < half.size) {
            var j = i
            while (j < half.size && half[j] == half[i]) j++
            out += (j - i) * unit; i = j
        }
        val gap = (period - out.sum()).coerceAtLeast(20_000)
        if (out.size % 2 == 0) out[out.size - 1] = gap else out += gap
        return out.toIntArray()
    }

    private fun rc5(p: Proto, a: Long, c: Long, toggle: Boolean): IrSignal {
        val bits = ArrayList<Boolean>(14)
        // уреди, запазени от версия 1.0, може да имат RC5 с команда над 63 - виж canon
        bits += true; bits += p == Proto.RC5 && c and 0x40 == 0L; bits += toggle
        for (i in 4 downTo 0) bits += (a shr i) and 1L == 1L
        for (i in 5 downTo 0) bits += (c shr i) and 1L == 1L
        return IrSignal(p.freq, runs(bits.flatMap { listOf(!it, it) }, 888, period = 114_000))
    }

    private fun rc6(a: Long, c: Long, toggle: Boolean): IrSignal {
        val h = ArrayList<Boolean>()
        fun bit(b: Boolean, w: Int = 1) { repeat(w) { h += b }; repeat(w) { h += !b } }
        bit(true); repeat(3) { bit(false) }; bit(toggle, 2)
        for (i in 7 downTo 0) bit((a shr i) and 1L == 1L)
        for (i in 7 downTo 0) bit((c shr i) and 1L == 1L)
        return IrSignal(Proto.RC6.freq, runs(h, 444, listOf(2666, 889), 108_000))
    }

    // ------------------------------------------------------------ разпознаване

    private fun near(v: Int, ref: Int, tol: Double = 0.25) = abs(v - ref) <= ref * tol

    /** Опитва да разчете сигнала като известен протокол. Гледа само първия кадър. */
    fun decode(s: IrSignal): IrCode.Parsed? {
        val t = s.timings
        if (t.size < 12) return null
        val hm = t[0]; val hs = t[1]
        val found = when {
            near(hm, 9000) && near(hs, 4500) -> bits(t, 42, 560, 560, 1690)?.let(::nec42) ?: bits(t, 32, 560, 560, 1690)?.let(::nec32)
            near(hm, 4500) && near(hs, 4500) -> bits(t, 32, 550, 550, 1650)?.let(::samsung) ?: bits(t, 24, 500, 1000, 2000)?.let(::rca)
            near(hm, 3456) && near(hs, 1728) -> bits(t, 48, 432, 432, 1296)?.let(::kaseikyo)
            // Началата на RC6 (2666/889) и Sony (2400/600) си приличат при шум. RC6 е по-строг, затова е пръв.
            near(hm, 2533) && hs in 350..1150 -> rc6(t) ?: sony(t)
            near(hm, 889, 0.35) || near(hm, 1778) -> rc5(t)
            else -> null
        }
        return found
    }

    private fun bits(t: IntArray, n: Int, mark: Int, zero: Int, one: Int): Long? {
        if (t.size < 2 + 2 * n + 1) return null
        var v = 0L
        val mid = (zero + one) / 2
        for (i in 0 until n) {
            val m = t[2 + 2 * i]; val sp = t[3 + 2 * i]
            if (abs(m - mark) > mark * 0.45 + 60 || sp < zero * 0.4 || sp > one * 1.35) return null
            if (sp > mid) v = v or (1L shl i)
        }
        // след последния бит следва крайният импулс и дълга пауза
        val gap = t.getOrElse(3 + 2 * n) { 99_999 }
        return if (t[2 + 2 * n] < mark * 2 && gap > one * 1.8) v else null
    }

    private fun Long.b(i: Int) = (this shr (8 * i)) and 0xFF

    private fun nec32(v: Long): IrCode.Parsed =
        if (v.b(0) xor v.b(1) == 0xFFL && v.b(2) xor v.b(3) == 0xFFL) IrCode.Parsed(Proto.NEC, v.b(0), v.b(2))
        else IrCode.Parsed(Proto.NECEXT, v and 0xFFFF, (v shr 16) and 0xFFFF)

    private fun nec42(v: Long): IrCode.Parsed {
        val a = v and 0x1FFF; val na = (v shr 13) and 0x1FFF; val c = (v shr 26) and 0xFF; val nc = (v shr 34) and 0xFF
        return if (a xor na == 0x1FFFL && c xor nc == 0xFFL) IrCode.Parsed(Proto.NEC42, a, c)
        else IrCode.Parsed(Proto.NEC42EXT, v and 0x3FFFFFF, (v shr 26) and 0xFFFF)
    }

    private fun samsung(v: Long) =
        if (v.b(0) == v.b(1) && v.b(2) xor v.b(3) == 0xFFL) IrCode.Parsed(Proto.SAMSUNG32, v.b(0), v.b(2)) else null

    private fun rca(v: Long): IrCode.Parsed? {
        val a = v and 0xF; val c = (v shr 4) and 0xFF
        return if ((v shr 12) and 0xF == a.inv() and 0xF && (v shr 16) and 0xFF == c.inv() and 0xFF) IrCode.Parsed(Proto.RCA, a, c) else null
    }

    private fun kaseikyo(v: Long): IrCode.Parsed? {
        val x = v.b(0) xor v.b(1)
        if ((x and 0xF) xor (x shr 4) != v.b(2) and 0xF || v.b(5) != v.b(2) xor v.b(3) xor v.b(4)) return null
        val a = ((v.b(4) shr 6) shl 24) or (v.b(1) shl 16) or (v.b(0) shl 8) or (v.b(2) and 0xF0) or (v.b(3) and 0xF)
        return IrCode.Parsed(Proto.KASEIKYO, a, ((v.b(4) and 0x3F) shl 4) or (v.b(3) shr 4))
    }

    private fun sony(t: IntArray): IrCode.Parsed? {
        var v = 0L; var n = 0; var i = 2
        while (i < t.size && n <= 20) {
            if (!near(t[i], 600, 0.45) && !near(t[i], 1200, 0.3)) return null
            if (t[i] > 900) v = v or (1L shl n)
            n++
            val sp = t.getOrElse(i + 1) { 99_999 }
            if (sp > 2000) break
            if (!near(sp, 600, 0.5)) return null
            i += 2
        }
        val p = when (n) { 12 -> Proto.SIRC12; 15 -> Proto.SIRC15; 20 -> Proto.SIRC20; else -> return null }
        return IrCode.Parsed(p, v shr 7, v and 0x7F)
    }

    /** Разгъва времената в половин-битове; спира на първата дълга пауза. */
    private fun halves(t: IntArray, from: Int, unit: Int, max: Int): List<Boolean>? {
        val out = ArrayList<Boolean>()
        for (i in from until t.size) {
            val mark = i % 2 == 0
            if (!mark && t[i] > unit * 6) break
            val n = (t[i] + unit / 2) / unit
            if (n !in 1..4 || abs(t[i] - n * unit) > unit * 0.45) return null
            repeat(n) { out += mark }
            if (out.size >= max) break
        }
        return out
    }

    private fun rc5(t: IntArray): IrCode.Parsed? {
        val h = listOf(false) + (halves(t, 0, 889, 40) ?: return null)
        val full = if (h.size == 27) h + false else h
        if (full.size != 28) return null
        val b = (0 until 14).map { i -> if (full[2 * i] == full[2 * i + 1]) return null else full[2 * i + 1] }
        fun num(r: IntRange) = r.fold(0L) { acc, i -> (acc shl 1) or (if (b[i]) 1 else 0) }
        return IrCode.Parsed(if (b[1]) Proto.RC5 else Proto.RC5X, num(3..7), num(8..13))
    }

    private fun rc6(t: IntArray): IrCode.Parsed? {
        var h = halves(t, 2, 444, 44) ?: return null
        if (h.size == 43) h = h + false
        if (h.size != 44 || !h[0] || h[1]) return null
        if ((1..3).any { h[2 * it] || !h[2 * it + 1] }) return null
        if (h[8] != h[9] || h[10] != h[11] || h[8] == h[10]) return null
        var v = 0L
        for (i in 0 until 16) { val a = h[12 + 2 * i]; if (a == h[13 + 2 * i]) return null; v = (v shl 1) or (if (a) 1 else 0) }
        return IrCode.Parsed(Proto.RC6, v shr 8, v and 0xFF)
    }

    // ------------------------------------------------------------ сравняване

    /** NEC и Pioneer носят едни и същи битове; dongle-ът не мери честотата, затова се приемат за еднакви. */
    fun same(a: IrCode, b: IrCode): Boolean {
        if (a is IrCode.Parsed && b is IrCode.Parsed) {
            if (a.addr != b.addr || a.cmd != b.cmd) return false
            return a.proto == b.proto || (a.proto == Proto.NEC && b.proto == Proto.PIONEER) || (a.proto == Proto.PIONEER && b.proto == Proto.NEC)
        }
        if (a is IrCode.Raw && b is IrCode.Raw) return similar(firstFrame(a.t), firstFrame(b.t))
        return false
    }

    fun firstFrame(t: List<Int>): List<Int> {
        for (i in 1 until t.size step 2) if (i >= 11 && t[i] > 8_000) return t.subList(0, i)
        return if (t.size % 2 == 0) t.subList(0, t.size - 1) else t
    }

    private fun similar(a: List<Int>, b: List<Int>): Boolean {
        if (a.size != b.size || a.size < 11) return false
        for (i in a.indices) if (abs(a[i] - b[i]) > maxOf(a[i], b[i]) * 0.25 + 110) return false
        return true
    }
}
