package com.mike.waautoreply

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.widget.addTextChangedListener

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: Prefs
    private lateinit var tvStatus: TextView
    private lateinit var tvAccess: TextView
    private lateinit var tvBattery: TextView
    private lateinit var tvCalls: TextView
    private lateinit var tvMic: TextView
    private lateinit var tvVoiceInfo: TextView
    private lateinit var tvRate: TextView
    private lateinit var tvPitch: TextView
    private lateinit var tvCountry: TextView
    private lateinit var tvCountryLangs: TextView
    private lateinit var tvTranscript: TextView
    private lateinit var llVoices: LinearLayout
    private lateinit var spCallVoice: Spinner

    private var openedVoiceSettings = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = Prefs(this)

        tvStatus = findViewById(R.id.tvStatus)
        tvAccess = findViewById(R.id.tvAccess)
        tvBattery = findViewById(R.id.tvBattery)
        tvCalls = findViewById(R.id.tvCalls)
        tvMic = findViewById(R.id.tvMic)
        tvVoiceInfo = findViewById(R.id.tvVoiceInfo)
        tvRate = findViewById(R.id.tvRate)
        tvPitch = findViewById(R.id.tvPitch)
        tvCountry = findViewById(R.id.tvCountry)
        tvCountryLangs = findViewById(R.id.tvCountryLangs)
        tvTranscript = findViewById(R.id.tvTranscript)
        llVoices = findViewById(R.id.llVoices)
        spCallVoice = findViewById(R.id.spCallVoice)

        // ---- Switches ----
        bindSwitch(R.id.swAuto, prefs.autoReply) { prefs.autoReply = it }
        bindSwitch(R.id.swRead, prefs.readAloud) { prefs.readAloud = it }
        bindSwitch(R.id.swHeadphones, prefs.headphonesOnly) { prefs.headphonesOnly = it }
        bindSwitch(R.id.swGroups, prefs.readGroups) { prefs.readGroups = it }
        bindSwitch(R.id.swSocial, prefs.readSocial) { prefs.readSocial = it }
        bindSwitch(R.id.swCalls, prefs.announceCalls) { prefs.announceCalls = it }
        bindSwitch(R.id.swAssist, prefs.callAssist) {
            prefs.callAssist = it
            CallMicService.sync(this)
        }
        bindSwitch(R.id.swKeep, prefs.keepAlive) {
            prefs.keepAlive = it
            if (it) KeepAliveService.start(this) else KeepAliveService.stop(this)
        }

        // ---- Speed and pitch ----
        bindSeek(R.id.sbRate, tvRate, "Speed", prefs.rate) { prefs.rate = it }
        bindSeek(R.id.sbPitch, tvPitch, "Pitch", prefs.pitch) { prefs.pitch = it }

        // ---- Text fields ----
        bindText(R.id.etWhitelist, prefs.whitelist) { prefs.whitelist = it }
        bindText(R.id.etGroups, prefs.groupList) { prefs.groupList = it }
        bindText(R.id.etOwner, prefs.ownerName) { prefs.ownerName = it }
        findViewById<Spinner>(R.id.spCallRoute).apply {
            adapter = adapterOf(listOf("Route 1: loudspeaker (media sound)", "Route 2: call stream (voice communication)"))
            setSelection(prefs.callRoute.coerceIn(0, 1))
            onPick { prefs.callRoute = it }
        }
        val volumes = listOf(100, 80, 60, 40)
        findViewById<Spinner>(R.id.spCallVolume).apply {
            adapter = adapterOf(volumes.map { "Assistant volume in calls: $it%" })
            setSelection(volumes.indexOf(prefs.callVolume).coerceAtLeast(0))
            onPick { prefs.callVolume = volumes[it] }
        }
        bindText(R.id.etAiKey, prefs.aiKey) { prefs.aiKey = it.trim() }
        bindText(R.id.etAiPrompt, prefs.aiPrompt) { prefs.aiPrompt = it }
        bindText(R.id.etAzureKey, prefs.azureKey) { prefs.azureKey = it.trim() }
        bindText(R.id.etAzureRegion, prefs.azureRegion) { prefs.azureRegion = it.trim() }
        findViewById<Button>(R.id.btnAzureSave).setOnClickListener {
            populateVoices()
            val lang = prefs.langs().first()
            SpeechCenter.speak(
                this, ReplyEngine.sample(lang), lang,
                urgent = true, spec = SpeechCenter.callSpec(this, lang)
            )
        }

        // ---- Buttons ----
        findViewById<Button>(R.id.btnCountry).setOnClickListener { showCountryDialog(false) }
        findViewById<Button>(R.id.btnAccess).setOnClickListener {
            startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
        }
        findViewById<Button>(R.id.btnAppInfo).setOnClickListener {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
            )
        }
        findViewById<Button>(R.id.btnBattery).setOnClickListener { askBatteryUnrestricted() }
        findViewById<Button>(R.id.btnCallPerms).setOnClickListener {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(
                    Manifest.permission.READ_PHONE_STATE,
                    Manifest.permission.READ_CALL_LOG,
                    Manifest.permission.READ_CONTACTS
                ),
                101
            )
        }
        findViewById<Button>(R.id.btnLiveComments).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("TikTok Live comments")
                .setMessage(
                    "TikTok Live comments are not notifications, so Jibu reads them from the TikTok screen. " +
                        "In the next screen open “Jibu TikTok Live comments” and switch it on. " +
                        "If it is greyed out: Settings > Apps > Jibu > ⋮ > Allow restricted settings, then try again."
                )
                .setPositiveButton("Open settings") { _, _ ->
                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
        findViewById<Button>(R.id.btnMic).setOnClickListener {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 103)
        }
        findViewById<Button>(R.id.btnTestCall).setOnClickListener {
            val lang = prefs.langs().first()
            SpeechCenter.speak(
                this, ReplyEngine.phrases(lang).wa.format("Amina"), lang,
                urgent = true, spec = SpeechCenter.callSpec(this, lang)
            )
        }
        findViewById<Button>(R.id.btnClearLog).setOnClickListener {
            Transcript.clear(this)
            refreshTranscript()
        }
        findViewById<Button>(R.id.btnMoreVoices).setOnClickListener {
            openedVoiceSettings = true
            openVoiceSettings()
        }

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(
                this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 102
            )
        }

        KeepAliveService.start(this)

        if (prefs.country.isEmpty()) showCountryDialog(true) else updateCountryUi()
    }

    override fun onResume() {
        super.onResume()
        CallMicService.sync(this)
        refreshStatus()
        refreshTranscript()
        if (openedVoiceSettings) {
            openedVoiceSettings = false
            SpeechCenter.restart(this) { populateVoices() }
        } else {
            SpeechCenter.init(this) { populateVoices() }
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        CallMicService.sync(this)
        refreshStatus()
    }

    // ------------------------------------------------------------------ helpers

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun bindSwitch(id: Int, initial: Boolean, onChange: (Boolean) -> Unit) {
        val sw = findViewById<SwitchCompat>(id)
        sw.isChecked = initial
        sw.setOnCheckedChangeListener { _, checked -> onChange(checked) }
    }

    private fun bindText(id: Int, initial: String, onChange: (String) -> Unit) {
        val et = findViewById<EditText>(id)
        et.setText(initial)
        et.addTextChangedListener { onChange(it?.toString() ?: "") }
    }

    private fun bindSeek(id: Int, label: TextView, name: String, value: Int, onChange: (Int) -> Unit) {
        val sb = findViewById<SeekBar>(id)
        sb.max = 150
        sb.progress = (value - 50).coerceIn(0, 150)
        label.text = "$name: $value%"
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val v = progress + 50
                label.text = "$name: $v%"
                if (fromUser) onChange(v)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
    }

    /** Calls [block] only when the person picks an item (the automatic first callback is ignored). */
    private fun Spinner.onPick(block: (Int) -> Unit) {
        var first = true
        onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (first) {
                    first = false
                    return
                }
                block(position)
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    private fun adapterOf(labels: List<String>): ArrayAdapter<String> {
        val a = ArrayAdapter(this, android.R.layout.simple_spinner_item, labels)
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        return a
    }

    private fun hasPerm(p: String) =
        ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    private fun accessEnabled() =
        NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)

    private fun setState(tv: TextView, label: String, on: Boolean, extra: String = "") {
        tv.text = "$label:  " + (if (on) "ON ✓" else "OFF ✗") + extra
        tv.setTextColor(ContextCompat.getColor(this, if (on) R.color.ok else R.color.bad))
    }

    private fun refreshStatus() {
        val access = accessEnabled()
        val running = access && WaListener.connected
        setState(
            tvAccess, "Notification access", running,
            if (access && !running) "  (granted, restarting…)" else ""
        )

        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        setState(tvBattery, "Runs in background", pm.isIgnoringBatteryOptimizations(packageName))

        val phone = hasPerm(Manifest.permission.READ_PHONE_STATE)
        val names = hasPerm(Manifest.permission.READ_CONTACTS)
        setState(tvCalls, "Call alerts", phone, if (phone && !names) "  (names need Contacts)" else "")
        setState(tvMic, "Microphone (call assistant)", hasPerm(Manifest.permission.RECORD_AUDIO))

        tvStatus.text = when {
            running -> "●  Active — reading in the background"
            access -> "●  Granted but not running — restarting…"
            else -> "●  Setup needed — grant notification access"
        }
        if (access && !running) {
            // The phone's cleaner may have killed the listener: ask Android to bind it again, then re-check
            WaListener.rebind(this)
            tvStatus.postDelayed({ if (!isFinishing) refreshStatus() }, 2500)
        }
    }

    private fun refreshTranscript() {
        tvTranscript.text = prefs.callLog.ifBlank { "No call conversations yet." }
    }

    private fun askBatteryUnrestricted() {
        try {
            startActivity(
                Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:$packageName")
                )
            )
        } catch (e: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (e2: Exception) {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        }
    }

    private fun openVoiceSettings() {
        val attempts = listOf(
            Intent("com.android.settings.TTS_SETTINGS"),
            Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA),
            Intent(Settings.ACTION_SETTINGS)
        )
        for (i in attempts) {
            try {
                startActivity(i)
                return
            } catch (_: Exception) {
            }
        }
    }

    // ------------------------------------------------------------------ Home / country

    private fun updateCountryUi() {
        val c = prefs.countryObj() ?: return
        tvCountry.text = "${c.flag}  ${c.name}"
        tvCountryLangs.text = "Languages: " + c.langs.joinToString(", ") { Countries.langName(it) }
    }

    private fun showCountryDialog(first: Boolean) {
        val items = Countries.all.map { "${it.flag}  ${it.name}" }.toTypedArray()
        val builder = AlertDialog.Builder(this)
            .setTitle("Choose your country")
            .setItems(items) { _, which ->
                prefs.country = Countries.all[which].code
                updateCountryUi()
                SpeechCenter.init(this) { populateVoices() }
            }
        if (first) builder.setCancelable(false)
        builder.show()
    }

    // ------------------------------------------------------------------ voices

    private fun populateVoices() {
        val country = prefs.countryObj() ?: return
        val all = SpeechCenter.voices()
        llVoices.removeAllViews()
        for (lang in country.langs) addLanguageBlock(lang, country, all)
        fillCallVoice(country, all)

        val missing = country.langs.filter { VoiceCatalog.voicesFor(all, it, country.code).isEmpty() }
        tvVoiceInfo.text = when {
            prefs.azureOn() ->
                "Online voices are ON: every name below is a different real person. " +
                    "If you hear the phone’s voice instead, check the key and region (the call log shows why)."
            !SpeechCenter.isReady() ->
                "Speech engine is starting… If this stays empty, install Google Speech Services."
            missing.isNotEmpty() ->
                "No installed voice for ${missing.joinToString(", ") { Countries.langName(it) }}. " +
                    "Tap “Get more voices”, download it in Google Speech Services, then come back. " +
                    "Until then the phone’s default voice is used. " +
                    "Android does not say which voices are male or female, so the women and men lists " +
                    "are matched by name where possible."
            else ->
                "Android does not say which voices are male or female, so the women and men lists " +
                    "are matched by name where possible. Voices are kept natural (no cartoon pitch)."
        }
    }

    private fun addLanguageBlock(lang: String, country: Country, all: List<Voice>) {
        val voices = VoiceCatalog.voicesFor(all, lang, country.code)
        val types = ArrayList<String>()
        types.add("👩  Women")
        types.add("👨  Men")
        if (lang == "sw") types.add("🧑  All-gender (Kiswahili)")

        llVoices.addView(TextView(this).apply {
            text = Countries.langName(lang)
            textSize = 15f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, dp(16), 0, 0)
        })

        val spType = Spinner(this)
        val spVoice = Spinner(this)
        llVoices.addView(spType, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(52)))
        llVoices.addView(spVoice, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(52)))

        fun bindVoices(type: Int) {
            val profiles = profilesFor(lang, country, voices, type)
            spVoice.adapter = adapterOf(listOf("Default voice") + profiles.map { it.label })
            val idx = if (prefs.voiceType(lang) == type) {
                profiles.indexOfFirst { it.spec() == prefs.voiceFor(lang) } + 1
            } else 0
            spVoice.setSelection(if (idx > 0) idx else 0)
            spVoice.onPick { pos ->
                prefs.setVoiceType(lang, type)
                prefs.setVoice(lang, if (pos == 0) "" else profiles[pos - 1].spec())
            }
        }

        spType.adapter = adapterOf(types)
        val savedType = prefs.voiceType(lang).coerceIn(0, types.size - 1)
        spType.setSelection(savedType)
        bindVoices(savedType)
        spType.onPick { pos -> bindVoices(pos) }

        llVoices.addView(Button(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "▶  Test ${Countries.langName(lang)}"
            setOnClickListener {
                SpeechCenter.speak(this@MainActivity, ReplyEngine.sample(lang), lang, urgent = true)
            }
        })
    }

    private fun profilesFor(lang: String, country: Country, voices: List<Voice>, type: Int): List<VoiceProfile> {
        if (prefs.azureOn() && AzureVoices.has(lang)) return AzureVoices.profiles(lang, type, country.code)
        val phone = VoiceCatalog.profiles(voices, type)
        if (!AzureVoices.has(lang)) return phone
        // online voices are always listed so they can be found; they need the key (Voices card) to work
        val online = AzureVoices.profiles(lang, type, country.code)
            .map { VoiceProfile("🌐 ${it.label} (needs online key)", it.voiceName, it.pitch, it.rate) }
        return phone + online
    }

    private fun fillCallVoice(country: Country, all: List<Voice>) {
        val lang = country.primary
        val voices = VoiceCatalog.voicesFor(all, lang, country.code)
        val labels = ArrayList<String>()
        val specs = ArrayList<String>()
        labels.add("Woman (automatic)"); specs.add("")
        val groups = listOf("👩 " to VoiceCatalog.WOMEN, "👨 " to VoiceCatalog.MEN, "🧑 " to VoiceCatalog.ALL)
        for ((prefix, type) in groups) {
            if (prefs.azureOn() && AzureVoices.has(lang) && type == VoiceCatalog.ALL) continue
            for (p in profilesFor(lang, country, voices, type)) {
                labels.add(prefix + p.label)
                specs.add(p.spec())
            }
        }
        spCallVoice.adapter = adapterOf(labels)
        val idx = specs.indexOf(prefs.callVoice)
        spCallVoice.setSelection(if (idx > 0) idx else 0)
        spCallVoice.onPick { pos -> prefs.callVoice = specs[pos] }
    }
}
