/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.extractor.innertube

import com.grack.nanojson.JsonObject
import com.grack.nanojson.JsonParser
import com.grack.nanojson.JsonWriter
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

class InnertubeException(
    message: String,
    val statusCode: Int? = null,
    cause: Throwable? = null,
) : IOException(message, cause)

internal class InnertubeClient(
    private val httpClient: OkHttpClient,
    private val clientVersion: String = DEFAULT_WEB_REMIX_VERSION,
    private val language: String = DEFAULT_LANGUAGE,
    private val country: String = DEFAULT_COUNTRY,
) {
    fun post(endpoint: String, body: JsonObject): JsonObject {
        val payload = JsonObject().apply {
            put("context", buildWebRemixContext())
            body.forEach { (key, value) -> put(key, value) }
        }
        val jsonBody = JsonWriter.string(payload)
        val request = Request.Builder()
            .url("$BASE_URL/$endpoint?prettyPrint=false")
            .post(jsonBody.toRequestBody(JSON_MEDIA_TYPE))
            .addHeader("Content-Type", JSON_CONTENT_TYPE)
            .addHeader("User-Agent", USER_AGENT)
            .addHeader("Origin", MUSIC_ORIGIN)
            .addHeader("Referer", "$MUSIC_ORIGIN/")
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (response.code == HTTP_TOO_MANY_REQUESTS) {
                throw InnertubeException("Rate limited (HTTP 429) on $endpoint", response.code)
            }
            if (!response.isSuccessful) {
                throw InnertubeException(
                    "Innertube request to $endpoint failed: HTTP ${response.code} ${response.message}",
                    response.code,
                )
            }
            val rawBody = response.body.string()
            return try {
                JsonParser.`object`().from(rawBody)
            } catch (e: Exception) {
                throw InnertubeException("Failed to parse JSON response from $endpoint", response.code, e)
            }
        }
    }

    private fun buildWebRemixContext(): JsonObject {
        val client = JsonObject().apply {
            put("clientName", WEB_REMIX_CLIENT_NAME)
            put("clientVersion", clientVersion)
            put("hl", language)
            put("gl", country)
        }
        return JsonObject().apply {
            put("client", client)
        }
    }

    companion object {
        private const val BASE_URL = "https://music.youtube.com/youtubei/v1"
        private const val MUSIC_ORIGIN = "https://music.youtube.com"
        private const val WEB_REMIX_CLIENT_NAME = "WEB_REMIX"
        private const val DEFAULT_WEB_REMIX_VERSION = "1.20241201.01.00"
        private const val DEFAULT_LANGUAGE = "en"
        private const val DEFAULT_COUNTRY = "US"
        private const val JSON_CONTENT_TYPE = "application/json"
        private const val HTTP_TOO_MANY_REQUESTS = 429
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:162.0) Gecko/20100101 Firefox/162.0"
        private val JSON_MEDIA_TYPE = JSON_CONTENT_TYPE.toMediaType()
    }
}
