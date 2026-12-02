package com.mike.waautoreply

import android.speech.tts.Voice

class VoiceProfile(val label: String, val voiceName: String, val pitch: Int, val rate: Int) {
    fun spec() = "$voiceName|$pitch|$rate"
}

/**
 * Turns the voices installed on the phone into a list of clearly different "sounds" per language.
 * Android does not tell apps whether a voice is male or female, so known voices are sorted by
 * gender and the rest are tuned with pitch/speed to sound higher (women) or deeper (men).
 */
object VoiceCatalog {
    const val WOMEN = 0
    const val MEN = 1
    const val ALL = 2

    private val femaleUs = setOf("sfg", "iob", "iog", "tpc", "tpf")
    private val maleUs = setOf("iol", "iom", "tpd")

    private val womenNames = listOf("Amani", "Zawadi", "Neema", "Furaha", "Imani", "Nuru", "Riziki", "Subira", "Upendo", "Wema", "Tabu", "Zuri", "Halima", "Rehema", "Asha", "Mwajuma", "Salma", "Fatuma", "Mariam", "Zainab", "Saida", "Husna", "Latifa", "Rukia")
    private val menNames = listOf("Juma", "Baraka", "Tumaini", "Jabali", "Kito", "Simba", "Rafiki", "Jengo", "Shujaa", "Bahati", "Chui", "Dau")
    private val allNames = listOf("Sauti", "Radi", "Upepo", "Mwanga", "Nyota", "Jua", "Mto", "Bahari", "Anga", "Dunia", "Safari", "Pwani")

    fun parse(spec: String): Triple<String, Int, Int>? {
        if (spec.isBlank()) return null
        val p = spec.split("|")
        if (p.size < 3) return null
        return Triple(p[0], p[1].toIntOrNull() ?: 100, p[2].toIntOrNull() ?: 100)
    }

    private fun langMatches(v: Voice, lang: String): Boolean {
        val l = v.locale.language
        return l == lang ||
            (lang == "id" && l == "in") ||
            (lang == "fil" && l == "tl")
    }

    /** 0 = female, 1 = male, 2 = unknown */
    private fun gender(v: Voice): Int {
        val n = v.name.lowercase()
        if (n.contains("female")) return 0
        if (n.contains("male")) return 1
        if (v.locale.language == "en" && v.locale.country == "US") {
            val code = n.substringAfter("-x-", "").substringBefore("-")
            if (code in femaleUs) return 0
            if (code in maleUs) return 1
        }
        return 2
    }

    /** Installed voices for a language, preferring ones made for the chosen country. */
    fun voicesFor(all: List<Voice>, lang: String, countryCode: String): List<Voice> {
        val sameLang = all.filter { langMatches(it, lang) && it.features?.contains("notInstalled") != true }
        val local = sameLang.filter { it.locale.country.equals(countryCode, true) }
        return (if (local.isNotEmpty()) local else sameLang)
            .sortedWith(compareByDescending<Voice> { it.quality }.thenBy { it.name })
    }

    private fun desc(pitch: Int) = when {
        pitch < 90 -> "deep"
        pitch <= 110 -> "natural"
        pitch < 125 -> "bright"
        else -> "high"
    }

    /**
     * One entry = one real, different voice installed on the phone. Nothing is pitch-shifted or
     * duplicated, so every entry is its own person. Voices known to be women (or men) come first; voices
     * whose gender Android does not state are listed after them, unchanged.
     */
    fun profiles(voices: List<Voice>, section: Int): List<VoiceProfile> {
        val ordered = when (section) {
            WOMEN -> voices.filter { gender(it) == 0 } + voices.filter { gender(it) == 2 }
            MEN -> voices.filter { gender(it) == 1 } + voices.filter { gender(it) == 2 }
            else -> voices
        }
        val names = when (section) {
            WOMEN -> womenNames
            MEN -> menNames
            else -> allNames
        }
        if (ordered.isEmpty()) return listOf(VoiceProfile("${names[0]} · phone default", "", 100, 100))
        return ordered.take(24).mapIndexed { i, v ->
            val tag = if (v.quality >= Voice.QUALITY_HIGH) "high quality" else "standard"
            VoiceProfile("${names[i % names.size]} · $tag", v.name, 100, 100)
        }
    }
}
