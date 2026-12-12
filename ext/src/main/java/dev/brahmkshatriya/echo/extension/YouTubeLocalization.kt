package dev.brahmkshatriya.echo.extension

import java.util.Locale

internal object YouTubeLocalization {
    private val keys = listOf("general", "developer", "thumb", "thumbHelp", "video", "videoHelp", "quality", "qualityHelp", "best", "diagnostics", "diagHelp", "report", "reportHelp", "copy", "copyHelp", "export", "exportHelp", "copied", "saved", "copyFailed", "exportFailed", "disabled")
    private val labels = mapOf(
        "en" to listOf(
            "General",
            "Developer",
            "High Thumbnail Quality",
            "Use high quality thumbnails; increases data usage.",
            "Prefer Videos",
            "Prefer videos over audio when available.",
            "Video Quality (usually only 360p available)",
            "Maximum video quality. Higher quality uses more data and may buffer more.",
            "Best Available",
            "Diagnostic Mode (DEV)",
            "Record stream extraction, errors, retries and response times.",
            "Diagnostic Report",
            "Open, select all and copy. Up to 200 recent events.",
            "Copy diagnostic report",
            "Copy the complete latest report to the clipboard.",
            "Export diagnostic report (.txt)",
            "Save the complete latest report in Downloads (Android 10+).",
            "Diagnostic report copied.",
            "Diagnostic report saved:",
            "Copy unavailable. Use the report text field.",
            "Export unavailable. Use copy or the report text field.",
            "Diagnostic Mode is disabled."
        ),
        "it" to listOf(
            "Generale",
            "Sviluppatore",
            "Miniature di alta qualità",
            "Usa miniature di alta qualità; aumenta il consumo di dati.",
            "Preferisci video",
            "Preferisci i video all’audio quando disponibili.",
            "Qualità video (di solito è disponibile solo 360p)",
            "Qualità video massima. Una qualità superiore consuma più dati e può aumentare il buffering.",
            "Migliore disponibile",
            "Modalità diagnostica (DEV)",
            "Registra estrazione degli stream, errori, tentativi e tempi di risposta.",
            "Report diagnostico",
            "Apri, seleziona tutto e copia. Fino a 200 eventi recenti.",
            "Copia report diagnostico",
            "Copia il report completo aggiornato negli appunti.",
            "Esporta report diagnostico (.txt)",
            "Salva il report completo aggiornato in Download (Android 10+).",
            "Report diagnostico copiato.",
            "Report diagnostico salvato:",
            "Copia non disponibile. Usa il campo di testo del report.",
            "Esportazione non disponibile. Usa Copia o il campo di testo.",
            "Modalità diagnostica disattivata."
        ),
        "fr" to listOf(
            "Général",
            "Développeur",
            "Miniatures haute qualité",
            "Utiliser des miniatures haute qualité, avec plus de données.",
            "Préférer les vidéos",
            "Préférer les vidéos à l’audio si disponibles.",
            "Qualité vidéo (souvent 360p seulement)",
            "Qualité maximale. Une qualité supérieure consomme plus de données.",
            "Meilleure disponible",
            "Mode diagnostic (DEV)",
            "Journaliser les extractions, erreurs, tentatives et temps de réponse.",
            "Rapport de diagnostic",
            "Ouvrir, tout sélectionner et copier. Jusqu’à 200 événements.",
            "Copier le rapport de diagnostic",
            "Copier le rapport complet dans le presse-papiers.",
            "Exporter le rapport (.txt)",
            "Enregistrer le rapport complet dans Téléchargements (Android 10+).",
            "Rapport copié.",
            "Rapport enregistré :",
            "Copie indisponible. Utilisez le champ de texte.",
            "Export indisponible. Utilisez la copie ou le champ de texte.",
            "Mode diagnostic désactivé."
        ),
        "es" to listOf(
            "General",
            "Desarrollador",
            "Miniaturas de alta calidad",
            "Usar miniaturas de alta calidad; consume más datos.",
            "Preferir vídeos",
            "Preferir vídeos al audio cuando estén disponibles.",
            "Calidad de vídeo (normalmente solo 360p)",
            "Calidad máxima. Una calidad mayor consume más datos.",
            "Mejor disponible",
            "Modo de diagnóstico (DEV)",
            "Registrar extracción, errores, intentos y tiempos de respuesta.",
            "Informe de diagnóstico",
            "Abre, selecciona todo y copia. Hasta 200 eventos.",
            "Copiar informe de diagnóstico",
            "Copia el informe completo actualizado al portapapeles.",
            "Exportar informe (.txt)",
            "Guarda el informe completo en Descargas (Android 10+).",
            "Informe copiado.",
            "Informe guardado:",
            "Copia no disponible. Usa el campo de texto.",
            "Exportación no disponible. Usa copiar o el campo de texto.",
            "Modo de diagnóstico desactivado."
        ),
        "de" to listOf(
            "Allgemein",
            "Entwickler",
            "Hochwertige Vorschaubilder",
            "Hochwertige Vorschaubilder verwenden; benötigt mehr Daten.",
            "Videos bevorzugen",
            "Videos gegenüber Audio bevorzugen, falls verfügbar.",
            "Videoqualität (meist nur 360p)",
            "Maximale Videoqualität. Höhere Qualität benötigt mehr Daten.",
            "Beste verfügbare",
            "Diagnosemodus (DEV)",
            "Extraktion, Fehler, Versuche und Antwortzeiten protokollieren.",
            "Diagnosebericht",
            "Öffnen, alles auswählen und kopieren. Bis zu 200 Ereignisse.",
            "Diagnosebericht kopieren",
            "Den vollständigen aktuellen Bericht in die Zwischenablage kopieren.",
            "Diagnosebericht exportieren (.txt)",
            "Vollständigen Bericht in Downloads speichern (Android 10+).",
            "Bericht kopiert.",
            "Bericht gespeichert:",
            "Kopieren nicht verfügbar. Textfeld verwenden.",
            "Export nicht verfügbar. Kopieren oder Textfeld verwenden.",
            "Diagnosemodus deaktiviert."
        ),
        "pt" to listOf(
            "Geral",
            "Desenvolvedor",
            "Miniaturas de alta qualidade",
            "Usar miniaturas de alta qualidade; consome mais dados.",
            "Preferir vídeos",
            "Preferir vídeos ao áudio quando disponíveis.",
            "Qualidade do vídeo (geralmente apenas 360p)",
            "Qualidade máxima. Maior qualidade consome mais dados.",
            "Melhor disponível",
            "Modo de diagnóstico (DEV)",
            "Registar extração, erros, tentativas e tempos de resposta.",
            "Relatório de diagnóstico",
            "Abrir, selecionar tudo e copiar. Até 200 eventos.",
            "Copiar relatório de diagnóstico",
            "Copiar relatório completo para a área de transferência.",
            "Exportar relatório (.txt)",
            "Guardar relatório completo em Downloads (Android 10+).",
            "Relatório copiado.",
            "Relatório guardado:",
            "Cópia indisponível. Use o campo de texto.",
            "Exportação indisponível. Use copiar ou o campo de texto.",
            "Modo de diagnóstico desativado."
        ),
        "ru" to listOf(
            "Общие",
            "Разработчик",
            "Эскизы высокого качества",
            "Использовать качественные эскизы; расходуется больше трафика.",
            "Предпочитать видео",
            "Предпочитать видео звуку, если доступно.",
            "Качество видео (обычно только 360p)",
            "Максимальное качество видео. Выше качество — больше трафика.",
            "Лучшее доступное",
            "Режим диагностики (DEV)",
            "Записывать извлечение, ошибки, попытки и время ответа.",
            "Отчёт диагностики",
            "Откройте, выделите всё и скопируйте. До 200 событий.",
            "Копировать отчёт",
            "Копировать полный актуальный отчёт в буфер обмена.",
            "Экспорт отчёта (.txt)",
            "Сохранить полный отчёт в загрузки (Android 10+).",
            "Отчёт скопирован.",
            "Отчёт сохранён:",
            "Копирование недоступно. Используйте текстовое поле.",
            "Экспорт недоступен. Используйте копирование или текстовое поле.",
            "Режим диагностики выключен."
        ),
        "pl" to listOf(
            "Ogólne",
            "Deweloper",
            "Miniatury wysokiej jakości",
            "Używaj miniatur wysokiej jakości; większe zużycie danych.",
            "Preferuj wideo",
            "Preferuj wideo zamiast audio, gdy dostępne.",
            "Jakość wideo (zwykle tylko 360p)",
            "Maksymalna jakość wideo. Wyższa jakość zużywa więcej danych.",
            "Najlepsza dostępna",
            "Tryb diagnostyczny (DEV)",
            "Zapisuj ekstrakcję, błędy, próby i czasy odpowiedzi.",
            "Raport diagnostyczny",
            "Otwórz, zaznacz wszystko i skopiuj. Do 200 zdarzeń.",
            "Kopiuj raport diagnostyczny",
            "Skopiuj pełny aktualny raport do schowka.",
            "Eksportuj raport (.txt)",
            "Zapisz pełny raport w Pobranych (Android 10+).",
            "Raport skopiowany.",
            "Raport zapisany:",
            "Kopiowanie niedostępne. Użyj pola tekstowego.",
            "Eksport niedostępny. Użyj kopiowania lub pola tekstowego.",
            "Tryb diagnostyczny wyłączony."
        ),
        "tr" to listOf(
            "Genel",
            "Geliştirici",
            "Yüksek kaliteli küçük resimler",
            "Yüksek kaliteli küçük resimler kullan; daha fazla veri tüketir.",
            "Videoları tercih et",
            "Mevcut olduğunda ses yerine video tercih et.",
            "Video kalitesi (genellikle yalnızca 360p)",
            "En yüksek video kalitesi. Daha yüksek kalite daha fazla veri kullanır.",
            "Mevcut en iyi",
            "Tanılama modu (DEV)",
            "Akış çıkarma, hatalar, denemeler ve yanıt sürelerini kaydet.",
            "Tanılama raporu",
            "Aç, tümünü seç ve kopyala. En fazla 200 olay.",
            "Tanılama raporunu kopyala",
            "Güncel tam raporu panoya kopyala.",
            "Raporu dışa aktar (.txt)",
            "Tam raporu İndirilenler’e kaydet (Android 10+).",
            "Rapor kopyalandı.",
            "Rapor kaydedildi:",
            "Kopyalama kullanılamıyor. Metin alanını kullan.",
            "Dışa aktarma kullanılamıyor. Kopyala veya metin alanını kullan.",
            "Tanılama modu kapalı."
        ),
        "ja" to listOf(
            "一般",
            "開発者",
            "高画質サムネイル",
            "高画質サムネイルを使用します。データ使用量が増えます。",
            "動画を優先",
            "利用可能な場合は音声より動画を優先します。",
            "動画画質（通常は360pのみ）",
            "最大動画画質。高画質ほどデータ使用量が増えます。",
            "利用可能な最高画質",
            "診断モード (DEV)",
            "抽出、エラー、試行、応答時間を記録します。",
            "診断レポート",
            "開いて全選択しコピー。最大200件のイベント。",
            "診断レポートをコピー",
            "最新の完全なレポートをクリップボードにコピーします。",
            "レポートをエクスポート (.txt)",
            "完全なレポートをダウンロードに保存 (Android 10+)。",
            "レポートをコピーしました。",
            "レポートを保存しました：",
            "コピーできません。テキスト欄を使用してください。",
            "エクスポートできません。コピーまたはテキスト欄を使用してください。",
            "診断モードは無効です。"
        ),
        "zh" to listOf(
            "常规",
            "开发者",
            "高质量缩略图",
            "使用高质量缩略图，会增加流量。",
            "优先视频",
            "有视频时优先播放视频而非音频。",
            "视频画质（通常仅有360p）",
            "最高视频画质。画质越高，流量消耗越多。",
            "最佳可用",
            "诊断模式 (DEV)",
            "记录流提取、错误、尝试和响应时间。",
            "诊断报告",
            "打开后全选复制，最多200条事件。",
            "复制诊断报告",
            "将最新完整报告复制到剪贴板。",
            "导出诊断报告 (.txt)",
            "将完整报告保存到下载文件夹 (Android 10+)。",
            "报告已复制。",
            "报告已保存：",
            "无法复制，请使用报告文本框。",
            "无法导出，请使用复制或文本框。",
            "诊断模式已禁用。"
        ),
        "ko" to listOf(
            "일반",
            "개발자",
            "고화질 썸네일",
            "고화질 썸네일을 사용하면 데이터 사용량이 늘어납니다.",
            "동영상 우선",
            "가능하면 오디오보다 동영상을 우선합니다.",
            "동영상 화질 (보통 360p만 가능)",
            "최대 동영상 화질. 화질이 높을수록 데이터 사용량이 늘어납니다.",
            "최고 화질",
            "진단 모드 (DEV)",
            "추출, 오류, 시도 및 응답 시간을 기록합니다.",
            "진단 보고서",
            "열고 모두 선택하여 복사. 최대 200개 이벤트.",
            "진단 보고서 복사",
            "최신 전체 보고서를 클립보드에 복사합니다.",
            "보고서 내보내기 (.txt)",
            "전체 보고서를 다운로드에 저장 (Android 10+).",
            "보고서가 복사되었습니다.",
            "보고서가 저장되었습니다:",
            "복사할 수 없습니다. 텍스트 필드를 사용하세요.",
            "내보낼 수 없습니다. 복사 또는 텍스트 필드를 사용하세요.",
            "진단 모드가 비활성화되었습니다."
        ),
        "ar" to listOf(
            "عام",
            "المطور",
            "صور مصغرة عالية الجودة",
            "استخدام صور مصغرة عالية الجودة يزيد استهلاك البيانات.",
            "تفضيل الفيديو",
            "تفضيل الفيديو على الصوت عند توفره.",
            "جودة الفيديو (غالبًا 360p فقط)",
            "أقصى جودة للفيديو. الجودة الأعلى تستهلك بيانات أكثر.",
            "أفضل جودة متاحة",
            "وضع التشخيص (DEV)",
            "تسجيل الاستخراج والأخطاء والمحاولات وأوقات الاستجابة.",
            "تقرير التشخيص",
            "افتح وحدد الكل وانسخ. حتى 200 حدث.",
            "نسخ تقرير التشخيص",
            "نسخ أحدث تقرير كامل إلى الحافظة.",
            "تصدير التقرير (.txt)",
            "حفظ التقرير الكامل في التنزيلات (Android 10+).",
            "تم نسخ التقرير.",
            "تم حفظ التقرير:",
            "النسخ غير متاح. استخدم حقل النص.",
            "التصدير غير متاح. استخدم النسخ أو حقل النص.",
            "وضع التشخيص معطّل."
        )
    )
    private val audio = mapOf(
        "en" to listOf("Audio Quality", "Maximum audio bitrate for playback. Higher quality uses more data.", "Low (64 kbps)", "Standard (128 kbps)", "High / Opus (160-256 kbps)"),
        "it" to listOf("Qualità audio", "Bitrate audio massimo per la riproduzione. Una qualità superiore consuma più dati.", "Bassa (64 kbps)", "Standard (128 kbps)", "Alta / Opus (160-256 kbps)"),
        "fr" to listOf("Qualité audio", "Débit audio maximal pour la lecture. Une qualité supérieure consomme plus de données.", "Faible (64 kbps)", "Standard (128 kbps)", "Élevée / Opus (160-256 kbps)"),
        "es" to listOf("Calidad de audio", "Tasa de bits máxima de audio. Una calidad mayor consume más datos.", "Baja (64 kbps)", "Estándar (128 kbps)", "Alta / Opus (160-256 kbps)"),
        "de" to listOf("Audioqualität", "Maximale Audio-Bitrate für die Wiedergabe. Höhere Qualität verbraucht mehr Daten.", "Niedrig (64 kbps)", "Standard (128 kbps)", "Hoch / Opus (160-256 kbps)"),
        "pt" to listOf("Qualidade de áudio", "Taxa de bits máxima de áudio. Uma qualidade maior consome mais dados.", "Baixa (64 kbps)", "Padrão (128 kbps)", "Alta / Opus (160-256 kbps)"),
        "ru" to listOf("Качество звука", "Максимальный битрейт звука. Более высокое качество расходует больше данных.", "Низкое (64 кбит/с)", "Стандартное (128 кбит/с)", "Высокое / Opus (160-256 кбит/с)"),
        "pl" to listOf("Jakość dźwięku", "Maksymalna przepływność dźwięku. Wyższa jakość zużywa więcej danych.", "Niska (64 kbps)", "Standardowa (128 kbps)", "Wysoka / Opus (160-256 kbps)"),
        "tr" to listOf("Ses kalitesi", "Maksimum ses bit hızı. Daha yüksek kalite daha fazla veri kullanır.", "Düşük (64 kbps)", "Standart (128 kbps)", "Yüksek / Opus (160-256 kbps)"),
        "ja" to listOf("音質", "再生時の最大音声ビットレート。高音質ほどデータ使用量が増えます。", "低 (64 kbps)", "標準 (128 kbps)", "高 / Opus (160-256 kbps)"),
        "zh" to listOf("音频质量", "播放时的最高音频比特率。更高的音质会消耗更多数据。", "低 (64 kbps)", "标准 (128 kbps)", "高 / Opus (160-256 kbps)"),
        "ko" to listOf("오디오 품질", "최대 오디오 비트레이트입니다. 품질이 높을수록 데이터 사용량이 증가합니다.", "낮음 (64 kbps)", "표준 (128 kbps)", "높음 / Opus (160-256 kbps)"),
        "ar" to listOf("جودة الصوت", "الحد الأقصى لمعدل بت الصوت. الجودة الأعلى تستهلك بيانات أكثر.", "منخفضة (64 kbps)", "قياسية (128 kbps)", "عالية / Opus (160-256 kbps)")
    )
    // Existing host translations win. Only known settings receive offline fallback.
    fun originalSetting(key: String, locale: Locale): String? {
        val language = locale.language.lowercase(Locale.ROOT)
        // Preserve the upstream original English strings and unknown-language fallback.
        if (language == "en" || language !in labels) return null
        return when (key) {
            "providers.high_thumbnail_quality_366638" -> text("thumb", locale)
            "providers.use_high_quality_thumbnails_will_cause_more_data_4a8f49" -> text("thumbHelp", locale)
            "providers.prefer_videos_780643" -> text("video", locale)
            "providers.prefer_videos_over_audio_when_available_e6d1a0" -> text("videoHelp", locale)
            "providers.video_quality_most_of_time_only_360p_is_availabl_32db7e" -> text("quality", locale)
            "providers.maximum_video_quality_for_playback_higher_qualit_58ed84" -> text("qualityHelp", locale)
            "providers.best_available_23784f" -> text("best", locale)
            "providers.audio_quality_25b5fc" -> audio[language]?.get(0)
            "providers.maximum_audio_bitrate_for_playback_higher_qualit_c61efe" -> audio[language]?.get(1)
            "providers.low_64_kbps_0d30be" -> audio[language]?.get(2)
            "providers.standard_128_kbps_78c5aa" -> audio[language]?.get(3)
            "providers.high_opus_160_256_kbps_c2503e" -> audio[language]?.get(4)
            else -> null
        }
    }
    private val warmupLabels = mapOf(
        "en" to listOf("Smart Startup Warmup", "Prepare local components when the extension loads. No automatic searches or audio requests. Restart Echo to apply."),
        "it" to listOf("Smart Startup Warmup", "Prepara i componenti locali al caricamento dell’estensione. Nessuna ricerca o richiesta audio automatica. Riavvia Echo per applicare."),
        "fr" to listOf("Préparation intelligente au démarrage", "Prépare les composants locaux au chargement de l’extension. Aucune recherche ni requête audio automatique. Redémarrez Echo pour appliquer."),
        "es" to listOf("Preparación inteligente al inicio", "Prepara los componentes locales al cargar la extensión. Sin búsquedas ni solicitudes de audio automáticas. Reinicia Echo para aplicar."),
        "de" to listOf("Intelligente Startvorbereitung", "Bereitet lokale Komponenten beim Laden der Erweiterung vor. Keine automatischen Suchen oder Audioanfragen. Echo zum Anwenden neu starten."),
        "pt" to listOf("Preparação inteligente na inicialização", "Prepara componentes locais ao carregar a extensão. Sem pesquisas ou pedidos de áudio automáticos. Reinicie o Echo para aplicar."),
        "ru" to listOf("Умная подготовка при запуске", "Подготавливает локальные компоненты при загрузке расширения. Без автоматического поиска и аудиозапросов. Перезапустите Echo для применения."),
        "pl" to listOf("Inteligentne przygotowanie przy starcie", "Przygotowuje lokalne komponenty podczas ładowania rozszerzenia. Bez automatycznych wyszukiwań ani żądań audio. Uruchom ponownie Echo, aby zastosować."),
        "tr" to listOf("Akıllı başlangıç hazırlığı", "Uzantı yüklenirken yerel bileşenleri hazırlar. Otomatik arama veya ses isteği yoktur. Uygulamak için Echo’yu yeniden başlatın."),
        "ja" to listOf("スマート起動準備", "拡張機能の読み込み時にローカルコンポーネントを準備します。自動検索や音声リクエストは行いません。適用するには Echo を再起動してください。"),
        "zh" to listOf("智能启动预热", "加载扩展时准备本地组件。不自动搜索或请求音频。重启 Echo 以应用。"),
        "ko" to listOf("스마트 시작 준비", "확장 프로그램을 불러올 때 로컬 구성 요소를 준비합니다. 자동 검색이나 오디오 요청은 없습니다. 적용하려면 Echo를 다시 시작하세요."),
        "ar" to listOf("تهيئة ذكية عند البدء", "يجهّز المكونات المحلية عند تحميل الإضافة. دون عمليات بحث أو طلبات صوت تلقائية. أعد تشغيل Echo للتطبيق.")
    )

    private val streamLabels = mapOf(
        "en" to listOf("Smart Stream Validation", "Checks up to five audio sources before playback with a shared short network budget.", "Smart Stream Recovery", "On a detected source 403, repeats normal extraction once and replaces only confirmed matching formats. Requires validation."),
        "it" to listOf("Smart Stream Validation", "Verifica fino a cinque sorgenti audio prima della riproduzione, con un breve budget di rete condiviso.", "Smart Stream Recovery", "Se una sorgente restituisce 403, ripete una sola volta la normale estrazione e sostituisce solo i formati corrispondenti validati. Richiede la validazione."),
        "fr" to listOf("Validation intelligente du flux", "Vérifie jusqu’à cinq sources audio avant la lecture dans un court délai réseau partagé.", "Récupération intelligente du flux", "Si une source renvoie 403, répète une fois l’extraction normale et remplace uniquement les formats correspondants validés. Nécessite la validation."),
        "es" to listOf("Validación inteligente del flujo", "Comprueba hasta cinco fuentes de audio antes de reproducir con un breve límite de tiempo compartido.", "Recuperación inteligente del flujo", "Si una fuente devuelve 403, repite una vez la extracción normal y sustituye solo los formatos coincidentes validados. Requiere validación."),
        "de" to listOf("Intelligente Stream-Prüfung", "Prüft bis zu fünf Audioquellen vor der Wiedergabe mit einem kurzen gemeinsamen Zeitbudget.", "Intelligente Stream-Wiederherstellung", "Bei einem 403 einer Quelle wird die normale Extraktion einmal wiederholt. Nur bestätigte passende Formate werden ersetzt. Erfordert die Prüfung."),
        "pt" to listOf("Validação inteligente do fluxo", "Verifica até cinco fontes de áudio antes da reprodução com um breve limite de tempo partilhado.", "Recuperação inteligente do fluxo", "Se uma fonte devolver 403, repete uma vez a extração normal e substitui apenas os formatos correspondentes validados. Requer validação."),
        "ru" to listOf("Умная проверка потока", "Проверяет до пяти источников аудио перед воспроизведением в пределах общего короткого интервала.", "Умное восстановление потока", "При ответе 403 от источника повторяет обычное извлечение один раз и заменяет только проверенные совпадающие форматы. Требуется проверка."),
        "pl" to listOf("Inteligentna weryfikacja strumienia", "Sprawdza do pięciu źródeł audio przed odtwarzaniem w ramach krótkiego wspólnego limitu czasu.", "Inteligentne odzyskiwanie strumienia", "Gdy źródło zwróci 403, powtarza zwykłą ekstrakcję raz i zastępuje tylko zweryfikowane zgodne formaty. Wymaga weryfikacji."),
        "tr" to listOf("Akıllı akış doğrulama", "Oynatmadan önce beşe kadar ses kaynağını kısa bir ortak süre sınırı içinde kontrol eder.", "Akıllı akış kurtarma", "Bir kaynak 403 döndürürse normal çıkarma işlemini bir kez tekrarlar ve yalnızca doğrulanmış eşleşen biçimleri değiştirir. Doğrulama gerektirir."),
        "ja" to listOf("スマートストリーム検証", "再生前に最大5つの音声ソースを短い共通の時間制限内で確認します。", "スマートストリーム復旧", "ソースが403を返した場合、通常の抽出を一度だけ繰り返し、確認済みの同一形式のみを置き換えます。検証が必要です。"),
        "zh" to listOf("智能流验证", "播放前在较短的共享时间限制内检查最多五个音频源。", "智能流恢复", "当某个源返回403时，正常重新提取一次，仅替换已验证的匹配格式。需要启用流验证。"),
        "ko" to listOf("스마트 스트림 검증", "재생 전에 짧은 공유 시간 제한 내에서 최대 다섯 개의 오디오 소스를 확인합니다.", "스마트 스트림 복구", "소스가 403을 반환하면 정상 추출을 한 번 반복하고 검증된 동일 형식만 교체합니다. 검증이 필요합니다."),
        "ar" to listOf("التحقق الذكي من البث", "يتحقق من خمسة مصادر صوتية كحد أقصى قبل التشغيل ضمن مهلة شبكة قصيرة مشتركة.", "الاسترداد الذكي للبث", "إذا أعاد مصدر الرمز 403، يكرر الاستخراج العادي مرة واحدة ويستبدل فقط التنسيقات المطابقة التي تم التحقق منها. يتطلب التحقق.")
    )
    fun text(key: String, locale: Locale): String {
        AudioQualityLabels.text(key, locale)?.let { return it }
        val streamIndex = listOf("streamValidation", "streamValidationHelp", "streamRecovery", "streamRecoveryHelp").indexOf(key)
        if (streamIndex >= 0) {
            return (streamLabels[locale.language.lowercase(Locale.ROOT)] ?: streamLabels.getValue("en"))[streamIndex]
        }
        if (key == "startupWarmup" || key == "startupWarmupHelp") {
            val values = warmupLabels[locale.language.lowercase(Locale.ROOT)] ?: warmupLabels.getValue("en")
            return values[if (key == "startupWarmup") 0 else 1]
        }
        val i = keys.indexOf(key)
        if (i < 0) return key
        return (labels[locale.language.lowercase(Locale.ROOT)] ?: labels.getValue("en"))[i]
    }
}
