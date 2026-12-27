/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.extractor.innertube

import com.grack.nanojson.JsonObject
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OkHttpExtensionsTest {

    @Test
    fun post_http429ThrowsInnertubeExceptionWithStatusCode() = runTest {
        val mockCall = mockk<Call>(relaxed = true)
        val mockClient = mockk<OkHttpClient>()
        every { mockClient.newCall(any()) } answers {
            val request = firstArg<Request>()
            every { mockCall.enqueue(any()) } answers {
                val callback = firstArg<Callback>()
                val response = Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(429)
                    .message("Too Many Requests")
                    .body("{}".toResponseBody("application/json".toMediaType()))
                    .build()
                callback.onResponse(mockCall, response)
            }
            mockCall
        }
        val client = InnertubeClient(mockClient)

        val thrown = runCatching { client.post("search", JsonObject()) }.exceptionOrNull()

        assertTrue(thrown is InnertubeException)
        assertEquals(429, (thrown as InnertubeException).statusCode)
    }

    @Test
    fun executeCancellable_cancelsOkHttpCallOnCoroutineCancellation() = runTest {
        val mockCall = mockk<Call>(relaxed = true)
        val mockClient = mockk<OkHttpClient>()
        val request = Request.Builder().url("https://music.youtube.com/youtubei/v1/search").build()
        every { mockClient.newCall(request) } returns mockCall

        val job = launch {
            mockClient.executeCancellable(request)
        }
        advanceUntilIdle()
        job.cancel()
        advanceUntilIdle()

        verify(exactly = 1) { mockCall.cancel() }
    }
}
