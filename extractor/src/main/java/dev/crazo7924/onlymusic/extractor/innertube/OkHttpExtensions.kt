/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.extractor.innertube

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resumeWithException

private const val HTTP_TOO_MANY_REQUESTS = 429

internal suspend fun OkHttpClient.executeCancellable(request: Request): Response =
    suspendCancellableCoroutine { cont ->
        val call = newCall(request)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(
            object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) {
                        cont.resumeWithException(e)
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    if (cont.isActive) {
                        cont.resume(response) { _, value, _ -> value.close() }
                    } else {
                        response.close()
                    }
                }
            },
        )
    }

internal suspend fun OkHttpClient.executeForBody(
    request: Request,
    endpointName: String,
    checkRateLimit: Boolean = true,
): String {
    val response = executeCancellable(request)
    return withContext(Dispatchers.IO) {
        response.use { res ->
            if (checkRateLimit && res.code == HTTP_TOO_MANY_REQUESTS) {
                throw InnertubeException("Rate limited (HTTP 429) on $endpointName", res.code)
            }
            if (!res.isSuccessful) {
                throw InnertubeException(
                    "Innertube request to $endpointName failed: HTTP ${res.code} ${res.message}",
                    res.code,
                )
            }
            res.body.string()
        }
    }
}
