package com.mike.waautoreply

class P(
    val greet: String,      // %s = sender name
    val how: String,
    val thanks: String,
    val bye: String,
    val busy: String,
    val wa: String,         // %s = caller (WhatsApp call announcement)
    val phone: String,      // %s = caller (normal call announcement)
    val says: String,       // %1 = sender, %2 = message
    val who: String,        // "the phone owner"
    val intro: String,      // %1 = owner (call assistant greeting)
    val unknown: String,
    val morning: String = "",
    val afternoon: String = "",
    val evening: String = ""
)

object ReplyEngine {

    private val T: Map<String, P> = mapOf(
        "en" to P(
            "Hello %s! How can I help you?",
            "I'm doing well, thanks for asking! How about you?",
            "You're welcome!",
            "Bye! Talk to you later.",
            "Hello, the user is busy right now and will catch up with you later.",
            "Incoming WhatsApp call from %s",
            "Incoming call from %s",
            "%1\$s says: %2\$s",
            "the phone owner",
            "Hello, this is %1\$s's automatic assistant. %1\$s cannot take the call right now. How can I help you?",
            "an unknown number",
            "Good morning! Hope your day goes well.",
            "Good afternoon! How can I help?",
            "Good evening! Talk soon."
        ),
        "sw" to P(
            "Poa! Habari %s, nikusaidie vipi?",
            "Niko poa, asante! Wewe je?",
            "Karibu sana!",
            "Kwaheri! Tutaongea baadaye.",
            "Habari, mtumiaji ana shughuli kwa sasa na atawasiliana nawe baadaye.",
            "Simu ya WhatsApp kutoka kwa %s",
            "Simu inaingia kutoka kwa %s",
            "%1\$s anasema: %2\$s",
            "mmiliki wa simu",
            "Habari, mimi ni msaidizi wa kiotomatiki wa %1\$s. %1\$s hawezi kupokea simu sasa. Nikusaidie vipi?",
            "namba isiyojulikana",
            "Habari za asubuhi! Siku njema.",
            "Habari za mchana! Nikusaidie vipi?",
            "Habari za jioni! Nikusaidie vipi?"
        ),
        "fr" to P(
            "Bonjour %s ! Comment puis-je vous aider ?",
            "Je vais bien, merci ! Et vous ?",
            "Avec plaisir !",
            "Au revoir ! À plus tard.",
            "Bonjour, l'utilisateur est occupé pour le moment et vous répondra plus tard.",
            "Appel WhatsApp de %s",
            "Appel entrant de %s",
            "%1\$s dit : %2\$s",
            "le propriétaire du téléphone",
            "Bonjour, je suis l'assistant automatique de %1\$s. %1\$s ne peut pas prendre l'appel pour le moment. Comment puis-je vous aider ?",
            "un numéro inconnu"
        ),
        "es" to P(
            "¡Hola %s! ¿En qué puedo ayudarte?",
            "¡Estoy bien, gracias! ¿Y tú?",
            "¡De nada!",
            "¡Adiós! Hablamos luego.",
            "Hola, el usuario está ocupado ahora y te responderá más tarde.",
            "Llamada de WhatsApp de %s",
            "Llamada entrante de %s",
            "%1\$s dice: %2\$s",
            "el dueño del teléfono",
            "Hola, soy el asistente automático de %1\$s. %1\$s no puede atender la llamada ahora. ¿En qué puedo ayudarte?",
            "un número desconocido"
        ),
        "pt" to P(
            "Olá %s! Como posso ajudar?",
            "Estou bem, obrigado! E você?",
            "De nada!",
            "Tchau! Falamos depois.",
            "Olá, o usuário está ocupado agora e responderá mais tarde.",
            "Chamada do WhatsApp de %s",
            "Chamada recebida de %s",
            "%1\$s diz: %2\$s",
            "o dono do telefone",
            "Olá, sou o assistente automático de %1\$s. %1\$s não pode atender agora. Como posso ajudar?",
            "um número desconhecido"
        ),
        "de" to P(
            "Hallo %s! Wie kann ich helfen?",
            "Mir geht es gut, danke! Und dir?",
            "Gern geschehen!",
            "Tschüss! Bis später.",
            "Hallo, der Nutzer ist gerade beschäftigt und meldet sich später.",
            "WhatsApp-Anruf von %s",
            "Eingehender Anruf von %s",
            "%1\$s sagt: %2\$s",
            "der Telefonbesitzer",
            "Hallo, ich bin der automatische Assistent von %1\$s. %1\$s kann gerade nicht telefonieren. Wie kann ich helfen?",
            "eine unbekannte Nummer"
        ),
        "it" to P(
            "Ciao %s! Come posso aiutarti?",
            "Sto bene, grazie! E tu?",
            "Prego!",
            "Ciao! A dopo.",
            "Ciao, l'utente è occupato ora e ti risponderà più tardi.",
            "Chiamata WhatsApp da %s",
            "Chiamata in arrivo da %s",
            "%1\$s dice: %2\$s",
            "il proprietario del telefono",
            "Ciao, sono l'assistente automatico di %1\$s. %1\$s non può rispondere ora. Come posso aiutarti?",
            "un numero sconosciuto"
        ),
        "id" to P(
            "Halo %s! Ada yang bisa saya bantu?",
            "Saya baik, terima kasih! Kamu bagaimana?",
            "Sama-sama!",
            "Sampai jumpa! Nanti kita bicara.",
            "Halo, pengguna sedang sibuk dan akan menghubungi Anda nanti.",
            "Panggilan WhatsApp dari %s",
            "Panggilan masuk dari %s",
            "%1\$s berkata: %2\$s",
            "pemilik ponsel",
            "Halo, saya asisten otomatis %1\$s. %1\$s tidak bisa menerima panggilan sekarang. Ada yang bisa saya bantu?",
            "nomor tidak dikenal"
        ),
        "ar" to P(
            "مرحباً %s! كيف يمكنني مساعدتك؟",
            "أنا بخير، شكراً! وأنت؟",
            "على الرحب والسعة!",
            "مع السلامة! نتحدث لاحقاً.",
            "مرحباً، المستخدم مشغول الآن وسيتواصل معك لاحقاً.",
            "مكالمة واتساب من %s",
            "مكالمة واردة من %s",
            "%1\$s يقول: %2\$s",
            "صاحب الهاتف",
            "مرحباً، أنا المساعد الآلي لـ %1\$s. لا يستطيع %1\$s الرد الآن. كيف يمكنني مساعدتك؟",
            "رقم غير معروف"
        ),
        "hi" to P(
            "नमस्ते %s! मैं कैसे मदद कर सकता हूँ?",
            "मैं ठीक हूँ, धन्यवाद! आप कैसे हैं?",
            "आपका स्वागत है!",
            "अलविदा! बाद में बात करते हैं।",
            "नमस्ते, उपयोगकर्ता अभी व्यस्त है और बाद में आपसे संपर्क करेगा।",
            "%s की व्हाट्सएप कॉल",
            "%s की आने वाली कॉल",
            "%1\$s कहते हैं: %2\$s",
            "फ़ोन के मालिक",
            "नमस्ते, मैं %1\$s का स्वचालित सहायक हूँ। %1\$s अभी कॉल नहीं ले सकते। मैं कैसे मदद करूँ?",
            "अज्ञात नंबर"
        ),
        "zh" to P(
            "你好%s！有什么可以帮您？",
            "我很好，谢谢！您呢？",
            "不客气！",
            "再见！稍后聊。",
            "您好，机主现在有事，稍后会联系您。",
            "来自%s的WhatsApp来电",
            "%s来电",
            "%1\$s说：%2\$s",
            "机主",
            "您好，我是%1\$s的自动助理。%1\$s现在无法接听电话。请问有什么可以帮您？",
            "未知号码"
        ),
        "ja" to P(
            "こんにちは、%sさん！何かお手伝いできますか？",
            "元気です、ありがとう！あなたは？",
            "どういたしまして！",
            "さようなら！また後で話しましょう。",
            "こんにちは、ただいま本人は手が離せません。後ほど連絡いたします。",
            "%sさんからWhatsAppの着信",
            "%sさんから着信",
            "%1\$s：%2\$s",
            "持ち主",
            "こんにちは、%1\$sの自動アシスタントです。%1\$sは今、電話に出られません。ご用件をどうぞ。",
            "不明な番号"
        ),
        "ko" to P(
            "안녕하세요 %s님! 무엇을 도와드릴까요?",
            "잘 지내요, 고마워요! 당신은요?",
            "천만에요!",
            "안녕히 계세요! 나중에 이야기해요.",
            "안녕하세요, 사용자가 지금 바빠서 나중에 연락드리겠습니다.",
            "%s님의 왓츠앱 전화",
            "%s님의 전화",
            "%1\$s님: %2\$s",
            "휴대폰 주인",
            "안녕하세요, %1\$s님의 자동 비서입니다. %1\$s님은 지금 전화를 받을 수 없습니다. 무엇을 도와드릴까요?",
            "알 수 없는 번호"
        ),
        "ru" to P(
            "Здравствуйте, %s! Чем могу помочь?",
            "Всё хорошо, спасибо! А у вас?",
            "Пожалуйста!",
            "До свидания! Поговорим позже.",
            "Здравствуйте, пользователь сейчас занят и свяжется с вами позже.",
            "Звонок WhatsApp от %s",
            "Входящий звонок от %s",
            "%1\$s говорит: %2\$s",
            "владелец телефона",
            "Здравствуйте, я автоматический помощник %1\$s. %1\$s сейчас не может ответить на звонок. Чем могу помочь?",
            "неизвестный номер"
        ),
        "tr" to P(
            "Merhaba %s! Size nasıl yardımcı olabilirim?",
            "İyiyim, teşekkürler! Siz nasılsınız?",
            "Rica ederim!",
            "Hoşça kalın! Sonra konuşuruz.",
            "Merhaba, kullanıcı şu anda meşgul ve size daha sonra dönecek.",
            "%s kişisinden WhatsApp araması",
            "%s kişisinden gelen arama",
            "%1\$s diyor ki: %2\$s",
            "telefonun sahibi",
            "Merhaba, ben %1\$s adlı kişinin otomatik asistanıyım. %1\$s şu anda aramaya cevap veremiyor. Size nasıl yardımcı olabilirim?",
            "bilinmeyen numara"
        ),
        "nl" to P(
            "Hallo %s! Waarmee kan ik u helpen?",
            "Goed, dank je! En met jou?",
            "Graag gedaan!",
            "Tot ziens! We praten later.",
            "Hallo, de gebruiker is nu bezig en neemt later contact met u op.",
            "WhatsApp-oproep van %s",
            "Inkomende oproep van %s",
            "%1\$s zegt: %2\$s",
            "de eigenaar van de telefoon",
            "Hallo, ik ben de automatische assistent van %1\$s. %1\$s kan nu niet opnemen. Waarmee kan ik u helpen?",
            "een onbekend nummer"
        ),
        "bn" to P(
            "হ্যালো %s! আমি কীভাবে সাহায্য করতে পারি?",
            "আমি ভালো আছি, ধন্যবাদ! আপনি কেমন আছেন?",
            "আপনাকেও স্বাগতম!",
            "বিদায়! পরে কথা হবে।",
            "হ্যালো, ব্যবহারকারী এখন ব্যস্ত আছেন এবং পরে যোগাযোগ করবেন।",
            "%s এর হোয়াটসঅ্যাপ কল",
            "%s এর আসন্ন কল",
            "%1\$s বলছেন: %2\$s",
            "ফোনের মালিক",
            "হ্যালো, আমি %1\$s এর স্বয়ংক্রিয় সহকারী। %1\$s এখন কল ধরতে পারছেন না। আমি কীভাবে সাহায্য করতে পারি?",
            "অজানা নম্বর"
        ),
        "fil" to P(
            "Kumusta %s! Paano kita matutulungan?",
            "Mabuti naman ako, salamat! Ikaw?",
            "Walang anuman!",
            "Paalam! Mag-usap tayo mamaya.",
            "Kumusta, abala ang user ngayon at makikipag-ugnayan sa iyo mamaya.",
            "Tawag sa WhatsApp mula kay %s",
            "Papasok na tawag mula kay %s",
            "Sabi ni %1\$s: %2\$s",
            "may-ari ng telepono",
            "Kumusta, ako ang awtomatikong katulong ni %1\$s. Hindi makasagot si %1\$s ngayon. Paano kita matutulungan?",
            "hindi kilalang numero"
        ),
        "af" to P(
            "Hallo %s! Hoe kan ek jou help?",
            "Dit gaan goed, dankie! En met jou?",
            "Plesier!",
            "Totsiens! Ons praat later.",
            "Hallo, die gebruiker is nou besig en sal later met jou in verbinding tree.",
            "WhatsApp-oproep van %s",
            "Inkomende oproep van %s",
            "%1\$s sê: %2\$s",
            "die eienaar van die foon",
            "Hallo, ek is %1\$s se outomatiese assistent. %1\$s kan nie nou die oproep antwoord nie. Hoe kan ek jou help?",
            "'n onbekende nommer"
        )
    )

    /** Phrase table for a language; languages without a table use English. */
    fun phrases(lang: String): P = T[lang] ?: T.getValue("en")

    private val kwGreet = setOf(
        "hi", "hello", "hey", "hallo", "yo", "mambo", "niaje", "sasa", "habari", "vipi", "hujambo",
        "hamjambo", "shikamoo", "bonjour", "salut", "coucou", "hola", "olá", "ola", "oi", "hei",
        "ciao", "salve", "halo", "merhaba", "selam", "salam"
    )
    private val greetPhrases = listOf(
        "good morning", "good afternoon", "good evening", "good night", "asubuhi", "mchana", "jioni",
        "buenos", "buenas", "bom dia", "boa tarde", "boa noite", "guten morgen", "guten tag",
        "guten abend", "bonsoir", "buongiorno", "buonasera", "selamat", "assalam", "السلام",
        "مرحبا", "أهلا", "नमस्ते", "नमस्कार",
        "你好", "您好", "早上好", "下午好", "晚上好", "こんにちは", "おはよう", "こんばんは", "안녕하세요", "안녕",
        "привет", "здравствуйте", "добрый день", "доброе утро", "добрый вечер", "kumusta", "magandang",
        "হ্যালো", "আসসালামু", "goeie", "goeiedag"
    )
    private val kwHow = listOf(
        "how are you", "how r u", "how's it going", "hows it going", "uko aje", "u hali gani",
        "hali yako", "habari yako", "comment ça va", "ça va", "comment vas-tu", "cómo estás",
        "como estas", "cómo está", "como vai", "tudo bem", "wie geht", "come stai", "apa kabar",
        "nasılsın", "كيف حالك", "कैसे हो",
        "你好吗", "你怎么样", "最近好吗", "元気ですか", "잘 지내", "как дела", "hoe gaan dit", "hoe gaat het",
        "kumusta ka", "কেমন আছ"
    )
    private val kwThanks = listOf(
        "thank", "asante", "shukrani", "merci", "gracias", "obrigad", "danke", "grazie",
        "terima kasih", "teşekkür", "شكرا", "धन्यवाद", "shukran",
        "谢谢", "多谢", "ありがとう", "감사", "고마워", "спасибо", "salamat", "ধন্যবাদ", "dankie", "bedankt"
    )
    private val kwBye = listOf(
        "bye", "goodbye", "see you", "kwaheri", "tutaonana", "au revoir", "adiós", "adios", "tchau",
        "tschüss", "tschuss", "arrivederci", "sampai jumpa", "مع السلامة", "अलविदा",
        "再见", "拜拜", "さようなら", "またね", "안녕히", "до свидания", "paalam", "বিদায়", "totsiens", "tot ziens", "hoşça kal"
    )

    /**
     * Always returns something. If the message is not a simple greeting / thanks / bye / "how are you",
     * we are not sure what is being asked, so we say the user is busy and will catch up later.
     */
    fun reply(sender: String, text: String, lang: String): String {
        val p = phrases(lang)
        val t = text.lowercase().trim()
        val tokens = t.split(Regex("[^\\p{L}\\p{M}']+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty() || tokens.size > 8 || t.length > 40) return p.busy

        fun has(list: List<String>) = list.any { t.contains(it) }

        return when {
            has(kwHow) -> p.how
            has(kwThanks) -> p.thanks
            has(kwBye) -> p.bye
            tokens.any { it in kwGreet } || has(greetPhrases) -> when {
                p.morning.isNotEmpty() && (t.contains("morning") || t.contains("asubuhi")) -> p.morning
                p.afternoon.isNotEmpty() && (t.contains("afternoon") || t.contains("mchana")) -> p.afternoon
                p.evening.isNotEmpty() && (t.contains("evening") || t.contains("night") || t.contains("jioni")) -> p.evening
                else -> p.greet.format(sender)
            }
            else -> p.busy
        }
    }

    fun isBusy(reply: String, lang: String) = reply == phrases(lang).busy

    fun sample(lang: String) = phrases(lang).how
}
