# aizer

Телефонға арналған, **100% оффлайн** жұмыс істейтін қалқымалы (overlay) тікелей субтитр қолданбасы — [TelegramMessenger/TinyASR](https://huggingface.co/TelegramMessenger/TinyASR) (`dkaraush/tinyasr`) негізінде жасалған.

## Жүктеп алу

Соңғы дайын APK-ны [Releases](https://github.com/kuanyshbekzigit122/aizer/releases/latest) бетінен жүктеп алыңыз (`aizer-0.4.2.apk` — толық 46.31 MB, немесе бұрын орнатылған телефонға `aizer-0.4.2-lite.apk` — 4.10 MB, `arm64-v8a`, Android 10+ / 12–16).

Орнатылғаннан кейін келесі нұсқаларды сырттан APK тасымай-ақ **Баптау → Жаңарту** бөлімінен бір батырмамен жаңартуға болады (`kuanyshbekzigit122/aizer` әдепкі ретінде орнатылған).

## Мүмкіндіктері

* **Floating Bubble:** экран шетіне магнитпен жабысады, сүйрегенде артынан пастель/Material You **аура/шлейф** эффекті қалады.
* **Екі дыбыс көзі:** **Мик** (`AudioRecord`, 16 kHz mono) және **Видео** (`AudioPlaybackCapture`, TikTok / Instagram Reels / YouTube).
* **Файл және Telegram субтитрлау:** **Бөлісу → aizer** немесе **Тарих → Аудио / видео таңдау** арқылы `.ogg`/`.opus`, `.mp3`, `.m4a`, `.mp4`, `.mkv`, `.webm` файлдарын `tinyasr_file` + `tinypar` көмегімен абзацталған `.txt` және таймкодты `.srt` субтитрға айналдырады.
* **Тарих және іздеу:** көпіршік жабылғанда және файл өңделгенде соңғы 120 транскрипт локалды сақталып, іздеуге, сүзуге, көшіруге және `.txt`/`.srt` ретінде бөлісуге болады.
* **Material You үй экраны виджеті:** Android 12+ динамикалық түстеріндегі шағын виджет — 1 басумен көпіршікті іске қосу/тоқтату.
* **Dot-Grid аудиовизуализатор және «Таза видео» режимі:** тек TikTok пен Instagram-да рамкасыз, экран жиегіне толық енімен кіріктіріліп, тек дауыс танылғанда шығады (`FLAG_NOT_TOUCHABLE` + `alpha 0.76`). Субтитр нүктелерден бөлек, жоғары контрастты `#0B0D14` капсулада көрсетіледі; басқару жолағы 3 с соң жасырылып, субтитрді басқанда қайта ашылады.
* **Тілдер:** қазақша (`kk-ky`) APK ішінде; тағы 37 тіл пакеті (соның ішінде `en-ru-uk`) **Тілдер** бетінен жүктеледі; `tinylid` бөлек фон ағынында тілді автоматты ауыстырады.
* **Көшіру:** қысқа басу — соңғы сөйлем, ұстап тұру — бүкіл көрініп тұрған мәтін.
* **Өз-өзіне жаңарту:** GitHub Releases API немесе `update.json` арқылы `packageName`, `versionCode` және `SHA-256` тексерісімен, плюс күніне 1 рет фонда тексеріп хабарлайтын `JobScheduler`.

## Құпиялылық және рұқсаттар

* Барлық дауыс тану құрылғының өзінде өтеді — аудио ешқандай серверге жіберілмейді.
* `AccessibilityService` (`canRetrieveWindowContent="false"`) экран мазмұнын оқымайды, тек TikTok/Instagram ашылғанын анықтайды.
* Интернет тек қосымша тіл пакеттерін жүктеуге және жаңарту тексеруге пайдаланылады.

## Құрастыру (Developer note)

1. `dkaraush/tinyasr` репосынан Rust `aarch64-linux-android` + `--features c-api` арқылы `libtinyasr.a` жинап, `app/src/main/cpp/tinyasr_bridge.cpp`-пен `app/src/main/jniLibs/arm64-v8a/libtinyasr_bridge.so` байланыстырыңыз.
2. `TelegramMessenger/TinyASR` ішінен `kk-ky.tzf.gz`, `tinylid.bin.gz`, `silero_vad.onnx.gz`, `tinypar.tpar.gz` файлдарын `app/src/main/assets/models/` папкасына салыңыз.
3. `./gradlew assembleRelease` (немесе Gradle 8.10.2 + JDK 21) іске қосыңыз.

## Лицензия

Бұл жоба **GPL-3.0-or-later** лицензиясымен таратылады (`LICENSE` файлын қараңыз). TinyASR, tinylid және Silero VAD жобаларына алғыс.
