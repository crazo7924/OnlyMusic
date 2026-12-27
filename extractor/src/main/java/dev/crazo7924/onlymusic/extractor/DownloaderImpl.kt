/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2026 Bharat Dev Burman
 */

package dev.crazo7924.onlymusic.extractor

import okhttp3.OkHttpClient
import okhttp3.Request.Builder
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.io.IOException
import java.util.concurrent.TimeUnit

private const val CONNECT_TIMEOUT_SECONDS = 15L
private const val READ_TIMEOUT_SECONDS = 30L
private const val WRITE_TIMEOUT_SECONDS = 15L

// source: https://github.com/TeamNewPipe/NewPipe/blob/7cecda5713c3a9c493f7fbc0bc74f61483954a95/app/src/main/java/org/schabi/newpipe/DownloaderImpl.java
object DownloaderImpl : Downloader() {

    private val precomputedCookies = buildString {
        append(RECAPTCHA_COOKIES_KEY).append("=")
        append("; ")
        append(YOUTUBE_RESTRICTED_MODE_COOKIE_KEY).append("=").append(YOUTUBE_RESTRICTED_MODE_COOKIE)
    }

    internal val sharedHttpClient: OkHttpClient = OkHttpClient.Builder()
        .retryOnConnectionFailure(true)
        .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    @Throws(IOException::class, ReCaptchaException::class)
    override fun execute(request: Request): Response {
        val httpMethod: String = request.httpMethod()
        val url: String = request.url()
        val headers: MutableMap<String, MutableList<String>> = request.headers()
        val dataToSend: ByteArray? = request.dataToSend()

        val requestBody: RequestBody? = dataToSend?.toRequestBody()

        val requestBuilder: Builder = Builder()
            .method(httpMethod, requestBody)
            .url(url)
            .addHeader("User-Agent", USER_AGENT)

        if (precomputedCookies.isNotEmpty()) {
            requestBuilder.addHeader("Cookie", precomputedCookies)
        }

        for ((headerName, headerValueList) in headers) {
            requestBuilder.removeHeader(headerName)
            for (i in headerValueList.indices) {
                requestBuilder.addHeader(headerName, headerValueList[i])
            }
        }

        sharedHttpClient.newCall(requestBuilder.build()).execute().use { response ->
            if (response.code == TOO_MANY_REQUESTS) {
                throw ReCaptchaException("reCaptcha Challenge requested", url)
            }
            val responseBodyToReturn = response.body.string()
            val latestUrl: String = response.request.url.toString()
            return Response(
                response.code,
                response.message,
                response.headers.toMultimap(),
                responseBodyToReturn,
                latestUrl
            )
        }
    }

    const val TOO_MANY_REQUESTS = 429
}

private const val RECAPTCHA_COOKIES_KEY = "recaptcha_cookies"
private const val YOUTUBE_RESTRICTED_MODE_COOKIE: String = "PREF=f2=8000000"
private const val YOUTUBE_RESTRICTED_MODE_COOKIE_KEY: String = "youtube_restricted_mode_key"
private const val USER_AGENT: String =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:162.0) Gecko/20100101 Firefox/162.0"
