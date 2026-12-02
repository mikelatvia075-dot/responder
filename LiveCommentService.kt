package com.mike.waautoreply

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * TikTok Live comments are not notifications, they only exist on the screen. This accessibility
 * service watches the TikTok screen, finds new comment lines in the chat area and reads them aloud.
 * It never touches or changes anything in TikTok.
 */
class LiveCommentService : AccessibilityService() {

    private val tiktok = setOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill")
    private val seen = LinkedHashMap<String, Long>()
    private var lastCheck = 0L
    private var lastEvent = 0L
    private var wasLive = false

    private val noise = listOf(
        "follow", "share", "gift", "send", "say hi", "add comment", "comment…", "comment...", "live",
        "viewers", "joined", "ameingia", "shared the live", "followed the host", "tap to", "welcome to",
        "subscribe", "like", "more", "for you", "following", "inbox", "profile", "friends"
    )

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onInterrupt() {}

    private val answerWords = listOf("answer", "accept", "jibu", "pokea", "répondre", "repondre", "responder", "atender", "annehmen", "accetta", "terima")
    private val screens = setOf("com.whatsapp", "com.whatsapp.w4b", "com.android.systemui")

    /** Taps the Answer button of a WhatsApp call (call screen or heads-up notification). */
    fun clickAnswer(): Boolean {
        val roots = ArrayList<AccessibilityNodeInfo>()
        try {
            windows.forEach { w -> w.root?.let { roots.add(it) } }
        } catch (_: Exception) {
        }
        try {
            rootInActiveWindow?.let { roots.add(it) }
        } catch (_: Exception) {
        }
        for (r in roots) {
            if (r.packageName?.toString() !in screens) continue
            val hit = findAnswerNode(r, 0) ?: continue
            var x: AccessibilityNodeInfo? = hit
            while (x != null && !x.isClickable) x = x.parent
            if (x != null && x.performAction(ACTION_CLICK)) return true
        }
        return false
    }

    private fun findAnswerNode(n: AccessibilityNodeInfo, depth: Int): AccessibilityNodeInfo? {
        if (depth > 30) return null
        val t = (n.text ?: n.contentDescription)?.toString()?.lowercase().orEmpty()
        if (t.isNotEmpty() && answerWords.any { t.contains(it) } &&
            !t.contains("decline") && !t.contains("reject") && !t.contains("message")
        ) return n
        for (i in 0 until n.childCount) {
            val c = n.getChild(i) ?: continue
            findAnswerNode(c, depth + 1)?.let { return it }
        }
        return null
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        val ev = e ?: return
        if (ev.packageName?.toString() !in tiktok) return
        val prefs = Prefs(this)
        if (!prefs.readSocial || !prefs.readAloud) return
        if (prefs.headphonesOnly && !SpeechCenter.headphonesConnected(this)) return

        val now = System.currentTimeMillis()
        if (now - lastCheck < 500) return
        lastCheck = now

        val root = try {
            rootInActiveWindow
        } catch (_: Exception) {
            null
        } ?: return
        if (root.packageName?.toString() !in tiktok) return

        // Only a TikTok LIVE screen counts. Captions and comments of normal videos are never read.
        val dm0 = resources.displayMetrics
        if (!isLiveScreen(root, dm0.widthPixels, dm0.heightPixels)) {
            wasLive = false
            return
        }
        // first look at a live screen (or after a pause) = comments already there: remember, do not read
        val quiet = !wasLive || now - lastEvent > 8000
        wasLive = true
        lastEvent = now

        val dm = resources.displayMetrics
        val lines = ArrayList<String>()
        try {
            walk(root, lines, 0, dm.widthPixels, dm.heightPixels)
        } catch (_: Exception) {
        }

        seen.entries.removeAll { now - it.value > 10 * 60_000L }
        val fresh = ArrayList<String>()
        for (l in lines) {
            if (seen.containsKey(l)) continue
            seen[l] = now
            if (!quiet) fresh.add(l)
        }
        while (seen.size > 400) seen.remove(seen.keys.first())

        for (l in fresh.take(4)) {
            SpeechCenter.speak(this, l, LangDetect.detect(l, prefs.langs()))
        }
    }

    private val giftWords = listOf(
        "gift", "zawadi", "cadeau", "regalo", "presente", "geschenk", "礼物", "禮物", "ギフト", "선물", "подар", "hediye", "hadiah"
    )

    /**
     * A live screen has a gift button, or a LIVE badge in the top corner together with a typing box.
     * A normal video (even with the LIVE tab visible) has neither.
     */
    private fun isLiveScreen(root: AccessibilityNodeInfo, w: Int, h: Int): Boolean {
        var gift = false
        var editable = false
        var badge = false
        var count = 0
        val r = Rect()
        fun look(n: AccessibilityNodeInfo, depth: Int) {
            if (depth > 30 || count > 900 || (gift)) return
            count++
            val t = (n.text ?: n.contentDescription)?.toString()?.trim()?.lowercase().orEmpty()
            if (t.isNotEmpty() && t.length < 40) {
                if (giftWords.any { t.contains(it) }) gift = true
                if (t == "live") {
                    n.getBoundsInScreen(r)
                    if (r.centerY() < h * 0.22) badge = true
                }
            }
            if (n.isEditable) editable = true
            for (i in 0 until n.childCount) {
                val c = n.getChild(i) ?: continue
                look(c, depth + 1)
            }
        }
        try {
            look(root, 0)
        } catch (_: Exception) {
        }
        return gift || (badge && editable)
    }

    private fun walk(n: AccessibilityNodeInfo, out: MutableList<String>, depth: Int, w: Int, h: Int) {
        if (depth > 30) return
        val parts = ArrayList<String>()
        val containers = ArrayList<AccessibilityNodeInfo>()
        for (i in 0 until n.childCount) {
            val c = n.getChild(i) ?: continue
            val t = (c.text ?: c.contentDescription)?.toString()?.trim()
            if (!t.isNullOrEmpty() && c.childCount == 0) parts.add(t) else containers.add(c)
        }
        if (parts.isNotEmpty()) {
            val r = Rect()
            n.getBoundsInScreen(r)
            // comments sit in the lower-left part of the live screen
            if (r.centerY() > h * 0.35 && r.centerX() < w * 0.65) {
                val line = parts.joinToString(" ")
                if (isComment(line)) out.add(line)
            }
        }
        for (c in containers) walk(c, out, depth + 1, w, h)
    }

    private fun isComment(s: String): Boolean {
        if (s.length < 3 || s.length > 300) return false
        if (s.none { it.isLetter() }) return false
        val l = s.lowercase()
        if (noise.any { l == it || (it.length > 5 && l.contains(it)) }) return false
        return true
    }

    companion object {
        @Volatile
        var instance: LiveCommentService? = null
    }
}
