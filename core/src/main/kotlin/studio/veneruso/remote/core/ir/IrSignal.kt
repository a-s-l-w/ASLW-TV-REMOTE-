package studio.veneruso.remote.core.ir

/** Carrier frequency plus alternating on/off times in microseconds, starting with "on". */
class IrFrame(val frequencyHz: Int, val pattern: IntArray)

/**
 * Turns a stored code ("NEC,4,8" or "raw,38000,9000 4500 ...") into a frame.
 * Protocol layouts follow the Flipper Zero definitions, the source of the codes.
 * [toggle] must alternate between presses (used by RC5 and RC6 only).
 */
object IrEncoder {
    fun encode(code: String, toggle: Boolean = false): IrFrame? {
        val parts = code.split(',')
        if (parts.size != 3) return null
        if (parts[0] == "raw") {
            val frequency = parts[1].toIntOrNull() ?: return null
            return IrFrame(frequency, parts[2].split(' ').map { it.toInt() }.toIntArray())
        }
        val a = parts[1].toLongOrNull(16) ?: return null
        val c = parts[2].toLongOrNull(16) ?: return null
        val t = if (toggle) 1 else 0
        return when (parts[0]) {
            "NEC" -> distance(38_000, 9000, 4500, 560, 560, 1690,
                lsb(a, 8) + lsb(a.inv(), 8) + lsb(c, 8) + lsb(c.inv(), 8))
            "NECext" -> distance(38_000, 9000, 4500, 560, 560, 1690, lsb(a, 16) + lsb(c, 16))
            "NEC42" -> distance(38_000, 9000, 4500, 560, 560, 1690,
                lsb(a, 13) + lsb(a.inv(), 13) + lsb(c, 8) + lsb(c.inv(), 8))
            "Samsung32" -> twice(distance(38_000, 4500, 4500, 560, 560, 1690,
                lsb(a, 8) + lsb(a, 8) + lsb(c, 8) + lsb(c.inv(), 8)), 46_000)
            "Pioneer" -> twice(distance(40_000, 8500, 4225, 500, 500, 1500,
                lsb(a, 8) + lsb(a.inv(), 8) + lsb(c, 8) + lsb(c.inv(), 8) + 0), 26_000)
            "RCA" -> distance(56_000, 4000, 4000, 500, 1000, 2000,
                lsb(a, 4) + lsb(c, 8) + lsb(a.inv(), 4) + lsb(c.inv(), 8))
            "Kaseikyo" -> kaseikyo(a, c)
            "SIRC" -> sirc(c, a, 5)
            "SIRC15" -> sirc(c, a, 8)
            "SIRC20" -> sirc(c, a, 13)
            "RC5" -> manchester(36_000, 889, listOf(1, 1, t) + msb(a, 5) + msb(c, 6))
            "RC5X" -> manchester(36_000, 889, listOf(1, 0, t) + msb(a, 5) + msb(c, 6))
            "RC6" -> rc6(a, c, t)
            else -> null
        }
    }

    private fun lsb(value: Long, bits: Int) = (0 until bits).map { (value shr it and 1).toInt() }
    private fun msb(value: Long, bits: Int) = lsb(value, bits).reversed()

    private fun distance(frequency: Int, header: Int, gap: Int, mark: Int, zero: Int, one: Int, bits: List<Int>): IrFrame {
        val out = mutableListOf(header, gap)
        bits.forEach { out += mark; out += if (it == 1) one else zero }
        out += mark
        return IrFrame(frequency, out.toIntArray())
    }

    private fun twice(frame: IrFrame, pause: Int) =
        IrFrame(frame.frequencyHz, frame.pattern + pause + frame.pattern)

    private fun kaseikyo(address: Long, command: Long): IrFrame {
        val id = (address shr 24 and 3).toInt()
        val vendor = (address shr 8 and 0xFFFF).toInt()
        val genre1 = (address shr 4 and 0xF).toInt()
        val genre2 = (address and 0xF).toInt()
        val data = (command and 0x3FF).toInt()
        val bytes = IntArray(6)
        bytes[0] = vendor and 0xFF
        bytes[1] = vendor shr 8
        val mixed = bytes[0] xor bytes[1]
        bytes[2] = ((mixed and 0xF) xor (mixed shr 4)) or (genre1 shl 4)
        bytes[3] = genre2 or ((data and 0xF) shl 4)
        bytes[4] = (id shl 6) or (data shr 4)
        bytes[5] = bytes[2] xor bytes[3] xor bytes[4]
        return distance(37_000, 3456, 1728, 432, 432, 1296, bytes.flatMap { lsb(it.toLong(), 8) })
    }

    /** Sony remotes send each frame three times, 45 ms apart. */
    private fun sirc(command: Long, address: Long, addressBits: Int): IrFrame {
        val one = mutableListOf(2400, 600)
        (lsb(command, 7) + lsb(address, addressBits)).forEach { one += if (it == 1) 1200 else 600; one += 600 }
        one.removeAt(one.lastIndex)
        val pause = (45_000 - one.sum()).coerceAtLeast(6_000)
        val out = one + pause + one + pause + one
        return IrFrame(40_000, out.toIntArray())
    }

    /** RC5: a one is off then on. The leading "off" of the first start bit is not sent. */
    private fun manchester(frequency: Int, unit: Int, bits: List<Int>): IrFrame {
        val levels = bits.flatMap { if (it == 1) listOf(false to unit, true to unit) else listOf(true to unit, false to unit) }
        return IrFrame(frequency, merge(levels))
    }

    /** RC6 mode 0: a one is on then off; the toggle bit lasts twice as long. */
    private fun rc6(address: Long, command: Long, toggle: Int): IrFrame {
        val unit = 444
        fun bit(value: Int, width: Int) =
            if (value == 1) listOf(true to width, false to width) else listOf(false to width, true to width)
        val levels = listOf(true to 6 * unit, false to 2 * unit) +
            listOf(1, 0, 0, 0).flatMap { bit(it, unit) } + bit(toggle, 2 * unit) +
            (msb(address, 8) + msb(command, 8)).flatMap { bit(it, unit) }
        return IrFrame(36_000, merge(levels))
    }

    private fun merge(levels: List<Pair<Boolean, Int>>): IntArray {
        val trimmed = levels.dropWhile { !it.first }.dropLastWhile { !it.first }
        val out = mutableListOf<Int>()
        var on = false
        for ((level, time) in trimmed) {
            if (out.isNotEmpty() && level == on) out[out.lastIndex] += time else out += time
            on = level
        }
        return out.toIntArray()
    }
}
