package studio.veneruso.remote

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import studio.veneruso.remote.core.DeviceType
import studio.veneruso.remote.core.Key
import studio.veneruso.remote.core.ir.IrLibrary

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    val model: RemoteViewModel = viewModel()
                    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 18.dp)) {
                        model.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        model.sent?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                        if (model.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                        Column(
                            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            val device = model.selected
                            if (device == null) Devices(model) else Remote(model, device)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Devices(model: RemoteViewModel) {
    Text("VS Remote", style = MaterialTheme.typography.headlineMedium)
    model.devices.forEach { device ->
        Button(onClick = { model.open(device) }, modifier = Modifier.fillMaxWidth()) { Text(device.name) }
    }

    val pairing = model.pairing
    if (pairing != null) PairingForm(model, pairing) else AddDevice(model)
}

@Composable
private fun PairingForm(model: RemoteViewModel, pairing: GoogleTvPairing) {
    var code by remember(pairing) { mutableStateOf("") }
    Text("Scrivi il codice di 6 caratteri mostrato su ${pairing.name}.")
    OutlinedTextField(code, { code = it.uppercase().take(6) }, Modifier.fillMaxWidth(),
        label = { Text("Codice") }, singleLine = true)
    Button(onClick = { model.confirm(code) }, enabled = code.length == 6 && !model.busy) { Text("Conferma") }
    TextButton(onClick = { model.cancelPairing() }) { Text("Annulla") }
}

@Composable
private fun AddDevice(model: RemoteViewModel) {
    HorizontalDivider()
    Text("Aggiungi dispositivo", style = MaterialTheme.typography.titleLarge)
    var type by remember { mutableStateOf(DeviceType.GOOGLE_TV) }
    var host by remember { mutableStateOf("") }
    DeviceType.entries.forEach { option ->
        FilterChip(selected = type == option, onClick = { type = option },
            enabled = option != DeviceType.INFRARED || model.hasIr, label = { Text(option.label) })
    }
    if (!model.hasIr) Text("Questo telefono non ha l'emettitore a infrarossi.")
    if (type == DeviceType.INFRARED) {
        FindRemote(model)
        return
    }
    if (type == DeviceType.GOOGLE_TV) {
        OutlinedButton(onClick = { model.search() }) { Text("Cerca TV nella rete") }
        model.found.forEach { (address, name) ->
            OutlinedButton(onClick = { model.pair(address, name) }, enabled = !model.busy,
                modifier = Modifier.fillMaxWidth()) { Text("$name · $address") }
        }
    }
    OutlinedTextField(host, { host = it }, Modifier.fillMaxWidth(),
        label = { Text("Indirizzo IP") }, singleLine = true)
    Button(onClick = { model.add(type, host) }, enabled = !model.busy && host.isNotBlank()) {
        Text("Aggiungi")
    }
}

@Composable
private fun Remote(model: RemoteViewModel, device: SavedDevice) {
    BackHandler { model.back() }
    TextButton(onClick = { model.back() }) { Text("← Dispositivi") }
    Text(device.name, style = MaterialTheme.typography.headlineSmall)

    if (device.type == DeviceType.INFRARED) {
        InfraredButtons(model)
        TextButton(onClick = { model.forget(device) }) { Text("Rimuovi dispositivo") }
        return
    }

    // Only the keys this device supports are drawn.
    @Composable
    fun line(vararg buttons: Pair<Key, String>) {
        val visible = buttons.filter { it.first in model.keys }
        if (visible.isEmpty()) return
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            visible.forEach { (key, label) ->
                FilledTonalButton(onClick = { model.press(key) }, modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(4.dp)) { Text(label, maxLines = 1) }
            }
        }
    }

    line(Key.POWER to "⏻ Accensione")
    line(Key.UP to "▲")
    line(Key.LEFT to "◀", Key.OK to "OK", Key.RIGHT to "▶")
    line(Key.DOWN to "▼")
    line(Key.BACK to "Indietro", Key.HOME to "Home", Key.MENU to "Menu")
    line(Key.VOLUME_DOWN to "Vol −", Key.MUTE to "Muto", Key.VOLUME_UP to "Vol +")
    line(Key.CHANNEL_DOWN to "Canale −", Key.CHANNEL_UP to "Canale +")
    line(Key.REWIND to "⏪", Key.PLAY_PAUSE to "⏯", Key.FORWARD to "⏩")
    line(Key.NUM_1 to "1", Key.NUM_2 to "2", Key.NUM_3 to "3")
    line(Key.NUM_4 to "4", Key.NUM_5 to "5", Key.NUM_6 to "6")
    line(Key.NUM_7 to "7", Key.NUM_8 to "8", Key.NUM_9 to "9")
    line(Key.NUM_0 to "0")

    if (device.type == DeviceType.GOOGLE_TV || device.type == DeviceType.ROKU) {
        var text by remember(device.id) { mutableStateOf("") }
        OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text("Testo da inviare") })
        Button(onClick = { model.type(text) }, enabled = text.isNotEmpty() && !model.busy) { Text("Invia testo") }
        if (device.type == DeviceType.GOOGLE_TV) Text("Le lettere arrivano minuscole.")
    }
    TextButton(onClick = { model.forget(device) }) { Text("Rimuovi dispositivo") }
}

/** Category, then brand, then try codes until the appliance reacts. */
@Composable
private fun FindRemote(model: RemoteViewModel) {
    var category by remember { mutableStateOf("TVs") }
    var brand by remember { mutableStateOf<String?>(null) }
    var search by remember { mutableStateOf("") }
    LaunchedEffect(category) { model.loadCategory(category) }

    Text("1. Che apparecchio è?")
    model.categories.forEach { option ->
        FilterChip(selected = category == option, onClick = { category = option; brand = null },
            label = { Text(categoryName(option)) })
    }

    val chosen = brand
    if (chosen == null) {
        Text("2. Di che marca?")
        OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(),
            label = { Text("Cerca marca") }, singleLine = true)
        val brands = remember(model.library) { model.library.map { it.brand }.distinct().sortedBy { it.lowercase() } }
        brands.filter { it.contains(search.trim(), ignoreCase = true) }.forEach { name ->
            OutlinedButton(onClick = { brand = name }, modifier = Modifier.fillMaxWidth()) { Text(name) }
        }
        return
    }

    val candidates = remember(model.library, chosen) { IrLibrary.candidates(model.library.filter { it.brand == chosen }) }
    if (candidates.isEmpty()) return
    var index by remember(category, chosen) { mutableStateOf(0) }
    val remote = candidates[index.coerceIn(0, candidates.lastIndex)]
    TextButton(onClick = { brand = null }) { Text("← Altra marca") }
    Text("3. Punta il telefono verso l'apparecchio e premi il tasto di prova.")
    Text("$chosen · codice ${index + 1} di ${candidates.size}", style = MaterialTheme.typography.titleMedium)
    Button(onClick = { model.transmit(remote.buttons.getValue(remote.testButton)) },
        modifier = Modifier.fillMaxWidth(), enabled = !model.busy) { Text("Prova: ${remote.testButton}") }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { index = (index + candidates.size - 1) % candidates.size }) { Text("Precedente") }
        OutlinedButton(onClick = { index = (index + 1) % candidates.size }) { Text("Prossimo") }
    }
    Button(onClick = { model.saveInfrared(category, remote) }, modifier = Modifier.fillMaxWidth()) {
        Text("Ha funzionato: salva")
    }
}

@Composable
private fun InfraredButtons(model: RemoteViewModel) {
    model.buttons.entries.chunked(3).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { (name, code) ->
                FilledTonalButton(onClick = { model.transmit(code) }, modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(4.dp)) { Text(name.replace('_', ' '), maxLines = 2) }
            }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

private fun categoryName(id: String) = when (id) {
    "TVs" -> "Televisore"
    "ACs" -> "Condizionatore"
    "Fans" -> "Ventilatore"
    "Projectors" -> "Proiettore"
    "SoundBars" -> "Soundbar"
    "Audio_and_Video_Receivers" -> "Stereo / amplificatore"
    "Cable_Boxes" -> "Decoder"
    else -> id
}
