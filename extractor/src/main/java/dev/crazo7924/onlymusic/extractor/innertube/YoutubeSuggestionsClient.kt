/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.extractor.innertube

import com.grack.nanojson.JsonArray
import com.grack.nanojson.JsonParser
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

internal class YoutubeSuggestionsClient(
    private val httpClient: OkHttpClient,
    private val country: String = DEFAULT_COUNTRY,
) {
    fun getSuggestions(query: String): List<String> {
        val encodedQuery = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
        val encodedCountry = URLEncoder.encode(country, StandardCharsets.UTF_8.name())
        val url = "$SUGGESTIONS_URL?client=youtube&ds=yt&gl=$encodedCountry&q=$encodedQuery&xhr=t"

        val request = Request.Builder()
            .url(url)
            .get()
            .addHeader("Origin", YOUTUBE_ORIGIN)
            .addHeader("Referer", YOUTUBE_ORIGIN)
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw InnertubeException(
                    "Suggestions request failed: HTTP ${response.code} ${response.message}",
                    response.code,
                )
            }
            val rawBody = response.body.string()
            if (rawBody.isBlank()) {
                throw InnertubeException("Empty suggestions response received", response.code)
            }
            return parseSuggestionsJson(rawBody)
        }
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
