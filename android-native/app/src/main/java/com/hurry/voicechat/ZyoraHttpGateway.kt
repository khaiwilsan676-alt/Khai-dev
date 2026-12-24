package com.hurry.voicechat

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/** One shared OkHttp transport; legacy callers retain HttpURLConnection semantics. */
internal object ZyoraHttpGateway {
    // Reuse the same dispatcher and connection pool across all five app sections.
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    fun openConnection(url: URL): HttpURLConnection =
        SharedOkHttpConnection(url, client)
}

private class SharedOkHttpConnection(
    url: URL,
    private val client: OkHttpClient
) : HttpURLConnection(url) {
    private val requestHeaders = linkedMapOf<String, String>()
    private val requestBytes = ByteArrayOutputStream()
    private var response: okhttp3.Response? = null
    private var requestMethodValue: String = "GET"

    override fun setRequestProperty(key: String, value: String) { requestHeaders[key] = value }
    override fun addRequestProperty(key: String, value: String) {
        val previous = requestHeaders[key]
        requestHeaders[key] = if (previous.isNullOrBlank()) value else "$previous, $value"
    }
    override fun getRequestProperty(key: String): String? = requestHeaders[key]
    override fun setRequestMethod(method: String) { requestMethodValue = method }
    override fun getRequestMethod(): String = requestMethodValue

    override fun connect() {
        if (response != null) return
        val headers = okhttp3.Headers.Builder()
        requestHeaders.forEach { (name, value) -> headers.add(name, value) }
        val contentType = requestHeaders.entries.firstOrNull { it.key.equals("Content-Type", true) }?.value
            ?: "application/json; charset=utf-8"
        val body = if (doOutput || requestMethodValue.equals("POST", true) ||
            requestMethodValue.equals("PUT", true) || requestMethodValue.equals("PATCH", true)) {
            if (requestHeaders.keys.none { it.equals("Content-Type", true) }) {
                headers.add("Content-Type", contentType)
            }
            requestBytes.toByteArray().toRequestBody(contentType.toMediaType())
        } else null
        val configuredClient = client.newBuilder()
            .connectTimeout(if (connectTimeout > 0) connectTimeout.toLong() else 10_000L, TimeUnit.MILLISECONDS)
            .readTimeout(if (readTimeout > 0) readTimeout.toLong() else 15_000L, TimeUnit.MILLISECONDS)
            .build()
        val request = Request.Builder().url(url.toString()).headers(headers.build())
            .method(requestMethodValue, body).build()
        response = configuredClient.newCall(request).execute()
        connected = true
    }

    override fun getResponseCode(): Int { connect(); return response!!.code }
    override fun getInputStream(): java.io.InputStream {
        connect()
        val current = response!!
        if (!current.isSuccessful) throw IOException("HTTP ${current.code}")
        return current.body?.byteStream() ?: ByteArrayInputStream(ByteArray(0))
    }
    override fun getErrorStream(): java.io.InputStream? {
        connect()
        val current = response!!
        return if (current.isSuccessful) null
        else current.body?.byteStream() ?: ByteArrayInputStream(ByteArray(0))
    }
    override fun getOutputStream(): java.io.OutputStream = requestBytes
    override fun getHeaderField(name: String?): String? {
        connect()
        return if (name == null) null else response!!.header(name)
    }
    override fun disconnect() { response?.close(); response = null; connected = false }
    override fun usingProxy(): Boolean = false
}
