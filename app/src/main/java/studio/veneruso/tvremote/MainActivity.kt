package studio.veneruso.tvremote

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

data class TvDevice(val name: String, val host: String, val port: Int)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { TvRemoteHome() }
    }

    @Composable
    private fun TvRemoteHome() {
        var devices by remember { mutableStateOf(listOf<TvDevice>()) }
        var status by remember { mutableStateOf("Pronto per cercare TV sulla rete Wi-Fi") }
        var ip by remember { mutableStateOf("") }

        fun addDevice(info: NsdServiceInfo) {
            val host = info.host?.hostAddress ?: return
            val device = TvDevice(info.serviceName, host, info.port)
            if (devices.none { it.host == host }) devices = devices + device
        }

        fun discover() {
            status = "Ricerca dispositivi Android TV…"
            val nsd = getSystemService(Context.NSD_SERVICE) as NsdManager
            nsd.discoverServices("_androidtvremote2._tcp.", NsdManager.PROTOCOL_DNS_SD,
                object : NsdManager.DiscoveryListener {
                    override fun onDiscoveryStarted(type: String) {}
                    override fun onServiceFound(service: NsdServiceInfo) {
                        nsd.resolveService(service, object : NsdManager.ResolveListener {
                            override fun onResolveFailed(s: NsdServiceInfo, error: Int) {
                                status = "Trovato un dispositivo, ma non è stato possibile risolverne l'indirizzo."
                            }
                            override fun onServiceResolved(resolved: NsdServiceInfo) {
                                runOnUiThread { addDevice(resolved); status = "Ricerca completata: dispositivo trovato." }
                            }
                        })
                    }
                    override fun onServiceLost(service: NsdServiceInfo) {}
                    override fun onDiscoveryStopped(type: String) {}
                    override fun onStartDiscoveryFailed(type: String, error: Int) { status = "Ricerca non disponibile. Prova con IP manuale." }
                    override fun onStopDiscoveryFailed(type: String, error: Int) {}
                })
        }

        MaterialTheme {
            Scaffold { padding ->
                Column(Modifier.fillMaxSize().padding(padding).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("VS TV Remote", style = MaterialTheme.typography.headlineMedium)
                    Text("Veneruso Studio · Android TV / Google TV")
                    Text(status, style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = { discover() }, modifier = Modifier.fillMaxWidth()) { Text("Cerca TV nella rete") }
                    OutlinedTextField(value = ip, onValueChange = { ip = it }, label = { Text("Indirizzo IP della TV") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Text("Dispositivi rilevati", style = MaterialTheme.typography.titleMedium)
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(devices) { tv ->
                            ElevatedCard(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(14.dp)) {
                                    Text(tv.name, style = MaterialTheme.typography.titleMedium)
                                    Text("${tv.host} · servizio ${tv.port}")
                                }
                            }
                        }
                    }
                    Text("Nota: questa prima versione verifica la scoperta in rete. Pairing e comandi remoti saranno aggiunti nella fase successiva.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
