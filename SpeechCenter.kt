package com.mike.waautoreply

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import java.util.ArrayDeque
import java.util.Locale
import java.util.UUID

/**
 * One shared text-to-speech engine for the whole app. It is used by the notification listener,
 * the call receiver and the call assistant, so it keeps working when the app screen is closed.
 * Messages are queued and spoken one at a time in the language that was detected for them.
 */
object SpeechCenter {

    private class Item(
        val text: String,
        val lang: String,
        val spec: String?,
        val comm: Boolean,
        val id: String,
        val done: (() -> Unit)?
    )

    private val main = Handler(Looper.getMainLooper())
    private val queue = ArrayDeque<Item>()
    private val readyCallbacks = ArrayList<() -> Unit>()
    private val doneCallbacks = HashMap<String, () -> Unit>()

    private var tts: TextToSpeech? = null
    private var appContext: Context? = null
    private var ready = false
    private var starting = false
    private var speaking = false
    private var speakStartedAt = 0L
    private var player: MediaPlayer? = null
    private var currentId: String? = null

    private fun runMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post { block() }
    }

    private fun finished(id: String?) {
        speaking = false
        if (id != null) doneCallbacks.remove(id)?.invoke()
        pump()
    }

    private val listener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) {}

        override fun onDone(utteranceId: String?) {
            runMain { finished(utteranceId) }
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) {
            runMain { finished(utteranceId) }
        }
    }

    fun init(context: Context, onReady: (() -> Unit)? = null) {
        runMain {
            val app = context.applicationContext
            appContext = app
            if (ready) {
                onReady?.invoke()
            } else {
                if (onReady != null) readyCallbacks.add(onReady)
                if (!starting) {
                    starting = true
                    tts = TextToSpeech(app) { status ->
                        runMain {
                            starting = false
                            if (status == TextToSpeech.SUCCESS) {
                                ready = true
                                tts?.setOnUtteranceProgressListener(listener)
                                val callbacks = ArrayList(readyCallbacks)
                                readyCallbacks.clear()
                                callbacks.forEach { it() }
                                pump()
                            } else {
                                tts = null
                            }
                        }
                    }
                }
            }
        }
    }

    /** Re-create the engine (used after the user installs new voices). */
    fun restart(context: Context, onReady: (() -> Unit)? = null) {
        runMain {
            try {
                tts?.stop()
                tts?.shutdown()
            } catch (_: Exception) {
            }
            tts = null
            ready = false
            starting = false
            speaking = false
            init(context, onReady)
        }
    }

    fun isReady(): Boolean = ready

    /**
     * Voice for WhatsApp calls: the one chosen under Calls, otherwise automatically a woman's voice.
     */
    fun callSpec(context: Context, lang: String): String? {
        val p = Prefs(context)
        if (lang == p.langs().first() && p.callVoice.isNotEmpty()) return p.callVoice
        val cc = p.countryObj()?.code ?: ""
        if (p.azureOn()) {
            AzureVoices.profiles(lang, VoiceCatalog.WOMEN, cc).firstOrNull()?.let { return it.spec() }
        }
        return VoiceCatalog.profiles(VoiceCatalog.voicesFor(voices(), lang, cc), VoiceCatalog.WOMEN)
            .firstOrNull()?.spec()
    }

    fun voices(): List<Voice> {
        return try {
            tts?.voices?.toList() ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    /**
     * @param lang   language of the text (en, sw, fr …) — picks the saved voice for that language
     * @param spec   optional voice override "voiceName|pitch|rate" (used for WhatsApp calls)
     * @param comm   play through the call audio stream (used while the call assistant talks)
     * @param onDone called when this text has finished being spoken
     */
    fun speak(
        context: Context,
        text: String,
        lang: String,
        urgent: Boolean = false,
        spec: String? = null,
        comm: Boolean = false,
        onDone: (() -> Unit)? = null
    ) {
        runMain {
            init(context)
            val clean = text.trim().take(400)
            if (clean.isNotEmpty()) {
                if (urgent) {
                    queue.clear()
                    stopPlayer()
                    try {
                        tts?.stop()
                    } catch (_: Exception) {
                    }
                    speaking = false
                }
                while (queue.size >= 6) queue.poll()
                queue.add(Item(clean, lang, spec, comm, UUID.randomUUID().toString(), onDone))
                pump()
            }
        }
    }

    private fun pump() {
        if (!ready) return
        val t = tts ?: return
        val ctx = appContext ?: return
        if (speaking && System.currentTimeMillis() - speakStartedAt > 60_000) speaking = false
        if (speaking) return
        val item = queue.poll() ?: return

        speaking = true
        speakStartedAt = System.currentTimeMillis()
        currentId = item.id
        item.done?.let { doneCallbacks[item.id] = it }
        val prefs = Prefs(ctx)
        val az = azureVoiceOf(prefs, item)
        if (az != null) speakAzure(ctx, prefs, item, az) else speakPhone(item)
    }

    private fun azureVoiceOf(p: Prefs, item: Item): String? {
        if (!p.azureOn()) return null
        var spec = item.spec ?: p.voiceFor(item.lang)
        if (spec.isBlank()) {
            // no voice chosen yet: use the first online woman's voice of this language
            val cc = p.countryObj()?.code ?: ""
            spec = AzureVoices.profiles(item.lang, VoiceCatalog.WOMEN, cc).firstOrNull()?.spec() ?: return null
        }
        if (!spec.startsWith("az:")) return null
        return spec.substringBefore("|").removePrefix("az:")
    }

    private fun usageFor(item: Item): Int {
        val ctx = appContext
        return if (item.comm && ctx != null && Prefs(ctx).callRoute == 1)
            AudioAttributes.USAGE_VOICE_COMMUNICATION
        else AudioAttributes.USAGE_MEDIA
    }

    private fun stopPlayer() {
        currentId = null
        player?.let {
            try {
                it.stop()
            } catch (_: Exception) {
            }
            try {
                it.release()
            } catch (_: Exception) {
            }
        }
        player = null
    }

    private fun releasePlayer(mp: MediaPlayer) {
        try {
            mp.release()
        } catch (_: Exception) {
        }
        if (player === mp) player = null
    }

    private fun speakAzure(ctx: Context, p: Prefs, item: Item, voice: String) {
        val key = p.azureKey
        val region = p.azureRegion
        val parsed = VoiceCatalog.parse(item.spec ?: p.voiceFor(item.lang))
        val ratePct = ((parsed?.third ?: 100) * p.rate / 100) - 100
        Thread {
            val file = AzureVoices.synthesize(ctx, key, region, voice, item.text, ratePct)
            runMain {
                if (currentId != item.id) return@runMain
                if (file == null) {
                    Transcript.add(ctx, "⚠ Online voice failed: ${AzureVoices.lastError} — using the phone voice")
                    speakPhone(item)
                } else {
                    playFile(file, item)
                }
            }
        }.start()
    }

    private fun playFile(file: java.io.File, item: Item) {
        val mp = MediaPlayer()
        player = mp
        try {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(usageFor(item))
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            mp.setDataSource(file.absolutePath)
            mp.setVolume(1f, 1f)
            mp.setOnCompletionListener {
                releasePlayer(mp)
                finished(item.id)
            }
            mp.setOnErrorListener { _, _, _ ->
                releasePlayer(mp)
                speakPhone(item)
                true
            }
            mp.setOnPreparedListener { it.start() }
            mp.prepareAsync()
        } catch (e: Exception) {
            releasePlayer(mp)
            speakPhone(item)
        }
    }

    private fun speakPhone(item: Item) {
        val t = tts
        val ctx = appContext
        if (t == null || ctx == null) {
            finished(item.id)
            return
        }
        applyVoice(t, Prefs(ctx), item)
        try {
            t.setAudioAttributes(
                AudioAttributes.Builder()
                    // Call speech goes out loud so the caller's side can pick it up (route set in the app)
                    .setUsage(usageFor(item))
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
        } catch (_: Exception) {
        }
        val params = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f) }
        val result = t.speak(item.text, TextToSpeech.QUEUE_FLUSH, params, item.id)
        if (result != TextToSpeech.SUCCESS) finished(item.id)
    }

    private fun applyVoice(t: TextToSpeech, p: Prefs, item: Item) {
        val spec = item.spec ?: p.voiceFor(item.lang)
        val parsed = VoiceCatalog.parse(spec)
        var chosen = false
        if (parsed != null && parsed.first.isNotEmpty()) {
            try {
                val v = t.voices?.firstOrNull { it.name == parsed.first }
                if (v != null) {
                    t.setVoice(v)
                    chosen = true
                }
            } catch (_: Exception) {
            }
        }
        if (!chosen) {
            val cc = p.countryObj()?.code ?: ""
            var r = t.setLanguage(Locale(item.lang, cc))
            if (r < 0) r = t.setLanguage(Locale(item.lang))
            if (r < 0) t.setLanguage(Locale.US)
        }
        val vp = parsed?.second ?: 100
        val vr = parsed?.third ?: 100
        t.setPitch((vp * p.pitch / 10000f).coerceIn(0.4f, 2f))
        t.setSpeechRate((vr * p.rate / 10000f).coerceIn(0.4f, 2f))
    }

    fun headphonesConnected(context: Context): Boolean {
        val am = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        return am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }
    }
}
