package studio.veneruso.remote.core

/** Every button the app knows. Each driver declares the subset it can really send. */
enum class Key {
    POWER, UP, DOWN, LEFT, RIGHT, OK, BACK, HOME, MENU,
    VOLUME_UP, VOLUME_DOWN, MUTE, CHANNEL_UP, CHANNEL_DOWN,
    REWIND, PLAY_PAUSE, FORWARD,
    NUM_0, NUM_1, NUM_2, NUM_3, NUM_4, NUM_5, NUM_6, NUM_7, NUM_8, NUM_9,
}

enum class DeviceType(val label: String) {
    GOOGLE_TV("Google TV / Android TV (Wi-Fi)"),
    ROKU("Roku (Wi-Fi)"),
    IR_SAMSUNG("TV Samsung (infrarossi)"),
    IR_LG("TV LG (infrarossi)"),
}

/**
 * One controllable device. Calls block, so run them off the UI thread.
 * To support a new technology or brand, implement this interface and add a DeviceType.
 */
interface RemoteDriver : AutoCloseable {
    val keys: Set<Key>
    val supportsText: Boolean get() = false
    /** False once a persistent connection is lost: the app then builds a new driver. */
    val isOpen: Boolean get() = true
    fun send(key: Key)
    /** Returns the characters that could not be sent. Nothing is dropped silently. */
    fun sendText(text: String): List<Char> = text.toList()
    override fun close() {}
}
