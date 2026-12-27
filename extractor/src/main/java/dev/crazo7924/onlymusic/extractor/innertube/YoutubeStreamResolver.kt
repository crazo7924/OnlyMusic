/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.extractor.innertube

import com.grack.nanojson.JsonArray
import com.grack.nanojson.JsonObject
import com.grack.nanojson.JsonParser
import com.grack.nanojson.JsonWriter
import dev.crazo7924.onlymusic.core.MediaInfoType
import dev.crazo7924.onlymusic.core.MediaListItem
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicReference

/**
 * Resolves direct playable stream URLs and basic metadata from YouTube's
 * VISIONOS Innertube client without bundling NewPipeExtractor or protobuf.
 *
 * Descriptive audio xtags decoding is intentionally omitted because
 * OnlyMusic is a music player that selects the highest-bitrate default track.
 */
internal class YoutubeStreamResolver(
    private val httpClient: OkHttpClient,
    private val language: String = DEFAULT_LANGUAGE,
    private val country: String = DEFAULT_COUNTRY,
) {
    private val cachedVisitorData = AtomicReference<String?>(null)
    private val random = SecureRandom()

    fun resolveStream(videoId: String): MediaListItem {
        val visitorData = cachedVisitorData.get() ?: fetchVisitorData().also(cachedVisitorData::set)
        val cpn = randomToken(CPN_LENGTH)
        val playerResponse = fetchVisionOsPlayerResponse(videoId, visitorData, cpn)
        return parsePlayerResponse(playerResponse, videoId, cpn)
    }

    private fun fetchVisitorData(): String {
        val payload = JsonObject().apply {
            put("context", buildVisionOsContext(visitorData = null))
        }
        val responseJson = executePost(
            url = VISITOR_ID_URL,
            payload = payload,
            endpointName = "visitor_id",
        )
        return responseJson.getObject("responseContext")
            ?.getString("visitorData")
            ?.takeIf { it.isNotBlank() }
            ?: throw InnertubeException("Could not obtain visitorData from Innertube")
    }

    private fun fetchVisionOsPlayerResponse(
        videoId: String,
        visitorData: String,
        cpn: String,
    ): JsonObject {
        val payload = JsonObject().apply {
            put("context", buildVisionOsContext(visitorData = visitorData))
            put("videoId", videoId)
            put("cpn", cpn)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
        }
        val url = "$PLAYER_URL&t=${randomToken(T_PARAM_LENGTH)}&id=$videoId"
        return executePost(
            url = url,
            payload = payload,
            endpointName = "player",
        )
    }

    private fun executePost(
        url: String,
        payload: JsonObject,
        endpointName: String,
    ): JsonObject {
        val jsonBody = JsonWriter.string(payload)
        val request = Request.Builder()
            .url(url)
            .post(jsonBody.toRequestBody(JSON_MEDIA_TYPE))
            .addHeader("Content-Type", JSON_CONTENT_TYPE)
            .addHeader("User-Agent", buildVisionOsUserAgent(country))
            .addHeader("X-Goog-Api-Format-Version", GOOG_API_FORMAT_VERSION)
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (response.code == HTTP_TOO_MANY_REQUESTS) {
                throw InnertubeException("Rate limited (HTTP 429) on $endpointName", response.code)
            }
            if (!response.isSuccessful) {
                throw InnertubeException(
                    "Innertube request to $endpointName failed: HTTP ${response.code} ${response.message}",
                    response.code,
                )
            }
            val rawBody = response.body.string()
            return try {
                JsonParser.`object`().from(rawBody)
            } catch (e: Exception) {
                throw InnertubeException("Failed to parse JSON response from $endpointName", response.code, e)
            }
        }
    }

    private fun buildVisionOsContext(visitorData: String?): JsonObject {
        val client = JsonObject().apply {
            put("clientName", VISIONOS_CLIENT_NAME)
            put("clientVersion", VISIONOS_CLIENT_VERSION)
            put("clientScreen", WATCH_CLIENT_SCREEN)
            put("platform", MOBILE_CLIENT_PLATFORM)
            put("deviceMake", "Apple")
            put("deviceModel", VISIONOS_DEVICE_MODEL)
            put("osName", "visionOS")
            put("osVersion", VISIONOS_VERSION)
            put("hl", language)
            put("gl", country)
            put("utcOffsetMinutes", 0)
            if (visitorData != null) {
                put("visitorData", visitorData)
            }
        }
        val request = JsonObject().apply {
            put("internalExperimentFlags", JsonArray())
        }
        return JsonObject().apply {
            put("client", client)
            put("request", request)
        }
    }

    private fun randomToken(length: Int): String = buildString(length) {
        repeat(length) {
            append(NONCE_ALPHABET[random.nextInt(NONCE_ALPHABET.length)])
        }
    }

    companion object {
        private const val VISIONOS_CLIENT_NAME = "VISIONOS"
        private const val VISIONOS_CLIENT_VERSION = "1.04"
        private const val VISIONOS_DEVICE_MODEL = "RealityDevice17,1"
        private const val VISIONOS_VERSION = "26.6.0.23O770"
        private const val VISIONOS_USER_AGENT_VERSION = "26_6_0"
        private const val WATCH_CLIENT_SCREEN = "WATCH"
        private const val MOBILE_CLIENT_PLATFORM = "MOBILE"
        private const val DEFAULT_LANGUAGE = "en-GB"
        private const val DEFAULT_COUNTRY = "GB"
        private const val GOOG_API_FORMAT_VERSION = "2"
        private const val VISITOR_ID_URL = "https://www.youtube.com/youtubei/v1/visitor_id?prettyPrint=false"
        private const val PLAYER_URL = "https://youtubei.googleapis.com/youtubei/v1/player?prettyPrint=false"
        private const val JSON_CONTENT_TYPE = "application/json"
        private const val HTTP_TOO_MANY_REQUESTS = 429
        private const val CPN_LENGTH = 16
        private const val T_PARAM_LENGTH = 12
        private const val NONCE_ALPHABET =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        private val JSON_MEDIA_TYPE = JSON_CONTENT_TYPE.toMediaType()

        internal fun buildVisionOsUserAgent(countryCode: String): String =
            "com.google.visionos.youtube/$VISIONOS_CLIENT_VERSION" +
                "($VISIONOS_DEVICE_MODEL; U; CPU visionOS $VISIONOS_USER_AGENT_VERSION " +
                "like Mac OS X; $countryCode)"

        internal fun parsePlayerResponse(
            playerResponse: JsonObject,
            expectedVideoId: String,
            cpn: String,
        ): MediaListItem {
            checkPlayabilityStatus(playerResponse.getObject("playabilityStatus"))

            val videoDetails = playerResponse.getObject("videoDetails")
                ?: throw InnertubeException("Missing videoDetails in player response")
            val responseVideoId = videoDetails.getString("videoId")
            if (responseVideoId != expectedVideoId) {
                throw InnertubeException(
                    "Player response videoId mismatch (expected $expectedVideoId, got $responseVideoId)",
                )
            }

            val streamingData = playerResponse.getObject("streamingData")
                ?: throw InnertubeException("Missing streamingData in player response")
            val selectedStream = selectBestStreamUrl(streamingData)
                ?: throw InnertubeException("No playable streams found")

            val durationMs = parseDurationMs(videoDetails, streamingData)
            val title = videoDetails.getString("title")?.takeIf { it.isNotBlank() } ?: expectedVideoId
            val author = videoDetails.getString("author").orEmpty().substringBefore(" - ")
            val thumbnails = videoDetails.getObject("thumbnail")?.getArray("thumbnails")

            return MediaListItem(
                id = expectedVideoId,
                title = title,
                artist = author.takeIf { it.isNotBlank() },
                infoType = MediaInfoType.STREAM,
                thumbnailUri = InnertubeParsers.selectBestThumbnail(thumbnails),
                mediaUri = appendQueryParam(selectedStream, "cpn", cpn),
                duration = durationMs,
            )
        }

        internal fun selectBestStreamUrl(streamingData: JsonObject): String? {
            val adaptiveFormats = streamingData.getArray("adaptiveFormats")
            val formats = streamingData.getArray("formats")

            val bestAudio = selectBestFormat(adaptiveFormats, audioOnly = true)
                ?: selectBestFormat(formats, audioOnly = true)
            if (bestAudio != null) return bestAudio

            return selectBestFormat(formats, audioOnly = false)
                ?: selectBestFormat(adaptiveFormats, audioOnly = false)
        }
    }
}

private const val MILLIS_PER_SECOND = 1000L
private const val FORMAT_STREAM_TYPE_OTF = "FORMAT_STREAM_TYPE_OTF"

private fun checkPlayabilityStatus(playabilityStatus: JsonObject?) {
    if (playabilityStatus == null) return
    val status = playabilityStatus.getString("status") ?: return
    if (status.equals("ok", ignoreCase = true)) return
    val reason = playabilityStatus.getString("reason")
    throw InnertubeException("Content unavailable ($status): ${reason.orEmpty()}")
}

private fun selectBestFormat(formats: JsonArray?, audioOnly: Boolean): String? {
    if (formats == null) return null
    var bestDefaultUrl: String? = null
    var bestDefaultBitrate = -1L
    var bestFallbackUrl: String? = null
    var bestFallbackBitrate = -1L

    for (i in formats.indices) {
        val format = formats.getObject(i) ?: continue
        if (format.getString("type").equals(FORMAT_STREAM_TYPE_OTF, ignoreCase = true)) continue
        val mimeType = format.getString("mimeType", "")
        if (audioOnly && !mimeType.startsWith("audio/")) continue

        val url = format.getString("url")?.takeIf { it.isNotBlank() } ?: continue
        val bitrate = format.getLong("bitrate", format.getLong("averageBitrate", 0L))
        val audioTrack = format.getObject("audioTrack")
        val isAutoDubbed = audioTrack?.getBoolean("isAutoDubbed", false) == true
        val isDefaultOrUntagged = audioTrack == null || audioTrack.getBoolean("audioIsDefault", true)

        if (!isAutoDubbed && isDefaultOrUntagged) {
            if (bitrate > bestDefaultBitrate) {
                bestDefaultBitrate = bitrate
                bestDefaultUrl = url
            }
        } else if (bitrate > bestFallbackBitrate) {
            bestFallbackBitrate = bitrate
            bestFallbackUrl = url
        }
    }
    return bestDefaultUrl ?: bestFallbackUrl
}

private fun parseDurationMs(videoDetails: JsonObject, streamingData: JsonObject): Long {
    val lengthSeconds = videoDetails.getString("lengthSeconds")?.toLongOrNull()
    if (lengthSeconds != null && lengthSeconds >= 0L) {
        return lengthSeconds * MILLIS_PER_SECOND
    }
    val approxDurationMs = streamingData.getArray("adaptiveFormats")
        ?.getObject(0)
        ?.getString("approxDurationMs")
        ?.toLongOrNull()
    return approxDurationMs?.coerceAtLeast(0L) ?: 0L
}

private fun appendQueryParam(url: String, key: String, value: String): String {
    val separator = if (url.contains('?')) '&' else '?'
    return "$url$separator$key=$value"
}
