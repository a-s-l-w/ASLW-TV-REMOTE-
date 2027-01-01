package studio.veneruso.remote.core

import studio.veneruso.remote.core.googletv.GoogleTvDriver
import studio.veneruso.remote.core.googletv.ProtoWire
import studio.veneruso.remote.core.googletv.number
import studio.veneruso.remote.core.ir.IrDriver
import studio.veneruso.remote.core.ir.IrProfiles
import studio.veneruso.remote.core.ir.Nec
import studio.veneruso.remote.core.roku.RokuDriver
import java.io.ByteArrayOutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.net.ServerSocket
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CoreTest {
    private fun decode(pattern: IntArray): List<Int> = (0 until 4).map { byte ->
        (0 until 8).sumOf { bit -> if (pattern[3 + (byte * 8 + bit) * 2] > 1000) 1 shl bit else 0 }
    }

    @Test fun samsungPowerFrame() {
        var sent = IntArray(0)
        IrDriver(IrProfiles.samsung, Nec::samsung) { _, p -> sent = p }.send(Key.POWER)
        assertEquals(67, sent.size)
        assertEquals(listOf(0x07, 0x07, 0x02, 0xFD), decode(sent))
    }

    @Test fun samsungFrameIsSentTwice() {
        val twice = Nec.samsungRepeated(0x02)
        assertEquals(135, twice.size)
        assertEquals(twice.take(67), twice.takeLast(67))
    }

    @Test fun lgDigitFrame() {
        assertEquals(listOf(0x04, 0xFB, 0x13, 0xEC), decode(Nec.lg(IrProfiles.lg.getValue(Key.NUM_3))))
    }

    @Test fun rokuSendsPostAndKeepsAccents() {
        val server = ServerSocket(0)
        val lines = mutableListOf<String>()
        val worker = thread {
            repeat(3) {
                server.accept().use { s ->
                    val reader = s.getInputStream().bufferedReader()
                    lines += reader.readLine()
                    while (reader.readLine().isNotEmpty()) {}
                    s.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                }
            }
        }
        val roku = RokuDriver("127.0.0.1", server.localPort)
        roku.send(Key.OK)
        assertEquals(emptyList(), roku.sendText("è "))
        worker.join(5000)
        server.close()
        assertEquals(listOf("POST /keypress/Select HTTP/1.1", "POST /keypress/Lit_%C3%A8 HTTP/1.1",
            "POST /keypress/Lit_%20 HTTP/1.1"), lines.toList())
    }

    @Test fun googleTvHandshakeKeyAndText() {
        val fromTv = PipedOutputStream()
        val input = PipedInputStream(fromTv, 4096)
        val output = ByteArrayOutputStream()
        for (frame in listOf(
            ProtoWire.message(1, ProtoWire.integer(1, 611)),
            ProtoWire.message(8, ProtoWire.integer(1, 7)),
            ProtoWire.message(40, ProtoWire.integer(1, 1)),
        )) ProtoWire.writeFrame(fromTv, frame)
        val driver = GoogleTvDriver(input, output) { fromTv.close() }
        driver.start()
        driver.send(Key.HOME)
        assertEquals(listOf('è'), driver.sendText("Aè"))
        val sent = output.toByteArray().inputStream()
        val frames = generateSequence { ProtoWire.readFrame(sent) }.map { ProtoWire.fields(it).single() }.toList()
        assertEquals(listOf(1, 9, 10, 10), frames.map { it.number })
        assertEquals(listOf(3L, 29L), frames.takeLast(2).map { ProtoWire.fields(it.bytes!!).number(1) })
        driver.close()
    }

    @Test fun irProfilesCoverTheSameKeys() {
        assertTrue(IrProfiles.samsung.keys == IrProfiles.lg.keys)
    }
}
