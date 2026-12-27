/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.extractor.innertube

import com.grack.nanojson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YoutubeStreamResolverAndSuggestionsTest {

    @Test
    fun parsePlayerResponse_selectsHighestBitrateDefaultAudioAndAppendsCpn() {
        val json = JsonParser.`object`().from(PLAYER_RESPONSE_JSON)

        val item = YoutubeStreamResolver.parsePlayerResponse(
            playerResponse = json,
            expectedVideoId = "jnXLjwBduvg",
            cpn = "TESTCPN123456789",
        )

        assertEquals("jnXLjwBduvg", item.id)
        assertEquals("FEEL NOTHING", item.title)
        assertEquals("The Plot In You", item.artist)
        assertEquals(217_000L, item.duration)
        assertEquals("https://img/thumb-large", item.thumbnailUri)
        assertEquals(
            "https://rr1.googlevideo.com/videoplayback?itag=251&cpn=TESTCPN123456789",
            item.mediaUri,
        )
    }

    @Test
    fun parsePlayerResponse_skipsAutoDubbedWhenDefaultExists() {
        val json = JsonParser.`object`().from(AUTO_DUBBED_RESPONSE_JSON)

        val item = YoutubeStreamResolver.parsePlayerResponse(
            playerResponse = json,
            expectedVideoId = "vid123",
            cpn = "CPN1",
        )

        assertEquals("https://rr1.googlevideo.com/original?cpn=CPN1", item.mediaUri)
    }

    @Test
    fun parsePlayerResponse_throwsOnVideoIdMismatch() {
        val json = JsonParser.`object`().from(PLAYER_RESPONSE_JSON)

        val error = runCatching {
            YoutubeStreamResolver.parsePlayerResponse(
                playerResponse = json,
                expectedVideoId = "differentId",
                cpn = "CPN1",
            )
        }.exceptionOrNull()

        assertTrue(error is InnertubeException)
    }

    @Test
    fun parsePlayerResponse_throwsOnUnplayableStatus() {
        val json = JsonParser.`object`().from(
            """
            {
              "playabilityStatus": {"status": "UNPLAYABLE", "reason": "Video unavailable"}
            }
            """.trimIndent(),
        )

        val error = runCatching {
            YoutubeStreamResolver.parsePlayerResponse(json, "abc", "CPN1")
        }.exceptionOrNull()

        assertTrue(error is InnertubeException)
        assertTrue(error!!.message!!.contains("UNPLAYABLE"))
    }

    @Test
    fun selectBestStreamUrl_fallsBackToMuxedVideoWhenNoAudio() {
        val streamingData = JsonParser.`object`().from(
            """
            {
              "formats": [
                {"itag": 18, "bitrate": 400000, "mimeType": "video/mp4", "url": "https://rr1/low"},
                {"itag": 22, "bitrate": 900000, "mimeType": "video/mp4", "url": "https://rr1/high"}
              ],
              "adaptiveFormats": [
                {"itag": 140, "type": "FORMAT_STREAM_TYPE_OTF", "bitrate": 128000, "mimeType": "audio/mp4", "url": "https://rr1/otf"}
              ]
            }
            """.trimIndent(),
        )

        assertEquals("https://rr1/high", YoutubeStreamResolver.selectBestStreamUrl(streamingData))
    }

    @Test
    fun selectBestStreamUrl_returnsNullWhenNoDirectUrls() {
        val streamingData = JsonParser.`object`().from(
            """
            {
              "adaptiveFormats": [
                {"itag": 140, "mimeType": "audio/mp4", "signatureCipher": "s=abc&url=https://rr1"}
              ]
            }
            """.trimIndent(),
        )

        assertNull(YoutubeStreamResolver.selectBestStreamUrl(streamingData))
    }

    @Test
    fun parseSuggestionsJson_extractsNonBlankSuggestions() {
        val raw = """["feel",[["feel nothing",0],["",0],["feel good inc",0]],{}]"""

        val result = YoutubeSuggestionsClient.parseSuggestionsJson(raw)

        assertEquals(listOf("feel nothing", "feel good inc"), result)
    }

    companion object {
        private val PLAYER_RESPONSE_JSON = """
            {
              "playabilityStatus": {"status": "OK"},
              "videoDetails": {
                "videoId": "jnXLjwBduvg",
                "title": "FEEL NOTHING",
                "author": "The Plot In You - Topic",
                "lengthSeconds": "217",
                "thumbnail": {
                  "thumbnails": [
                    {"url": "https://img/thumb-small", "width": 120, "height": 90},
                    {"url": "https://img/thumb-large", "width": 1280, "height": 720}
                  ]
                }
              },
              "streamingData": {
                "adaptiveFormats": [
                  {
                    "itag": 140,
                    "bitrate": 131346,
                    "mimeType": "audio/mp4; codecs=\"mp4a.40.2\"",
                    "url": "https://rr1.googlevideo.com/videoplayback?itag=140"
                  },
                  {
                    "itag": 251,
                    "bitrate": 160000,
                    "mimeType": "audio/webm; codecs=\"opus\"",
                    "url": "https://rr1.googlevideo.com/videoplayback?itag=251"
                  },
                  {
                    "itag": 137,
                    "bitrate": 4000000,
                    "mimeType": "video/mp4; codecs=\"avc1.640028\"",
                    "url": "https://rr1.googlevideo.com/videoplayback?itag=137"
                  }
                ]
              }
            }
        """.trimIndent()

        private val AUTO_DUBBED_RESPONSE_JSON = """
            {
              "playabilityStatus": {"status": "OK"},
              "videoDetails": {
                "videoId": "vid123",
                "title": "Track",
                "author": "Artist",
                "lengthSeconds": "100"
              },
              "streamingData": {
                "adaptiveFormats": [
                  {
                    "itag": 251,
                    "bitrate": 200000,
                    "mimeType": "audio/webm",
                    "url": "https://rr1.googlevideo.com/dubbed",
                    "audioTrack": {"audioIsDefault": false, "isAutoDubbed": true}
                  },
                  {
                    "itag": 140,
                    "bitrate": 128000,
                    "mimeType": "audio/mp4",
                    "url": "https://rr1.googlevideo.com/original",
                    "audioTrack": {"audioIsDefault": true, "isAutoDubbed": false}
                  }
                ]
              }
            }
        """.trimIndent()
    }
}
