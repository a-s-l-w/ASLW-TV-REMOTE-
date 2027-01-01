// Adapted from CouchPilot (Apache-2.0), see LICENSE-THIRD-PARTY.md. Modified for this project.
package studio.veneruso.remote.core.googletv

import studio.veneruso.remote.core.Key
import studio.veneruso.remote.core.RemoteDriver
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Android TV Remote v2 command session over an already open (TLS) connection. */
class GoogleTvDriver(
    private val input: InputStream,
    private val output: OutputStream,
    private val connection: Closeable,
) : RemoteDriver {
    private val ready = CountDownLatch(1)
    @Volatile private var failure: Exception? = null
    @Volatile private var closed = false

    override val keys = CODES.keys
    override val supportsText = true

    /** Starts the reader (it must keep answering pings) and waits for the TV to be ready. */
    override val isOpen: Boolean get() = !closed

    fun start(timeoutMillis: Long = 10_000) {
        thread(isDaemon = true, name = "google-tv-reader") { readLoop() }
        val answered = ready.await(timeoutMillis, TimeUnit.MILLISECONDS)
        if (!answered || failure != null) {
            close()
            throw IOException("La TV non ha avviato la sessione", failure)
        }
    }

    private fun readLoop() {
        var features = 0
        try {
            while (!closed) {
                val payload = ProtoWire.readFrame(input) ?: throw IOException("La TV ha chiuso la connessione")
                val field = ProtoWire.fields(payload).firstOrNull { it.bytes != null } ?: continue
                val nested = ProtoWire.fields(field.bytes!!)
                val value = (nested.number(1) ?: 0).toInt()
                when (field.number) {
                    1 -> { // configure
                        features = value and FEATURES
                        require(features and 2 != 0) { "La TV non accetta comandi" }
                        write(configure(features))
                    }
                    2 -> write(ProtoWire.message(2, ProtoWire.integer(1, features))) // set active
                    3 -> throw IOException("La TV ha rifiutato la sessione")
                    8 -> write(ProtoWire.message(9, ProtoWire.integer(1, value))) // ping
                    40 -> ready.countDown() // start
                }
            }
        } catch (error: Exception) {
            if (!closed) failure = error
            ready.countDown()
            close()
        }
    }

    private fun configure(features: Int) = ProtoWire.message(1, ProtoWire.concat(
        ProtoWire.integer(1, features),
        ProtoWire.message(2, ProtoWire.concat(
            ProtoWire.integer(3, 1), ProtoWire.string(4, "1"),
            ProtoWire.string(5, "studio.veneruso.tvremote"), ProtoWire.string(6, "1.0"),
        )),
    ))

    @Synchronized private fun write(payload: ByteArray) = ProtoWire.writeFrame(output, payload)

    private fun press(code: Int) {
        if (closed) throw IOException("Connessione persa", failure)
        write(ProtoWire.message(10, ProtoWire.concat(ProtoWire.integer(1, code), ProtoWire.integer(2, SHORT))))
    }

    override fun send(key: Key) = press(requireNotNull(CODES[key]))

    /** Key events carry no shift state: letters arrive lowercase, unsupported characters are reported. */
    override fun sendText(text: String): List<Char> {
        val rejected = mutableListOf<Char>()
        for (char in text) {
            val code = textCode(char)
            if (code == null) rejected += char else press(code)
        }
        return rejected
    }

    override fun close() {
        if (closed) return
        closed = true
        runCatching { connection.close() }
    }

    companion object {
        private const val FEATURES = 35
        private const val SHORT = 3

        /** Android key codes. */
        val CODES: Map<Key, Int> = mapOf(
            Key.POWER to 26, Key.UP to 19, Key.DOWN to 20, Key.LEFT to 21, Key.RIGHT to 22,
            Key.OK to 23, Key.BACK to 4, Key.HOME to 3, Key.MENU to 82,
            Key.VOLUME_UP to 24, Key.VOLUME_DOWN to 25, Key.MUTE to 164,
            Key.CHANNEL_UP to 166, Key.CHANNEL_DOWN to 167,
            Key.REWIND to 89, Key.PLAY_PAUSE to 85, Key.FORWARD to 90,
            Key.NUM_0 to 7, Key.NUM_1 to 8, Key.NUM_2 to 9, Key.NUM_3 to 10, Key.NUM_4 to 11,
            Key.NUM_5 to 12, Key.NUM_6 to 13, Key.NUM_7 to 14, Key.NUM_8 to 15, Key.NUM_9 to 16,
        )

        fun textCode(char: Char): Int? = when (char) {
            in 'a'..'z' -> 29 + (char - 'a')
            in 'A'..'Z' -> 29 + (char - 'A')
            in '0'..'9' -> 7 + (char - '0')
            ' ' -> 62
            '\n' -> 66
            ',' -> 55
            '.' -> 56
            '-' -> 69
            '=' -> 70
            ';' -> 74
            '\'' -> 75
            '/' -> 76
            '@' -> 77
            '+' -> 81
            '*' -> 17
            '#' -> 18
            else -> null
        }
    }
}
