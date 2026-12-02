package com.mike.waautoreply

import android.Manifest
import android.app.Notification
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.content.ContextCompat

class WaListener : NotificationListenerService() {

    private class Pending(
        val pkg: String,
        val sender: String,
        var text: String,
        var lang: String,
        var run: Runnable? = null,
        val msgs: MutableList<String> = mutableListOf()
    )

    private lateinit var prefs: Prefs
    private val handler = Handler(Looper.getMainLooper())
    private val lastSeen = HashMap<String, String>()
    private val pending = HashMap<String, Pending>()
    private val whatsapp = setOf("com.whatsapp", "com.whatsapp.w4b")
    private var lastCallSpoken = 0L
    private var lastNoButton = 0L
    private var wakeLock: PowerManager.WakeLock? = null

    /** Keeps the phone's CPU awake while a reply is waiting, so the reply timer still runs when the screen is off. */
    private fun holdAwake(ms: Long) {
        try {
            val wl = wakeLock ?: (getSystemService(POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "jibu:reply").also {
                    it.setReferenceCounted(false)
                    wakeLock = it
                }
            wl.acquire(ms)
        } catch (_: Exception) {
        }
    }

    private fun releaseAwake() {
        if (pending.isNotEmpty()) return
        try {
            wakeLock?.let { if (it.isHeld) it.release() }
        } catch (_: Exception) {
        }
    }

    private val social = mapOf(
        "com.facebook.katana" to "Facebook",
        "com.facebook.lite" to "Facebook",
        "com.instagram.android" to "Instagram",
        "com.zhiliaoapp.musically" to "TikTok",
        "com.ss.android.ugc.trill" to "TikTok",
        "com.twitter.android" to "X",
        "com.google.android.youtube" to "YouTube",
        "com.snapchat.android" to "Snapchat",
        "com.linkedin.android" to "LinkedIn"
    )
    private val commentWords = listOf(
        "comment", "replied to", "maoni", "alijibu", "comentó", "comentario", "commenté",
        "commentaire", "kommentar", "commento", "komentar", "تعليق", "علق", "टिप्पणी"
    )

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        SpeechCenter.init(this)
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        connected = true
        try {
            SpeechCenter.init(this)
            KeepAliveService.start(this)
        } catch (_: Exception) {
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        connected = false
        rebind(this)
    }

    override fun onDestroy() {
        connected = false
        super.onDestroy()
    }

    /** A crash here makes Android stop rebinding the listener, so nothing is allowed to escape. */
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        try {
            handlePosted(sbn)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun handlePosted(sbn: StatusBarNotification) {
        val n = sbn.notification ?: return
        val pkg = sbn.packageName

        // Calls: WhatsApp gets the call voice / assistant, other dialers are only announced
        if (n.category == Notification.CATEGORY_CALL) {
            if (pkg in whatsapp) handleWhatsAppCall(sbn) else handleCall(sbn)
            return
        }

        val appName = social[pkg]
        if (appName != null) {
            handleSocial(sbn, appName)
            return
        }

        if (pkg !in whatsapp) return
        handleWhatsAppMessage(sbn)
    }

    /** When the chat notification disappears the user opened/answered it, so we cancel any waiting reply. */
    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        try {
            handleRemoved(sbn)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun handleRemoved(sbn: StatusBarNotification) {
        val pkg = sbn.packageName
        if (pkg !in whatsapp) return
        lastSeen.remove(sbn.key)
        val title = sbn.notification?.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return
        val key = "$pkg|$title"
        pending.remove(key)?.let { pe ->
            pe.run?.let { handler.removeCallbacks(it) }
            Transcript.add(this, "💬 Auto-reply to ${pe.sender} cancelled: notification was dismissed or opened")
        }
        releaseAwake()
    }

    // ------------------------------------------------------------ WhatsApp messages

    private fun handleWhatsAppMessage(sbn: StatusBarNotification) {
        val n = sbn.notification
        if ((n.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val extras = n.extras
        val sender = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return
        val text = (extras.getCharSequence(Notification.EXTRA_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT))?.toString() ?: return

        // Never read (or answer) "this message was deleted" notices
        if (isDeletion(text)) return

        // Skip WhatsApp's own summary lines and our own messages
        if (sender == "WhatsApp" || sender == "You") return
        if (Regex("^\\d+ new messages?").containsMatchIn(text)) return

        // Skip notification updates we've already handled
        val signature = "$text#${n.`when`}"
        if (lastSeen[sbn.key] == signature) return
        lastSeen[sbn.key] = signature

        val convTitle = extras.getCharSequence("android.conversationTitle")?.toString()
        val isGroup = extras.getBoolean("android.isGroupConversation", false) || convTitle != null
        val groupName = convTitle ?: sender.substringBefore(":").trim()

        // The language is sensed from this message, among the languages of the chosen country
        val lang = LangDetect.detect(text, prefs.langs())

        // 1) Read aloud. Groups are never read unless switched on AND the group is in the chosen list.
        val groupOk = !isGroup || (prefs.readGroups && groupChosen(groupName))
        if (prefs.readAloud && groupOk &&
            (!prefs.headphonesOnly || SpeechCenter.headphonesConnected(this))
        ) {
            val p = ReplyEngine.phrases(lang)
            val spoken = p.says.format(if (isGroup) groupName else sender, text)
            SpeechCenter.speak(this, spoken, lang)
        }

        // 2) Auto-reply: personal chats only. Groups are never auto-replied.
        if (!prefs.autoReply || isGroup) return
        if (!allowed(sender)) return
        schedule(sbn, sender, text, lang)
    }

    private val deletionPhrases = listOf(
        "message was deleted", "deleted this message", "message deleted", "this message was removed",
        "ujumbe huu umefutwa", "umefuta ujumbe", "ujumbe umefutwa", "umefutwa",
        "eliminó este mensaje", "se eliminó este mensaje", "mensaje eliminado",
        "mensagem foi apagada", "apagou esta mensagem", "mensagem apagada",
        "message a été supprimé", "message supprimé", "vous avez supprimé ce message",
        "nachricht wurde gelöscht", "nachricht gelöscht", "du hast diese nachricht gelöscht",
        "messaggio è stato eliminato", "messaggio eliminato", "hai eliminato questo messaggio",
        "pesan ini telah dihapus", "pesan dihapus", "anda menghapus pesan ini",
        "تم حذف هذه الرسالة", "لقد حذفت هذه الرسالة", "यह संदेश हटा दिया गया", "आपने यह संदेश हटाया"
    )

    private fun isDeletion(text: String): Boolean {
        val t = text.lowercase().trim()
        return deletionPhrases.any { t.contains(it) }
    }

    private fun groupChosen(name: String): Boolean {
        val list = prefs.groupList.split(",").map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        if (list.isEmpty()) return false
        val n = name.lowercase()
        return list.any { it == n || n.contains(it) }
    }

    private fun allowed(sender: String): Boolean {
        val list = prefs.whitelist.split(",")
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
        return list.isEmpty() || sender.lowercase() in list
    }

    // ------------------------------------------------------------ delayed auto-reply

    private fun schedule(sbn: StatusBarNotification, sender: String, text: String, lang: String) {
        val key = "${sbn.packageName}|$sender"
        val existing = pending[key]
        if (existing != null) {
            // Several messages in a row: keep the first timer, answer the newest message
            existing.text = text
            existing.lang = lang
            if (existing.msgs.size < 8) existing.msgs.add(text)
            return
        }
        val p = Pending(sbn.packageName, sender, text, lang)
        p.msgs.add(text)
        val run = Runnable { fire(key) }
        p.run = run
        pending[key] = p
        holdAwake(prefs.replyDelayMin * 60_000L + 120_000L)
        handler.postDelayed(run, prefs.replyDelayMin * 60_000L)
    }

    private fun fire(key: String) {
        val p = pending.remove(key) ?: return
        releaseAwake()
        val active = try {
            activeNotifications?.toList()
        } catch (e: Exception) {
            null
        }
        if (active == null) {
            Transcript.add(this, "⚠ Auto-reply to ${p.sender}: cannot read notifications")
            return
        }

        // WhatsApp removes the chat notification once the chat is opened or answered.
        // If it is gone, the message was handled, so we stay silent.
        val current = active.firstOrNull {
            it.packageName == p.pkg &&
                (it.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0 &&
                it.notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() == p.sender
        }
        if (current == null) {
            Transcript.add(this, "💬 No auto-reply to ${p.sender}: message already opened or answered")
            return
        }

        if (!CooldownStore.canReply(key)) {
            Transcript.add(this, "💬 No auto-reply to ${p.sender}: already replied a moment ago")
            return
        }
        if (!AiReplies.hasKey(prefs)) {
            Transcript.add(this, "⚠ No reply to ${p.sender}: add your Groq API key in Jibu so the AI can answer")
            return
        }
        // Every reply is written by the AI. Ask on a background thread, then send from the main thread.
        holdAwake(90_000)
        val texts = ArrayList(p.msgs)
        val app = applicationContext
        Thread {
            var ai: String? = null
            for (attempt in 1..2) {
                ai = try {
                    AiReplies.reply(app, prefs, key, p.sender, texts)
                } catch (e: Exception) {
                    null
                }
                if (ai != null) break
                if (AiReplies.lastError.startsWith("key") || AiReplies.lastError.startsWith("no API key")) break
                try { Thread.sleep(2000) } catch (_: InterruptedException) { }
            }
            val result: String? = ai
            handler.post {
                if (result == null) {
                    Transcript.add(this, "⚠ No reply to ${p.sender}: AI failed (${AiReplies.lastError})")
                } else {
                    deliver(current, p.sender, result, true)
                }
                releaseAwake()
            }
        }.start()
    }

    private fun deliver(current: StatusBarNotification, sender: String, reply: String, ai: Boolean) {
        if (sendReply(current, reply)) {
            Transcript.add(this, "💬 ${if (ai) "AI reply" else "Auto-reply"} sent to $sender: $reply")
        } else {
            Transcript.add(this, "⚠ Auto-reply to $sender: WhatsApp gave no reply button")
        }
    }

    private fun sendReply(sbn: StatusBarNotification, message: String): Boolean {
        val actions = sbn.notification.actions ?: return false
        for (action in actions) {
            val remoteInputs = action.remoteInputs
            if (remoteInputs == null || remoteInputs.isEmpty()) continue

            val intent = Intent()
            val bundle = Bundle()
            for (ri in remoteInputs) bundle.putCharSequence(ri.resultKey, message)
            RemoteInput.addResultsToIntent(remoteInputs, intent, bundle)
            try {
                action.actionIntent.send(this, 0, intent)
            } catch (e: Exception) {
                e.printStackTrace()
                return false
            }
            return true
        }
        return false
    }

    // ------------------------------------------------------------ social media comments

    private fun handleSocial(sbn: StatusBarNotification, appName: String) {
        if (!prefs.readSocial || !prefs.readAloud) return
        val extras = sbn.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = (extras.getCharSequence(Notification.EXTRA_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT))?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return
        val combined = "$title $text".lowercase()
        if (commentWords.none { combined.contains(it) }) return

        val signature = "$title|$text#${sbn.notification.`when`}"
        if (lastSeen[sbn.key] == signature) return
        lastSeen[sbn.key] = signature

        if (prefs.headphonesOnly && !SpeechCenter.headphonesConnected(this)) return
        val lang = LangDetect.detect(combined, prefs.langs())
        SpeechCenter.speak(this, "$appName. $title. $text", lang)
    }

    // ------------------------------------------------------------ calls

    private fun handleWhatsAppCall(sbn: StatusBarNotification) {
        if (!prefs.announceCalls && !prefs.callAssist) return
        val extras = sbn.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim() ?: return
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()

        val combined = "$title $text".lowercase()
        val hasAnswer = CallAssistant.findAnswer(sbn) != null
        val incoming = hasAnswer ||
            combined.contains("incoming") || combined.contains("ringing") || combined.contains("calling")
        if (!incoming) return

        val who = if (title.contains("call", ignoreCase = true) && text.isNotEmpty()) text else title

        if (prefs.callAssist) {
            // The assistant answers quietly: no announcement while it rings. WhatsApp first posts the
            // call notification and then updates it with the Answer button, so wait for that update.
            if (!hasAnswer) {
                val t = System.currentTimeMillis()
                if (t - lastNoButton > 10_000) {
                    lastNoButton = t
                    val titles = sbn.notification.actions?.joinToString { it.title?.toString() ?: "?" } ?: "none"
                    Transcript.add(this, "ℹ Call notification without Answer button (buttons: $titles) — trying to tap Answer")
                    val app = applicationContext
                    handler.postDelayed({ CallAssistant.start(app, null, who) }, 2500)
                }
                return
            }
            val now = System.currentTimeMillis()
            if (now - lastCallSpoken < 8_000) return
            lastCallSpoken = now
            val app = applicationContext
            handler.postDelayed({ CallAssistant.start(app, sbn, who) }, 1200)
            return
        }

        val now = System.currentTimeMillis()
        if (now - lastCallSpoken < 15_000) return
        lastCallSpoken = now
        CallAnnouncer.announceWhatsApp(this, who)
    }

    private fun handleCall(sbn: StatusBarNotification) {
        if (!prefs.announceCalls) return
        val extras = sbn.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim() ?: return
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()

        // Some dialers put "Incoming call" in the title and the name in the text
        val name = if (title.contains("call", ignoreCase = true) && text.isNotEmpty()) text else title

        val hasPhoneState = ContextCompat.checkSelfPermission(
            this, Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED

        // With phone permission the call receiver decides when it is ringing
        if (hasPhoneState) {
            CallAnnouncer.noteCallerName(this, name)
            return
        }

        val combined = "$title $text"
        val incoming = combined.contains("incoming", ignoreCase = true) ||
            combined.contains("ringing", ignoreCase = true)
        if (!incoming) return

        val now = System.currentTimeMillis()
        if (now - lastCallSpoken < 15_000) return
        lastCallSpoken = now

        CallAnnouncer.announceDirect(this, name)
    }

    companion object {
        /** True while Android has the listener bound. Granted permission alone does not mean it is running. */
        @Volatile
        var connected = false

        private var lastToggle = 0L

        /** Asks Android to bind the listener again (needed after the phone's cleaner killed it). */
        fun rebind(ctx: Context) {
            val cn = ComponentName(ctx, WaListener::class.java)
            try {
                // Disabling and re-enabling the component is the reliable way to force a fresh bind
                val now = System.currentTimeMillis()
                if (!connected && now - lastToggle > 30_000L) {
                    lastToggle = now
                    val pm = ctx.packageManager
                    pm.setComponentEnabledSetting(
                        cn, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP
                    )
                    pm.setComponentEnabledSetting(
                        cn, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP
                    )
                }
            } catch (_: Exception) {
            }
            try {
                NotificationListenerService.requestRebind(cn)
            } catch (_: Exception) {
            }
        }
    }
}
