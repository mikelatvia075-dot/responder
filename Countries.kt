package com.mike.waautoreply

import java.util.Locale

data class Country(val code: String, val name: String, val langs: List<String>) {
    val flag: String
        get() = code.uppercase().map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("")
    val primary: String get() = langs.first()
}

object Countries {
    val all: List<Country> = listOf(
        Country("KE", "Kenya", listOf("sw", "en")),
        Country("TZ", "Tanzania", listOf("sw", "en")),
        Country("UG", "Uganda", listOf("en", "sw")),
        Country("RW", "Rwanda", listOf("en", "fr", "sw")),
        Country("BI", "Burundi", listOf("fr", "sw")),
        Country("CD", "DR Congo", listOf("fr", "sw")),
        Country("ET", "Ethiopia", listOf("en")),
        Country("SO", "Somalia", listOf("en", "ar")),
        Country("NG", "Nigeria", listOf("en")),
        Country("GH", "Ghana", listOf("en")),
        Country("ZA", "South Africa", listOf("en", "af")),
        Country("ZM", "Zambia", listOf("en")),
        Country("ZW", "Zimbabwe", listOf("en")),
        Country("MZ", "Mozambique", listOf("pt", "en")),
        Country("AO", "Angola", listOf("pt")),
        Country("EG", "Egypt", listOf("ar", "en")),
        Country("MA", "Morocco", listOf("ar", "fr")),
        Country("DZ", "Algeria", listOf("ar", "fr")),
        Country("TN", "Tunisia", listOf("ar", "fr")),
        Country("SN", "Senegal", listOf("fr")),
        Country("CI", "Côte d'Ivoire", listOf("fr")),
        Country("CM", "Cameroon", listOf("fr", "en")),
        Country("US", "United States", listOf("en", "es")),
        Country("CA", "Canada", listOf("en", "fr")),
        Country("MX", "Mexico", listOf("es", "en")),
        Country("BR", "Brazil", listOf("pt", "en")),
        Country("AR", "Argentina", listOf("es")),
        Country("CO", "Colombia", listOf("es")),
        Country("GB", "United Kingdom", listOf("en")),
        Country("IE", "Ireland", listOf("en")),
        Country("FR", "France", listOf("fr", "en")),
        Country("DE", "Germany", listOf("de", "en")),
        Country("ES", "Spain", listOf("es", "en")),
        Country("PT", "Portugal", listOf("pt", "en")),
        Country("IT", "Italy", listOf("it", "en")),
        Country("NL", "Netherlands", listOf("nl", "en")),
        Country("TR", "Türkiye", listOf("tr", "en")),
        Country("RU", "Russia", listOf("ru", "en")),
        Country("SA", "Saudi Arabia", listOf("ar", "en")),
        Country("AE", "United Arab Emirates", listOf("ar", "en")),
        Country("IN", "India", listOf("en", "hi")),
        Country("PK", "Pakistan", listOf("en")),
        Country("BD", "Bangladesh", listOf("bn", "en")),
        Country("ID", "Indonesia", listOf("id", "en")),
        Country("PH", "Philippines", listOf("fil", "en")),
        Country("JP", "Japan", listOf("ja", "en")),
        Country("KR", "South Korea", listOf("ko", "en")),
        Country("CN", "China", listOf("zh", "en")),
        Country("AU", "Australia", listOf("en")),
        Country("NZ", "New Zealand", listOf("en"))
    ).sortedBy { it.name }

    fun byCode(code: String): Country? = all.firstOrNull { it.code == code }

    fun langName(lang: String): String = when (lang) {
        "en" -> "English"
        "sw" -> "Kiswahili"
        "fr" -> "Français"
        "es" -> "Español"
        "pt" -> "Português"
        "de" -> "Deutsch"
        "it" -> "Italiano"
        "nl" -> "Nederlands"
        "tr" -> "Türkçe"
        "ru" -> "Русский"
        "ar" -> "العربية"
        "hi" -> "हिन्दी"
        "bn" -> "বাংলা"
        "id" -> "Bahasa Indonesia"
        "fil" -> "Filipino"
        "ja" -> "日本語"
        "ko" -> "한국어"
        "zh" -> "中文"
        "af" -> "Afrikaans"
        else -> Locale(lang).displayLanguage
    }
}
