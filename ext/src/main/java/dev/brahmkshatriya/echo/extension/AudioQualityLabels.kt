package dev.brahmkshatriya.echo.extension

import java.util.Locale

/** Additional strings for YouTubeLocalization; same host-selected locale and English fallback. */
internal object AudioQualityLabels {
    private val keys = listOf("singleQuality", "singleQualityHelp", "fixedAudioQuality", "fixedAudioQualityHelp", "fixedAudioQualityUnavailable")
    private val labels = mapOf(
        "en" to listOf("Single Quality Preference", "Use only the selected audio format. When off, all available audio sources are returned.", "Audio Quality", "Choose the audio format used when Single Quality Preference is enabled. Applies to audio playback; video preference takes precedence.", "The selected audio format is unavailable:"),
        "it" to listOf("Preferenza singola qualità", "Utilizza solo il formato audio selezionato. Se disattivata, rende disponibili tutte le sorgenti audio.", "Qualità audio", "Scegli il formato audio da utilizzare quando la preferenza singola qualità è attiva. Si applica alla riproduzione audio; la preferenza video ha priorità.", "Il formato audio selezionato non è disponibile:"),
        "fr" to listOf("Préférence de qualité unique", "Utilise uniquement le format audio sélectionné. Si désactivée, toutes les sources audio disponibles sont proposées.", "Qualité audio", "Choisissez le format audio utilisé lorsque la préférence de qualité unique est activée. S’applique à la lecture audio ; la préférence vidéo est prioritaire.", "Le format audio sélectionné est indisponible :"),
        "es" to listOf("Preferencia de calidad única", "Utiliza solo el formato de audio seleccionado. Si está desactivada, se ofrecen todas las fuentes de audio disponibles.", "Calidad de audio", "Elige el formato de audio que se usa al activar la preferencia de calidad única. Se aplica a la reproducción de audio; la preferencia de vídeo tiene prioridad.", "El formato de audio seleccionado no está disponible:"),
        "de" to listOf("Einzelne Audioqualität bevorzugen", "Verwendet nur das ausgewählte Audioformat. Ist die Option aus, stehen alle verfügbaren Audioquellen bereit.", "Audioqualität", "Wähle das Audioformat für die Wiedergabe bei aktivierter Einzelqualität. Gilt für Audiowiedergabe; die Videopräferenz hat Vorrang.", "Das ausgewählte Audioformat ist nicht verfügbar:"),
        "pt" to listOf("Preferência por qualidade única", "Utiliza apenas o formato de áudio selecionado. Se desativada, disponibiliza todas as fontes de áudio disponíveis.", "Qualidade de áudio", "Escolhe o formato de áudio utilizado quando a preferência por qualidade única está ativa. Aplica-se à reprodução de áudio; a preferência de vídeo tem prioridade.", "O formato de áudio selecionado não está disponível:"),
        "ru" to listOf("Предпочтение одного качества", "Использует только выбранный аудиоформат. При отключении доступны все аудиоисточники.", "Качество аудио", "Выберите аудиоформат для режима одного качества. Применяется к воспроизведению аудио; предпочтение видео имеет приоритет.", "Выбранный аудиоформат недоступен:"),
        "pl" to listOf("Preferencja jednej jakości", "Używa tylko wybranego formatu audio. Po wyłączeniu udostępnia wszystkie dostępne źródła audio.", "Jakość dźwięku", "Wybierz format audio używany po włączeniu preferencji jednej jakości. Dotyczy odtwarzania dźwięku; preferencja wideo ma pierwszeństwo.", "Wybrany format audio jest niedostępny:"),
        "tr" to listOf("Tek kalite tercihi", "Yalnızca seçilen ses biçimini kullanır. Kapalıyken tüm kullanılabilir ses kaynakları sunulur.", "Ses kalitesi", "Tek kalite tercihi açıkken kullanılacak ses biçimini seçin. Ses oynatma için geçerlidir; video terciği önceliklidir.", "Seçilen ses biçimi kullanılamıyor:"),
        "ja" to listOf("単一音質の優先", "選択した音声形式のみを使用します。オフの場合は利用可能なすべての音声ソースを返します。", "音質", "単一音質の優先がオンのときに使用する音声形式を選択します。音声再生に適用され、動画の優先設定が優先されます。", "選択した音声形式は利用できません："),
        "zh" to listOf("单一音质偏好", "仅使用选定的音频格式。关闭时提供所有可用音频源。", "音质", "选择启用单一音质偏好时使用的音频格式。适用于音频播放；视频偏好优先。", "所选音频格式不可用："),
        "ko" to listOf("단일 음질 선호", "선택한 오디오 형식만 사용합니다. 끄면 사용 가능한 모든 오디오 소스를 제공합니다.", "음질", "단일 음질 선호를 켰을 때 사용할 오디오 형식을 선택합니다. 오디오 재생에 적용되며 동영상 선호 설정이 우선합니다.", "선택한 오디오 형식을 사용할 수 없습니다:"),
        "ar" to listOf("تفضيل جودة واحدة", "يستخدم تنسيق الصوت المحدد فقط. عند إيقافه، تتوفر جميع مصادر الصوت المتاحة.", "جودة الصوت", "اختر تنسيق الصوت المستخدم عند تفعيل تفضيل جودة واحدة. ينطبق على تشغيل الصوت؛ وتكون الأولوية لتفضيل الفيديو.", "تنسيق الصوت المحدد غير متاح:")
    )
    fun text(key: String, locale: Locale): String? {
        val index = keys.indexOf(key)
        if (index < 0) return null
        return (labels[locale.language.lowercase(Locale.ROOT)] ?: labels.getValue("en"))[index]
    }
}
