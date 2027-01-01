package bg.lach.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Инфрачервен сигнал: редуващи се импулс/пауза в микросекунди, винаги четен брой. */
class IrSignal(val freq: Int, timings: IntArray) {
    val timings: IntArray = if (timings.size % 2 == 0) timings else timings + DEFAULT_GAP

    val durationUs: Long get() = timings.sumOf { it.toLong() }

    fun repeat(times: Int): IrSignal {
        if (times <= 1) return this
        val one = timings.copyOf()
        if (one.last() < MIN_REPEAT_GAP) one[one.size - 1] = DEFAULT_GAP
        return IrSignal(freq, IntArray(one.size * times) { one[it % one.size] })
    }

    /** Последната пауза само бави следващата команда, затова се скъсява. */
    fun trimmed(): IrSignal {
        if (timings.isEmpty() || timings.last() <= TAIL) return this
        return IrSignal(freq, timings.copyOf().also { it[it.size - 1] = TAIL })
    }

    companion object {
        const val DEFAULT_GAP = 40_000
        private const val MIN_REPEAT_GAP = 8_000
        private const val TAIL = 12_000
    }
}

/** Код на бутон, както се пази в базата и в запазените дистанционни. */
@Serializable
sealed interface IrCode {
    @Serializable @SerialName("p")
    data class Parsed(val proto: Proto, val addr: Long, val cmd: Long) : IrCode

    @Serializable @SerialName("r")
    data class Raw(val freq: Int, val t: List<Int>) : IrCode
}

/** Сигналът за едно натискане. [toggle] се редува при RC5/RC6, за да различи уредът две отделни натискания. */
fun IrCode.press(toggle: Boolean = false): IrSignal = when (this) {
    is IrCode.Parsed -> Protocols.encode(proto, addr, cmd, toggle).repeat(proto.minRepeats).trimmed()
    is IrCode.Raw -> {
        val s = IrSignal(freq, t.toIntArray())
        val inner = s.timings.indices.count { it % 2 == 1 && it < s.timings.size - 1 && s.timings[it] > 8_000 }
        val body = s.durationUs - s.timings.last()
        // Кратък кадър без повторение: истинските дистанционни го пращат поне два пъти.
        (if (inner == 0 && body < 50_000) s.repeat(2) else s).trimmed()
    }
}

/** Къс технически запис за екрана „Подробности“. */
fun IrCode.describe(): String = when (this) {
    is IrCode.Parsed -> "${proto.title} · %X / %X".format(addr, cmd)
    is IrCode.Raw -> "RAW · ${freq / 1000} kHz · ${t.size} импулса"
}
