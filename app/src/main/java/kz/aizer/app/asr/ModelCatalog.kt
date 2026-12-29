package kz.aizer.app.asr

enum class PackRegion(val labelKk: String) {
    ALL("Барлығы"),
    INSTALLED("Орнатылған"),
    TURKIC("Түркі"),
    EUROPE("Еуропа"),
    ASIA("Азия"),
    OTHER("Басқа")
}

data class LanguagePack(
    val id: String,
    val fileName: String,
    val titleKk: String,
    val subtitleKk: String,
    val shortBadge: String,
    val languages: List<String>,
    val sizeBytes: Long,
    val region: PackRegion,
    val bundled: Boolean = false,
    val recommended: Boolean = false,
    val cardPalette: Int = 0
) {
    val sizeMb: Int get() = ((sizeBytes + 524_288L) / 1_048_576L).toInt().coerceAtLeast(1)
    val downloadUrl: String
        get() = "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/$fileName"
}

object ModelCatalog {
    const val TINYLID_FILE = "tinylid.bin.gz"
    const val SILERO_VAD_FILE = "silero_vad.onnx.gz"
    const val TINYPAR_FILE = "tinypar.tpar.gz"
    const val DEFAULT_PACK_ID = "kk-ky"

    val packs: List<LanguagePack> = listOf(
        LanguagePack(
            id = "kk-ky",
            fileName = "kk-ky.tzf.gz",
            titleKk = "Қазақша",
            subtitleKk = "Қазақ және қырғыз тілдері. Қолданбамен бірге кірістірілген, интернетсіз бірден істейді.",
            shortBadge = "ҚАЗ",
            languages = listOf("kk", "ky"),
            sizeBytes = 37_766_858L,
            region = PackRegion.TURKIC,
            bundled = true,
            cardPalette = 2
        ),
        LanguagePack(
            id = "en-ru-uk",
            fileName = "en-ru-uk.tzf.gz",
            titleKk = "Орысша / Ағылшынша",
            subtitleKk = "Орыс, ағылшын және украин тілдері. TikTok/Instagram-да орысша видео басталғанда өзі қосылады.",
            shortBadge = "РУС",
            languages = listOf("ru", "en", "uk"),
            sizeBytes = 33_400_935L,
            region = PackRegion.EUROPE,
            recommended = true,
            cardPalette = 0
        ),
        LanguagePack(
            id = "tr-az",
            fileName = "tr-az.tzf.gz",
            titleKk = "Түрікше / Әзербайжанша",
            subtitleKk = "Түрік және әзербайжан тілдері.",
            shortBadge = "TR",
            languages = listOf("tr", "az"),
            sizeBytes = 31_313_496L,
            region = PackRegion.TURKIC,
            cardPalette = 1
        ),
        LanguagePack(
            id = "uz",
            fileName = "uz.tzf.gz",
            titleKk = "Өзбекше",
            subtitleKk = "Өзбек тіліне арналған жеке модель.",
            shortBadge = "UZ",
            languages = listOf("uz"),
            sizeBytes = 34_192_838L,
            region = PackRegion.TURKIC,
            cardPalette = 2
        ),
        LanguagePack(
            id = "tt-ba",
            fileName = "tt-ba.tzf.gz",
            titleKk = "Татарша / Башқұртша",
            subtitleKk = "Татар және башқұрт тілдері.",
            shortBadge = "TT",
            languages = listOf("tt", "ba"),
            sizeBytes = 37_754_681L,
            region = PackRegion.TURKIC,
            cardPalette = 0
        ),
        LanguagePack(
            id = "tk",
            fileName = "tk.tzf.gz",
            titleKk = "Түрікменше",
            subtitleKk = "Түрікмен тілі.",
            shortBadge = "TK",
            languages = listOf("tk"),
            sizeBytes = 36_778_359L,
            region = PackRegion.TURKIC,
            cardPalette = 1
        ),
        LanguagePack(
            id = "en-es-it-pt",
            fileName = "en-es-it-pt.tzf.gz",
            titleKk = "Ағылшын / Испан / Итальян / Португал",
            subtitleKk = "Батыс Еуропаның танымал 4 тілі.",
            shortBadge = "EN+",
            languages = listOf("en", "es", "it", "pt"),
            sizeBytes = 32_201_841L,
            region = PackRegion.EUROPE,
            cardPalette = 2
        ),
        LanguagePack(
            id = "fr-de",
            fileName = "fr-de.tzf.gz",
            titleKk = "Французша / Немісше",
            subtitleKk = "Француз және неміс тілдері.",
            shortBadge = "FR",
            languages = listOf("fr", "de"),
            sizeBytes = 32_274_593L,
            region = PackRegion.EUROPE,
            cardPalette = 0
        ),
        LanguagePack(
            id = "ar",
            fileName = "ar.tzf.gz",
            titleKk = "Арабша",
            subtitleKk = "Араб тілі.",
            shortBadge = "AR",
            languages = listOf("ar"),
            sizeBytes = 31_288_180L,
            region = PackRegion.OTHER,
            cardPalette = 1
        ),
        LanguagePack(
            id = "ko",
            fileName = "ko.tzf.gz",
            titleKk = "Корейше",
            subtitleKk = "Корей тілі.",
            shortBadge = "KO",
            languages = listOf("ko"),
            sizeBytes = 37_771_646L,
            region = PackRegion.ASIA,
            cardPalette = 0
        ),
        LanguagePack(
            id = "ja",
            fileName = "ja.tzf.gz",
            titleKk = "Жапонша",
            subtitleKk = "Жапон тілі.",
            shortBadge = "JA",
            languages = listOf("ja"),
            sizeBytes = 38_764_152L,
            region = PackRegion.ASIA,
            cardPalette = 2
        ),
        LanguagePack(
            id = "zh",
            fileName = "zh.tzf.gz",
            titleKk = "Қытайша",
            subtitleKk = "Мандарин қытай тілі.",
            shortBadge = "ZH",
            languages = listOf("zh"),
            sizeBytes = 37_248_428L,
            region = PackRegion.ASIA,
            cardPalette = 1
        ),
        LanguagePack(
            id = "yue",
            fileName = "yue.tzf.gz",
            titleKk = "Кантонша",
            subtitleKk = "Кантон диалектісі.",
            shortBadge = "YUE",
            languages = listOf("yue"),
            sizeBytes = 39_728_127L,
            region = PackRegion.ASIA,
            cardPalette = 0
        ),
        LanguagePack(
            id = "mn",
            fileName = "mn.tzf.gz",
            titleKk = "Моңғолша",
            subtitleKk = "Моңғол тілі.",
            shortBadge = "MN",
            languages = listOf("mn"),
            sizeBytes = 36_715_471L,
            region = PackRegion.ASIA,
            cardPalette = 2
        ),
        LanguagePack(
            id = "tg",
            fileName = "tg.tzf.gz",
            titleKk = "Тәжікше",
            subtitleKk = "Тәжік тілі.",
            shortBadge = "TG",
            languages = listOf("tg"),
            sizeBytes = 36_742_394L,
            region = PackRegion.ASIA,
            cardPalette = 1
        ),
        LanguagePack(
            id = "fa",
            fileName = "fa.tzf.gz",
            titleKk = "Парсыша",
            subtitleKk = "Парсы (фарси) тілі.",
            shortBadge = "FA",
            languages = listOf("fa"),
            sizeBytes = 35_815_690L,
            region = PackRegion.OTHER,
            cardPalette = 0
        ),
        LanguagePack(
            id = "en-fa",
            fileName = "en-fa.tzf.gz",
            titleKk = "Ағылшын / Парсы",
            subtitleKk = "Ағылшын және парсы тілдері.",
            shortBadge = "EN/FA",
            languages = listOf("en", "fa"),
            sizeBytes = 30_111_631L,
            region = PackRegion.OTHER,
            cardPalette = 2
        ),
        LanguagePack(
            id = "hi-mr-ur",
            fileName = "hi-mr-ur.tzf.gz",
            titleKk = "Хинди / Маратхи / Урду",
            subtitleKk = "Үндістан мен Пәкістан тілдері.",
            shortBadge = "HI",
            languages = listOf("hi", "mr", "ur"),
            sizeBytes = 31_845_582L,
            region = PackRegion.ASIA,
            cardPalette = 1
        ),
        LanguagePack(
            id = "id-ms",
            fileName = "id-ms.tzf.gz",
            titleKk = "Индонезия / Малай",
            subtitleKk = "Индонезия және малай тілдері.",
            shortBadge = "ID",
            languages = listOf("id", "ms"),
            sizeBytes = 31_307_736L,
            region = PackRegion.ASIA,
            cardPalette = 2
        ),
        LanguagePack(
            id = "vi",
            fileName = "vi.tzf.gz",
            titleKk = "Вьетнамша",
            subtitleKk = "Вьетнам тілі.",
            shortBadge = "VI",
            languages = listOf("vi"),
            sizeBytes = 36_794_068L,
            region = PackRegion.ASIA,
            cardPalette = 0
        ),
        LanguagePack(
            id = "th-lo",
            fileName = "th-lo.tzf.gz",
            titleKk = "Тай / Лаос",
            subtitleKk = "Тай және лаос тілдері.",
            shortBadge = "TH",
            languages = listOf("th", "lo"),
            sizeBytes = 36_804_870L,
            region = PackRegion.ASIA,
            cardPalette = 1
        ),
        LanguagePack(
            id = "be",
            fileName = "be.tzf.gz",
            titleKk = "Беларусша",
            subtitleKk = "Беларус тілі.",
            shortBadge = "BE",
            languages = listOf("be"),
            sizeBytes = 36_771_925L,
            region = PackRegion.EUROPE,
            cardPalette = 2
        ),
        LanguagePack(
            id = "ka-hy",
            fileName = "ka-hy.tzf.gz",
            titleKk = "Грузинше / Армянша",
            subtitleKk = "Грузин және армян тілдері.",
            shortBadge = "KA",
            languages = listOf("ka", "hy"),
            sizeBytes = 36_813_389L,
            region = PackRegion.EUROPE,
            cardPalette = 1
        ),
        LanguagePack(
            id = "pl-cs-sk",
            fileName = "pl-cs-sk.tzf.gz",
            titleKk = "Поляк / Чех / Словак",
            subtitleKk = "Орталық Еуропа тілдері.",
            shortBadge = "PL",
            languages = listOf("pl", "cs", "sk"),
            sizeBytes = 31_813_763L,
            region = PackRegion.EUROPE,
            cardPalette = 0
        ),
        LanguagePack(
            id = "nl-sv-no-da-is-af",
            fileName = "nl-sv-no-da-is-af.tzf.gz",
            titleKk = "Нидерланд / Швед / Норвег / Дат",
            subtitleKk = "Солтүстік Еуропа және африкаанс.",
            shortBadge = "NL+",
            languages = listOf("nl", "sv", "no", "da", "is", "af"),
            sizeBytes = 38_278_216L,
            region = PackRegion.EUROPE,
            cardPalette = 2
        ),
        LanguagePack(
            id = "hu-fi-et",
            fileName = "hu-fi-et.tzf.gz",
            titleKk = "Венгр / Фин / Эстон",
            subtitleKk = "Фин-угор тілдер тобы.",
            shortBadge = "HU",
            languages = listOf("hu", "fi", "et"),
            sizeBytes = 37_774_766L,
            region = PackRegion.EUROPE,
            cardPalette = 1
        ),
        LanguagePack(
            id = "ro-sq",
            fileName = "ro-sq.tzf.gz",
            titleKk = "Румын / Албан",
            subtitleKk = "Румын және албан тілдері.",
            shortBadge = "RO",
            languages = listOf("ro", "sq"),
            sizeBytes = 36_809_390L,
            region = PackRegion.EUROPE,
            cardPalette = 0
        ),
        LanguagePack(
            id = "bg-sr-hr-bs-sl-mk",
            fileName = "bg-sr-hr-bs-sl-mk.tzf.gz",
            titleKk = "Болгар / Серб / Хорват+",
            subtitleKk = "Оңтүстік славян тілдері.",
            shortBadge = "SR+",
            languages = listOf("bg", "sr", "hr", "bs", "sl", "mk"),
            sizeBytes = 36_792_910L,
            region = PackRegion.EUROPE,
            cardPalette = 2
        ),
        LanguagePack(
            id = "el",
            fileName = "el.tzf.gz",
            titleKk = "Грекше",
            subtitleKk = "Грек тілі.",
            shortBadge = "EL",
            languages = listOf("el"),
            sizeBytes = 35_845_004L,
            region = PackRegion.EUROPE,
            cardPalette = 1
        ),
        LanguagePack(
            id = "lt-lv",
            fileName = "lt-lv.tzf.gz",
            titleKk = "Литва / Латыш",
            subtitleKk = "Балтық тілдері.",
            shortBadge = "LT",
            languages = listOf("lt", "lv"),
            sizeBytes = 36_807_639L,
            region = PackRegion.EUROPE,
            cardPalette = 0
        ),
        LanguagePack(
            id = "he",
            fileName = "he.tzf.gz",
            titleKk = "Иврит",
            subtitleKk = "Иврит тілі.",
            shortBadge = "HE",
            languages = listOf("he"),
            sizeBytes = 37_799_563L,
            region = PackRegion.OTHER,
            cardPalette = 2
        ),
        LanguagePack(
            id = "ku",
            fileName = "ku.tzf.gz",
            titleKk = "Күрдше",
            subtitleKk = "Күрд тілі.",
            shortBadge = "KU",
            languages = listOf("ku"),
            sizeBytes = 36_787_158L,
            region = PackRegion.OTHER,
            cardPalette = 1
        ),
        LanguagePack(
            id = "bn",
            fileName = "bn.tzf.gz",
            titleKk = "Бенгалша",
            subtitleKk = "Бенгал тілі.",
            shortBadge = "BN",
            languages = listOf("bn"),
            sizeBytes = 35_834_382L,
            region = PackRegion.ASIA,
            cardPalette = 0
        ),
        LanguagePack(
            id = "gu-bn-pa-si-or-as",
            fileName = "gu-bn-pa-si-or-as.tzf.gz",
            titleKk = "Гуджарати / Пенджаби / Сингал+",
            subtitleKk = "Оңтүстік Азия тілдері.",
            shortBadge = "PA+",
            languages = listOf("gu", "bn", "pa", "si", "or", "as"),
            sizeBytes = 38_290_793L,
            region = PackRegion.ASIA,
            cardPalette = 2
        ),
        LanguagePack(
            id = "ta-te-kn-ml",
            fileName = "ta-te-kn-ml.tzf.gz",
            titleKk = "Тамил / Телугу / Каннада / Малаялам",
            subtitleKk = "Дравид тілдері.",
            shortBadge = "TA+",
            languages = listOf("ta", "te", "kn", "ml"),
            sizeBytes = 38_749_394L,
            region = PackRegion.ASIA,
            cardPalette = 1
        ),
        LanguagePack(
            id = "my",
            fileName = "my.tzf.gz",
            titleKk = "Бирмаша",
            subtitleKk = "Мьянма (бирма) тілі.",
            shortBadge = "MY",
            languages = listOf("my"),
            sizeBytes = 35_838_550L,
            region = PackRegion.ASIA,
            cardPalette = 0
        ),
        LanguagePack(
            id = "en-km",
            fileName = "en-km.tzf.gz",
            titleKk = "Ағылшын / Кхмер",
            subtitleKk = "Ағылшын және кхмер тілдері.",
            shortBadge = "KM",
            languages = listOf("en", "km"),
            sizeBytes = 30_127_841L,
            region = PackRegion.ASIA,
            cardPalette = 2
        ),
        LanguagePack(
            id = "am",
            fileName = "am.tzf.gz",
            titleKk = "Амхарша",
            subtitleKk = "Эфиопияның амхар тілі.",
            shortBadge = "AM",
            languages = listOf("am"),
            sizeBytes = 36_730_123L,
            region = PackRegion.OTHER,
            cardPalette = 1
        )
    )

    fun findById(id: String): LanguagePack? = packs.firstOrNull { it.id == id }

    /** Maps a detected ISO language code from tinylid to the best pack (preferring installed packs). */
    fun findBestPackForLanguage(langCode: String, installedIds: Set<String>): LanguagePack? {
        val norm = langCode.lowercase().trim()
        val matches = packs.filter { norm in it.languages }
        if (matches.isEmpty()) return null
        // Prefer exact installed pack (e.g., ru -> en-ru-uk, en -> en-ru-uk if installed)
        return matches.firstOrNull { it.id in installedIds }
            ?: matches.firstOrNull { it.recommended }
            ?: matches.firstOrNull()
    }

    fun languageLabelKk(langCode: String): String = when (langCode.lowercase()) {
        "kk" -> "Қазақ тілі"
        "ky" -> "Қырғыз тілі"
        "ru" -> "Орыс тілі"
        "en" -> "Ағылшын тілі"
        "uk" -> "Украин тілі"
        "tr" -> "Түрік тілі"
        "uz" -> "Өзбек тілі"
        "az" -> "Әзербайжан тілі"
        "tt" -> "Татар тілі"
        "ko" -> "Корей тілі"
        "ja" -> "Жапон тілі"
        "zh" -> "Қытай тілі"
        "ar" -> "Араб тілі"
        "fr" -> "Француз тілі"
        "de" -> "Неміс тілі"
        "es" -> "Испан тілі"
        else -> langCode.uppercase()
    }
}
