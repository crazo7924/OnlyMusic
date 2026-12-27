/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.service

import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import dev.crazo7924.onlymusic.core.MediaInfoType
import dev.crazo7924.onlymusic.core.MediaListItem
import dev.crazo7924.onlymusic.core.repository.MediaRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
class StreamUrlResolverTest {

    @Test
    fun `cache respects TTL expiration`() {
        var now = 1000L
        val cache = StreamUrlCache(ttlMs = 5000L, nowMs = { now })

        cache.put("https://music.youtube.com/watch?v=abc", "https://googlevideo.com/stream1")
        assertEquals("https://googlevideo.com/stream1", cache.get("https://music.youtube.com/watch?v=abc"))

        now = 5999L
        assertEquals("https://googlevideo.com/stream1", cache.get("https://music.youtube.com/watch?v=abc"))

        now = 6000L
        assertNull(cache.get("https://music.youtube.com/watch?v=abc"))
    }

    @Test
    fun `isWatchPageUrl matches YouTube watch and short URLs only`() {
        assertTrue(YouTubeStreamUrlResolver.isWatchPageUrl("https://music.youtube.com/watch?v=abc".toUri()))
        assertTrue(YouTubeStreamUrlResolver.isWatchPageUrl("https://www.youtube.com/watch?v=abc".toUri()))
        assertTrue(YouTubeStreamUrlResolver.isWatchPageUrl("https://youtu.be/abc".toUri()))
        assertFalse(YouTubeStreamUrlResolver.isWatchPageUrl("https://rr1---sn.googlevideo.com/videoplayback".toUri()))
        assertFalse(YouTubeStreamUrlResolver.isWatchPageUrl("https://example.com/test.mp3".toUri()))
    }

    @Test
    fun `resolver skips non-watch URLs without hitting repository`() {
        val mediaRepo = mockk<MediaRepository>()
        val resolver = YouTubeStreamUrlResolver(mediaRepo)
        val directSpec = DataSpec("https://example.com/audio.mp3".toUri())

        val resolved = resolver.resolveDataSpec(directSpec)

        assertEquals(directSpec.uri, resolved.uri)
        coVerify(exactly = 0) { mediaRepo.loadMediaUri(any()) }
    }

    @Test
    fun `resolver resolves watch page URL once and serves subsequent hits from cache`() {
        val pageUrl = "https://music.youtube.com/watch?v=xyz"
        val streamUrl = "https://rr1.googlevideo.com/videoplayback?id=xyz"
        val mediaRepo = mockk<MediaRepository>()
        coEvery { mediaRepo.loadMediaUri(pageUrl) } returns Result.success(
            MediaListItem(
                id = "xyz",
                title = "Track",
                infoType = MediaInfoType.STREAM,
                thumbnailUri = null,
                mediaUri = streamUrl,
            )
        )

        val resolver = YouTubeStreamUrlResolver(mediaRepo)
        val first = resolver.resolveDataSpec(DataSpec(pageUrl.toUri()))
        val second = resolver.resolveDataSpec(DataSpec(pageUrl.toUri()))

        assertEquals(streamUrl.toUri(), first.uri)
        assertEquals(streamUrl.toUri(), second.uri)
        coVerify(exactly = 1) { mediaRepo.loadMediaUri(pageUrl) }
    }

    @Test(expected = IOException::class)
    fun `resolver throws IOException when resolution fails`() {
        val pageUrl = "https://music.youtube.com/watch?v=fail"
        val mediaRepo = mockk<MediaRepository>()
        coEvery { mediaRepo.loadMediaUri(pageUrl) } returns Result.failure(RuntimeException("boom"))

        val resolver = YouTubeStreamUrlResolver(mediaRepo)
        resolver.resolveDataSpec(DataSpec(pageUrl.toUri()))
    }
}
