package com.kingremote.app

import android.graphics.BitmapFactory
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

data class TvCandidate(val host: String, val port: Int, val kind: String, val label: String)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { Surface(Modifier.fillMaxSize()) { RemoteHome() } } }
    }
}

private fun request(base: String, token: String, path: String, method: String = "GET", body: String? = null): ByteArray {
    val url = URL(base.trimEnd('/') + path)
    val conn = (url.openConnection() as HttpURLConnection).apply {
        requestMethod = method
        connectTimeout = 5000
        readTimeout = 9000
        setRequestProperty("X-KING-Token", token)
        if (body != null) {
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
        }
    }
    try {
        if (body != null) conn.outputStream.use { it.write(body.toByteArray()) }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val bytes = stream?.use { it.readBytes() } ?: ByteArray(0)
        if (code !in 200..299) throw IllegalStateException("HTTP $code: " + bytes.toString(Charsets.UTF_8))
        return bytes
    } finally { conn.disconnect() }
}

@Composable
private fun RemoteHome() {
    var address by rememberSaveable { mutableStateOf("http://") }
    var token by rememberSaveable { mutableStateOf("") }
    var tvHost by rememberSaveable { mutableStateOf("") }
    var pairingCode by rememberSaveable { mutableStateOf("") }
    val tvCandidates = remember { mutableStateListOf<TvCandidate>() }
    var scanning by remember { mutableStateOf(false) }
    var status by rememberSaveable { mutableStateOf("Enter your Windows PC address and receiver token.") }
    var connected by rememberSaveable { mutableStateOf(false) }
    var tvConnected by rememberSaveable { mutableStateOf(false) }
    var screen by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var pcScreen by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var pcText by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var selectedMode by rememberSaveable { mutableStateOf("PC") }
    val scope = rememberCoroutineScope()

    fun bridgePost(path: String, body: String) {
        if (!connected) return
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) { request(address, token, path, "POST", body).toString(Charsets.UTF_8) }
                status = result
                if (path == "/connect_auto" || path == "/pair_auto" || path == "/connect" || path == "/connect_service" || path == "/pair_service") {
                    val reply = org.json.JSONObject(result)
                    val devices = reply.optJSONArray("devices")
                    tvConnected = reply.optBoolean("ok") && devices != null && devices.length() > 0
                    if (reply.optBoolean("paired") && !tvConnected) {
                        status = reply.optString("message", "TV paired. Scan again and tap Connect.")
                    }
                }
            } catch (e: Exception) {
                status = e.message ?: "Request failed"
                if (path == "/connect_auto" || path == "/pair_auto" || path == "/connect" || path == "/connect_service" || path == "/pair_service") tvConnected = false
            }
        }
    }
    fun discover() {
        if (!connected) return
        scope.launch {
            try { status = withContext(Dispatchers.IO) { request(address, token, "/discover").toString(Charsets.UTF_8) } }
            catch (e: Exception) { status = e.message ?: "Discovery failed" }
        }
    }

    fun scanTvs() {
        if (!connected || scanning) return
        scanning = true
        tvCandidates.clear()
        status = "Scanning your Wi-Fi network for Android TVs…"
        scope.launch {
            try {
                val raw = withContext(Dispatchers.IO) { request(address, token, "/scan").toString(Charsets.UTF_8) }
                val json = org.json.JSONObject(raw)
                val list = json.optJSONArray("devices") ?: org.json.JSONArray()
                for (i in 0 until list.length()) {
                    val item = list.getJSONObject(i)
                    tvCandidates.add(TvCandidate(item.optString("host"), item.optInt("port"),
                        item.optString("kind"), item.optString("label")))
                }
                status = if (tvCandidates.isEmpty())
                    "No ADB TV found. On TV, enable Wireless debugging and keep its pairing screen open, then scan again."
                else "Found ${tvCandidates.size} ADB endpoint(s). Choose Connect or Pair."
            } catch (e: Exception) {
                status = "Scan failed: " + (e.message ?: "Receiver unavailable")
            } finally { scanning = false }
        }
    }

    fun pcMove(dx: Int, dy: Int) {
        bridgePost("/pc/mouse", """{"dx":$dx,"dy":$dy}""")
    }
    fun pcAction(action: String) {
        bridgePost("/pc/action", """{"action":"$action"}""")
    }
    fun refreshPcScreen() {
        if (!connected) return
        scope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) { request(address, token, "/pc/screenshot") }
                pcScreen = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            } catch (e: Exception) { status = "PC screen: " + (e.message ?: "unavailable") }
        }
    }
    fun send(key: String) {
        if (!tvConnected) return
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    request(address, token, "/key", "POST", "{\"key\":\"$key\"}")
                }
            } catch (e: Exception) { status = e.message ?: "Command failed"; connected = false }
        }
    }

    LaunchedEffect(tvConnected, address, token) {
        while (tvConnected) {
            try {
                val bytes = withContext(Dispatchers.IO) { request(address, token, "/screenshot") }
                screen = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            } catch (e: Exception) { status = "Screen preview: " + (e.message ?: "unavailable"); delay(1200) }
            delay(900)
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("KING Remote", style = MaterialTheme.typography.headlineMedium)
        Text("Windows PC and Android TV control over Wi-Fi", style = MaterialTheme.typography.bodyMedium)
        OutlinedTextField(address, { address = it }, Modifier.fillMaxWidth(), label = { Text("Windows PC URL (http://192.168.x.x:8765)") }, singleLine = true)
        OutlinedTextField(token, { token = it }, Modifier.fillMaxWidth(), label = { Text("Receiver access token") }, singleLine = true)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(enabled = !busy && address.startsWith("http") && token.isNotBlank(), onClick = {
                busy = true
                scope.launch {
                    try {
                        val response = withContext(Dispatchers.IO) { request(address, token, "/health").toString(Charsets.UTF_8) }
                        connected = true
                        status = "Connected to Windows receiver. $response"
                    } catch (e: Exception) { connected = false; status = e.message ?: "Connection failed" }
                    busy = false
                }
            }) { Text(if (busy) "Connecting…" else if (connected) "Reconnect" else "Connect") }
            OutlinedButton(onClick = { connected = false; tvConnected = false; screen = null; pcScreen = null; status = "Disconnected." }) { Text("Disconnect") }
        }
        Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { selectedMode = "PC" }, modifier = Modifier.weight(1f)) { Text("PC") }
            Button(onClick = { selectedMode = "TV" }, modifier = Modifier.weight(1f)) { Text("Android TV") }
        }
        if (selectedMode == "PC") {
        Text("Windows PC Control", style = MaterialTheme.typography.titleLarge)
        Text("Mouse, keyboard, media aur power controls. PC par KING Remote receiver chalna zaroori hai.", style = MaterialTheme.typography.bodySmall)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            KeyButton("↑", connected) { pcMove(0, -45) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KeyButton("←", connected, Modifier.weight(1f)) { pcMove(-45, 0) }
            KeyButton("Left Click", connected, Modifier.weight(1f)) { bridgePost("/pc/click", """{"button":"left"}""") }
            KeyButton("→", connected, Modifier.weight(1f)) { pcMove(45, 0) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            KeyButton("↓", connected) { pcMove(0, 45) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KeyButton("Right Click", connected, Modifier.weight(1f)) { bridgePost("/pc/click", """{"button":"right"}""") }
            KeyButton("Scroll ↑", connected, Modifier.weight(1f)) { bridgePost("/pc/scroll", """{"amount":4}""") }
            KeyButton("Scroll ↓", connected, Modifier.weight(1f)) { bridgePost("/pc/scroll", """{"amount":-4}""") }
        }
        OutlinedTextField(pcText, { pcText = it }, Modifier.fillMaxWidth(), label = { Text("PC par type karne ke liye text") })
        Button(enabled = connected && pcText.isNotEmpty(), onClick = {
            bridgePost("/pc/type", org.json.JSONObject().put("text", pcText).toString())
            pcText = ""
        }, modifier = Modifier.fillMaxWidth()) { Text("Send Text to PC") }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KeyButton("Ctrl + C", connected, Modifier.weight(1f)) { bridgePost("/pc/hotkey", """{"keys":["ctrl","c"]}""") }
            KeyButton("Ctrl + V", connected, Modifier.weight(1f)) { bridgePost("/pc/hotkey", """{"keys":["ctrl","v"]}""") }
            KeyButton("Alt + Tab", connected, Modifier.weight(1f)) { bridgePost("/pc/hotkey", """{"keys":["alt","tab"]}""") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KeyButton("Vol −", connected, Modifier.weight(1f)) { pcAction("volume_down") }
            KeyButton("Mute", connected, Modifier.weight(1f)) { pcAction("mute") }
            KeyButton("Vol +", connected, Modifier.weight(1f)) { pcAction("volume_up") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KeyButton("Play / Pause", connected, Modifier.weight(1f)) { pcAction("play_pause") }
            KeyButton("Lock PC", connected, Modifier.weight(1f)) { pcAction("lock") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KeyButton("Sleep", connected, Modifier.weight(1f)) { pcAction("sleep") }
            KeyButton("Restart", connected, Modifier.weight(1f)) { pcAction("restart") }
            KeyButton("Shutdown", connected, Modifier.weight(1f)) { pcAction("shutdown") }
        }
        OutlinedButton(enabled = connected, onClick = { refreshPcScreen() }, modifier = Modifier.fillMaxWidth()) { Text("Refresh PC Screen") }
        pcScreen?.let { Image(it.asImageBitmap(), contentDescription = "Windows PC screenshot", modifier = Modifier.fillMaxWidth().height(190.dp)) }

        }
        if (selectedMode == "TV") {
        Text("Android TV Setup", style = MaterialTheme.typography.titleMedium)

        Button(enabled = connected && !scanning, onClick = { scanTvs() }, modifier = Modifier.fillMaxWidth()) {
            Text(if (scanning) "Scanning Wi-Fi…" else "Scan for TVs automatically")
        }
        if (tvCandidates.isNotEmpty()) {
            Text("Discovered devices", style = MaterialTheme.typography.titleMedium)
            tvCandidates.forEach { candidate ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(candidate.host + ":" + candidate.port, style = MaterialTheme.typography.titleMedium)
                        Text(candidate.label + " • " + candidate.kind, style = MaterialTheme.typography.bodySmall)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(enabled = connected && candidate.kind != "pair", modifier = Modifier.weight(1f), onClick = {
                                bridgePost("/connect_service", """{"host":"${candidate.host}","port":${candidate.port}}""")
                            }) { Text("Connect") }
                            OutlinedButton(enabled = connected && candidate.kind == "pair" && pairingCode.isNotBlank(),
                                modifier = Modifier.weight(1f), onClick = {
                                    bridgePost("/pair_service", """{"host":"${candidate.host}","port":${candidate.port},"code":"${pairingCode}"}""")
                                    pairingCode = ""
                                }) { Text("Pair") }
                        }
                    }
                }
            }
        }

        OutlinedTextField(tvHost, { tvHost = it }, Modifier.fillMaxWidth(), label = { Text("TV IP address or IP:PORT (manual fallback)") }, singleLine = true)
        Text("Modern Android TV: Scan karein, Pairing service par TV code dein, phir Connect karein. Manual mein TV Wireless debugging screen ka IP:PORT likhein; purane ADB devices ke liye sirf IP (port 5555) bhi chalega.", style = MaterialTheme.typography.bodySmall)
        Button(enabled = connected && tvHost.isNotBlank(), onClick = {
            bridgePost("/connect_auto", "{\"host\":\""+tvHost+"\"}")
        }, modifier = Modifier.fillMaxWidth()) { Text("Connect TV") }
        OutlinedTextField(pairingCode, { pairingCode = it }, Modifier.fillMaxWidth(), label = { Text("First-time pairing code (sirf pehli dafa)") }, singleLine = true)
        OutlinedButton(enabled = connected && tvHost.isNotBlank() && pairingCode.isNotBlank(), onClick = {
            bridgePost("/pair_auto", "{\"host\":\""+tvHost+"\",\"code\":\""+pairingCode+"\"}")
            pairingCode = ""
        }, modifier = Modifier.fillMaxWidth()) { Text("First-time Pair & Connect") }
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
            Box(Modifier.fillMaxWidth().height(190.dp).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                val bmp = screen
                if (bmp != null) Image(bmp.asImageBitmap(), contentDescription = "Android TV live screen preview", modifier = Modifier.fillMaxSize())
                else Text("TV screen preview appears here after connection.")
            }
        }
        Text("Remote control", style = MaterialTheme.typography.titleLarge)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { KeyButton("▲", tvConnected) { send("UP") } }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            KeyButton("◀", tvConnected, Modifier.weight(1f)) { send("LEFT") }
            KeyButton("OK", tvConnected, Modifier.weight(1f)) { send("OK") }
            KeyButton("▶", tvConnected, Modifier.weight(1f)) { send("RIGHT") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { KeyButton("▼", tvConnected) { send("DOWN") } }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KeyButton("Back", tvConnected, Modifier.weight(1f)) { send("BACK") }
            KeyButton("Home", tvConnected, Modifier.weight(1f)) { send("HOME") }
            KeyButton("Menu", tvConnected, Modifier.weight(1f)) { send("MENU") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KeyButton("Vol −", tvConnected, Modifier.weight(1f)) { send("VOLUME_DOWN") }
            KeyButton("Mute", tvConnected, Modifier.weight(1f)) { send("MUTE") }
            KeyButton("Vol +", tvConnected, Modifier.weight(1f)) { send("VOLUME_UP") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KeyButton("Play / Pause", tvConnected, Modifier.weight(1f)) { send("PLAY_PAUSE") }
            KeyButton("Power", tvConnected, Modifier.weight(1f)) { send("POWER") }
        }
        Text("TV aur PC same Wi-Fi par hon. Pehli dafa TV par Wireless Debugging pairing code dena zaroori hai.", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun KeyButton(label: String, enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, modifier = modifier.heightIn(min = 44.dp)) { Text(label) }
}
