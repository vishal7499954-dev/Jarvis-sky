package com.jarvis.sky

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent

class JarvisAccessibilityService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        AgentStatus.setBlocked(ProtectedApps.isProtected(event?.packageName?.toString()))
    }
    override fun onInterrupt() { AgentStatus.setBlocked(true) }
    override fun onServiceConnected() { AgentStatus.setBlocked(true) }
    override fun onDestroy() {
        AgentStatus.setBlocked(true)
        super.onDestroy()
    }
}
