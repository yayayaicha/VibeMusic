package com.violetmusic.app.data

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.io.IOException
import java.util.concurrent.TimeUnit

class OkHttpDownloader : Downloader() {
    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    @Throws(IOException::class, ReCaptchaException::class)
    override fun execute(request: Request): Response {
        val method = request.httpMethod()
        val url = request.url()
        val headers = request.headers()
        val data = request.dataToSend()

        val body = data?.let {
            val contentType = headers["Content-Type"]?.firstOrNull() ?: "application/json; charset=utf-8"
            it.toRequestBody(contentType.toMediaType())
        }

        val builder = okhttp3.Request.Builder()
            .url(url)
            .method(method, body)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
            )

        for ((k, values) in headers) {
            for (v in values) {
                builder.addHeader(k, v)
            }
        }

        client.newCall(builder.build()).execute().use { resp ->
            if (resp.code == 429) {
                throw ReCaptchaException("reCaptcha Challenge requested", url)
            }
            val bodyStr = resp.body?.string()
            val respHeaders = mutableMapOf<String, List<String>>()
            for (name in resp.headers.names()) {
                respHeaders[name] = resp.headers.values(name)
            }
            return Response(resp.code, resp.message, respHeaders, bodyStr, resp.request.url.toString())
        }
    }
}
