package bg.lach.core

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.random.Random

private fun res(n: String) = CoreTest::class.java.getResource("/$n")!!.readText().trim().lines()
private val assets = File(System.getProperty("assets"))
private val db by lazy { CodeDb(File(assets, "codes.bin").inputStream()) }
private val ac by lazy { AcDb(File(assets, "ac.bin").inputStream()) }
private fun ints(s: String) = s.split(',').map { it.toInt() }.toIntArray()

/** Как приемникът на dongle-а би записал сигнала: шум и стъпка от 16 µs. */
private fun noisy(s: IrSignal, r: Random, bias: Int = 40): IntArray =
    IntArray(s.timings.size) { i -> ((s.timings[i] + (if (i % 2 == 0) bias else -bias) + r.nextInt(-50, 51)) / 16).coerceAtLeast(1) * 16 }

private fun learnBytes(t: IntArray): ByteArray = t.flatMap { v ->
    var x = v; val out = ArrayList<Byte>()
    while (x >= 0xFF0) { out += 0xFF.toByte(); x -= 0xFF0 }
    out += (x / 16).toByte(); out
}.toByteArray()

/** Емулатор на фърмуера: приема пакетите, проверява ги и възстановява излъчения сигнал. */
private class FakeDongle(val huffman: Boolean, val learned: ByteArray? = null, val silentHellos: Int = 0) : UsbPipe {
    val sent = ArrayList<IrSignal>(); var acked = false; var learning = false; private var hellos = 0
    private val inbox = ArrayDeque<ByteArray>(); private var msg = ByteArray(0)
    private fun ByteArray.u(i: Int) = this[i].toInt() and 0xFF

    override fun read(timeoutMs: Int) = inbox.removeFirstOrNull()

    override fun write(data: ByteArray, timeoutMs: Int): Boolean {
        assertTrue(data.size <= 64)
        if (msg.isEmpty() && data.size == 4) when (data.u(0)) {
            0xFC -> { if (hellos++ >= silentHellos) inbox += ByteArray(4) { 0xFC.toByte() } + (if (huffman) byteArrayOf(2, 0xAA.toByte()) else byteArrayOf(0x70, 1)); return true }
            0xFA -> { acked = true; return true }
            0xFE -> { learning = true; learned?.let { l -> (byteArrayOf(-2, -2, -2, -2, (l.size shr 8).toByte(), l.size.toByte()) + l).toList().chunked(64).forEach { inbox += it.toByteArray() } }; return true }
            0xFD -> { learning = false; return true }
        }
        assertTrue("изпращане преди потвърждение", acked)
        msg += if (data.size == 63) { assertEquals(ElkCodec.checksum(data, 62), data.u(62)); data.copyOf(62) } else data
        val h = IntArray(9) { if (it < msg.size) msg.u(it) else 0 }
        val len = (ElkCodec.mangle(h[7]) shl 8) or ElkCodec.mangle(h[8])
        if (msg.size == 9 + len) {
            val f = (ElkCodec.mangle(h[5]) shl 16) or (ElkCodec.mangle(h[4]) shl 8) or ElkCodec.mangle(h[6])
            var body = msg.copyOfRange(9, msg.size)
            if (huffman) body = unhuffman(body)
            sent += IrSignal(f - 0x7FFFF, expand(body)); msg = ByteArray(0)
            inbox += ByteArray(4) { 0xFF.toByte() }
        }
        return true
    }

    private fun unhuffman(b: ByteArray): ByteArray {
        class N(val w: Int, val s: Int, val l: N?, val r: N?)
        val n = (b.u(0) shl 8) or b.u(1)
        val q = java.util.PriorityQueue<N>(11, compareBy { it.w })
        for (i in 0 until n) q.offer(N((b.u(3 + 3 * i) shl 8) or b.u(4 + 3 * i), b.u(2 + 3 * i), null, null))
        while (q.size > 1) { val l = q.poll()!!; val r = q.poll()!!; q.offer(N(l.w + r.w, -1, l, r)) }
        val root = q.poll()!!; val pad = b.u(2 + 3 * n); val from = 3 + 3 * n
        val out = ArrayList<Byte>(); var node = root
        for (bit in 0 until (b.size - from) * 8 - pad) {
            node = if ((b.u(from + bit / 8) shr (7 - bit % 8)) and 1 == 0) node.l!! else node.r!!
            if (node.l == null) { out += node.s.toByte(); node = root }
        }
        return out.toByteArray()
    }

    private fun expand(b: ByteArray): IntArray {
        var i = 0
        fun time(): Int {
            if (b.u(i) < 0x80) return b.u(i++) * 16
            var v = 0; var sh = 0
            while (true) { val x = b.u(i++); v = v or ((x and 0x7F) shl sh); sh += 7; if (x < 0x80) return v }
        }
        val long = time() to time(); val short = time() to time()
        repeat(3) { assertEquals(0xFF, b.u(i++)) }
        val out = ArrayList<Int>()
        while (i < b.size) { val p = when (b.u(i)) { 0 -> { i++; short }; 1 -> { i++; long }; else -> time() to time() }; out += p.first; out += p.second }
        return out.toIntArray()
    }
}

class CoreTest {
    private fun assertClose(want: IntArray, got: IntArray, tol: Int, what: String) {
        assertEquals("$what: дължина", want.size, got.size)
        for (i in want.indices) assertTrue("$what [$i]: ${want[i]} != ${got[i]}", abs(want[i] - got[i]) <= tol)
    }

    private val flipperNames = mapOf("NEC" to Proto.NEC, "NECext" to Proto.NECEXT, "NEC42" to Proto.NEC42, "NEC42ext" to Proto.NEC42EXT, "Samsung32" to Proto.SAMSUNG32, "RC5" to Proto.RC5, "RC5X" to Proto.RC5X,
        "RC6" to Proto.RC6, "SIRC" to Proto.SIRC12, "SIRC15" to Proto.SIRC15, "SIRC20" to Proto.SIRC20, "Kaseikyo" to Proto.KASEIKYO, "RCA" to Proto.RCA, "Pioneer" to Proto.PIONEER)

    @Test fun `протоколите съвпадат с еталона на Flipper`() {
        val r = Random(5); var n = 0
        for (line in res("flipper_vectors.txt")) {
            val (name, a, c, _, t) = line.split(' ')
            val p = flipperNames.getValue(name); val addr = a.toLong(); val cmd = c.toLong(); val want = ints(t)
            val ok = listOf(false, true).any { tg ->
                val got = Protocols.encode(p, addr, cmd, tg).repeat(p.minRepeats).timings
                val m = minOf(want.size, got.size - 1)
                got.size - 1 <= want.size + 1 && (0 until m).all { abs(want[it] - got[it]) <= maxOf(8, if (want[it] > 8000) 3000 else 0) }
            }
            assertTrue("$name $a $c\n$t\n${Protocols.encode(p, addr, cmd).timings.joinToString(",")}", ok)
            for (tg in listOf(false, true)) for (bias in listOf(0, 60, -60)) {
                val code = Protocols.canon(p, addr, cmd)
                val heard = Learned.toCode(noisy(code.press(tg), r, bias))
                assertTrue("$name $a/$c bias $bias -> $heard", heard != null && Protocols.same(heard, code) || p == Proto.PIONEER && heard is IrCode.Parsed || p == Proto.NEC42EXT && heard is IrCode.Parsed)
            }
            n++
        }
        assertEquals(168, n)
    }

    @Test fun `USB пакетите съвпадат байт по байт с независима реализация`() {
        val lines = res("elk_vectors.txt")
        for (l in lines) {
            val (h, f, t, hex) = l.split('|')
            val got = ElkCodec.packets(IrSignal(f.toInt(), ints(t)), h == "1").joinToString(",") { p -> p.joinToString("") { "%02x".format(it) } }
            assertEquals(hex, got)
        }
        println("USB вектори: ${lines.size}")
    }

    @Test fun `емулаторът получава същия сигнал`() {
        for (h in listOf(true, false)) {
            val d = FakeDongle(h, silentHellos = 2); var clock = 0L
            val e = ElkDriver(d, { clock += it }, { clock += 10; clock }); e.connect()
            assertEquals(h, e.huffman)
            val codes = db.remotes.shuffled(Random(3)).take(400).map { db.buttons(it).first().code }
            for (c in codes) {
                d.sent.clear(); val s = c.press(); e.send(s)
                val got = d.sent.flatMap { it.timings.toList() }.toIntArray()
                assertEquals(s.freq, d.sent[0].freq)
                assertEquals(s.timings.size, got.size)
                for (i in got.indices) {
                    // 0xFF се заменя с 0xFE, затова при дълги времена е допустима малка разлика
                    val tol = if (s.timings[i] > 2032) 128 else if (s.timings[i] < 32) 32 else 8
                    assertTrue("${s.timings[i]} -> ${got[i]}", abs(got[i] - s.timings[i]) <= tol)
                }
            }
        }
    }

    /** Philips RC5 „extended“: команда 77 = втори стартов бит 0 и команда 13. Старите бази я пишат като RC5/77. */
    @Test fun `RC5 с команда над 63 не губи седмия бит`() {
        assertEquals(IrCode.Parsed(Proto.RC5X, 0x1F, 0x0D), Protocols.canon(Proto.RC5, 0x1F, 0x4D))
        assertEquals(IrCode.Parsed(Proto.RC5, 0x1F, 0x0D), Protocols.canon(Proto.RC5, 0x1F, 0x0D))
        val t = Protocols.canon(Proto.RC5, 0, 0x40).press(false).timings
        // старт 1, после обърнат бит 0: импулсът се слива в 2 × 889 µs
        assertTrue("${t.take(4)}", abs(t[0] - 1778) < 20)
        assertArrayEquals(Protocols.encode(Proto.RC5X, 0, 0).timings, Protocols.encode(Proto.RC5, 0, 0x40).timings)
        val file = "Filetype: IR signals file\nVersion: 1\n#\nname: Info\ntype: parsed\nprotocol: RC5\naddress: 1F 00 00 00\ncommand: 4D 00 00 00\n"
        assertEquals(IrCode.Parsed(Proto.RC5X, 0x1F, 0x0D), IrFile.parse(file).single().code)
        for (r in db.remotes) for (b in db.buttons(r)) (b.code as? IrCode.Parsed)?.let { assertEquals("${r.brand} ${r.model} ${b.name}", Protocols.canon(it.proto, it.addr, it.cmd), it) }
    }

    @Test fun `цифрите на Samsung са пълни`() {
        val nine = listOf(Key.N1, Key.N2, Key.N3, Key.N4, Key.N5, Key.N6, Key.N7, Key.N8, Key.N9)
        var n = 0
        for (r in db.remotes(Category.TV, "Samsung")) {
            val keys = db.buttons(r).associate { it.key to it.code }
            // това са обичайните кодове на Samsung: 1 = 7/4, 0 = 7/17
            if (nine.all { it in keys } && keys[Key.N1] == IrCode.Parsed(Proto.SAMSUNG32, 7, 4)) { assertEquals(r.model, IrCode.Parsed(Proto.SAMSUNG32, 7, 17), keys[Key.N0]); n++ }
        }
        println("Проверени Samsung: $n"); assertTrue(n >= 30)
    }

    @Test fun `RC6 и Sony не се бъркат`() {
        val r = Random(2)
        repeat(300) {
            val a = r.nextLong(0, 256); val c = r.nextLong(0, 256)
            val rc6 = IrCode.Parsed(Proto.RC6, a, c); assertEquals(rc6, Learned.toCode(noisy(rc6.press(it % 2 == 0), r, r.nextInt(-90, 91))))
            val sony = IrCode.Parsed(Proto.SIRC12, a and 0x1F, c and 0x7F); assertEquals(sony, Learned.toCode(noisy(sony.press().repeat(3), r, r.nextInt(-90, 91))))
        }
    }

    @Test fun `ученето връща същия код`() {
        val r = Random(9)
        for (c in listOf(IrCode.Parsed(Proto.SAMSUNG32, 7, 2), IrCode.Parsed(Proto.NECEXT, 0x7F00, 0x15EA), IrCode.Parsed(Proto.RC6, 0, 12), IrCode.Parsed(Proto.SIRC12, 1, 21))) {
            val d = FakeDongle(true, learnBytes(noisy(c.press().repeat(2), r))); var clock = 0L
            val e = ElkDriver(d, { clock += it }, { clock += 10; clock }); e.connect()
            assertEquals(c, Learned.toCode(e.learn(5000) { false }!!))
            assertFalse(d.learning)
        }
        val d = FakeDongle(true); var clock = 0L
        val e = ElkDriver(d, { clock += it }, { clock += 10; clock }); e.connect()
        assertNull(e.learn(3000) { false }); assertFalse("режим учене трябва да е спрян", d.learning)
    }

    @Test fun `базата се зарежда и познатите марки са вътре`() {
        val t0 = System.nanoTime(); val n = db.remotes.size
        println("База: $n дистанционни за ${(System.nanoTime() - t0) / 1_000_000} ms")
        assertTrue(n > 7000)
        for (b in listOf("Samsung", "LG", "Sony", "Philips", "Panasonic", "Toshiba", "Grundig", "Hisense", "TCL", "Sharp", "NEO", "Crown", "Finlux", "Xiaomi", "Telefunken"))
            println("$b: дистанционни ${db.remotes(Category.TV, b).size}, различни кодове за вкл. ${db.candidates(Category.TV, b).size}")
        val sam = db.candidates(Category.TV, "Samsung")
        assertEquals(IrCode.Parsed(Proto.SAMSUNG32, 7, 2), sam.first().code)
        assertTrue(db.candidates(Category.TV, "LG").take(2).any { it.code == IrCode.Parsed(Proto.NEC, 4, 8) })
        println("ТВ без марка: ${db.candidates(Category.TV, null).size} кода; първи: ${db.candidates(Category.TV, null).take(6).map { it.remotes[0].brand + " " + it.code.describe() + " x" + it.remotes.size }}")
        for (r in db.remotes) assertEquals(r.size, db.buttons(r).size)
    }

    @Test fun `покритие на българските надписи`() {
        val all = db.remotes.filter { it.category != Category.OTHER }.flatMap { db.buttons(it) }
        val known = all.count { it.key != null }
        println("Преведени бутони: ${known * 100 / all.size}% от ${all.size}")
        println(mostCommon(all.filter { it.key == null }.map { it.name.lowercase() }))
        assertTrue(known * 100 / all.size > 60)
    }

    @Test fun `разпознаване по заснет бутон`() {
        val r = Random(1); var ok = 0
        val sample = db.remotes.filter { it.category == Category.TV && it.curated && db.has(it, Key.POWER) }.shuffled(r).take(80)
        val t0 = System.nanoTime()
        for (rem in sample) {
            val b = db.buttons(rem).first { it.key == Key.POWER }
            val code = Learned.toCode(noisy(b.code.press(), r)) ?: continue
            val m = db.identify(listOf(code), 400)
            if (m.any { it.remote == rem }) ok++ else println("пропуснато: ${rem.brand} ${rem.model} ${b.code.describe()} -> ${code.describe()}")
        }
        println("Разпознати $ok от ${sample.size}, средно ${(System.nanoTime() - t0) / 1_000_000 / sample.size} ms")
        assertTrue(ok >= sample.size * 9 / 10)
    }

    @Test fun `климатичните таблици пазят оригиналния сигнал`() {
        val lines = java.util.zip.GZIPInputStream(CoreTest::class.java.getResourceAsStream("/ac_vectors.txt.gz")!!).bufferedReader().readLines()
        var n = 0; var skipped = 0
        fun close(want: IntArray, got: IntArray) = abs(got.size - want.size) <= 1 && (0 until want.size - 1).all { abs(want[it] - got[it]) <= want[it] * 0.12 + 40 }
        for ((id, group) in lines.map { it.split('|') }.groupBy { it[0] }) {
            // напълно еднаквите таблици са слети в една с всичките ѝ марки; сигналът пак се сравнява с еталона
            val t = ac.table(id) ?: ac.table(id.replace("gLG2.", "gLG.").replace("gTEKNOPOINT.0", "gTCL112AC.2")) ?: error("няма $id")
            t.keep(); var here = 0
            for (p in group) {
                if (p[1] == "X") { assertTrue("$id изкл.", close(ints(p[4]), t.extra("off")!!.timings)); continue }
                val mode = AcMode.entries.first { it.name.equals(p[2], true) }; val temp = p[3].toInt(); val want = ints(p[7])
                if (mode !in t.modes || temp !in t.minTemp..t.maxTemp) { skipped++; continue }
                val swing = if (t.swings == listOf("")) "" else p[5]
                // при 6 скорости имената съвпадат; при по-малко еднаквите са махнати, затова сигналът трябва да е под някоя от останалите
                val fans = if (p[4] == "auto" || t.fans.size == 6) listOf(p[4]) else t.fans
                val ok = fans.any { f -> val s = AcState(true, mode, temp, f, swing); t.fit(s) == s && close(want, t.state(s)!!.timings) }
                assertTrue("$id $mode $temp ${p[4]} ${p[5]}; скорости ${t.fans}", ok); here++; n++
            }
            t.release(); assertTrue("$id: нито едно проверено състояние", here > 0)
        }
        println("Проверени климатични сигнали: $n от ${lines.map { it.substringBefore('|') }.distinct().size} таблици, извън обхвата: $skipped"); assertTrue(n > 1000)
        for ((brand, shared) in listOf("AUX" to "Aokesi", "Teknopoint" to "TCL")) assertTrue("$brand дели таблица с $shared", ac.candidates(brand).any { shared in it.brands })
        for (t in ac.tables) for (m in t.modes) { assertNotNull(t.state(AcState(true, m, 24))); assertNotNull(t.extra("off")) }
    }

    @Test fun `климатик се познава по едно натискане`() {
        val r = Random(4); var ok = 0; var total = 0; val t0 = System.nanoTime()
        for (t in ac.tables.shuffled(r).take(60)) {
            val s = t.fit(AcState(true, AcMode.COOL, 23, t.fans.random(r), t.swings[0])); val sig = t.state(s)!!
            val code = Learned.toCode(noisy(sig, r, 30)) ?: continue
            total++
            val m = ac.identify(code)
            // няколко таблици може да имат напълно еднакъв сигнал - важно е сигналът да съвпада
            if (m.any { it.table === t } || m.firstOrNull()?.let { it.exact && it.state.temp == s.temp } == true) ok++ else println("пропуснат ${t.id} ${t.title} $s ${sig.timings.size} -> ${m.take(2).map { it.table.id + it.state }}")
        }
        println("Климатици: $ok от $total, средно ${(System.nanoTime() - t0) / 1_000_000 / total} ms"); assertTrue(ok >= total * 9 / 10)
    }

    @Test fun `дълъг сигнал се дели само на пауза`() {
        val s = IrSignal(38000, intArrayOf(500, 500, 500, 90_000)).repeat(25)
        val parts = ElkDriver.split(s)
        assertTrue(parts.size > 1); assertTrue(parts.all { it.durationUs <= 950_000 })
        assertArrayEquals(s.timings, parts.flatMap { it.timings.toList() }.toIntArray())
    }

    @Test fun `запазване, зареждане и ir файлове`() {
        val rem = db.remotes(Category.TV, "Samsung").first(); val d = rem.toDevice(db.buttons(rem), "Хол", "Хол")
        val lib = Library().put(d).put(Scene(name = "Филм", steps = listOf(SceneStep(d.id, d.buttons[0].id))))
        assertEquals(lib, Library.parse(Library.encode(lib)))
        assertTrue(lib.removeDevice(d.id).scenes[0].steps.isEmpty())
        val back = IrFile.parse(IrFile.write(d))
        assertEquals(d.buttons.map { it.code }, back.map { it.code })
    }
}

/** Извън теста с кирилско име, защото сравнението става отделен .class файл, а не всяка система приема кирилица в имената. */
private fun mostCommon(names: List<String>): String = names.groupBy { it }.mapValues { it.value.size }.entries.sortedByDescending { it.value }.take(150).joinToString { "${it.key}:${it.value}" }
