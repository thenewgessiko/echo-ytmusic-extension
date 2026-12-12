package dev.brahmkshatriya.echo.extension.streaming

import dev.brahmkshatriya.echo.extension.ExtensionText

import dev.brahmkshatriya.echo.common.models.NetworkRequest
import dev.brahmkshatriya.echo.common.models.Streamable
import dev.brahmkshatriya.echo.common.settings.Settings
import dev.brahmkshatriya.echo.extension.RealNewPipeVideoFormatsEndpoint
import dev.brahmkshatriya.echo.extension.YouTubeDiagnostics
import dev.brahmkshatriya.echo.extension.YouTubeLocalization
import dev.brahmkshatriya.echo.extension.utils.RetryUtils
import dev.brahmkshatriya.echo.extension.utils.throwIfCancelled
import kotlinx.coroutines.withTimeoutOrNull
import dev.toastbits.ytmkt.impl.youtubei.YoutubeiApi


class YouTubeStreamResolver(
    private val api: YoutubeiApi,
    private val settings: Settings,
    private val videoEndpoint: dev.brahmkshatriya.echo.extension.endpoints.EchoVideoEndpoint,
    private val visitorEndpoint: dev.brahmkshatriya.echo.extension.endpoints.EchoVisitorEndpoint
) {
    private val realNewPipeEndpoint by lazy { RealNewPipeVideoFormatsEndpoint() }
    private fun getRealNewPipe() = realNewPipeEndpoint
    private val validator by lazy { StreamValidator() }
    private data class ResolvedStream(val media: Streamable.Media, val extractor: String)

    internal fun prepareStartup() {
        realNewPipeEndpoint.prepareStartup()
    }
    
    private val ytmKtEndpoint by lazy {
        dev.brahmkshatriya.echo.extension.YtmKtVideoFormatsEndpoint(api)
    }
    
    private val maxVideoQuality: Int
        get() = settings.getString("video_quality")?.toIntOrNull() ?: 480  

    /** Apply the same preference to initial and refreshed audio before validation.
     * All mode preserves the complete extracted list and its ordering; video preference wins.
     */
    private suspend fun selectAudioMedia(media: Streamable.Media, preference: AudioSourcePreference,
        preferVideos: Boolean, videoId: String, phase: String): Streamable.Media? {
        val server = media as? Streamable.Media.Server
        val mode = preference.mode(preferVideos)
        return YouTubeDiagnostics.observe<Streamable.Media?>("stream.sourceSelection", videoId,
            classify = { value -> if (value == null) "UNAVAILABLE" else "OK" },
            describe = { value ->
                "phase=$phase mode=$mode selectedItag=${if (mode == "single") preference.itag.toString() else "none"}" +
                    " extracted=${server?.sources?.size ?: 0} returned=${(value as? Streamable.Media.Server)?.sources?.size ?: 0}"
            }) {
            throwIfCancelled()
            if (!preference.single || preferVideos) media
            else if (server == null || server.merged) null
            else {
                val selected = preference.select(server.sources, false) { candidate ->
                    (candidate as? Streamable.Source.Http)?.takeIf {
                        !it.isVideo && !it.isLive && it.type == Streamable.SourceType.Progressive
                    }?.let { audioSourceItag(it.request.url) }
                }
                if (selected.isEmpty()) null else server.copy(sources = selected)
            }
        }
    }

    suspend fun resolveStreamable(videoId: String, preferVideos: Boolean): Streamable.Media {
        val resolutionDeadline = deadlineAfterMs(System.nanoTime(), RESOLUTION_TARGET_MS)
        var refreshDeadline = resolutionDeadline
        println("Loading streamable media for video ID: $videoId")
        
        val preference = AudioSourcePreference.from(settings.getBoolean(AudioSourcePreference.SINGLE_KEY),
            settings.getString(AudioSourcePreference.ITAG_KEY))
        val extracted = RetryUtils.retryWithBackoff(
            maxRetries = 3,
            initialDelay = 1000L,
            maxDelay = 10000L
        ) {
            YouTubeDiagnostics.observe("stream.attempt", videoId) {
                resolveStreamableInternal(videoId, preferVideos)
            }
        }
        val selected = selectAudioMedia(extracted.media, preference, preferVideos, videoId, "initial")
            ?: throw IllegalStateException(YouTubeLocalization.text("fixedAudioQualityUnavailable", ExtensionText.locale()) + " " + preference.label)
        val initial = extracted.copy(media = selected)
        // Validation/recovery is outside RetryUtils: no repeated recovery from the outer retry loop.
        val enabled = !preferVideos && settings.getBoolean("ytmusic_stream_validation") != false
        val recovery = settings.getBoolean("ytmusic_stream_recovery") != false
        val resolved = validateAndRecover(initial, enabled, recovery,
            probe = { validator.validate(it.media, videoId, it.extractor, resolutionDeadline) },
            extractAgain = {
                // Repeat the same ordinary extractor, without changing credentials or switching clients.
                val result = withTimeoutOrNull(extractionBudgetMs(refreshDeadline)) {
                    YouTubeDiagnostics.observe("stream.refresh.extract", videoId,
                        classify = { value: ExtractionResult ->
                            if (value is ExtractionResult.Success) "OK" else "FAILED"
                        }) {
                        when (initial.extractor) {
                            "newpipe" -> tryRealNewPipeExtractor(videoId, preferVideos)
                            "ytmkt" -> tryYtmKtEndpoint(videoId, preferVideos)
                            "youtubeApi" -> tryYouTubeMusicApi(videoId, preferVideos)
                            else -> ExtractionResult.Failed
                        }
                    }
                }
                (result as? ExtractionResult.Success)?.let { refreshed ->
                    selectAudioMedia(refreshed.media, preference, preferVideos, videoId, "refresh")
                        ?.let { ResolvedStream(it, initial.extractor) }
                }
            },
            repair = { before, after, targets ->
                val result = validator.repair(before.media, after.media, targets, videoId, before.extractor, refreshDeadline)
                SourceRepair(before.copy(media = result.value), result.requested, result.repaired)
            },
            recoveryWindow = { block ->
                refreshDeadline = recoveryDeadline(resolutionDeadline, System.nanoTime())
                val available = remainingBudgetMs(refreshDeadline)
                YouTubeDiagnostics.observe("stream.recovery", videoId,
                    classify = { value: SourceRepair<ResolvedStream>? -> value?.outcome ?: "BUDGET_SKIPPED" },
                    describe = { value: SourceRepair<ResolvedStream>? ->
                        "budgetMs=$available remainingMs=${remainingBudgetMs(refreshDeadline)} | " +
                            (if (value == null) "insufficient_budget" else "requested=${value.requested} repaired=${value.repaired}") }) {
                    // The extraction has its own cutoff; verification returns completed probes at
                    // its soft deadline instead of cancelling the entire recovery result.
                    if (available <= VERIFY_RESERVE_MS) null else block()
                }
            })
        return resolved.media
    }
    
   //Three-tier fallback strategy

    private suspend fun resolveStreamableInternal(videoId: String, preferVideos: Boolean): ResolvedStream {
        throwIfCancelled()
        val errorReasons = mutableListOf<String>()
        
        //RealNewPipe
        println("RealNewPipe extractor for video ID: $videoId, preferVideos: $preferVideos")
        val realNewPipeResult = YouTubeDiagnostics.observe(
            "extractor.newpipe", videoId,
            classify = { result: ExtractionResult ->
                when (result) {
                    is ExtractionResult.Success -> "OK"
                    is ExtractionResult.Error -> YouTubeDiagnostics.reasonType(result.reason)
                    ExtractionResult.Failed -> "ERROR EXTRACTOR"
                }
            }
        ) {
            throwIfCancelled()
            val result = tryRealNewPipeExtractor(videoId, preferVideos)
            throwIfCancelled()
            result
        }
        if (realNewPipeResult is ExtractionResult.Success) {
            println("Successfully loaded streamable media using RealNewPipe extractor")
            return ResolvedStream(realNewPipeResult.media, "newpipe")
        } else if (realNewPipeResult is ExtractionResult.Error) {
            errorReasons.add("RealNewPipe: ${realNewPipeResult.reason}")
        }
        
        //MultipleVideoFormatsEndpoint
        println("RealNewPipe failed, trying YtmKt MultipleVideoFormatsEndpoint for video ID: $videoId")
        val ytmKtResult = YouTubeDiagnostics.observe(
            "extractor.ytmkt", videoId,
            classify = { result: ExtractionResult ->
                when (result) {
                    is ExtractionResult.Success -> "OK"
                    is ExtractionResult.Error -> YouTubeDiagnostics.reasonType(result.reason)
                    ExtractionResult.Failed -> "ERROR EXTRACTOR"
                }
            }
        ) {
            throwIfCancelled()
            val result = tryYtmKtEndpoint(videoId, preferVideos)
            throwIfCancelled()
            result
        }
        if (ytmKtResult is ExtractionResult.Success) {
            println("Successfully loaded streamable media using YtmKt library")
            return ResolvedStream(ytmKtResult.media, "ytmkt")
        } else if (ytmKtResult is ExtractionResult.Error) {
            errorReasons.add("YtmKt: ${ytmKtResult.reason}")
        }
        
        //YouTube Music API 
        println("YtmKt failed, trying YouTube Music API for video ID: $videoId")
        val youtubeMusicResult = YouTubeDiagnostics.observe(
            "extractor.youtubeApi", videoId,
            classify = { result: ExtractionResult ->
                when (result) {
                    is ExtractionResult.Success -> "OK"
                    is ExtractionResult.Error -> YouTubeDiagnostics.reasonType(result.reason)
                    ExtractionResult.Failed -> "ERROR EXTRACTOR"
                }
            }
        ) {
            throwIfCancelled()
            val result = tryYouTubeMusicApi(videoId, preferVideos)
            throwIfCancelled()
            result
        }
        if (youtubeMusicResult is ExtractionResult.Success) {
            println("Successfully loaded streamable media using YouTube Music API")
            return ResolvedStream(youtubeMusicResult.media, "youtubeApi")
        } else if (youtubeMusicResult is ExtractionResult.Error) {
            errorReasons.add("YouTube Music API: ${youtubeMusicResult.reason}")
        }
        
        // All fallbacks failed
        val detailedError = if (errorReasons.isNotEmpty()) {
            "Failed to resolve streaming URLs for video $videoId:\n" + errorReasons.joinToString("\n")
        } else {
            "Failed to resolve streaming URLs for video $videoId - all extraction methods failed"
        }
        throw Exception(detailedError)
    }
    
    private sealed class ExtractionResult {
        data class Success(val media: Streamable.Media) : ExtractionResult()
        data class Error(val reason: String) : ExtractionResult()
        object Failed : ExtractionResult()
    }
    

    private suspend fun tryRealNewPipeExtractor(videoId: String, preferVideos: Boolean): ExtractionResult {
        return try {
            if (preferVideos) {
                println("RealNewPipe Attempting to get muxed video+audio streams for: $videoId (max quality: ${maxVideoQuality}p)")
                val muxedResult = getRealNewPipe().getMuxedVideoStreams(videoId)
                throwIfCancelled(muxedResult.exceptionOrNull())
                YouTubeDiagnostics.noteFailure("newpipe.muxed", muxedResult.exceptionOrNull(), videoId)

                if (muxedResult.isSuccess) {
                    val allMuxedFormats = muxedResult.getOrThrow()
                    println("RealNewPipe Got ${allMuxedFormats.size} total muxed video+audio streams")

                    val muxedFormats = if (maxVideoQuality < Int.MAX_VALUE) {
                        allMuxedFormats.filter { format ->
                            val heightMatch = Regex("(\\d+)p").find(format.mimeType)
                            val height = heightMatch?.groupValues?.get(1)?.toIntOrNull() ?: 0
                            height <= maxVideoQuality
                        }.also {
                            println("RealNewPipe Filtered to ${it.size} streams <= ${maxVideoQuality}p")
                        }
                    } else {
                        println("RealNewPipe Using all available qualities (Best Available)")
                        allMuxedFormats
                    }

                    if (muxedFormats.isEmpty()) {
                        println("RealNewPipe No muxed streams match quality setting ${maxVideoQuality}p, trying audio-only fallback")
                    } else {
                        val muxedSources = muxedFormats.map { format ->
                            val qualityKbps = if (format.bitrate > 0) format.bitrate / 1000 else 0
                            Streamable.Source.Http(
                                request = NetworkRequest(url = format.url!!),
                                type = Streamable.SourceType.Progressive,
                                quality = qualityKbps,
                                title = format.mimeType
                            )
                        }

                        println("RealNewPipe Returning ${muxedSources.size} muxed video+audio sources (instant playback, perfect sync)")
                        return ExtractionResult.Success(Streamable.Media.Server(muxedSources, merged = false))
                    }
                } else {
                    println("RealNewPipe Muxed streams failed: ${muxedResult.exceptionOrNull()?.message}")
                }
            }

            println("RealNewPipe Attempting to get audio streams for: $videoId")
            val streamsResult = getRealNewPipe().getSeparateStreams(
                videoId = videoId,
                maxQuality = null
            )
            
            if (streamsResult.isFailure) {
                throwIfCancelled(streamsResult.exceptionOrNull())
                YouTubeDiagnostics.noteFailure("newpipe.audio", streamsResult.exceptionOrNull(), videoId)
                println("RealNewPipe Failed to get audio streams: ${streamsResult.exceptionOrNull()?.message}")
                return ExtractionResult.Failed
            }
            
            val (_, audioFormats) = streamsResult.getOrThrow()
            println("RealNewPipe Got ${audioFormats.size} audio streams")
            
            if (audioFormats.isEmpty()) {
                println("RealNewPipe No audio streams available")
                return ExtractionResult.Failed
            }

            // Exact source preference is applied centrally, before validation and recovery.
            
            val audioSources = audioFormats.map { format ->
                val bitrateKbps = if (format.bitrate > 0) format.bitrate / 1000 else 0
                Streamable.Source.Http(
                    request = NetworkRequest(url = format.url!!),
                    type = Streamable.SourceType.Progressive,
                    quality = bitrateKbps,
                    title = "Audio - ${format.mimeType} - ${bitrateKbps}kbps"
                )
            }
            
            println("RealNewPipe Returning ${audioSources.size} audio-only sources before preference filtering")
            return ExtractionResult.Success(Streamable.Media.Server(audioSources, merged = false))
        } catch (e: Exception) {
            throwIfCancelled(e)
            YouTubeDiagnostics.noteFailure("newpipe.exception", e, videoId)
            println("RealNewPipe Exception: ${e.message}")
            e.printStackTrace()
            val errorMsg = e.message ?: ExtensionText.get("providers.unknown_error_27c2cc", "Unknown error")
            return when {
                errorMsg.contains("age", ignoreCase = true) || errorMsg.contains("restricted", ignoreCase = true) -> 
                    ExtractionResult.Error(ExtensionText.get("providers.age_restricted_content_not_playable_at_the_momen_2f5cdb", "Age-restricted content (Not playable at the moment)"))
                errorMsg.contains("geo", ignoreCase = true) || errorMsg.contains("region", ignoreCase = true) || errorMsg.contains("blocked", ignoreCase = true) -> 
                    ExtractionResult.Error(ExtensionText.get("providers.geo_blocked_seems_not_available_in_your_region_063141", "Geo-blocked (Seems not available in your region)"))
                errorMsg.contains("unavailable", ignoreCase = true) -> 
                    ExtractionResult.Error(ExtensionText.get("providers.video_unavailable_6b9f63", "Video unavailable"))
                else -> ExtractionResult.Error(errorMsg)
            }
        }
    }
    
    private suspend fun tryYtmKtEndpoint(videoId: String, preferVideos: Boolean): ExtractionResult {
        return try {
            println("YtmKt Attempting to get formats for: $videoId, preferVideos: $preferVideos")
            
            if (preferVideos) {
                val muxedResult = ytmKtEndpoint.getMuxedVideoStreams(videoId)
                throwIfCancelled(muxedResult.exceptionOrNull())
                YouTubeDiagnostics.noteFailure("ytmkt.muxed", muxedResult.exceptionOrNull(), videoId)
                
                if (muxedResult.isSuccess) {
                    val allMuxedFormats = muxedResult.getOrThrow()
                    println("YtmKt: Got ${allMuxedFormats.size} total muxed video+audio streams")
                    
                    val muxedFormats = if (maxVideoQuality < Int.MAX_VALUE) {
                        allMuxedFormats.filter { format ->
                            val heightMatch = Regex("(\\d+)p").find(format.mimeType)
                            val height = heightMatch?.groupValues?.get(1)?.toIntOrNull() ?: 0
                            height <= maxVideoQuality
                        }.also {
                            println("YtmKt Filtered to ${it.size} streams <= ${maxVideoQuality}p")
                        }
                    } else {
                        allMuxedFormats
                    }
                    
                    if (muxedFormats.isNotEmpty()) {
                        val muxedSources = muxedFormats.map { format ->
                            val qualityKbps = if (format.bitrate > 0) format.bitrate / 1000 else 0
                            Streamable.Source.Http(
                                request = NetworkRequest(url = format.url!!),
                                type = Streamable.SourceType.Progressive,
                                quality = qualityKbps,
                                title = format.mimeType
                            )
                        }
                        
                        println("YtmKt: Returning ${muxedSources.size} muxed video+audio sources")
                        return ExtractionResult.Success(Streamable.Media.Server(muxedSources, merged = false))
                    }
                }
                
                println("YtmKt Muxed streams failed or empty, falling back to audio-only")
            }
            
            val audioResult = ytmKtEndpoint.getAudioFormats(videoId)
            
            if (audioResult.isFailure) {
                throwIfCancelled(audioResult.exceptionOrNull())
                YouTubeDiagnostics.noteFailure("ytmkt.audio", audioResult.exceptionOrNull(), videoId)
                val error = audioResult.exceptionOrNull()
                println("YtmKt: Failed to get audio formats: ${error?.message}")
                return ExtractionResult.Error(error?.message ?: "Failed to get audio formats")
            }
            
            val audioFormats = audioResult.getOrThrow()
            println("YtmKt Got ${audioFormats.size} audio streams")
            
            if (audioFormats.isEmpty()) {
                println("YtmKt No audio streams available")
                return ExtractionResult.Error(ExtensionText.get("providers.no_audio_streams_available_9c8472", "No audio streams available"))
            }

            // Exact source preference is applied centrally, before validation and recovery.
            
            val audioSources = audioFormats.map { format ->
                val bitrateKbps = if (format.bitrate > 0) format.bitrate / 1000 else 0
                Streamable.Source.Http(
                    request = NetworkRequest(url = format.url!!),
                    type = Streamable.SourceType.Progressive,
                    quality = bitrateKbps,
                    title = "Audio - ${format.mimeType} - ${bitrateKbps}kbps"
                )
            }
            
            println("YtmKt Returning ${audioSources.size} audio-only sources")
            return ExtractionResult.Success(Streamable.Media.Server(audioSources, merged = false))
        } catch (e: Exception) {
            throwIfCancelled(e)
            YouTubeDiagnostics.noteFailure("ytmkt.exception", e, videoId)
            println("YtmKt: Exception: ${e.message}")
            e.printStackTrace()
            val errorMsg = e.message ?: ExtensionText.get("providers.unknown_error_27c2cc", "Unknown error")
            return ExtractionResult.Error(errorMsg)
        }
    }
    
    private suspend fun tryYouTubeMusicApi(videoId: String, preferVideos: Boolean): ExtractionResult {
        return try {
            println("Falling back to YouTube Music API for video ID: $videoId")
            
            try {
                if (api.visitor_id == null) {
                    println("Visitor ID is null, trying to get a new one...")
                    api.visitor_id = visitorEndpoint.getVisitorId()
                    println("Successfully set visitor ID")
                } else {
                    println("Using existing visitor ID")
                }
            } catch (e: Exception) {
                throwIfCancelled(e)
                println("Exception ensuring visitor ID: ${e.message}")
            }
            
            println("YouTube Music API: Fetching formats for: $videoId")
            throwIfCancelled()
            val (video, _) = videoEndpoint.getVideo(true, videoId)
            throwIfCancelled()
            
            if (video.streamingData == null) {
                val errorMsg = "No streaming data available from YouTube Music API. The video may be restricted, age-gated, or unavailable."
                println("YouTube Music API: $errorMsg")
                return ExtractionResult.Error(errorMsg)
            }
            
            val streamingData = video.streamingData
            val adaptiveFormats = streamingData.adaptiveFormats
            if (adaptiveFormats.isEmpty()) {
                println("YouTube Music API No adaptive formats available")
                return ExtractionResult.Error("No audio sources found in YouTube Music API response")
            }
            
            println("YouTube Music API Got ${adaptiveFormats.size} adaptive formats")
            
            val audioFormats = adaptiveFormats
                .filter { it.mimeType.lowercase().contains("audio/") && it.url != null }
            
            println("YouTube Music API: ${audioFormats.size} audio formats found")
            
            if (audioFormats.isEmpty()) {
                println("YouTube Music API: No audio formats available")
                return ExtractionResult.Error("No audio sources found in YouTube Music API response")
            }

            // Exact source preference is applied centrally, before validation and recovery.
            
            val audioSources = audioFormats.map { format ->
                val bitrateKbps = if (format.bitrate > 0) format.bitrate / 1000 else 128
                Streamable.Source.Http(
                    request = NetworkRequest(url = format.url!!),
                    type = Streamable.SourceType.Progressive,
                    quality = bitrateKbps,
                    title = "Audio - ${format.mimeType}${if (format.bitrate > 0) " - ${bitrateKbps}kbps" else ""}"
                )
            }
            
            println("Successfully loaded streamable media using YouTube Music API with ${audioSources.size} quality options")
            return ExtractionResult.Success(Streamable.Media.Server(audioSources, merged = false))
        } catch (e: Exception) {
            throwIfCancelled(e)
            YouTubeDiagnostics.noteFailure("youtubeApi.exception", e, videoId)
            println("YouTube Music API also failed: ${e.message}")
            e.printStackTrace()
            val errorMsg = e.message ?: ExtensionText.get("providers.unknown_error_27c2cc", "Unknown error")
            return ExtractionResult.Error(errorMsg)
        }
    }
}
