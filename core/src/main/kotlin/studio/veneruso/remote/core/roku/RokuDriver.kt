package studio.veneruso.remote.core.roku

import studio.veneruso.remote.core.Key
import studio.veneruso.remote.core.RemoteDriver
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Roku External Control Protocol: plain HTTP on port 8060. */
class RokuDriver(private val host: String, private val port: Int = 8060) : RemoteDriver {
    private val names = mapOf(
        Key.POWER to "Power", Key.UP to "Up", Key.DOWN to "Down", Key.LEFT to "Left",
        Key.RIGHT to "Right", Key.OK to "Select", Key.BACK to "Back", Key.HOME to "Home",
        Key.MENU to "Info", Key.VOLUME_UP to "VolumeUp", Key.VOLUME_DOWN to "VolumeDown",
        Key.MUTE to "VolumeMute", Key.CHANNEL_UP to "ChannelUp", Key.CHANNEL_DOWN to "ChannelDown",
        Key.REWIND to "Rev", Key.PLAY_PAUSE to "Play", Key.FORWARD to "Fwd",
    )
    override val keys = names.keys
    override val supportsText = true

    override fun send(key: Key) = press(requireNotNull(names[key]) { "Tasto non supportato da Roku" })

    override fun sendText(text: String): List<Char> {
        // One request per code point, so accented letters and emoji stay whole.
        var i = 0
        while (i < text.length) {
            val size = Character.charCount(text.codePointAt(i))
            press("Lit_" + URLEncoder.encode(text.substring(i, i + size), "UTF-8").replace("+", "%20"))
            i += size
        }
        return emptyList()
    }

    private fun press(name: String) {
        val connection = URL("http", host, port, "/keypress/$name").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 4_000
            connection.readTimeout = 4_000
            connection.doOutput = true
            connection.setFixedLengthStreamingMode(0)
            connection.outputStream.close()
            val status = connection.responseCode
            if (status == 403) throw IOException("Il Roku rifiuta il comando: abilita il controllo da app mobili nelle impostazioni del Roku")
            if (status !in 200..299) throw IOException("Errore Roku: HTTP $status")
        } finally {
            connection.disconnect()
        }
    }
}
