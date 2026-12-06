package com.kingremote.app

import android.graphics.BitmapFactory
import android.os.Bundle
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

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
    var selectedDevice by rememberSaveable { mutableStateOf("HOME") }
    var selectedTab by rememberSaveable { mutableStateOf("GUIDE") }
    val context = androidx.compose.ui.platform.LocalContext.current
    val networkLabel = remember {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        when {
            caps == null -> "Offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi / Hotspot"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile data"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet / LAN"
            else -> "Other network"
        }
    }
    var address by rememberSaveable { mutableStateOf("http://") }
    var token by rememberSaveable { mutableStateOf("") }
    var tvHost by rememberSaveable { mutableStateOf("") }
    var scanResults by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var scanning by remember { mutableStateOf(false) }
    var pairingCode by rememberSaveable { mutableStateOf("") }
    var status by rememberSaveable { mutableStateOf("Enter your Windows PC address and receiver token.") }
    var connected by rememberSaveable { mutableStateOf(false) }
    var tvConnected by rememberSaveable { mutableStateOf(false) }
    var screen by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var pcScreen by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var pcText by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun bridgePost(path: String, body: String) {
        if (!connected) return
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) { request(address, token, path, "POST", body).toString(Charsets.UTF_8) }
                status = result
                if (path == "/connect_auto" || path == "/pair_auto" || path == "/connect") {
                    tvConnected = org.json.JSONObject(result).optBoolean("ok", false)
                }
            } catch (e: Exception) {
                status = e.message ?: "Request failed"
                if (path == "/connect_auto" || path == "/pair_auto" || path == "/connect") tvConnected = false
            }
        }
    }
    fun discover() {
        if (!connected) {
            status = "Pehle Windows PC par KING Remote Receiver connect karein."
            return
        }
        scanning = true
        scanResults = emptyList()
        scope.launch {
            try {
                val raw = withContext(Dispatchers.IO) { request(address, token, "/discover").toString(Charsets.UTF_8) }
                val json = org.json.JSONObject(raw)
                if (!json.optBoolean("ok", false)) {
                    status = json.optString("raw").ifBlank { "TV discovery failed. PC par ADB Platform Tools check karein." }
                } else {
                    val services = json.optJSONArray("services")
                    val found = mutableListOf<Pair<String, String>>()
                    if (services != null) {
                        for (i in 0 until services.length()) {
                            val item = services.optJSONObject(i) ?: continue
                            val endpoint = item.optString("endpoint")
                            val service = item.optString("service")
                            if (endpoint.isNotBlank() && (service.contains("_adb-tls-connect._tcp") || service.contains("_adb-tls-pairing._tcp") || service.contains("TCP/IP"))) {
                                val host = endpoint.substringBeforeLast(":")
                                if (host.isNotBlank() && found.none { it.first == host }) found.add(host to service)
                            }
                        }
                    }
                    scanResults = found
                    status = if (found.isEmpty()) {
                        "Koi Android TV nahi mila. TV aur PC same Wi-Fi par hon; TV par Wireless Debugging ON karein."
                    } else {
                        "${found.size} TV service(s) mili. Apna TV select karein."
                    }
                }
            } catch (e: Exception) {
                status = "Scan error: " + (e.message ?: "Discovery failed")
            } finally {
                scanning = false
            }
        }
    }
    fun pcMove(dx: Int, dy: Int) {
        bridgePost("/pc/mouse", """{"dx":$dx,"dy":$dy}""")
    }
    fun pcTap(x: Float, y: Float) {
        bridgePost("/pc/tap", org.json.JSONObject().put("x", x.coerceIn(0f, 1f)).put("y", y.coerceIn(0f, 1f)).toString())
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
            } catch (e: Exception) { status = e.message ?: "TV command failed"; tvConnected = false }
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
    LaunchedEffect(connected, address, token) {
        while (connected) {
            try {
                val bytes = withContext(Dispatchers.IO) { request(address, token, "/pc/screenshot") }
                pcScreen = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            } catch (_: Exception) { }
            delay(650)
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("KING Remote", style = MaterialTheme.typography.headlineMedium)
        Text("Screen sharing and touch control • Local network", style = MaterialTheme.typography.bodyMedium)
        Text("Network: $networkLabel", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("HOME" to "Home", "TV" to "Android TV", "PC" to "Windows PC", "PHONE" to "Android Phone").forEach { (id, title) ->
                Button(onClick = { selectedDevice = id; selectedTab = "GUIDE" }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp, vertical = 10.dp)) { Text(title, style = MaterialTheme.typography.labelSmall) }
            }
        }
        if (selectedDevice == "HOME") {
            Text("Choose a device", style = MaterialTheme.typography.titleLarge)
            Text("Har device ka apna setup aur connect section hai.", style = MaterialTheme.typography.bodySmall)
            listOf("TV" to "Android TV", "PC" to "Windows PC", "PHONE" to "Android Phone").forEach { (id, title) ->
                OutlinedButton(onClick = { selectedDevice = id; selectedTab = "GUIDE" }, modifier = Modifier.fillMaxWidth()) { Text("$title  •  Setup & Connect") }
            }
            Text("Same Wi-Fi, phone hotspot ya PC hotspot use karein. Internet zaroori nahi; devices ek hi local network par hon.", style = MaterialTheme.typography.bodySmall)
        }
        if (selectedDevice == "PC") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { selectedTab = "GUIDE" }, modifier = Modifier.weight(1f)) { Text("Setup Guide") }
                Button(onClick = { selectedTab = "CONNECT" }, modifier = Modifier.weight(1f)) { Text("Scan & Connect") }
            }
            if (selectedTab == "GUIDE") {
                Text("Windows PC setup", style = MaterialTheme.typography.titleLarge)
                Text("1. PC aur phone ko same Wi-Fi / hotspot par rakhein.\n2. Windows receiver folder mein START KING REMOTE.bat chalayein.\n3. Receiver par dikhaya gaya PC IP, port 8765 aur 6-digit PIN yahan enter karein.\n4. Windows Firewall par Private network access allow karein.", style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (selectedDevice == "TV") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { selectedTab = "GUIDE" }, modifier = Modifier.weight(1f)) { Text("Setup Guide") }
                Button(onClick = { selectedTab = "CONNECT" }, modifier = Modifier.weight(1f)) { Text("Scan & Connect") }
            }
            if (selectedTab == "GUIDE") Text("Android TV setup", style = MaterialTheme.typography.titleLarge)
            if (selectedTab == "GUIDE") Text("1. TV par Settings > About > Build number ko 7 dafa press karein.\n2. Developer options mein Wireless debugging ON karein.\n3. Phone aur TV same Wi-Fi / hotspot par hon.\n4. TV ka IP address aur pairing code note karein.\n5. Pehli pairing ke baad TV ka connect port use hota hai.", style = MaterialTheme.typography.bodyMedium)
        }
        if (selectedDevice == "PHONE") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { selectedTab = "GUIDE" }, modifier = Modifier.weight(1f)) { Text("Setup Guide") }
                OutlinedButton(onClick = { selectedTab = "CONNECT" }, modifier = Modifier.weight(1f)) { Text("Scan & Connect") }
            }
            if (selectedTab == "GUIDE") {
                Text("Android Phone setup", style = MaterialTheme.typography.titleLarge)
                Text("1. Doosre Android phone par Developer options enable karein.\n2. Android 11+ par Wireless debugging ON karein.\n3. Pairing code aur pairing port se pehli dafa pair karein.\n4. Phir Wireless debugging screen par listed IP:port se connect karein.\n5. Dono phones same Wi-Fi / hotspot par hon.", style = MaterialTheme.typography.bodyMedium)
                Text("Note: Is build mein native Android-to-Android ADB pairing aur live phone screen stream abhi available nahi; yeh guide connection setup batati hai.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            } else {
                Text("Phone discovery / native wireless ADB is not yet connected in this build.", style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (selectedDevice == "PC" && selectedTab == "CONNECT") {
        OutlinedTextField(address, { address = it }, Modifier.fillMaxWidth(), label = { Text("Windows PC URL (http://192.168.x.x:8765)") }, singleLine = true)
        OutlinedTextField(token, { token = it }, Modifier.fillMaxWidth(), label = { Text("6-digit PC connection PIN") }, singleLine = true)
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
        pcScreen?.let { bmp ->
            Image(
                bmp.asImageBitmap(),
                contentDescription = "Windows PC live screen - tap to click",
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxWidth().height(220.dp).pointerInput(bmp.width, bmp.height) {
                    detectTapGestures { point -> pcTap(point.x / size.width, point.y / size.height) }
                }
            )
        }

        }
        if (selectedDevice == "TV" && selectedTab == "CONNECT") {
        Text("TV Wireless Debugging", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(tvHost, { tvHost = it }, Modifier.fillMaxWidth(), label = { Text("TV IP address") }, singleLine = true)
        Text("TV aur PC same Wi-Fi par rakhein. TV par Developer options > Wireless debugging ON karein.", style = MaterialTheme.typography.bodySmall)
        OutlinedButton(enabled = connected && !scanning, onClick = { discover() }, modifier = Modifier.fillMaxWidth()) {
            Text(if (scanning) "Scanning network…" else "Scan TVs on Wi-Fi")
        }
        if (scanResults.isNotEmpty()) {
            Text("Discovered TVs", style = MaterialTheme.typography.titleSmall)
            scanResults.forEach { (host, service) ->
                OutlinedButton(onClick = { tvHost = host }, modifier = Modifier.fillMaxWidth()) {
                    Text("$host  •  $service")
                }
            }
        }
        Button(enabled = connected && tvHost.isNotBlank(), onClick = {
            bridgePost("/connect_auto", org.json.JSONObject().put("host", tvHost.trim()).toString())
        }, modifier = Modifier.fillMaxWidth()) { Text("Connect TV") }
        OutlinedTextField(pairingCode, { pairingCode = it }, Modifier.fillMaxWidth(), label = { Text("First-time pairing code (sirf pehli dafa)") }, singleLine = true)
        OutlinedButton(enabled = connected && tvHost.isNotBlank() && pairingCode.isNotBlank(), onClick = {
            bridgePost("/pair_auto", org.json.JSONObject().put("host", tvHost.trim()).put("code", pairingCode.trim()).toString())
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
        Text("Note: TV preview is currently screenshot-based through the Windows ADB bridge; native low-latency scrcpy streaming is not yet enabled.", style = MaterialTheme.typography.bodySmall)
        }
        }

    }
}

@Composable
private fun KeyButton(label: String, enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, modifier = modifier.heightIn(min = 44.dp)) { Text(label) }
}
