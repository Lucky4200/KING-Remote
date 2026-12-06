package com.kingremote.tv

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.os.Build
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import fi.iki.elonen.NanoHTTPD
import org.json.JSONObject
import java.net.NetworkInterface
import java.security.SecureRandom

class TvServerService : Service() {
    companion object { const val ACTION_SCREEN="screen"; private var server: TvHttp?=null; var token:String="" }
    override fun onBind(intent:Intent?):IBinder?=null
    override fun onCreate() { super.onCreate(); startForeground(8766, notification()); if(server==null) { token=token.ifBlank { (1..6).map { "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"[SecureRandom().nextInt(32)] }.joinToString("") }; server=TvHttp().also { try { it.start(NanoHTTPD.SOCKET_READ_TIMEOUT,false) } catch (_:Exception) {} } } }
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int { return START_STICKY }
    override fun onDestroy(){ server?.stop();server=null;super.onDestroy() }
    private fun notification():Notification {
        val nm=getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if(Build.VERSION.SDK_INT>=26) nm.createNotificationChannel(NotificationChannel("king_tv","KING TV Receiver",NotificationManager.IMPORTANCE_LOW))
        return if(Build.VERSION.SDK_INT>=26) Notification.Builder(this,"king_tv").setContentTitle("KING TV Receiver active").setContentText("Waiting for your phone on local Wi-Fi").setSmallIcon(android.R.drawable.ic_menu_view).build() else Notification.Builder(this).setContentTitle("KING TV Receiver active").setSmallIcon(android.R.drawable.ic_menu_view).build()
    }
    private inner class TvHttp: NanoHTTPD(8766) {
        override fun serve(session:IHTTPSession):Response {
            val path=session.uri
            if(path=="/health") return newFixedLengthResponse(Response.Status.OK,"application/json",JSONObject().put("ok",true).put("name","KING TV Receiver").put("token",token).toString())
            if(session.headers["x-king-token"]!=token) return newFixedLengthResponse(Response.Status.UNAUTHORIZED,"application/json","{\"ok\":false,\"error\":\"Pairing token required\"}")
            return try {
                val body=HashMap<String,String>(); if(session.method==Method.POST) session.parseBody(body)
                val json=JSONObject(body["postData"] ?: "{}")
                when(path) {
                    "/key" -> { val svc=KingServiceHolder.instance; svc?.sendKey(json.optString("key")); newFixedLengthResponse("{\"ok\":true}") }
                    "/text" -> { KingServiceHolder.instance?.typeText(json.optString("text")); newFixedLengthResponse("{\"ok\":true}") }
                    "/screen" -> newFixedLengthResponse(Response.Status.NOT_IMPLEMENTED,"application/json","{\"ok\":false,\"error\":\"Screen capture permission pipeline is not enabled in this build\"}")
                    else -> newFixedLengthResponse(Response.Status.NOT_FOUND,"application/json","{\"ok\":false}")
                }
            } catch(e:Exception) { newFixedLengthResponse(Response.Status.BAD_REQUEST,"application/json",JSONObject().put("ok",false).put("error",e.message).toString()) }
        }
    }
}
