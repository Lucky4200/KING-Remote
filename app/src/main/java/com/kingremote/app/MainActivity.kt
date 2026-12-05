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
    var pairingPort by rememberSaveable { mutableStateOf("") }
    var connectPort by rememberSaveable { mutableStateOf("") }
    var pairingCode by rememberSaveable { mutableStateOf("") }
    var status by rememberSaveable { mutableStateOf("Enter your Windows PC address and receiver token.") }
    var connected by rememberSaveable { mutableStateOf(false) }
    var screen by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun bridgePost(path: String, body: String) {
        if (!connected) return
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) { request(address, token, path, "POST", body).toString(Charsets.UTF_8) }
                status = result
            } catch (e: Exception) { status = e.message ?: "Request failed" }
        }
    }
    fun discover() {
        if (!connected) return
        scope.launch {
            try { status = withContext(Dispatchers.IO) { request(address, token, "/discover").toString(Charsets.UTF_8) } }
            catch (e: Exception) { status = e.message ?: "Discovery failed" }
        }
    }
    fun send(key: String) {
        if (!connected) return
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    request(address, token, "/key", "POST", "{\"key\":\"$key\"}")
                }
            } catch (e: Exception) { status = e.message ?: "Command failed"; connected = false }
        }
    }

    LaunchedEffect(connected, address, token) {
        while (connected) {
            try {
                val bytes = withContext(Dispatchers.IO) { request(address, token, "/screenshot") }
                screen = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            } catch (e: Exception) { status = "Screen preview: " + (e.message ?: "unavailable"); delay(1200) }
            delay(900)
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("KING Remote", style = MaterialTheme.typography.headlineMedium)
        Text("Android TV control through your Windows PC + ADB", style = MaterialTheme.typography.bodyMedium)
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
            OutlinedButton(onClick = { connected = false; screen = null; status = "Disconnected." }) { Text("Disconnect") }
        }
        Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        Text("TV Wireless Debugging", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(tvHost, { tvHost = it }, Modifier.fillMaxWidth(), label = { Text("TV IP address") }, singleLine = true)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(pairingPort, { pairingPort = it }, Modifier.weight(1f), label = { Text("Pairing port") }, singleLine = true)
            OutlinedTextField(connectPort, { connectPort = it }, Modifier.weight(1f), label = { Text("Connect port") }, singleLine = true)
        }
        OutlinedTextField(pairingCode, { pairingCode = it }, Modifier.fillMaxWidth(), label = { Text("Pairing code") }, singleLine = true)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(enabled = connected, onClick = { discover() }, modifier = Modifier.weight(1f)) { Text("Discover TV") }
            Button(enabled = connected && tvHost.isNotBlank() && pairingPort.toIntOrNull() != null && pairingCode.isNotBlank(), onClick = {
                bridgePost("/pair", "{\"host\":\""+tvHost+"\",\"port\":"+pairingPort+",\"code\":\""+pairingCode+"\"}")
            }, modifier = Modifier.weight(1f)) { Text("Pair TV") }
        }
        Button(enabled = connected && tvHost.isNotBlank() && connectPort.toIntOrNull() != null, onClick = {
            bridgePost("/connect", "{\"host\":\""+tvHost+"\",\"port\":"+connectPort+"}")
        }, modifier = Modifier.fillMaxWidth()) { Text("Connect TV") }
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
            Box(Modifier.fillMaxWidth().height(190.dp).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                val bmp = screen
                if (bmp != null) Image(bmp.asImageBitmap(), contentDescription = "Android TV live screen preview", modifier = Modifier.fillMaxSize())
                else Text("TV screen preview appears here after connection.")
            }
        }
        Text("Remote control", style = MaterialTheme.typography.titleLarge)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { KeyButton("▲", connected) { send("UP") } }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            KeyButton("◀", connected, Modifier.weight(1f)) { send("LEFT") }
            KeyButton("OK", connected, Modifier.weight(1f)) { send("OK") }
            KeyButton("▶", connected, Modifier.weight(1f)) { send("RIGHT") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { KeyButton("▼", connected) { send("DOWN") } }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KeyButton("Back", connected, Modifier.weight(1f)) { send("BACK") }
            KeyButton("Home", connected, Modifier.weight(1f)) { send("HOME") }
            KeyButton("Menu", connected, Modifier.weight(1f)) { send("MENU") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KeyButton("Vol −", connected, Modifier.weight(1f)) { send("VOLUME_DOWN") }
            KeyButton("Mute", connected, Modifier.weight(1f)) { send("MUTE") }
            KeyButton("Vol +", connected, Modifier.weight(1f)) { send("VOLUME_UP") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KeyButton("Play / Pause", connected, Modifier.weight(1f)) { send("PLAY_PAUSE") }
            KeyButton("Power", connected, Modifier.weight(1f)) { send("POWER") }
        }
        Text("Note: Live preview currently refreshes screenshots, not low-latency scrcpy video. Keep the PC and TV on the same trusted Wi-Fi network.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun KeyButton(label: String, enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, modifier = modifier.heightIn(min = 44.dp)) { Text(label) }
}
