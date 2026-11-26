package com.example.rackcooling

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    RackCoolingScreen()
                }
            }
        }
    }
}

// Client HTTP per le REST API di ESPHome
object EspHomeClient {
    suspend fun getNumberValue(ip: String, id: String): String = withContext(Dispatchers.IO) {
        try {
            val conn = URL("http://$ip/number/$id").openConnection() as HttpURLConnection
            conn.connectTimeout = 2000
            conn.readTimeout = 2000
            val json = JSONObject(conn.inputStream.bufferedReader().readText())
            json.optDouble("value", 0.0).toString()
        } catch (e: Exception) {
            "--"
        }
    }

    suspend fun getSensorState(ip: String, id: String): String = withContext(Dispatchers.IO) {
        try {
            val conn = URL("http://$ip/sensor/$id").openConnection() as HttpURLConnection
            conn.connectTimeout = 2000
            conn.readTimeout = 2000
            val json = JSONObject(conn.inputStream.bufferedReader().readText())
            json.optString("state", "--")
        } catch (e: Exception) {
            "Offline"
        }
    }

    suspend fun getSwitchState(ip: String, id: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val conn = URL("http://$ip/switch/$id").openConnection() as HttpURLConnection
            conn.connectTimeout = 2000
            val json = JSONObject(conn.inputStream.bufferedReader().readText())
            json.optBoolean("value", false)
        } catch (e: Exception) {
            false
        }
    }

    suspend fun setNumber(ip: String, id: String, value: Float) = withContext(Dispatchers.IO) {
        try {
            val conn = URL("http://$ip/number/$id/set?value=$value").openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.connectTimeout = 2000
            conn.responseCode
        } catch (_: Exception) {}
    }

    suspend fun setSwitch(ip: String, id: String, turnOn: Boolean) = withContext(Dispatchers.IO) {
        try {
            val action = if (turnOn) "turn_on" else "turn_off"
            val conn = URL("http://$ip/switch/$id/$action").openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.connectTimeout = 2000
            conn.responseCode
        } catch (_: Exception) {}
    }

    suspend fun setFanSpeed(ip: String, id: String, speed: Int) = withContext(Dispatchers.IO) {
        try {
            val urlStr = if (speed == 0) {
                "http://$ip/fan/$id/turn_off"
            } else {
                "http://$ip/fan/$id/turn_on?speed=$speed"
            }
            val conn = URL(urlStr).openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.connectTimeout = 2000
            conn.responseCode
        } catch (_: Exception) {}
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RackCoolingScreen() {
    val scope = rememberCoroutineScope()
    var ipAddress by remember { mutableStateOf("192.168.18.137") }

    // Stati letti dall'ESP32
    var tempRack by remember { mutableStateOf("--") }
    var fanSpeedPct by remember { mutableStateOf("--") }
    var fanRpm by remember { mutableStateOf("--") }
    var isAutoMode by remember { mutableStateOf(true) }

    // Campi di input per le soglie
    var tMinInput by remember { mutableStateOf("19.0") }
    var tMaxInput by remember { mutableStateOf("22.0") }
    var hystInput by remember { mutableStateOf("0.2") }
    var manualSlider by remember { mutableFloatStateOf(0f) }

    // Funzione di aggiornamento dati
    suspend fun refreshData() {
        tempRack = EspHomeClient.getSensorState(ipAddress, "temperatura_rack")
        fanSpeedPct = EspHomeClient.getSensorState(ipAddress, "velocit_ventola_1")
        fanRpm = EspHomeClient.getSensorState(ipAddress, "rpm_ventola_1")
        isAutoMode = EspHomeClient.getSwitchState(ipAddress, "modalit_automatica_ventola")
    }

    // Caricamento iniziale + polling ogni 3 secondi
    LaunchedEffect(ipAddress) {
        val minVal = EspHomeClient.getNumberValue(ipAddress, "temperatura_accensione_min")
        if (minVal != "--") tMinInput = minVal
        val maxVal = EspHomeClient.getNumberValue(ipAddress, "temperatura_massima_100")
        if (maxVal != "--") tMaxInput = maxVal
        val hystVal = EspHomeClient.getNumberValue(ipAddress, "isteresi_temperatura")
        if (hystVal != "--") hystInput = hystVal

        while (true) {
            refreshData()
            delay(3000)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Rack Cooling Control", fontSize = 24.sp, fontWeight = FontWeight.Bold)

        // Indirizzo IP
        OutlinedTextField(
            value = ipAddress,
            onValueChange = { ipAddress = it },
            label = { Text("IP ESP32-C3") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )

        // Card Sensori in Tempo Reale
        Card(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                MetricBox("Temperatura", tempRack)
                MetricBox("Velocità", fanSpeedPct)
                MetricBox("Giri", fanRpm)
            }
        }

        // Card Modalità Automatica / Manuale
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Modalità Automatica", fontSize = 18.sp, fontWeight = FontWeight.Medium)
                    Switch(
                        checked = isAutoMode,
                        onCheckedChange = { checked ->
                            isAutoMode = checked
                            scope.launch {
                                EspHomeClient.setSwitch(ipAddress, "modalit_automatica_ventola", checked)
                                delay(300)
                                refreshData()
                            }
                        }
                    )
                }

                if (!isAutoMode) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Velocità Manuale: ${manualSlider.toInt()}%")
                    Slider(
                        value = manualSlider,
                        onValueChange = { manualSlider = it },
                        onValueChangeFinished = {
                            scope.launch {
                                EspHomeClient.setFanSpeed(ipAddress, "ventola_1", manualSlider.toInt())
                                delay(300)
                                refreshData()
                            }
                        },
                        valueRange = 0f..100f
                    )
                }
            }
        }

        // Card Soglie Temperature
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Parametri Curva Termica", fontSize = 18.sp, fontWeight = FontWeight.Medium)

                ThresholdRow("Temp. Accensione (°C)", tMinInput, { tMinInput = it }) {
                    tMinInput.toFloatOrNull()?.let { value ->
                        scope.launch { EspHomeClient.setNumber(ipAddress, "temperatura_accensione_min", value) }
                    }
                }

                ThresholdRow("Temp. Massima 100% (°C)", tMaxInput, { tMaxInput = it }) {
                    tMaxInput.toFloatOrNull()?.let { value ->
                        scope.launch { EspHomeClient.setNumber(ipAddress, "temperatura_massima_100", value) }
                    }
                }

                ThresholdRow("Isteresi (°C)", hystInput, { hystInput = it }) {
                    hystInput.toFloatOrNull()?.let { value ->
                        scope.launch { EspHomeClient.setNumber(ipAddress, "isteresi_temperatura", value) }
                    }
                }
            }
        }
    }
}

@Composable
fun MetricBox(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
