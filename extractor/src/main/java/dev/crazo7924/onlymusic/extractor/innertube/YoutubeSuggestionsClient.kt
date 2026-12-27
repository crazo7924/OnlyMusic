/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.extractor.innertube

import com.grack.nanojson.JsonArray
import com.grack.nanojson.JsonParser
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

internal class YoutubeSuggestionsClient(
    private val httpClient: OkHttpClient,
    private val country: String = DEFAULT_COUNTRY,
) {
    suspend fun getSuggestions(query: String): List<String> {
        val url = SUGGESTIONS_URL.toHttpUrl().newBuilder()
            .addQueryParameter("client", "youtube")
            .addQueryParameter("ds", "yt")
            .addQueryParameter("gl", country)
            .addQueryParameter("q", query)
            .addQueryParameter("xhr", "t")
            .build()

        val request = Request.Builder()
            .url(url)
            .get()
            .addHeader("Origin", YOUTUBE_ORIGIN)
            .addHeader("Referer", YOUTUBE_ORIGIN)
            .build()

        val rawBody = httpClient.executeForBody(request, endpointName = "suggestions", checkRateLimit = false)
        if (rawBody.isBlank()) {
            throw InnertubeException("Empty suggestions response received")
        }
        return parseSuggestionsJson(rawBody)
    }

    companion object {
        private const val SUGGESTIONS_URL = "https://suggestqueries-clients6.youtube.com/complete/search"
        private const val YOUTUBE_ORIGIN = "https://www.youtube.com"
        private const val DEFAULT_COUNTRY = "GB"

        internal fun parseSuggestionsJson(rawJson: String): List<String> {
            val root = try {
                JsonParser.array().from(rawJson)
            } catch (e: Exception) {
                throw InnertubeException("Could not parse suggestions JSON response", cause = e)
            }
            val suggestionsArray = root.getArray(1) ?: return emptyList()
            val results = mutableListOf<String>()
            for (i in suggestionsArray.indices) {
                val entry = suggestionsArray.get(i) as? JsonArray ?: continue
                val text = entry.getString(0)
                if (!text.isNullOrBlank()) {
                    results.add(text)
                }
            }
            return results
        }
    }
}
