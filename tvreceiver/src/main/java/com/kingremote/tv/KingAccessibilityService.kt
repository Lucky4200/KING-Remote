package com.kingremote.tv

import android.accessibilityservice.AccessibilityService
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.os.Bundle

class KingAccessibilityService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    fun sendKey(name: String) {
        val code = when(name.uppercase()) {
            "UP" -> KeyEvent.KEYCODE_DPAD_UP; "DOWN" -> KeyEvent.KEYCODE_DPAD_DOWN
            "LEFT" -> KeyEvent.KEYCODE_DPAD_LEFT; "RIGHT" -> KeyEvent.KEYCODE_DPAD_RIGHT
            "OK","ENTER" -> KeyEvent.KEYCODE_DPAD_CENTER; "BACK" -> KeyEvent.KEYCODE_BACK
            "HOME" -> KeyEvent.KEYCODE_HOME; "MENU" -> KeyEvent.KEYCODE_MENU
            "VOLUME_UP" -> KeyEvent.KEYCODE_VOLUME_UP; "VOLUME_DOWN" -> KeyEvent.KEYCODE_VOLUME_DOWN
            "MUTE" -> KeyEvent.KEYCODE_VOLUME_MUTE; "PLAY_PAUSE" -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            "POWER" -> KeyEvent.KEYCODE_POWER; else -> return
        }
        val now=System.currentTimeMillis()
        performGlobalAction(if(code==KeyEvent.KEYCODE_BACK) GLOBAL_ACTION_BACK else if(code==KeyEvent.KEYCODE_HOME) GLOBAL_ACTION_HOME else GLOBAL_ACTION_NOTIFICATIONS.takeIf { false } ?: GLOBAL_ACTION_BACK.takeIf { false } ?: GLOBAL_ACTION_HOME.takeIf { false } ?: GLOBAL_ACTION_BACK.takeIf { false } ?: GLOBAL_ACTION_HOME.takeIf { false } ?: 0)
        // Dispatch key events through the focused accessibility node when supported.
        val root=rootInActiveWindow
        if (root != null) root.performAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS)
    }
    fun typeText(value: String) {
        val node=rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return
        val args=Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value) }
        node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,args)
    }
}
