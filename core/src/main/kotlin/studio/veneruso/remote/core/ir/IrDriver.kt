package studio.veneruso.remote.core.ir

import studio.veneruso.remote.core.Key
import studio.veneruso.remote.core.RemoteDriver

/** Hardware that can flash an infrared pattern: alternating on/off times in microseconds. */
fun interface IrTransmitter {
    fun transmit(frequencyHz: Int, pattern: IntArray)
}

/** NEC-style frames, 32 bits, least significant bit first. */
object Nec {
    const val FREQUENCY = 38_000

    fun lg(command: Int) = frame(9000, intArrayOf(0x04, 0xFB, command, command xor 0xFF))

    /** Samsung32 differs from NEC in the header and repeats the address. */
    fun samsung(command: Int) = frame(4500, intArrayOf(0x07, 0x07, command, command xor 0xFF))

    /** Samsung remotes send the whole frame again for each press; some TVs require it. */
    fun samsungRepeated(command: Int): IntArray {
        val once = samsung(command)
        return once + 46_000 + once
    }

    private fun frame(headerMark: Int, bytes: IntArray): IntArray {
        val out = ArrayList<Int>(67)
        out += headerMark
        out += 4500
        for (byte in bytes) for (bit in 0 until 8) {
            out += 560
            out += if (byte shr bit and 1 == 1) 1690 else 560
        }
        out += 560
        return out.toIntArray()
    }
}

class IrDriver(
    private val codes: Map<Key, Int>,
    private val encode: (Int) -> IntArray,
    private val transmitter: IrTransmitter,
) : RemoteDriver {
    override val keys = codes.keys
    override fun send(key: Key) {
        val code = requireNotNull(codes[key]) { "Tasto senza codice infrarossi" }
        transmitter.transmit(Nec.FREQUENCY, encode(code))
    }
}

/** Common codes for these brands. Individual models can differ. */
object IrProfiles {
    private val digits = listOf(Key.NUM_0, Key.NUM_1, Key.NUM_2, Key.NUM_3, Key.NUM_4,
        Key.NUM_5, Key.NUM_6, Key.NUM_7, Key.NUM_8, Key.NUM_9)

    val samsung: Map<Key, Int> = mapOf(
        Key.POWER to 0x02, Key.VOLUME_UP to 0x07, Key.VOLUME_DOWN to 0x0B, Key.MUTE to 0x0F,
        Key.CHANNEL_UP to 0x12, Key.CHANNEL_DOWN to 0x10, Key.UP to 0x60, Key.DOWN to 0x61,
        Key.LEFT to 0x65, Key.RIGHT to 0x62, Key.OK to 0x68, Key.BACK to 0x58,
        Key.HOME to 0x79, Key.MENU to 0x1A,
    ) + digits.zip(listOf(0x11, 0x04, 0x05, 0x06, 0x08, 0x09, 0x0A, 0x0C, 0x0D, 0x0E))

    val lg: Map<Key, Int> = mapOf(
        Key.POWER to 0x08, Key.VOLUME_UP to 0x02, Key.VOLUME_DOWN to 0x03, Key.MUTE to 0x09,
        Key.CHANNEL_UP to 0x00, Key.CHANNEL_DOWN to 0x01, Key.UP to 0x40, Key.DOWN to 0x41,
        Key.LEFT to 0x07, Key.RIGHT to 0x06, Key.OK to 0x44, Key.BACK to 0x28,
        Key.HOME to 0x7C, Key.MENU to 0x43,
    ) + digits.mapIndexed { i, key -> key to 0x10 + i }
}
