package com.mike.waautoreply

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Online voices from Microsoft Azure Speech. Every entry is a different real person (neural voice),
 * so women and men sound clearly different. Needs internet and a free Azure Speech key.
 */
object AzureVoices {

    private class V(val name: String, val female: Boolean)

    private fun f(n: String) = V(n, true)
    private fun m(n: String) = V(n, false)

    private val catalog: Map<String, List<V>> = mapOf(
        "sw" to listOf(f("sw-KE-ZuriNeural"), f("sw-TZ-RehemaNeural"), m("sw-KE-RafikiNeural"), m("sw-TZ-DaudiNeural")),
        "en" to listOf(
            f("en-KE-AsiliaNeural"), m("en-KE-ChilembaNeural"),
            f("en-NG-EzinneNeural"), m("en-NG-AbeoNeural"),
            f("en-ZA-LeahNeural"), m("en-ZA-LukeNeural"),
            f("en-US-JennyNeural"), f("en-US-AriaNeural"), f("en-US-SaraNeural"), f("en-US-AmberNeural"),
            f("en-US-AshleyNeural"), m("en-US-GuyNeural"), m("en-US-DavisNeural"), m("en-US-JasonNeural"),
            m("en-US-TonyNeural"),
            f("en-GB-SoniaNeural"), f("en-GB-LibbyNeural"), m("en-GB-RyanNeural"), m("en-GB-ThomasNeural"),
            f("en-IN-NeerjaNeural"), m("en-IN-PrabhatNeural"),
            f("en-AU-NatashaNeural"), m("en-AU-WilliamNeural")
        ),
        "fr" to listOf(f("fr-FR-DeniseNeural"), f("fr-FR-EloiseNeural"), m("fr-FR-HenriNeural"), m("fr-FR-ClaudeNeural")),
        "es" to listOf(
            f("es-ES-ElviraNeural"), f("es-ES-AbrilNeural"), m("es-ES-AlvaroNeural"), m("es-ES-ArnauNeural"),
            f("es-MX-DaliaNeural"), m("es-MX-JorgeNeural")
        ),
        "pt" to listOf(
            f("pt-BR-FranciscaNeural"), f("pt-BR-ThalitaNeural"), m("pt-BR-AntonioNeural"),
            f("pt-PT-RaquelNeural"), m("pt-PT-DuarteNeural")
        ),
        "de" to listOf(f("de-DE-KatjaNeural"), f("de-DE-AmalaNeural"), m("de-DE-ConradNeural"), m("de-DE-KillianNeural")),
        "it" to listOf(f("it-IT-ElsaNeural"), f("it-IT-IsabellaNeural"), m("it-IT-DiegoNeural")),
        "nl" to listOf(f("nl-NL-ColetteNeural"), f("nl-NL-FennaNeural"), m("nl-NL-MaartenNeural")),
        "tr" to listOf(f("tr-TR-EmelNeural"), m("tr-TR-AhmetNeural")),
        "ru" to listOf(f("ru-RU-SvetlanaNeural"), f("ru-RU-DariyaNeural"), m("ru-RU-DmitryNeural")),
        "ar" to listOf(f("ar-EG-SalmaNeural"), m("ar-EG-ShakirNeural"), f("ar-SA-ZariyahNeural"), m("ar-SA-HamedNeural")),
        "hi" to listOf(f("hi-IN-SwaraNeural"), m("hi-IN-MadhurNeural")),
        "bn" to listOf(f("bn-BD-NabanitaNeural"), m("bn-BD-PradeepNeural")),
        "id" to listOf(f("id-ID-GadisNeural"), m("id-ID-ArdiNeural")),
        "fil" to listOf(f("fil-PH-BlessicaNeural"), m("fil-PH-AngeloNeural")),
        "ja" to listOf(f("ja-JP-NanamiNeural"), f("ja-JP-AoiNeural"), m("ja-JP-KeitaNeural"), m("ja-JP-DaichiNeural")),
        "ko" to listOf(f("ko-KR-SunHiNeural"), f("ko-KR-JiMinNeural"), m("ko-KR-InJoonNeural")),
        "zh" to listOf(
            f("zh-CN-XiaoxiaoNeural"), f("zh-CN-XiaoyiNeural"), f("zh-CN-XiaohanNeural"),
            m("zh-CN-YunxiNeural"), m("zh-CN-YunjianNeural")
        ),
        "af" to listOf(f("af-ZA-AdriNeural"), m("af-ZA-WillemNeural"))
    )

    fun has(lang: String) = catalog.containsKey(lang)

    /** WOMEN / MEN / ALL from VoiceCatalog; voices made for the chosen country come first. */
    fun profiles(lang: String, section: Int, countryCode: String): List<VoiceProfile> {
        val all = catalog[lang] ?: return emptyList()
        val picked = when (section) {
            VoiceCatalog.WOMEN -> all.filter { it.female }
            VoiceCatalog.MEN -> all.filter { !it.female }
            else -> all
        }
        val sorted = picked.sortedByDescending { it.name.split("-")[1].equals(countryCode, true) }
        return sorted.map { v ->
            val parts = v.name.split("-")
            val person = parts[2].removeSuffix("Neural")
            VoiceProfile("$person · ${parts[0]}-${parts[1]}", "az:${v.name}", 100, 100)
        }
    }

    @Volatile
    var lastError: String = ""

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        .replace("\"", "&quot;").replace("'", "&apos;")

    private fun sha1(s: String): String =
        MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    /** Runs on a background thread. Returns an mp3 file, or null (see lastError) so the phone voice is used. */
    fun synthesize(ctx: Context, key: String, region: String, voice: String, text: String, ratePct: Int): File? {
        var conn: HttpURLConnection? = null
        try {
            val reg = region.trim().lowercase().replace(" ", "")
            if (!Regex("[a-z0-9]+").matches(reg)) {
                lastError = "region looks wrong (use something like eastus)"
                return null
            }
            val dir = File(ctx.cacheDir, "azure")
            dir.mkdirs()
            val file = File(dir, sha1("$voice|$ratePct|$text") + ".mp3")
            if (file.exists() && file.length() > 0) {
                file.setLastModified(System.currentTimeMillis())
                return file
            }
            val locale = voice.split("-").take(2).joinToString("-")
            val inner = if (ratePct != 0) {
                "<prosody rate='${if (ratePct > 0) "+" else ""}$ratePct%'>${esc(text)}</prosody>"
            } else esc(text)
            val body = "<speak version='1.0' xml:lang='$locale' xmlns='http://www.w3.org/2001/10/synthesis'>" +
                "<voice name='$voice'>$inner</voice></speak>"

            conn = URL("https://$reg.tts.speech.microsoft.com/cognitiveservices/v1").openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.connectTimeout = 6000
            conn.readTimeout = 12000
            conn.doOutput = true
            conn.setRequestProperty("Ocp-Apim-Subscription-Key", key.trim())
            conn.setRequestProperty("Content-Type", "application/ssml+xml")
            conn.setRequestProperty("X-Microsoft-OutputFormat", "audio-24khz-48kbitrate-mono-mp3")
            conn.setRequestProperty("User-Agent", "Jibu")
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            if (code != 200) {
                lastError = when (code) {
                    401, 403 -> "key or region not accepted (HTTP $code)"
                    429 -> "free limit reached (HTTP 429)"
                    else -> "HTTP $code"
                }
                return null
            }
            val tmp = File(dir, file.name + ".tmp")
            conn.inputStream.use { input -> tmp.outputStream().use { input.copyTo(it) } }
            if (tmp.length() == 0L || !tmp.renameTo(file)) {
                tmp.delete()
                lastError = "empty audio"
                return null
            }
            // keep the cache small
            val files = dir.listFiles()?.sortedBy { it.lastModified() } ?: emptyList()
            if (files.size > 80) files.take(files.size - 80).forEach { it.delete() }
            return file
        } catch (e: Exception) {
            lastError = "no internet or slow connection"
            return null
        } finally {
            try {
                conn?.disconnect()
            } catch (_: Exception) {
            }
        }
    }
}
