/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.extractor.innertube

import com.grack.nanojson.JsonArray
import com.grack.nanojson.JsonObject
import dev.crazo7924.onlymusic.core.ArtistRef
import dev.crazo7924.onlymusic.core.MediaInfoType
import dev.crazo7924.onlymusic.core.MediaListItem
import dev.crazo7924.onlymusic.core.repository.PlaylistPage
import dev.crazo7924.onlymusic.core.repository.PlaylistPageState

internal enum class ContinuationEndpoint {
    NEXT,
    BROWSE,
}

internal data class InnertubePageState(
    val endpoint: ContinuationEndpoint,
    val continuation: String,
    val videoId: String? = null,
    val playlistId: String? = null,
) : PlaylistPageState

internal object InnertubeParsers {

    private const val MILLIS_PER_SECOND = 1000L
    private const val SECONDS_PER_MINUTE = 60L
    private const val SECONDS_PER_HOUR = 3600L

    fun parseSearchSongs(response: JsonObject): List<MediaListItem> {
        val tabs = response
            .getObject("contents")
            ?.getObject("tabbedSearchResultsRenderer")
            ?.getArray("tabs")
            ?: return emptyList()

        val items = mutableListOf<MediaListItem>()
        for (i in 0 until tabs.size) {
            val sections = tabs.getObject(i)
                ?.getObject("tabRenderer")
                ?.getObject("content")
                ?.getObject("sectionListRenderer")
                ?.getArray("contents")
                ?: continue

            for (j in 0 until sections.size) {
                val shelfContents = sections.getObject(j)
                    ?.getObject("musicShelfRenderer")
                    ?.getArray("contents")
                    ?: continue

                for (k in 0 until shelfContents.size) {
                    val renderer = shelfContents.getObject(k)
                        ?.getObject("musicResponsiveListItemRenderer")
                        ?: continue
                    parseResponsiveListItem(renderer)?.let(items::add)
                }
            }
        }
        return items
    }

    fun parseRadioPage(
        response: JsonObject,
        videoId: String?,
        playlistId: String?,
    ): PlaylistPage {
        val panel = findObjectByKey(response, "playlistPanelRenderer")
            ?: findObjectByKey(response, "playlistPanelContinuation")
            ?: return PlaylistPage(emptyList())

        val contents = panel.getArray("contents") ?: JsonArray()
        val items = mutableListOf<MediaListItem>()
        for (i in 0 until contents.size) {
            val renderer = contents.getObject(i)?.getObject("playlistPanelVideoRenderer") ?: continue
            parsePlaylistPanelItem(renderer)?.let(items::add)
        }

        val continuation = extractContinuation(panel)
        val nextState = continuation?.let {
            InnertubePageState(
                endpoint = ContinuationEndpoint.NEXT,
                continuation = it,
                videoId = videoId,
                playlistId = playlistId,
            )
        }
        return PlaylistPage(items = items, nextPageState = nextState)
    }

    fun parsePlaylistPage(
        response: JsonObject,
        playlistId: String?,
    ): PlaylistPage {
        val shelf = findObjectByKey(response, "musicPlaylistShelfRenderer")
            ?: findObjectByKey(response, "musicPlaylistShelfContinuation")
            ?: findObjectByKey(response, "onResponseReceivedActions")?.let { container ->
                findPlaylistContinuationItems(container)
            }
            ?: return PlaylistPage(emptyList())

        val contents = shelf.getArray("contents")
            ?: shelf.getArray("continuationItems")
            ?: JsonArray()

        val items = mutableListOf<MediaListItem>()
        for (i in 0 until contents.size) {
            val renderer = contents.getObject(i)
                ?.getObject("musicResponsiveListItemRenderer")
                ?: continue
            parseResponsiveListItem(renderer)?.let(items::add)
        }

        val continuation = extractContinuation(shelf) ?: extractContinuationFromItems(contents)
        val nextState = continuation?.let {
            InnertubePageState(
                endpoint = ContinuationEndpoint.BROWSE,
                continuation = it,
                playlistId = playlistId,
            )
        }
        return PlaylistPage(items = items, nextPageState = nextState)
    }

    fun parseArtistsFromRuns(runs: JsonArray?): List<ArtistRef> {
        if (runs.isNullOrEmpty()) return emptyList()

        val typedArtists = extractTypedArtistRuns(runs)
        if (typedArtists.isNotEmpty()) {
            return typedArtists.distinctBy { (id, name) -> id ?: name }
        }

        return extractFallbackArtistRuns(runs).distinctBy { (id, name) -> id ?: name }
    }

    fun parseDurationMs(text: String?): Long {
        if (text.isNullOrBlank()) return 0L
        val parts = text.trim().split(":").map { it.toLongOrNull() ?: return 0L }
        val seconds = when (parts.size) {
            2 -> parts[0] * SECONDS_PER_MINUTE + parts[1]
            3 -> parts[0] * SECONDS_PER_HOUR + parts[1] * SECONDS_PER_MINUTE + parts[2]
            else -> return 0L
        }
        return seconds.coerceAtLeast(0L) * MILLIS_PER_SECOND
    }

    fun selectBestThumbnail(thumbnails: JsonArray?): String? {
        if (thumbnails == null || thumbnails.isEmpty()) return null
        var bestUrl: String? = null
        var bestScore = -1
        for (i in 0 until thumbnails.size) {
            val thumb = thumbnails.getObject(i) ?: continue
            val url = thumb.getString("url") ?: continue
            val score = maxOf(thumb.getInt("height", 0), thumb.getInt("width", 0))
            if (score > bestScore) {
                bestScore = score
                bestUrl = url
            }
        }
        return bestUrl
    }

    fun extractVideoId(url: String): String {
        val afterV = url.substringAfter("?v=", "").ifEmpty { url.substringAfter("&v=", "") }
        if (afterV.isNotEmpty()) return afterV.substringBefore("&").substringBefore("#")
        val shortMatch = SHORT_URL_REGEX.find(url)
        if (shortMatch != null) return shortMatch.groupValues[1]
        val trimmed = url.substringBefore("?").substringBefore("#")
        return if (trimmed.contains("://") || trimmed.contains("/")) "" else trimmed
    }

    fun extractPlaylistId(url: String): String? {
        val afterList = url.substringAfter("list=", "").substringBefore("&").substringBefore("#")
        if (afterList.isNotBlank() && afterList != url) return afterList
        return url.takeIf { it.isNotBlank() && !it.contains("://") }
    }
}

private const val PAGE_TYPE_ARTIST = "MUSIC_PAGE_TYPE_ARTIST"
private const val BULLET_SEPARATOR = " • "
private const val WATCH_URL_PREFIX = "https://music.youtube.com/watch?v="

private val NON_ARTIST_TOKENS = setOf(
    "•",
    "&",
    ",",
    "and",
    "feat.",
    "ft.",
    "song",
    "video",
    "single",
    "ep",
    "album",
    "podcast",
)

private val DURATION_REGEX = Regex("""^\d{1,2}(:\d{2}){1,2}$""")
private val SHORT_URL_REGEX = Regex("""youtu\.be/([A-Za-z0-9_-]+)""")

private fun parseResponsiveListItem(renderer: JsonObject): MediaListItem? {
    val videoId = renderer.getObject("playlistItemData")?.getString("videoId")
        ?: renderer.getObject("overlay")
            ?.getObject("musicItemThumbnailOverlayRenderer")
            ?.getObject("content")
            ?.getObject("musicPlayButtonRenderer")
            ?.getObject("playNavigationEndpoint")
            ?.getObject("watchEndpoint")
            ?.getString("videoId")
        ?: return null

    val flexColumns = renderer.getArray("flexColumns") ?: return null
    val titleRuns = flexColumns.getObject(0)
        ?.getObject("musicResponsiveListItemFlexColumnRenderer")
        ?.getObject("text")
        ?.getArray("runs")
    val title = joinRunTexts(titleRuns).ifBlank { return null }

    val subtitleRuns = flexColumns.getObject(1)
        ?.getObject("musicResponsiveListItemFlexColumnRenderer")
        ?.getObject("text")
        ?.getArray("runs")
    val artists = InnertubeParsers.parseArtistsFromRuns(subtitleRuns)

    val fixedDuration = renderer.getArray("fixedColumns")
        ?.getObject(0)
        ?.getObject("musicResponsiveListItemFixedColumnRenderer")
        ?.getObject("text")
        ?.getArray("runs")
        ?.let(::joinRunTexts)
    val durationText = fixedDuration?.takeIf { it.contains(":") }
        ?: findDurationRun(subtitleRuns)

    val thumbnails = renderer.getObject("thumbnail")
        ?.getObject("musicThumbnailRenderer")
        ?.getObject("thumbnail")
        ?.getArray("thumbnails")

    return MediaListItem(
        id = videoId,
        title = title,
        artist = artists.takeIf { it.isNotEmpty() }?.joinToString { it.name },
        infoType = MediaInfoType.STREAM,
        thumbnailUri = InnertubeParsers.selectBestThumbnail(thumbnails),
        mediaUri = "$WATCH_URL_PREFIX$videoId",
        duration = InnertubeParsers.parseDurationMs(durationText),
        artists = artists,
    )
}

private fun parsePlaylistPanelItem(renderer: JsonObject): MediaListItem? {
    val videoId = renderer.getString("videoId")
        ?: renderer.getObject("navigationEndpoint")
            ?.getObject("watchEndpoint")
            ?.getString("videoId")
        ?: return null

    val title = joinRunTexts(renderer.getObject("title")?.getArray("runs"))
        .ifBlank { return null }
    val bylineRuns = renderer.getObject("longBylineText")?.getArray("runs")
        ?: renderer.getObject("shortBylineText")?.getArray("runs")
    val artists = InnertubeParsers.parseArtistsFromRuns(bylineRuns)
    val durationText = joinRunTexts(renderer.getObject("lengthText")?.getArray("runs"))
    val thumbnails = renderer.getObject("thumbnail")?.getArray("thumbnails")

    return MediaListItem(
        id = videoId,
        title = title,
        artist = artists.takeIf { it.isNotEmpty() }?.joinToString { it.name },
        infoType = MediaInfoType.STREAM,
        thumbnailUri = InnertubeParsers.selectBestThumbnail(thumbnails),
        mediaUri = "$WATCH_URL_PREFIX$videoId",
        duration = InnertubeParsers.parseDurationMs(durationText),
        artists = artists,
    )
}

private fun extractTypedArtistRuns(runs: JsonArray): List<ArtistRef> {
    val result = mutableListOf<ArtistRef>()
    for (i in 0 until runs.size) {
        val run = runs.getObject(i) ?: continue
        val text = run.getString("text")?.trim().orEmpty()
        if (text.isEmpty()) continue
        val browse = run.getObject("navigationEndpoint")?.getObject("browseEndpoint") ?: continue
        val pageType = browse.getObject("browseEndpointContextSupportedConfigs")
            ?.getObject("browseEndpointContextMusicConfig")
            ?.getString("pageType")
        if (pageType == PAGE_TYPE_ARTIST) {
            val browseId = browse.getString("browseId")?.takeIf { it.isNotBlank() }
            result.add(ArtistRef(id = browseId, name = text))
        }
    }
    return result
}

private fun extractFallbackArtistRuns(runs: JsonArray): List<ArtistRef> {
    val result = mutableListOf<ArtistRef>()
    for (i in 0 until runs.size) {
        val run = runs.getObject(i) ?: continue
        val rawText = run.getString("text").orEmpty()
        if (rawText == BULLET_SEPARATOR || rawText.trim() == "•") break

        val text = rawText.trim()
        if (text.isEmpty() || text.lowercase() in NON_ARTIST_TOKENS) continue

        val browseId = run.getObject("navigationEndpoint")
            ?.getObject("browseEndpoint")
            ?.getString("browseId")
            ?.takeIf { it.startsWith("UC") }
        result.add(ArtistRef(id = browseId, name = text))
    }
    return result
}

private fun findDurationRun(runs: JsonArray?): String? {
    if (runs == null) return null
    for (i in runs.size - 1 downTo 0) {
        val text = runs.getObject(i)?.getString("text")?.trim().orEmpty()
        if (DURATION_REGEX.matches(text)) return text
    }
    return null
}

private fun extractContinuation(container: JsonObject?): String? {
    val continuations = container?.getArray("continuations") ?: return null
    val first = continuations.getObject(0) ?: return null
    return first.getObject("nextRadioContinuationData")?.getString("continuation")
        ?: first.getObject("nextContinuationData")?.getString("continuation")
}

private fun extractContinuationFromItems(items: JsonArray): String? {
    for (i in items.size - 1 downTo 0) {
        val token = items.getObject(i)
            ?.getObject("continuationItemRenderer")
            ?.getObject("continuationEndpoint")
            ?.getObject("continuationCommand")
            ?.getString("token")
        if (!token.isNullOrBlank()) return token
    }
    return null
}

private fun findPlaylistContinuationItems(root: JsonObject): JsonObject? {
    return findObjectByKey(root, "appendContinuationItemsAction")
}

private fun findObjectByKey(node: Any?, targetKey: String): JsonObject? {
    when (node) {
        is JsonObject -> {
            if (node.containsKey(targetKey)) {
                return node.getObject(targetKey)
            }
            for (value in node.values) {
                val found = findObjectByKey(value, targetKey)
                if (found != null) return found
            }
        }

        is JsonArray -> {
            for (element in node) {
                val found = findObjectByKey(element, targetKey)
                if (found != null) return found
            }
        }
    }
    return null
}

private fun joinRunTexts(runs: JsonArray?): String {
    if (runs == null) return ""
    return buildString {
        for (i in 0 until runs.size) {
            runs.getObject(i)?.getString("text")?.let(::append)
        }
    }.trim()
}
