package com.jarvis.sky

import java.util.concurrent.atomic.AtomicBoolean

object AgentStatus {
    private val blocked = AtomicBoolean(true)
    fun setBlocked(value: Boolean) = blocked.set(value)
    fun isAutomationBlocked(): Boolean = blocked.get()
}
