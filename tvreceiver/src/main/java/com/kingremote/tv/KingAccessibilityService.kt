package com.kingremote.tv

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class KingAccessibilityService : AccessibilityService() {
    companion object { @Volatile var instance: KingAccessibilityService? = null }
    override fun onServiceConnected() { super.onServiceConnected(); instance=this }
    override fun onDestroy() { if(instance===this) instance=null; super.onDestroy() }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    fun sendKey(name: String) {
        when(name.uppercase()) {
            "BACK" -> performGlobalAction(GLOBAL_ACTION_BACK)
            "HOME" -> performGlobalAction(GLOBAL_ACTION_HOME)
            "UP" -> swipe(0f, -0.16f)
            "DOWN" -> swipe(0f, 0.16f)
            "LEFT" -> swipe(-0.16f, 0f)
            "RIGHT" -> swipe(0.16f, 0f)
            "OK", "ENTER" -> tap()
            "MENU" -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
            "VOLUME_UP" -> tapAt(0.94f,0.45f)
            "VOLUME_DOWN" -> tapAt(0.94f,0.55f)
            "MUTE", "PLAY_PAUSE", "POWER" -> tap()
        }
    }
    private fun tap() = tapAt(0.5f,0.5f)
    private fun tapAt(x:Float,y:Float) {
        val dm=resources.displayMetrics
        val p=Path().apply { moveTo(dm.widthPixels*x,dm.heightPixels*y) }
        val g=GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(p,0,80)).build()
        dispatchGesture(g,null,null)
    }
    private fun swipe(dx:Float,dy:Float) {
        val dm=resources.displayMetrics; val cx=dm.widthPixels/2f; val cy=dm.heightPixels/2f
        val p=Path().apply { moveTo(cx,cy); lineTo(cx+dx*dm.widthPixels,cy+dy*dm.heightPixels) }
        val g=GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(p,0,180)).build()
        dispatchGesture(g,null,null)
    }
    fun typeText(value:String) {
        val node=rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return
        val args=Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,value) }
        node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,args)
    }
}
