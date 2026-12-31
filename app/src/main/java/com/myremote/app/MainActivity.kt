package com.myremote.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.myremote.app.domain.RemoteKey
import com.myremote.app.google.GoogleTvDevice
import com.myremote.app.google.GoogleTvStreamerController
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var remote: GoogleTvStreamerController
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        remote = GoogleTvStreamerController(applicationContext)
        remote.connectStored()
        setContent {
            MaterialTheme {
                val scope = rememberCoroutineScope()
                val devices by remote.discovery.devices.collectAsState()
                val discoveryError by remote.discovery.error.collectAsState()
                val state by remote.state.collectAsState()
                val error by remote.error.collectAsState()
                var host by remember { mutableStateOf("") }
                var code by remember { mutableStateOf("") }
                var text by remember { mutableStateOf("") }
                var pairing by remember { mutableStateOf(false) }
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("VS TV Remote", style = MaterialTheme.typography.headlineMedium)
                    Text("Google TV · Veneruso Studio")
                    Text("Stato: $state")
                    if (error != null) Text(error!!, color = MaterialTheme.colorScheme.error)
                    if (discoveryError != null) Text(discoveryError!!, color = MaterialTheme.colorScheme.error)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { runCatching { remote.startDiscovery() } }) { Text("Cerca TV") }
                        OutlinedButton(onClick = { remote.retry() }) { Text("Riconnetti") }
                        OutlinedButton(onClick = { remote.forgetPairing(); pairing = false }) { Text("Dissocia") }
                    }
                    devices.forEach { device ->
                        OutlinedButton(onClick = {
                            pairing = true
                            scope.launch { runCatching { remote.beginPairing(device) } }
                        }, modifier = Modifier.fillMaxWidth()) {
                            Text("${device.name}  ·  ${device.host}")
                        }
                    }
                    OutlinedTextField(value = host, onValueChange = { host = it },
                        label = { Text("IP della TV (facoltativo)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    Button(onClick = {
                        pairing = true
                        scope.launch { runCatching { remote.beginPairing(GoogleTvDevice(host.trim(), host.trim())) } }
                    }, enabled = host.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Collega tramite IP") }
                    if (pairing || state == com.myremote.app.domain.ConnectionState.WAITING_FOR_CODE) {
                        Text("Inserisci il codice di 6 caratteri mostrato sulla TV.")
                        OutlinedTextField(value = code, onValueChange = { code = it.uppercase().take(6) },
                            label = { Text("Codice di pairing") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        Button(onClick = { scope.launch { runCatching { remote.finishPairing(code) } }; pairing = false },
                            enabled = code.length == 6, modifier = Modifier.fillMaxWidth()) { Text("Conferma pairing") }
                    }
                    Divider()
                    Text("Telecomando", style = MaterialTheme.typography.titleLarge)
                    @Composable fun key(label: String, key: RemoteKey, modifier: Modifier = Modifier) {
                        Button(onClick = { scope.launch { runCatching { remote.sendKey(key) } } },
                            modifier = modifier, enabled = state == com.myremote.app.domain.ConnectionState.CONNECTED) { Text(label) }
                    }
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { key("▲", RemoteKey.UP) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        key("◀", RemoteKey.LEFT); key("OK", RemoteKey.CENTER); key("▶", RemoteKey.RIGHT)
                    }
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { key("▼", RemoteKey.DOWN) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        key("HOME", RemoteKey.HOME); key("INDIETRO", RemoteKey.BACK)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        key("PLAY / PAUSA", RemoteKey.PLAY_PAUSE)
                        Button(onClick = { scope.launch { runCatching { remote.sendVolumeDown() } } },
                            enabled = state == com.myremote.app.domain.ConnectionState.CONNECTED) { Text("VOL −") }
                        Button(onClick = { scope.launch { runCatching { remote.sendVolumeUp() } } },
                            enabled = state == com.myremote.app.domain.ConnectionState.CONNECTED) { Text("VOL +") }
                    }
                    Divider()
                    Text("Tastiera del telefono", style = MaterialTheme.typography.titleLarge)
                    OutlinedTextField(value = text, onValueChange = { text = it },
                        label = { Text("Scrivi qui quello che vuoi cercare") },
                        modifier = Modifier.fillMaxWidth())
                    Button(onClick = { scope.launch { runCatching { remote.sendText(text) } } },
                        enabled = state == com.myremote.app.domain.ConnectionState.CONNECTED && text.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth()) { Text("Invia testo alla TV") }
                    Text("Il campo di ricerca sulla TV deve essere già selezionato.")
                }
            }
        }
    }
    override fun onDestroy() {
        if (::remote.isInitialized) remote.close()
        super.onDestroy()
    }
}
