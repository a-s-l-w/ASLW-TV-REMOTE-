package studio.veneruso.remote.core

import studio.veneruso.remote.core.googletv.GoogleTvDriver
import studio.veneruso.remote.core.googletv.ProtoWire
import studio.veneruso.remote.core.googletv.number
import studio.veneruso.remote.core.ir.IrEncoder
import studio.veneruso.remote.core.ir.IrLibrary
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
    private fun bits(pattern: IntArray, count: Int) =
        (0 until count / 8).map { byte -> (0 until 8).sumOf { bit -> if (pattern[3 + (byte * 8 + bit) * 2] > 1000) 1 shl bit else 0 } }

    @Test fun samsungPowerFrameIsSentTwice() {
        val frame = IrEncoder.encode("Samsung32,7,2")!!
        assertEquals(135, frame.pattern.size)
        assertEquals(listOf(0x07, 0x07, 0x02, 0xFD), bits(frame.pattern, 32))
    }

    @Test fun necAddsInvertedBytes() {
        assertEquals(listOf(0x04, 0xFB, 0x08, 0xF7), bits(IrEncoder.encode("NEC,4,8")!!.pattern, 32))
    }

    @Test fun rc5MergesEqualLevels() {
        // Address 0, command 0, toggle 0: bits 1,1,0 then eleven zeros.
        val pattern = IrEncoder.encode("RC5,0,0")!!.pattern
        assertEquals(listOf(889, 889, 1778, 889), pattern.take(4))
    }

    @Test fun everyStoredCodeCanBeEncoded() {
        var remotes = 0
        for (file in java.io.File("app/src/main/assets/ir").listFiles()!!) file.forEachLine { line ->
            val remote = IrLibrary.parse(line)!!
            remotes++
            for ((name, code) in remote.buttons) {
                val frame = IrEncoder.encode(code)
                assertTrue(frame != null && frame.pattern.isNotEmpty() && frame.pattern.all { it > 0 }, "$name $code")
            }
        }
        assertTrue(remotes > 500)
    }

    @Test fun samsungTvStartsWithTheStandardPowerCode() {
        val samsung = java.io.File("app/src/main/assets/ir/TVs.tsv").readLines()
            .mapNotNull(IrLibrary::parse).filter { it.brand == "Samsung" }
        val first = IrLibrary.candidates(samsung).first()
        assertEquals("Samsung32,7,2", first.buttons[first.testButton])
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
}
