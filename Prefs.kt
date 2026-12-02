package com.mike.waautoreply

import android.content.Context

class Prefs(context: Context) {
    private val sp = context.applicationContext
        .getSharedPreferences("waautoreply", Context.MODE_PRIVATE)

    private fun bool(k: String, d: Boolean) = sp.getBoolean(k, d)
    private fun setBool(k: String, v: Boolean) = sp.edit().putBoolean(k, v).apply()
    private fun str(k: String) = sp.getString(k, "") ?: ""
    private fun setStr(k: String, v: String) = sp.edit().putString(k, v).apply()
    private fun int(k: String, d: Int) = sp.getInt(k, d)
    private fun setInt(k: String, v: Int) = sp.edit().putInt(k, v).apply()

    // ISO country code chosen on the Home screen ("" = not chosen yet)
    var country: String
        get() = str("country")
        set(v) = setStr("country", v)

    fun countryObj(): Country? = Countries.byCode(country)
    fun langs(): List<String> = countryObj()?.langs ?: listOf("en")

    var autoReply: Boolean
        get() = bool("auto_reply", true)
        set(v) = setBool("auto_reply", v)

    // Minutes to wait before an auto-reply is sent (default 2)
    var replyDelayMin: Int
        get() = int("reply_delay_v3", 2)
        set(v) = setInt("reply_delay_v3", v)

    // AI replies (Claude): answers real questions and continues the chat
    var aiKey: String
        get() = str("ai_key")
        set(v) = setStr("ai_key", v)

    var aiPrompt: String
        get() = str("ai_prompt")
        set(v) = setStr("ai_prompt", v)

    fun aiOn() = aiKey.isNotBlank()

    var readAloud: Boolean
        get() = bool("read_aloud", true)
        set(v) = setBool("read_aloud", v)

    var headphonesOnly: Boolean
        get() = bool("headphones_only", false)
        set(v) = setBool("headphones_only", v)

    // Groups are NEVER read unless this is on AND the group name is in groupList
    var readGroups: Boolean
        get() = bool("read_groups", false)
        set(v) = setBool("read_groups", v)

    var groupList: String
        get() = str("group_list")
        set(v) = setStr("group_list", v)

    var readSocial: Boolean
        get() = bool("read_social", true)
        set(v) = setBool("read_social", v)

    // Saved voice as "voiceName|pitch|rate", one per language
    fun voiceFor(lang: String): String = str("voice_$lang")
    fun setVoice(lang: String, spec: String) = setStr("voice_$lang", spec)
    fun voiceType(lang: String): Int = int("vtype_$lang", 0)
    fun setVoiceType(lang: String, t: Int) = setInt("vtype_$lang", t)

    // Voice used for WhatsApp calls only
    var callVoice: String
        get() = str("call_voice")
        set(v) = setStr("call_voice", v)

    var callAssist: Boolean
        get() = bool("call_assist", false)
        set(v) = setBool("call_assist", v)

    var ownerName: String
        get() = str("owner_name")
        set(v) = setStr("owner_name", v)

    var callLog: String
        get() = str("call_log")
        set(v) = setStr("call_log", v)

    // Call sound: 0 = loudspeaker as media sound, 1 = call stream (voice communication)
    var callRoute: Int
        get() = int("call_route", 0)
        set(v) = setInt("call_route", v)

    // Volume of the assistant's voice during a call, in percent of the phone's maximum
    var callVolume: Int
        get() = int("call_volume", 80)
        set(v) = setInt("call_volume", v)

    // Online voices (Azure Speech)
    var azureKey: String
        get() = str("az_key")
        set(v) = setStr("az_key", v)

    var azureRegion: String
        get() = str("az_region")
        set(v) = setStr("az_region", v)

    fun azureOn() = azureKey.isNotBlank() && azureRegion.isNotBlank()

    // Speech speed and pitch multipliers in percent (50..200)
    var rate: Int
        get() = int("rate", 100)
        set(v) = setInt("rate", v)

    var pitch: Int
        get() = int("pitch", 100)
        set(v) = setInt("pitch", v)

    var announceCalls: Boolean
        get() = bool("announce_calls", true)
        set(v) = setBool("announce_calls", v)

    var keepAlive: Boolean
        get() = bool("keep_alive", true)
        set(v) = setBool("keep_alive", v)

    // Comma-separated contact names. Empty = auto-reply to everyone (personal chats).
    var whitelist: String
        get() = str("whitelist")
        set(v) = setStr("whitelist", v)
}
