package com.mike.waautoreply

/** Detects the language of one message, choosing only among the country's languages (plus English). */
object LangDetect {

    private fun w(s: String): Set<String> = s.split(" ").filter { it.isNotEmpty() }.toSet()

    private val strongSw = w(
        "habari mambo niaje vipi sasa asante shukrani tafadhali pole poleni karibu sawa poa ndiyo ndio " +
            "hapana hamna kesho leo jana sana kwaheri nimefika nakupenda naomba nataka nitakuja sijui " +
            "nimeona wewe mimi sisi asubuhi usiku mchana jioni tuko uko niko kwenda kufanya kuja hujambo " +
            "hamjambo shikamoo mzuri nzuri pesa kazi nyumbani gani wapi lini nini kwanini mbona tutaonana baadaye"
    )
    private val weakSw = w(
        "na ni ya wa la za kwa kama lakini au pia bado tayari hii hiyo huyu yako yangu wako wangu"
    )

    private val sets: Map<String, Set<String>> = mapOf(
        "en" to w(
            "the is are you your and to of in that for on my me we it this what how when where why i am was " +
                "will can do not with have hello hi hey ok okay please thanks thank good morning evening night " +
                "call send now at be so but just got get"
        ),
        "fr" to w("le la les de des un une et est je tu il nous vous bonjour salut merci pas pour que ça comment très oui non avec"),
        "es" to w("el la los las de que y es en un una hola gracias por para con no sí como estás muy buenos buenas"),
        "pt" to w("o a os as de que e é em um uma olá obrigado obrigada para com não sim como está muito bom tudo"),
        "de" to w("der die das und ist ich du nicht mit ein eine hallo danke wie geht bitte ja nein"),
        "it" to w("il lo la gli di che e è un una ciao grazie per con non sì come stai molto"),
        "id" to w("yang dan di ke dari ini itu saya aku kamu halo terima kasih apa bagaimana tidak ya sudah"),
        "nl" to w("de het een en is ik je niet met hallo dank hoe gaat"),
        "tr" to w("ve bir bu için ne merhaba teşekkür evet hayır nasılsın")
    )

    private fun script(text: String): String? {
        var ar = 0; var hi = 0; var bn = 0; var ru = 0; var ja = 0; var ko = 0; var zh = 0; var letters = 0
        for (ch in text) {
            if (!ch.isLetter()) continue
            letters++
            when (ch.code) {
                in 0x0600..0x06FF -> ar++
                in 0x0900..0x097F -> hi++
                in 0x0980..0x09FF -> bn++
                in 0x0400..0x04FF -> ru++
                in 0x3040..0x30FF -> ja++
                in 0xAC00..0xD7AF -> ko++
                in 0x4E00..0x9FFF -> zh++
            }
        }
        if (letters == 0) return null
        val counts = listOf("ar" to ar, "hi" to hi, "bn" to bn, "ru" to ru, "ja" to ja, "ko" to ko, "zh" to zh)
        val top = counts.maxByOrNull { it.second } ?: return null
        if (top.second == 0 || top.second * 2 < letters) return null
        if (ja > 0 && (top.first == "zh" || top.first == "ja")) return "ja"
        return top.first
    }

    fun detect(text: String, candidates: List<String>): String {
        script(text)?.let { return it }
        val fallback = if ("en" in candidates) "en" else candidates.firstOrNull() ?: "en"
        val words = text.lowercase().replace(Regex("[^\\p{L}]+"), " ").trim()
            .split(" ").filter { it.isNotEmpty() }
        val pool = (candidates + "en").distinct().filter { it == "sw" || sets.containsKey(it) }
        if (words.isEmpty() || pool.isEmpty()) return fallback

        var best = ""
        var bestScore = 0
        for (lang in pool) {
            var s = 0
            val set = sets[lang]
            for (word in words) {
                s += if (lang == "sw") {
                    if (word in strongSw) 2 else if (word in weakSw) 1 else 0
                } else if (set != null && word in set) 1 else 0
            }
            if (s > bestScore) { best = lang; bestScore = s }
        }
        return if (bestScore == 0) fallback else best
    }
}
