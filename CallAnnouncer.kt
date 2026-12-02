package com.mike.waautoreply

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import androidx.core.content.ContextCompat

/** Speaks "Incoming call from <name>" once per ring, in the country's main language. */
object CallAnnouncer {

    private val handler = Handler(Looper.getMainLooper())
    private var ringing = false
    private var announced = false
    private var lastName: String? = null
    private var lastNameAt = 0L
    private var fallback: Runnable? = null

    @Synchronized
    fun onRinging(ctx: Context, number: String?) {
        val app = ctx.applicationContext
        if (!Prefs(app).announceCalls) return
        if (!ringing) {
            ringing = true
            announced = false
        }
        if (announced) return

        if (!number.isNullOrBlank()) {
            cancelFallback()
            announced = true
            val who = lookupName(app, number) ?: freshName() ?: spellNumber(app, number)
            say(app, who)
            return
        }

        val name = freshName()
        if (name != null) {
            cancelFallback()
            announced = true
            say(app, name)
            return
        }

        if (fallback == null) {
            val r = Runnable { onFallback(app) }
            fallback = r
            handler.postDelayed(r, 2500)
        }
    }

    @Synchronized
    private fun onFallback(app: Context) {
        fallback = null
        if (!ringing || announced) return
        announced = true
        say(app, freshName() ?: unknown(app))
    }

    /** Called when the dialer's notification shows who is calling. */
    @Synchronized
    fun noteCallerName(ctx: Context, name: String) {
        val app = ctx.applicationContext
        if (!Prefs(app).announceCalls) return
        lastName = name
        lastNameAt = System.currentTimeMillis()
        if (ringing && !announced) {
            cancelFallback()
            announced = true
            say(app, name)
        }
    }

    /** Normal (non-WhatsApp) call seen only through its notification. */
    fun announceDirect(ctx: Context, who: String) {
        val app = ctx.applicationContext
        if (!Prefs(app).announceCalls) return
        say(app, who)
    }

    /** WhatsApp call: uses the voice chosen under Calls. */
    fun announceWhatsApp(ctx: Context, who: String) {
        val app = ctx.applicationContext
        val prefs = Prefs(app)
        if (!prefs.announceCalls) return
        val lang = prefs.langs().first()
        val spec = SpeechCenter.callSpec(app, lang)
        SpeechCenter.speak(app, ReplyEngine.phrases(lang).wa.format(who), lang, urgent = true, spec = spec)
    }

    @Synchronized
    fun reset() {
        ringing = false
        announced = false
        cancelFallback()
    }

    private fun cancelFallback() {
        fallback?.let { handler.removeCallbacks(it) }
        fallback = null
    }

    private fun freshName(): String? {
        val n = lastName ?: return null
        return if (System.currentTimeMillis() - lastNameAt < 6000) n else null
    }

    private fun unknown(app: Context): String =
        ReplyEngine.phrases(Prefs(app).langs().first()).unknown

    private fun say(app: Context, who: String) {
        val lang = Prefs(app).langs().first()
        SpeechCenter.speak(app, ReplyEngine.phrases(lang).phone.format(who), lang, urgent = true)
    }

    private fun spellNumber(app: Context, number: String): String {
        val digits = number.filter { it.isDigit() }
        return if (digits.isEmpty()) unknown(app) else digits.toList().joinToString(" ")
    }

    private fun lookupName(ctx: Context, number: String): String? {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS)
            != PackageManager.PERMISSION_GRANTED
        ) return null
        return try {
            val uri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)
            )
            ctx.contentResolver.query(
                uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null
            )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        } catch (e: Exception) {
            null
        }
    }
}
