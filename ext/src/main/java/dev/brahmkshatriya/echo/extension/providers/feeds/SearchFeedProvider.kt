package dev.brahmkshatriya.echo.extension.providers.feeds

import dev.brahmkshatriya.echo.extension.ExtensionText
import dev.brahmkshatriya.echo.extension.YouTubeDiagnostics
import kotlinx.coroutines.CancellationException

import dev.brahmkshatriya.echo.common.helpers.Page
import dev.brahmkshatriya.echo.common.helpers.PagedData
import dev.brahmkshatriya.echo.common.models.Feed
import dev.brahmkshatriya.echo.common.models.Feed.Companion.toFeedData
import dev.brahmkshatriya.echo.common.models.Shelf
import dev.brahmkshatriya.echo.common.models.Tab
import dev.brahmkshatriya.echo.extension.YoutubeExtension
import dev.brahmkshatriya.echo.extension.endpoints.EchoSongFeedEndpoint
import dev.brahmkshatriya.echo.extension.search.YouTubeSearchService
import dev.brahmkshatriya.echo.extension.toShelf
import dev.toastbits.ytmkt.endpoint.SearchType
import dev.toastbits.ytmkt.impl.youtubei.YoutubeiApi
import dev.toastbits.ytmkt.model.external.ThumbnailProvider


class SearchFeedProvider(
    private val api: YoutubeiApi,
    private val searchService: YouTubeSearchService,
    private val songFeedEndpoint: EchoSongFeedEndpoint
) {
    suspend fun loadSearchFeed(
        query: String,
        thumbnailQuality: ThumbnailProvider.Quality
    ): Feed<Shelf> {
        if (query.isBlank()) {
            return loadBrowseFeed(thumbnailQuality)
        }
        val tabs = listOf(
            Tab("all", ExtensionText.get("providers.all_a52ace", "All")),
            Tab("songs", ExtensionText.get("providers.songs_bc6761", "Songs")),
            Tab("videos", ExtensionText.get("providers.videos_c9a963", "Videos")),
            Tab("albums", ExtensionText.get("providers.albums_57bca6", "Albums")),
            Tab("artists", ExtensionText.get("providers.artists_94e3e8", "Artists")),
            Tab("playlists", ExtensionText.get("providers.playlists_dcd0a4", "Playlists"))
        )

        return Feed(tabs) { tab ->
            val category = when (tab?.id) {
                "all", "songs", "videos", "albums", "artists", "playlists" -> tab?.id ?: "default"
                null -> "default"
                else -> "other"
            }
            YouTubeDiagnostics.observe("search.tab.$category", searchQuery = query) {
                when (tab?.id) {
                    "all" -> searchAllCategories(query, thumbnailQuality)
                    "songs" -> searchCategory(query, SearchType.SONG, thumbnailQuality)
                    "videos" -> searchCategory(query, SearchType.VIDEO, thumbnailQuality)
                    "albums" -> searchCategory(query, SearchType.ALBUM, thumbnailQuality)
                    "artists" -> searchCategory(query, SearchType.ARTIST, thumbnailQuality)
                    "playlists" -> searchCategory(query, SearchType.PLAYLIST, thumbnailQuality)
                    else -> searchAllCategories(query, thumbnailQuality)
                }
            }
        }
    }

    private suspend fun loadBrowseFeed(
        thumbnailQuality: ThumbnailProvider.Quality
    ): Feed<Shelf> {
        val result = songFeedEndpoint.getSongFeed().getOrThrow()
        
        val filterChips = result.filter_chips?.map {
            Tab(
                id = it.params,
                title = it.text.getString(YoutubeExtension.ENGLISH),
                isSort = false,
                extras = mapOf(
                    "browseId" to it.params,
                    "category" to it.text.getString(YoutubeExtension.ENGLISH),
                    "isFilterChip" to "true",
                    "isHomeFeedTab" to "true"
                )
            )
        } ?: emptyList()

        return Feed(filterChips) { tab ->
            val pagedData = PagedData.Continuous { continuation ->
                try {
                    val params = tab?.id
                    val browseResult = songFeedEndpoint.getSongFeed(
                        params = params,
                        continuation = continuation
                    ).getOrThrow()

                    val data = browseResult.layouts.map { itemLayout ->
                        itemLayout.toShelf(api, YoutubeExtension.SINGLES, thumbnailQuality)
                    }

                    Page(data, browseResult.ctoken)
                } catch (e: Exception) {
                    Page(emptyList(), null)
                }
            }
            Feed.Data(pagedData)
        }
    }

    private suspend fun searchAllCategories(
        query: String,
        thumbnailQuality: ThumbnailProvider.Quality
    ): Feed.Data<Shelf> {
        return try {
            val shelves = YouTubeDiagnostics.observe("search.aggregate", searchQuery = query,
                classify = { result: List<Shelf> -> if (result.isEmpty()) "EMPTY" else "OK" },
                describe = { result: List<Shelf> -> "shelves=${result.size}" }) {
                val results = searchService.searchAllCategories(query, thumbnailQuality)
                searchService.mergeCategoryResults(results)
            }
            shelves.toFeedData()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            println("All categories search failed: ${e.message}")
            emptyList<Shelf>().toFeedData()
        }
    }

    private suspend fun searchCategory(
        query: String,
        searchType: SearchType,
        thumbnailQuality: ThumbnailProvider.Quality
    ): Feed.Data<Shelf> {
        return try {
            val result = searchService.searchCategory(query, searchType, thumbnailQuality)
            result.shelves.toFeedData()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            println("${searchType.name} search failed: ${e.message}")
            emptyList<Shelf>().toFeedData()
        }
    }
}
