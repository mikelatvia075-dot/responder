package com.mike.waautoreply

object CooldownStore {
    private val last = mutableMapOf<String, Long>()

    // Returns true (and starts a new window) if we may reply to this chat now.
    @Synchronized
    fun canReply(key: String, windowMs: Long = 90_000L): Boolean {
        val now = System.currentTimeMillis()
        if (now - (last[key] ?: 0L) < windowMs) return false
        last[key] = now
        return true
    }
}
