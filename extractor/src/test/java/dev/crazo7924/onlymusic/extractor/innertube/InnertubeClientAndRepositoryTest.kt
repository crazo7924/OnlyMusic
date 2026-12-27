/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.extractor.innertube

import android.util.Log
import com.grack.nanojson.JsonObject
import dev.crazo7924.onlymusic.core.MediaInfoType
import dev.crazo7924.onlymusic.core.MediaListItem
import dev.crazo7924.onlymusic.core.repository.PlaylistPage
import dev.crazo7924.onlymusic.core.repository.PlaylistPageState
import dev.crazo7924.onlymusic.extractor.NewPipeMusicRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class InnertubeClientAndRepositoryTest {

    @Before
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.d(any(), any()) } returns 0
        every { Log.e(any(), any()) } returns 0
        every { Log.w(any<String>(), any<String>()) } returns 0
    }

    @After
    fun tearDown() {
        unmockkStatic(Log::class)
    }

    @Test
    fun post_http429ThrowsInnertubeExceptionWithStatusCode() {
        val mockCall = mockk<Call>()
        val mockClient = mockk<OkHttpClient>()
        every { mockClient.newCall(any()) } answers {
            val request = firstArg<Request>()
            every { mockCall.execute() } returns Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(429)
                .message("Too Many Requests")
                .body("{}".toResponseBody("application/json".toMediaType()))
                .build()
            mockCall
        }
        val client = InnertubeClient(mockClient)

        val thrown = runCatching { client.post("search", JsonObject()) }.exceptionOrNull()

        assertTrue(thrown is InnertubeException)
        assertEquals(429, (thrown as InnertubeException).statusCode)
    }

    @Test
    fun search_propagatesCancellationException() = runTest {
        val api = mockk<YoutubeMusicApi>()
        every { api.searchSongs("test") } throws CancellationException("cancelled")
        val repository = NewPipeMusicRepository(api, initializeNewPipe = false)

        val result = runCatching { repository.search("test").toList() }

        assertTrue(result.exceptionOrNull() is CancellationException)
    }

    @Test
    fun loadPlaylistUri_propagatesCancellationException() = runTest {
        val api = mockk<YoutubeMusicApi>()
        every { api.loadPlaylist("PL123") } throws CancellationException("cancelled")
        val repository = NewPipeMusicRepository(api, initializeNewPipe = false)

        val result = runCatching {
            repository.loadPlaylistUri("https://music.youtube.com/playlist?list=PL123")
        }

        assertTrue(result.exceptionOrNull() is CancellationException)
    }

    @Test
    fun loadAutoPlaylistUri_propagatesCancellationException() = runTest {
        val api = mockk<YoutubeMusicApi>()
        every { api.loadRadio("jnXLjwBduvg") } throws CancellationException("cancelled")
        val repository = NewPipeMusicRepository(api, initializeNewPipe = false)

        val result = runCatching {
            repository.loadAutoPlaylistUri("https://music.youtube.com/watch?v=jnXLjwBduvg")
        }

        assertTrue(result.exceptionOrNull() is CancellationException)
    }

    @Test
    fun loadMorePlaylistItems_rejectsUnsupportedPageState() = runTest {
        val api = mockk<YoutubeMusicApi>()
        val repository = NewPipeMusicRepository(api, initializeNewPipe = false)

        val result = repository.loadMorePlaylistItems(object : PlaylistPageState {})

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is IllegalArgumentException)
    }

    @Test
    fun loadMorePlaylistItems_delegatesToApi() = runTest {
        val api = mockk<YoutubeMusicApi>()
        val state = InnertubePageState(
            endpoint = ContinuationEndpoint.NEXT,
            continuation = "tok",
            videoId = "abc",
            playlistId = "RDAMVMabc",
        )
        val expected = PlaylistPage(
            items = listOf(
                MediaListItem(
                    id = "next1",
                    title = "Next Song",
                    artist = "Artist",
                    infoType = MediaInfoType.STREAM,
                    thumbnailUri = null,
                    mediaUri = "https://music.youtube.com/watch?v=next1",
                    duration = 120_000L,
                ),
            ),
        )
        every { api.loadMore(state) } returns expected
        val repository = NewPipeMusicRepository(api, initializeNewPipe = false)

        val result = repository.loadMorePlaylistItems(state)

        assertEquals(Result.success(expected), result)
    }
}
