package com.kingremote.tv

import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.wifi.WifiManager
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.view.Gravity
import android.graphics.Color
import java.net.Inet4Address
import java.net.NetworkInterface

class MainActivity : ComponentActivity() {
    private lateinit var info: TextView
    private val projection = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            startService(Intent(this, TvServerService::class.java).setAction(TvServerService.ACTION_SCREEN).putExtra("resultCode", result.resultCode).putExtra("data", result.data))
            info.text = "Screen sharing permission granted.\n" + info.text
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(32,24,32,24); setBackgroundColor(Color.rgb(18,25,38)) }
        info = TextView(this).apply { textSize=20f; setTextColor(Color.WHITE); gravity=Gravity.CENTER; text="KING TV Receiver\nStarting server…" }
        val start = Button(this).apply { text="Start / Restart TV Receiver"; setOnClickListener { startService(Intent(this@MainActivity,TvServerService::class.java)); refresh() } }
        val screen = Button(this).apply { text="Enable TV Screen Sharing"; setOnClickListener {
            val mgr=getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projection.launch(mgr.createScreenCaptureIntent())
        } }
        val access = Button(this).apply { text="Enable Remote Input Access"; setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } }
        layout.addView(info); layout.addView(start); layout.addView(screen); layout.addView(access)
        setContentView(layout)
        startService(Intent(this,TvServerService::class.java))
        refresh()
    }
    private fun refresh() {
        val ip = try { NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }.firstOrNull { !it.isLoopbackAddress && it is Inet4Address }?.hostAddress ?: "Find TV IP in Wi-Fi settings" } catch (_:Exception) { "Find TV IP in Wi-Fi settings" }
        info.text = "KING TV Receiver\n\nTV address: $ip:8766\n\nOpen KING Remote on your phone and enter this address. Keep both devices on the same Wi-Fi.\n\nFor key/text control, enable KING Remote under Accessibility. Screen sharing requires the TV's one-time permission."
    }
}
