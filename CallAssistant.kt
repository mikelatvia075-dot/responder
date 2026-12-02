package com.mike.waautoreply

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.notification.StatusBarNotification
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Conversation log shown in the app (what the caller said and what the assistant answered). */
object Transcript {
    fun add(ctx: Context, line: String) {
        val p = Prefs(ctx)
        val stamp = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
        val lines = p.callLog.split("\n").filter { it.isNotBlank() } + "$stamp  $line"
        p.callLog = lines.takeLast(40).joinToString("\n")
    }

    fun clear(ctx: Context) {
        Prefs(ctx).callLog = ""
    }
}

/**
 * EXPERIMENTAL. Answers a WhatsApp call from its notification, switches on the speaker, greets the
 * caller with the chosen voice and tries to listen and answer with the microphone.
 *
 * Android does not let apps read or inject WhatsApp's call audio, so this works acoustically
 * (speaker -> caller's side hears it through the mic). Many phones will not let a second app
 * use the microphone during a WhatsApp call; if nothing is heard, the assistant says the user is busy.
 */
object CallAssistant {

    private val main = Handler(Looper.getMainLooper())
    private var app: Context? = null
    private var active = false
    private var turns = 0
    private var misses = 0
    private var callId = 0
    private var startedAt = 0L
    private var busyRetries = 0
    private var who = ""
    private var recognizer: SpeechRecognizer? = null
    private var savedMusic = -1
    private var savedVoice = -1
    private val keepSpeaker = object : Runnable {
        override fun run() {
            if (!active) return
            speaker(true)
            main.postDelayed(this, 3000)
        }
    }

    private val answerWords = listOf(
        "answer", "accept", "jibu", "pokea", "répondre", "repondre", "responder", "atender",
        "contestar", "annehmen", "accetta", "rispondi", "terima", "angkat", "जवाब", "رد"
    )

    /**
     * The Answer button of a call notification. Older notifications keep it in the action list; newer
     * WhatsApp versions use Android's call style, which keeps it in the extras instead.
     */
    fun findAnswer(sbn: StatusBarNotification): PendingIntent? {
        val n = sbn.notification ?: return null
        n.actions?.firstOrNull { a ->
            val t = a.title?.toString()?.lowercase().orEmpty()
            answerWords.any { t.contains(it) } && !t.contains("decline")
        }?.actionIntent?.let { return it }
        return try {
            if (Build.VERSION.SDK_INT >= 33) n.extras.getParcelable("android.answerIntent", PendingIntent::class.java)
            else @Suppress("DEPRECATION") n.extras.getParcelable<PendingIntent>("android.answerIntent")
        } catch (e: Exception) {
            null
        }
    }

    private fun connected(a: Context): Boolean {
        val am = a.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        return am.mode == AudioManager.MODE_IN_COMMUNICATION || am.mode == AudioManager.MODE_IN_CALL
    }

    fun start(ctx: Context, sbn: StatusBarNotification?, caller: String) {
        val a = ctx.applicationContext
        val prefs = Prefs(a)
        if (!prefs.callAssist) return
        if (active) {
            // a new ring while an old call is still marked active means the old call is over
            if (System.currentTimeMillis() - startedAt < 12_000) return
            finish("new call")
        }
        val answer = sbn?.let { findAnswer(it) }
        val tapper = LiveCommentService.instance
        if (answer == null && tapper == null) {
            Transcript.add(a, "⚠ Could not find the Answer button for the call from $caller. Turn on “Jibu TikTok Live comments” in Accessibility settings so Jibu can tap Answer itself.")
            return
        }
        app = a
        active = true
        startedAt = System.currentTimeMillis()
        busyRetries = 0
        turns = 0
        misses = 0
        who = caller
        Transcript.add(a, "📞 WhatsApp call from $caller — answering")
        var sent = false
        if (answer != null) {
            try {
                answer.send()
                sent = true
            } catch (e: Exception) {
                Transcript.add(a, "⚠ Answer button refused (${e.javaClass.simpleName}), trying to tap it")
            }
        }
        // If the call is still not connected after a moment, tap the Answer button on the screen instead
        for (delay in listOf(2500L, 5000L)) {
            main.postDelayed({
                if (active && !connected(a)) {
                    val ok = LiveCommentService.instance?.clickAnswer() == true
                    if (ok) Transcript.add(a, "👆 Tapped Answer on the screen")
                }
            }, delay)
        }
        if (!sent && tapper == null) {
            active = false
            return
        }
        val id = ++callId
        main.postDelayed({ waitConnected(id, 0) }, 800)
        main.postDelayed({ if (callId == id) finish("time limit") }, 180_000)
    }

    /** Speak only once the call is really connected, so it never talks while the phone is still ringing. */
    private fun waitConnected(id: Int, tries: Int) {
        val a = app ?: return
        if (!active || callId != id) return
        val am = a.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val mode = am?.mode ?: AudioManager.MODE_NORMAL
        val connected = mode == AudioManager.MODE_IN_COMMUNICATION || mode == AudioManager.MODE_IN_CALL
        when {
            connected -> main.postDelayed({ if (active && callId == id) greet() }, 1200)
            tries >= 16 -> {
                Transcript.add(a, "(call state unclear — greeting anyway)")
                greet()
            }
            else -> main.postDelayed({ waitConnected(id, tries + 1) }, 500)
        }
    }

    @Suppress("DEPRECATION")
    private fun speaker(on: Boolean) {
        try {
            val am = app?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (am != null && am.isSpeakerphoneOn != on) am.isSpeakerphoneOn = on
        } catch (_: Exception) {
        }
    }

    /**
     * The caller can only hear us through the phone's microphone, so the loudspeaker is forced on
     * (WhatsApp keeps switching it back, hence the repeat) and the volume is raised to the maximum.
     */
    private fun loudSpeaker() {
        try {
            val am = app?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            if (savedMusic < 0) {
                savedMusic = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                savedVoice = am.getStreamVolume(AudioManager.STREAM_VOICE_CALL)
            }
            val pct = (app?.let { Prefs(it).callVolume } ?: 80).coerceIn(10, 100)
            fun level(stream: Int) = (am.getStreamMaxVolume(stream) * pct / 100).coerceAtLeast(1)
            am.setStreamVolume(AudioManager.STREAM_MUSIC, level(AudioManager.STREAM_MUSIC), 0)
            am.setStreamVolume(AudioManager.STREAM_VOICE_CALL, level(AudioManager.STREAM_VOICE_CALL), 0)
        } catch (_: Exception) {
        }
        speaker(true)
        main.removeCallbacks(keepSpeaker)
        main.postDelayed(keepSpeaker, 3000)
    }

    private fun restoreVolumes() {
        main.removeCallbacks(keepSpeaker)
        try {
            val am = app?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            if (savedMusic >= 0) am.setStreamVolume(AudioManager.STREAM_MUSIC, savedMusic, 0)
            if (savedVoice >= 0) am.setStreamVolume(AudioManager.STREAM_VOICE_CALL, savedVoice, 0)
        } catch (_: Exception) {
        }
        savedMusic = -1
        savedVoice = -1
    }

    private fun greet() {
        val a = app ?: return
        if (!active) return
        loudSpeaker()
        val prefs = Prefs(a)
        val lang = prefs.langs().first()
        val p = ReplyEngine.phrases(lang)
        val owner = prefs.ownerName.ifBlank { p.who }
        val text = p.intro.format(owner)
        Transcript.add(a, "🤖 $text")
        SpeechCenter.speak(a, text, lang, spec = SpeechCenter.callSpec(a, lang), urgent = true, comm = true) { main.postDelayed({ listen() }, 700) }
    }

    private fun listen() {
        val a = app ?: return
        if (!active) return
        if (!SpeechRecognizer.isRecognitionAvailable(a) ||
            ContextCompat.checkSelfPermission(a, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
        ) {
            Transcript.add(a, "⚠ Cannot listen (no speech recognition or microphone permission)")
            finish("cannot listen")
            return
        }
        destroyRecognizer()
        val r = SpeechRecognizer.createSpeechRecognizer(a)
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
            override fun onError(error: Int) {
                if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY && busyRetries < 5) {
                    busyRetries++
                    destroyRecognizer()
                    main.postDelayed({ listen() }, 1000)
                    return
                }
                Transcript.add(a, "(mic error $error)")
                heard(null)
            }

            override fun onResults(results: Bundle?) {
                heard(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull())
            }
        })
        val tag = Prefs(a).let { p -> "${p.langs().first()}-${p.country}" }
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
        }
        try {
            r.startListening(i)
        } catch (e: Exception) {
            heard(null)
        }
    }

    private fun heard(text: String?) {
        val a = app ?: return
        if (!active) return
        destroyRecognizer()
        val prefs = Prefs(a)
        val primary = prefs.langs().first()

        if (text.isNullOrBlank()) {
            misses++
            if (misses < 3) {
                main.postDelayed({ listen() }, 300)
            } else {
                val busy = ReplyEngine.phrases(primary).busy
                Transcript.add(a, "(nothing heard) 🤖 $busy")
                SpeechCenter.speak(a, busy, primary, spec = SpeechCenter.callSpec(a, primary), comm = true) { finish("done") }
            }
            return
        }

        val lang = LangDetect.detect(text, prefs.langs())
        val reply = ReplyEngine.reply(who, text, lang)
        Transcript.add(a, "👤 $text")
        Transcript.add(a, "🤖 $reply")
        turns++
        val spec = SpeechCenter.callSpec(a, lang)
        loudSpeaker()
        val end = ReplyEngine.isBusy(reply, lang) || turns >= 3
        SpeechCenter.speak(a, reply, lang, urgent = true, spec = spec, comm = true) {
            if (end) finish("done") else main.postDelayed({ listen() }, 700)
        }
    }

    private fun destroyRecognizer() {
        try {
            recognizer?.destroy()
        } catch (_: Exception) {
        }
        recognizer = null
    }

    private fun finish(reason: String) {
        val a = app ?: return
        if (!active) return
        active = false
        destroyRecognizer()
        restoreVolumes()
        speaker(false)
        Transcript.add(a, "— assistant finished ($reason)")
    }
}
