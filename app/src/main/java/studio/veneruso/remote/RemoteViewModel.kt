package studio.veneruso.remote

import android.app.Application
import android.content.Context
import android.hardware.ConsumerIrManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import studio.veneruso.remote.core.DeviceType
import studio.veneruso.remote.core.Key
import studio.veneruso.remote.core.RemoteDriver
import studio.veneruso.remote.core.googletv.GoogleTvDriver
import studio.veneruso.remote.core.ir.IrEncoder
import studio.veneruso.remote.core.ir.IrLibrary
import studio.veneruso.remote.core.ir.IrRemote
import studio.veneruso.remote.core.roku.RokuDriver
import kotlin.concurrent.thread

@OptIn(ExperimentalCoroutinesApi::class)
class RemoteViewModel(app: Application) : AndroidViewModel(app) {
    private val store = DeviceStore(app)
    private val ir = app.getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager
    val hasIr = ir?.hasIrEmitter() == true

    var devices by mutableStateOf(store.load()); private set
    var selected by mutableStateOf<SavedDevice?>(null); private set
    var found by mutableStateOf(mapOf<String, String>()); private set
    var pairing by mutableStateOf<GoogleTvPairing?>(null); private set
    var message by mutableStateOf<String?>(null); private set
    var busy by mutableStateOf(false); private set
    /** Confirms that an infrared signal left the app; infrared has no reply from the TV. */
    var sent by mutableStateOf<String?>(null); private set
    private var sentCount = 0

    private val discovery = Discovery(app) { name, host -> found = found + (host to name) }

    // One command at a time, so key presses reach the device in order.
    private val io = Dispatchers.IO.limitedParallelism(1)
    private var driver: RemoteDriver? = null
    private var driverId: String? = null

    val keys: Set<Key>
        get() = when (selected?.type) {
            DeviceType.GOOGLE_TV -> GoogleTvDriver.CODES.keys
            DeviceType.ROKU -> RokuDriver("").keys
            DeviceType.INFRARED, null -> emptySet()
        }

    // Infrared database: category -> brand -> codes to try one by one.
    val categories = app.assets.list("ir").orEmpty().map { it.removeSuffix(".tsv") }
    var library by mutableStateOf(listOf<IrRemote>()); private set
    private var libraryCategory = ""
    private var toggle = false

    fun loadCategory(category: String) {
        if (category == libraryCategory) return
        libraryCategory = category
        library = emptyList()
        execute {
            val loaded = withContext(Dispatchers.IO) { readCategory(category) }
            if (category == libraryCategory) library = loaded
        }
    }

    private fun readCategory(category: String): List<IrRemote> =
        getApplication<Application>().assets.open("ir/$category.tsv").bufferedReader()
            .useLines { lines -> lines.mapNotNull(IrLibrary::parse).toList() }

    /** The buttons of a saved infrared device. */
    var buttons by mutableStateOf(mapOf<String, String>()); private set

    fun saveInfrared(category: String, remote: IrRemote) {
        save(SavedDevice(DeviceType.INFRARED, "${remote.brand} (${category.replace('_', ' ')})",
            "$category/${remote.brand}/${remote.model}"))
    }

    fun transmit(code: String) {
        sent = null
        val frame = IrEncoder.encode(code, toggle)
        toggle = !toggle
        if (frame == null) { message = "Codice non leggibile"; return }
        execute {
            withContext(io) {
                check(hasIr) { "Questo telefono non ha l'emettitore infrarossi" }
                ir!!.transmit(frame.frequencyHz, frame.pattern)
            }
            sent = "Segnale infrarosso inviato (${++sentCount})"
        }
    }

    fun search() {
        found = emptyMap()
        message = "Ricerca in corso: la TV deve essere accesa e sulla stessa rete Wi-Fi."
        runCatching { discovery.start() }.onFailure { message = "Ricerca non disponibile: usa l'indirizzo IP." }
    }

    fun add(type: DeviceType, host: String) {
        val address = host.trim()
        val network = type == DeviceType.GOOGLE_TV || type == DeviceType.ROKU
        if (network && !address.matches(Regex("[A-Za-z0-9._:-]+"))) {
            message = "Inserisci un indirizzo IP valido."
            return
        }
        if (type == DeviceType.GOOGLE_TV) pair(address, "Google TV $address")
        else if (type == DeviceType.ROKU) save(SavedDevice(type, "Roku $address", address))
    }

    fun pair(host: String, name: String) {
        discovery.stop()
        cancelPairing()
        execute { pairing = withContext(io) { GoogleTvPairing.begin(host, name) } }
    }

    fun confirm(code: String) {
        val attempt = pairing ?: return
        execute {
            try {
                val pin = withContext(io) { attempt.finish(code) }
                save(SavedDevice(DeviceType.GOOGLE_TV, attempt.name, attempt.host, pin))
            } finally {
                closeInBackground(attempt)
                pairing = null
            }
        }
    }

    fun cancelPairing() {
        pairing?.let { closeInBackground(it) }
        pairing = null
    }

    private fun save(device: SavedDevice) {
        devices = devices + device
        store.save(devices)
        open(device)
    }

    fun open(device: SavedDevice) {
        discovery.stop()
        selected = device
        message = null
        sent = null
        buttons = emptyMap()
        if (device.type == DeviceType.INFRARED) execute {
            val (category, brand, model) = device.host.split('/', limit = 3)
            val found = withContext(Dispatchers.IO) { readCategory(category) }
                .firstOrNull { it.brand == brand && it.model == model }
            if (selected?.id == device.id) buttons = found?.buttons ?: emptyMap()
        }
    }

    fun back() {
        selected = null
        message = null
        sent = null
        viewModelScope.launch(io) { closeDriver() }
    }

    fun forget(device: SavedDevice) {
        devices = devices - device
        store.save(devices)
        back()
    }

    fun press(key: Key) {
        val device = selected ?: return
        execute { withContext(io) { use(device) { it.send(key) } } }
    }

    fun type(text: String) {
        val device = selected ?: return
        execute {
            val rejected = withContext(io) { use(device) { it.sendText(text) } }
            if (rejected.isNotEmpty()) message = "Caratteri non inviati: ${rejected.distinct().joinToString(" ")}"
        }
    }

    /** A failed command is reported and never replayed; the next press reconnects. */
    private fun <T> use(device: SavedDevice, action: (RemoteDriver) -> T): T {
        val current = driver?.takeIf { driverId == device.id && it.isOpen } ?: run {
            closeDriver()
            create(device).also { driver = it; driverId = device.id }
        }
        return try {
            action(current)
        } catch (error: Exception) {
            closeDriver()
            throw error
        }
    }

    private fun create(device: SavedDevice): RemoteDriver = when (device.type) {
        DeviceType.GOOGLE_TV -> connectGoogleTv(device.host, device.pin)
        DeviceType.ROKU -> RokuDriver(device.host)
        DeviceType.INFRARED -> error("I tasti a infrarossi non usano una connessione")
    }

    private fun closeDriver() {
        driver?.close()
        driver = null
        driverId = null
    }

    private fun execute(block: suspend () -> Unit) {
        viewModelScope.launch {
            busy = true
            message = null
            try {
                block()
            } catch (error: Exception) {
                message = error.message ?: "Operazione non riuscita"
            } finally {
                busy = false
            }
        }
    }

    override fun onCleared() {
        discovery.stop()
        cancelPairing()
        driver?.let { closeInBackground(it) }
    }

    private fun closeInBackground(resource: AutoCloseable) {
        thread { runCatching { resource.close() } }
    }
}
