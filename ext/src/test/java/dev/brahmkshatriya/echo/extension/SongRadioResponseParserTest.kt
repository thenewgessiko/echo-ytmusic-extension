package dev.brahmkshatriya.echo.extension

import dev.brahmkshatriya.echo.extension.endpoints.SongRadioResponseParser
import dev.toastbits.ytmkt.impl.youtubei.YoutubeiApi
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class SongRadioResponseParserTest {
    private val api = YoutubeiApi(data_language = "en-GB")

    @Test
    fun ignoresNonQueueTabsWhenParsingRadio() = runBlocking {
        val data = SongRadioResponseParser.parseInitial(RADIO_RESPONSE, api)
        assertEquals(1, data.items.size)
        assertEquals("dQw4w9WgXcQ", data.items[0].id)
        assertEquals("Take Me to Your Heart", data.items[0].name)
        assertEquals("Rick Astley", data.items[0].artists?.firstOrNull()?.name)
        assertEquals("TOKEN_1", data.continuation)
    }

    @Test
    fun findsQueueRendererOutsideFirstTab() = runBlocking {
        val response = """
            {"contents":{"singleColumnMusicWatchNextResultsRenderer":{"tabbedRenderer":{"watchNextTabbedResultsRenderer":{"tabs":[
              {"tabRenderer":{"title":{"runs":[{"text":"Lyrics"}]}}},
              {"tabRenderer":{"title":{"runs":[{"text":"Comments"}]},"content":{"sectionListRenderer":{"contents":[]}}}},
              {"tabRenderer":{"title":{"runs":[{"text":"Up next"}]},"content":{"musicQueueRenderer":$QUEUE_RENDERER}}}
            ]}}}}}
        """.trimIndent()
        val data = SongRadioResponseParser.parseInitial(response, api)
        assertEquals(1, data.items.size)
        assertEquals("dQw4w9WgXcQ", data.items[0].id)
    }

    @Test
    fun findsQueueRendererInDifferentLayout() = runBlocking {
        val response = """{"someNewLayout":{"tabs":[{"content":{"musicQueueRenderer":$QUEUE_RENDERER}}]}}"""
        val data = SongRadioResponseParser.parseInitial(response, api)
        assertEquals(1, data.items.size)
    }

    @Test
    fun parsesContinuationResponse() = runBlocking {
        val response = """{"continuationContents":{"playlistPanelContinuation":${PANEL}}}"""
        val data = SongRadioResponseParser.parseContinuation(response, api)
        assertEquals(1, data.items.size)
        assertEquals("TOKEN_1", data.continuation)
    }

    companion object {
        private val PANEL = """
            {"contents":[
              {"playlistPanelVideoRenderer":{
                "videoId":"dQw4w9WgXcQ",
                "title":{"runs":[{"text":"Take Me to Your Heart"}]},
                "longBylineText":{"runs":[{"text":"Rick Astley","navigationEndpoint":{"browseEndpoint":{
                  "browseId":"UCwZEU0wAwIyZb4x5G_KJp2w",
                  "browseEndpointContextSupportedConfigs":{"browseEndpointContextMusicConfig":{"pageType":"MUSIC_PAGE_TYPE_ARTIST"}}
                }}}]},
                "thumbnail":{"thumbnails":[]},
                "menu":{"menuRenderer":{"items":[]}},
                "badges":[]
              }}
            ],
            "continuations":[{"nextRadioContinuationData":{"continuation":"TOKEN_1"}}]}
        """.trimIndent()

        private val QUEUE_RENDERER = """{"content":{"playlistPanelRenderer":$PANEL},"subHeaderChipCloud":null}"""

        private val RADIO_RESPONSE = """
            {"contents":{"singleColumnMusicWatchNextResultsRenderer":{"tabbedRenderer":{"watchNextTabbedResultsRenderer":{"tabs":[
              {"tabRenderer":{"title":{"runs":[{"text":"Up next"}]},"content":{"musicQueueRenderer":$QUEUE_RENDERER}}},
              {"tabRenderer":{"title":{"runs":[{"text":"Lyrics"}]}}},
              {"tabRenderer":{"title":{"runs":[{"text":"Comments"}]},"content":{"sectionListRenderer":{"contents":[]}}}},
              {"tabRenderer":{"endpoint":{"browseEndpoint":{"browseId":"MPREb_123"}},"title":{"runs":[{"text":"Related"}]}}}
            ]}}}}}
        """.trimIndent()
    }
}
