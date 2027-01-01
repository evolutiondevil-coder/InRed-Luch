package bg.lach.core

import java.io.ByteArrayOutputStream
import java.util.PriorityQueue

/** Формат на съобщенията към ELKsmart / Ocrustar USB предавателите (производител 0x045C). */
object ElkCodec {
    const val VENDOR = 0x045C
    val HELLO = filled(0xFC); val ACK = filled(0xFA); val LEARN = filled(0xFE); val STOP = filled(0xFD); private val SEND = filled(0xFF)
    private const val CHUNK = 62

    private fun filled(b: Int) = ByteArray(4) { b.toByte() }

    /** Обръща реда на битовете и ги инвертира. */
    fun mangle(v: Int): Int = (Integer.reverse(v and 0xFF) ushr 24).inv() and 0xFF

    fun checksum(b: ByteArray, len: Int = b.size): Int {
        var sum = 0
        for (i in 0 until len) sum += b[i].toInt() and 0xFF
        return mangle((sum and 0xF0) or ((sum shr 8) and 0x0F))
    }

    /** До 2032 µs: един байт в стъпки по 16 µs. Над това: групи по 7 бита в чисти микросекунди. */
    private fun ByteArrayOutputStream.time(us: Int) {
        if (us <= 2032) { write(((us + 8) / 16).coerceAtLeast(2)); return }
        var v = us
        while (true) {
            var b = v and 0x7F
            v = v ushr 7
            if (v != 0) b = b or 0x80
            write(if (b == 0xFF) 0xFE else b)     // 0xFF е разделител
            if (v == 0) return
        }
    }

    /** Двете най-чести двойки импулс/пауза се обявяват в началото и после се пишат с по един байт. */
    fun compress(t: IntArray): ByteArray {
        val pairs = (t.indices step 2).map { t[it] to t[it + 1] }
        val top = pairs.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
        val a = top[0]; val b = top.getOrElse(1) { a }
        val out = ByteArrayOutputStream()
        for (p in listOf(b, a)) { out.time(p.first); out.time(p.second) }
        repeat(3) { out.write(0xFF) }
        for (p in pairs) when (p) {
            a -> out.write(0)
            b -> out.write(1)
            else -> { out.time(p.first); out.time(p.second) }
        }
        return out.toByteArray()
    }

    private class Node(val weight: Int, val symbol: Int = -1, val left: Node? = null, val right: Node? = null)

    /** Хъфман за по-новите модели (отговарят с 02 AA). При равни тегла редът трябва да е като в java.util.PriorityQueue. */
    fun huffman(data: ByteArray): ByteArray {
        val freq = IntArray(256)
        for (b in data) freq[b.toInt() and 0xFF]++
        val queue = PriorityQueue<Node>(11, compareBy { it.weight })
        for (s in 0..255) if (freq[s] > 0) queue.offer(Node(freq[s], s))
        val out = ByteArrayOutputStream()
        out.write(queue.size shr 8); out.write(queue.size)
        for (s in 0..255) if (freq[s] > 0) { out.write(s); out.write(freq[s] shr 8); out.write(freq[s]) }
        while (queue.size > 1) { val l = queue.poll()!!; val r = queue.poll()!!; queue.offer(Node(l.weight + r.weight, left = l, right = r)) }
        val codes = arrayOfNulls<String>(256)
        fun walk(n: Node, path: String) {
            if (n.left == null) codes[n.symbol] = path.ifEmpty { "0" } else { walk(n.left, path + "0"); walk(n.right!!, path + "1") }
        }
        walk(queue.poll()!!, "")
        val bits = StringBuilder()
        for (b in data) bits.append(codes[b.toInt() and 0xFF])
        val pad = (8 - bits.length % 8) % 8
        repeat(pad) { bits.append('0') }
        out.write(pad)
        for (i in bits.indices step 8) out.write(bits.substring(i, i + 8).toInt(2))
        return out.toByteArray()
    }

    /** Готовите USB пакети за един сигнал. */
    fun packets(s: IrSignal, huffman: Boolean): List<ByteArray> {
        val packed = compress(s.timings)
        val body = if (huffman) huffman(packed) else packed
        require(body.size <= 0xFFFF) { "Сигналът е твърде дълъг" }
        val f = s.freq + 0x7FFFF
        val head = intArrayOf(f shr 8, f shr 16, f, body.size shr 8, body.size)
        val msg = SEND + ByteArray(head.size) { mangle(head[it]).toByte() } + body
        return (msg.indices step CHUNK).map { from ->
            val part = msg.copyOfRange(from, minOf(from + CHUNK, msg.size))
            if (part.size == CHUNK) part + checksum(part).toByte() else part
        }
    }
}

/** Двупосочната USB връзка; в приложението е UsbDeviceConnection, в тестовете - емулатор. */
interface UsbPipe {
    /** Връща false, ако пакетът не е изпратен. */
    fun write(data: ByteArray, timeoutMs: Int): Boolean
    /** Връща null, ако нищо не е пристигнало навреме. */
    fun read(timeoutMs: Int): ByteArray?
}

class BlasterException(message: String) : Exception(message)

/** Управлява предавателя. Вика се само от една нишка. */
class ElkDriver(private val pipe: UsbPipe, private val sleep: (Long) -> Unit = Thread::sleep, private val now: () -> Long = System::currentTimeMillis) {
    var huffman = false; private set
    /** Отговорът при разпознаване, напр. „02AA“ - за екрана с диагностика. */
    var identity = ""; private set

    fun connect() {
        flush()
        repeat(4) {
            if (!pipe.write(ElkCodec.HELLO, 300)) throw BlasterException("Предавателят не приема команди. Извади го и го включи отново.")
            val end = now() + 500
            while (now() < end) {
                val r = pipe.read(150) ?: continue
                if (r.size < 6) continue
                val hello = r.startsWith(ElkCodec.HELLO)
                if (!hello && !r.startsWith(ElkCodec.ACK)) continue
                identity = "%02X%02X".format(r[4], r[5])
                huffman = hello && identity == "02AA"
                pipe.write(ElkCodec.ACK, 300)
                sleep(50)
                flush()
                return
            }
        }
        throw BlasterException("Предавателят не отговаря. Извади го и го включи отново.")
    }

    fun send(signal: IrSignal) {
        if (signal.timings.isEmpty()) return
        for (part in split(signal)) {
            for (p in ElkCodec.packets(part, huffman)) {
                if (!pipe.write(p, 300)) throw BlasterException("Връзката с предавателя прекъсна.")
                sleep(2)
            }
            // Предавателят първо приема целия код и после го излъчва.
            sleep((part.durationUs / 1000 + 25).coerceAtLeast(60))
            flush()
        }
    }

    /** Чака натискане на бутон на оригиналното дистанционно. Връща null при отказ или изтекло време. */
    fun learn(timeoutMs: Long, cancelled: () -> Boolean): IntArray? {
        flush()
        if (!pipe.write(ElkCodec.LEARN, 300)) throw BlasterException("Връзката с предавателя прекъсна.")
        try {
            val end = now() + timeoutMs
            while (now() < end && !cancelled()) {
                val first = pipe.read(100) ?: continue
                if (first.size < 7 || !first.startsWith(ElkCodec.LEARN)) continue
                val expected = ((first[4].toInt() and 0xFF) shl 8) or (first[5].toInt() and 0xFF)
                var data = first.copyOfRange(6, first.size)
                var idle = now() + 1000
                while (data.size < expected && now() < idle && !cancelled()) {
                    val more = pipe.read(100) ?: continue
                    data += more; idle = now() + 1000
                }
                if (data.size < expected || expected == 0) continue
                return Learned.timings(data.copyOf(expected))
            }
            return null
        } finally {
            pipe.write(ElkCodec.STOP, 200)
        }
    }

    private fun flush() { var n = 0; while (n++ < 20 && pipe.read(10) != null) Unit }

    private fun ByteArray.startsWith(p: ByteArray) = size >= p.size && p.indices.all { this[it] == p[it] }

    companion object {
        /** Официалното приложение не праща наведнъж над 1 секунда; по-дългите сигнали се делят на дълга пауза. */
        fun split(s: IrSignal, limitUs: Int = 950_000): List<IrSignal> {
            if (s.durationUs <= limitUs) return listOf(s)
            val out = ArrayList<IrSignal>(); var from = 0; var acc = 0L; var cut = -1; var cutAcc = 0L
            for (i in s.timings.indices) {
                acc += s.timings[i]
                if (acc > limitUs && cut > from) { out += IrSignal(s.freq, s.timings.copyOfRange(from, cut)); from = cut; acc -= cutAcc; cutAcc = 0; cut = -1 }
                if (i % 2 == 1 && s.timings[i] > 8_000) { cut = i + 1; cutAcc = acc }
            }
            if (from < s.timings.size) out += IrSignal(s.freq, s.timings.copyOfRange(from, s.timings.size))
            return out
        }
    }
}
