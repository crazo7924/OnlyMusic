/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.service

import android.net.Uri
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource
import dev.crazo7924.onlymusic.data.repository.MediaRepository
import kotlinx.coroutines.runBlocking
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

class StreamUrlCache(
    private val ttlMs: Long = DEFAULT_TTL_MS,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    private data class Entry(val streamUrl: String, val expiresAtMs: Long)

    private val cache = ConcurrentHashMap<String, Entry>()

    fun get(pageUrl: String): String? {
        val entry = cache[pageUrl] ?: return null
        return if (nowMs() < entry.expiresAtMs) {
            entry.streamUrl
        } else {
            cache.remove(pageUrl, entry)
            null
        }
    }

    fun put(pageUrl: String, streamUrl: String) {
        cache[pageUrl] = Entry(streamUrl, nowMs() + ttlMs)
    }

    companion object {
        const val DEFAULT_TTL_MS = 5L * 60L * 60L * 1000L // 5 hours
    }
}

@OptIn(UnstableApi::class)
class YouTubeStreamUrlResolver(
    private val mediaRepository: MediaRepository,
    private val cache: StreamUrlCache = StreamUrlCache(),
) : ResolvingDataSource.Resolver {

    override fun resolveDataSpec(dataSpec: DataSpec): DataSpec {
        val uri = dataSpec.uri
        if (!isWatchPageUrl(uri)) return dataSpec

        val pageUrl = uri.toString()
        cache.get(pageUrl)?.let { cachedUrl ->
            return dataSpec.withUri(cachedUrl.toUri())
        }

        val result = runBlocking { mediaRepository.loadMediaUri(pageUrl) }
        val resolvedUrl = result.getOrElse { error ->
            throw IOException("Failed to resolve stream URL for $pageUrl", error)
        }.mediaUri

        if (resolvedUrl.isNullOrBlank()) {
            throw IOException("Resolved stream URL was blank for $pageUrl")
        }

        cache.put(pageUrl, resolvedUrl)
        return dataSpec.withUri(resolvedUrl.toUri())
    }

    companion object {
        fun isWatchPageUrl(uri: Uri): Boolean {
            val scheme = uri.scheme?.lowercase() ?: return false
            if (scheme != "http" && scheme != "https") return false
            val host = uri.host?.lowercase() ?: return false
            val path = uri.path.orEmpty()
            return (host == "youtube.com" || host.endsWith(".youtube.com")) &&
                path.startsWith("/watch") ||
                (host == "youtu.be" || host == "www.youtu.be") && path.length > 1
        }
    }
}
