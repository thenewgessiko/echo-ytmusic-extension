package dev.brahmkshatriya.echo.extension.endpoints

import dev.toastbits.ytmkt.endpoint.RadioBuilderModifier
import dev.toastbits.ytmkt.endpoint.SongRadioEndpoint
import dev.toastbits.ytmkt.impl.youtubei.YoutubeiApi
import dev.toastbits.ytmkt.impl.youtubei.endpoint.YTMSongRadioEndpoint
import dev.toastbits.ytmkt.model.external.mediaitem.YtmSong
import dev.toastbits.ytmkt.radio.YoutubeiNextResponse
import io.ktor.client.request.request
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

private const val RADIO_ID_PREFIX = "RDAMVM"

/**
 * Tolerant replacement for ytmkt's [YTMSongRadioEndpoint].
 *
 * YouTube Music now returns extra tabs ("Lyrics", "Comments", "Related") inside
 * watchNextTabbedResultsRenderer. Only the first tab ("Up next") carries
 * `musicQueueRenderer`, while ytmkt's strict response model requires it on every
 * tab and fails with MissingFieldException. This endpoint extracts the queue
 * renderer from the tab that actually has it (or searches the JSON tree) and
 * decodes only that subtree, so unrelated tabs cannot break radio loading.
 */
class EchoSongRadioEndpoint(override val api: YoutubeiApi) : YTMSongRadioEndpoint(api) {
    override suspend fun getSongRadio(
        song_id: String,
        continuation: String?,
        filters: List<RadioBuilderModifier>
    ): Result<RadioData> = runCatching {
        val response = api.client.request {
            endpointPath("next")
            addApiHeadersWithAuthenticated()
            postWithBody {
                put("enablePersistentPlaylistPanel", true)
                put("tunerSettingValue", "AUTOMIX_SETTING_NORMAL")
                put("playlistId", RADIO_ID_PREFIX + song_id)
                put("isAudioOnly", true)
                putJsonObject("watchEndpointMusicSupportedConfigs") {
                    putJsonObject("watchEndpointMusicConfig") {
                        put("hasPersistentPlaylistPanel", true)
                        put("musicVideoType", "MUSIC_VIDEO_TYPE_ATV")
                    }
                }
                if (continuation != null) {
                    put("continuation", continuation)
                }
            }
        }

        val responseText = response.bodyAsText()
        if (continuation == null) {
            SongRadioResponseParser.parseInitial(responseText, api)
        } else {
            SongRadioResponseParser.parseContinuation(responseText, api)
        }
    }
}

internal object SongRadioResponseParser {
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    fun findMusicQueueRendererElement(root: JsonElement): JsonObject? {
        val tabs = root.objOrNull("contents")
            ?.objOrNull("singleColumnMusicWatchNextResultsRenderer")
            ?.objOrNull("tabbedRenderer")
            ?.objOrNull("watchNextTabbedResultsRenderer")
            ?.arrayOrNull("tabs")

        tabs?.forEach { tab ->
            val content = tab.objOrNull("tabRenderer")?.objOrNull("content")
            val renderer = content?.objOrNull("musicQueueRenderer")
            if (renderer != null) {
                return renderer
            }
        }

        return findObjectWithKey(root, "musicQueueRenderer")
    }

    fun findPlaylistPanelContinuationElement(root: JsonElement): JsonObject? =
        root.objOrNull("continuationContents")?.objOrNull("playlistPanelContinuation")
            ?: findObjectWithKey(root, "playlistPanelContinuation")

    suspend fun parseInitial(responseText: String, api: YoutubeiApi): SongRadioEndpoint.RadioData {
        val root = json.parseToJsonElement(responseText)
        val element = findMusicQueueRendererElement(root)
            ?: error("musicQueueRenderer not found in song radio response")
        val renderer = json.decodeFromJsonElement<YoutubeiNextResponse.MusicQueueRenderer>(element)
        return toRadioData(renderer.content?.playlistPanelRenderer, api)
    }

    suspend fun parseContinuation(responseText: String, api: YoutubeiApi): SongRadioEndpoint.RadioData {
        val root = json.parseToJsonElement(responseText)
        val element = findPlaylistPanelContinuationElement(root)
            ?: error("playlistPanelContinuation not found in song radio continuation response")
        val panel = json.decodeFromJsonElement<YoutubeiNextResponse.PlaylistPanelRenderer>(element)
        return toRadioData(panel, api)
    }

    private suspend fun toRadioData(
        panel: YoutubeiNextResponse.PlaylistPanelRenderer?,
        api: YoutubeiApi
    ): SongRadioEndpoint.RadioData {
        val tracks = mutableListOf<YtmSong>()
        var firstFailure: Throwable? = null
        for (item in panel?.contents.orEmpty()) {
            runCatching {
                val renderer = item.getRenderer()
                YtmSong(
                    YtmSong.cleanId(renderer.videoId),
                    name = renderer.title.first_text,
                    artists = renderer.getArtists(api).getOrNull()
                )
            }.onSuccess { tracks.add(it) }.onFailure { if (firstFailure == null) firstFailure = it }
        }
        if (tracks.isEmpty() && firstFailure != null) {
            throw firstFailure!!
        }
        val continuation = panel?.continuations?.firstOrNull()?.data?.continuation
        return SongRadioEndpoint.RadioData(tracks, continuation, null)
    }

    private fun findObjectWithKey(element: JsonElement, key: String): JsonObject? = when (element) {
        is JsonObject -> {
            val value = element[key]
            if (value is JsonObject) value
            else element.values.firstNotNullOfOrNull { findObjectWithKey(it, key) }
        }
        is JsonArray -> element.firstNotNullOfOrNull { findObjectWithKey(it, key) }
        else -> null
    }

    private fun JsonElement.objOrNull(key: String): JsonObject? =
        (this as? JsonObject)?.get(key) as? JsonObject

    private fun JsonElement.arrayOrNull(key: String): JsonArray? =
        (this as? JsonObject)?.get(key) as? JsonArray
}
