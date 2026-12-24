package com.hurry.voicechat

import android.os.SystemClock
import android.util.Xml
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Receives the MongoDB-backed XML mirror through a raw WebSocket stream.
 * Redis Pub/Sub invalidations cause the server to send a fresh XML snapshot.
 */
internal object ZyoraXmlMirror {
    private val client = OkHttpClient.Builder()
        .pingInterval(25, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()
    private val reconnectExecutor = Executors.newSingleThreadScheduledExecutor()
    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    private val fetchMutex = Mutex()
    private const val CACHE_TTL_MS = 60_000L

    @Volatile private var cachedRoot: JSONObject? = null
    @Volatile private var cachedAtElapsedMs: Long = 0L
    @Volatile private var socket: WebSocket? = null
    @Volatile private var shouldConnect = false
    @Volatile private var reconnectPending = false

    fun connect(onUpdate: () -> Unit): () -> Unit {
        listeners.add(onUpdate)
        shouldConnect = true
        connectSocket()
        return { listeners.remove(onUpdate) }
    }

    private fun connectSocket() {
        if (!shouldConnect || socket != null) return
        val base = SocketIOConfig.BASE_URL.trimEnd('/')
        val wsBase = when {
            base.startsWith("https://", true) -> "wss://" + base.substring(8)
            base.startsWith("http://", true) -> "ws://" + base.substring(7)
            else -> base
        }
        val request = Request.Builder().url("$wsBase/api/leaderboard/live.xml").build()
        socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                reconnectPending = false
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val parsed = parseXml(text) ?: return
                cachedRoot = parsed
                cachedAtElapsedMs = SystemClock.elapsedRealtime()
                listeners.forEach { listener -> runCatching { listener() } }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (socket === webSocket) socket = null
                scheduleReconnect()
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (socket === webSocket) socket = null
                scheduleReconnect()
            }
        })
    }

    private fun scheduleReconnect() {
        if (!shouldConnect || reconnectPending) return
        reconnectPending = true
        reconnectExecutor.schedule({
            reconnectPending = false
            connectSocket()
        }, 3, TimeUnit.SECONDS)
    }

    // Legacy callers retain the XML HTTP cache fallback. Leaderboard uses
    // fetchLive() exclusively so its data path never performs HTTP requests.
    suspend fun fetch(): JSONObject? = withContext(Dispatchers.IO) {
        val now = SystemClock.elapsedRealtime()
        cachedRoot?.let { cached ->
            if (now - cachedAtElapsedMs in 0 until CACHE_TTL_MS) {
                return@withContext runCatching { JSONObject(cached.toString()) }.getOrNull()
            }
        }
        fetchMutex.withLock {
            val afterLock = SystemClock.elapsedRealtime()
            cachedRoot?.let { cached ->
                if (afterLock - cachedAtElapsedMs in 0 until CACHE_TTL_MS) {
                    return@withLock runCatching { JSONObject(cached.toString()) }.getOrNull()
                }
            }
            val fresh = downloadAndParse()
            if (fresh != null) {
                cachedRoot = fresh
                cachedAtElapsedMs = SystemClock.elapsedRealtime()
            }
            fresh?.let { runCatching { JSONObject(it.toString()) }.getOrNull() }
        }
    }

    suspend fun fetchLive(): JSONObject? = withContext(Dispatchers.IO) {
        cachedRoot?.let { runCatching { JSONObject(it.toString()) }.getOrNull() }
    }

    private fun downloadAndParse(): JSONObject? = runCatching {
        val connection = (URL("${SocketIOConfig.BASE_URL}/api/mobile/data.xml").openConnection() as HttpURLConnection).apply {
            connectTimeout = 10000
            readTimeout = 15000
            useCaches = false
            setRequestProperty("Cache-Control", "no-cache")
            setRequestProperty("Accept", "application/xml")
        }
        try {
            if (connection.responseCode !in 200..299) return@runCatching null
            parseXml(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }.getOrNull()

    private fun parseXml(xml: String): JSONObject? = runCatching {
        val parser = Xml.newPullParser()
        parser.setInput(StringReader(xml))
        while (parser.eventType != XmlPullParser.START_TAG && parser.eventType != XmlPullParser.END_DOCUMENT) parser.next()
        if (parser.eventType != XmlPullParser.START_TAG) null else parseElement(parser)
    }.getOrNull()

    private fun parseElement(parser: XmlPullParser): JSONObject {
        val result = JSONObject()
        val tag = parser.name
        // Preserve XML attributes: public gift rows store image/name/count
        // on <gift .../> elements, while records also carry metadata attributes.
        if (tag != "field") {
            for (index in 0 until parser.attributeCount) {
                val attributeName = parser.getAttributeName(index)
                val attributeValue = parser.getAttributeValue(index)
                if (!attributeName.isNullOrBlank()) result.put(attributeName, attributeValue)
            }
        }
        if (tag == "profile" || tag == "room") {
            val id = parser.getAttributeValue(null, "id")
            if (!id.isNullOrBlank()) result.put("_xmlId", id)
        }
        val end = tag
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            when (parser.eventType) {
                XmlPullParser.START_TAG -> {
                    val childTag = parser.name
                    if (childTag == "field") {
                        val name = parser.getAttributeValue(null, "name") ?: "field"
                        val type = parser.getAttributeValue(null, "type") ?: "string"
                        val value = when (type) {
                            "object" -> parseElement(parser)
                            "array" -> parseArray(parser)
                            "null" -> { skipElement(parser); JSONObject.NULL }
                            "boolean" -> readText(parser).toBooleanStrictOrNull() ?: false
                            "number" -> readText(parser).toDoubleOrNull()?.let { if (it % 1.0 == 0.0) it.toLong() else it } ?: 0
                            else -> readText(parser)
                        }
                        result.put(name, value)
                    } else if (childTag == "receivedGifts") {
                        result.put("receivedGifts", parseGiftArray(parser))
                    } else if (childTag == "profile" || childTag == "room" || childTag == "record") {
                        val value = parseElement(parser)
                        val key = when (childTag) {
                            "profile" -> "profiles"
                            "room" -> "rooms"
                            else -> "records"
                        }
                        val array = result.optJSONArray(key) ?: JSONArray().also { result.put(key, it) }
                        array.put(value)
                    } else {
                        val child = parseElement(parser)
                        result.put(childTag, child)
                    }
                }
                XmlPullParser.END_TAG -> if (parser.name == end) return result
            }
        }
        return result
    }

    private fun parseGiftArray(parser: XmlPullParser): JSONArray {
        val array = JSONArray()
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            when (parser.eventType) {
                XmlPullParser.START_TAG -> {
                    if (parser.name == "gift") array.put(parseElement(parser))
                    else skipElement(parser)
                }
                XmlPullParser.END_TAG -> if (parser.name == "receivedGifts") return array
            }
        }
        return array
    }

    private fun parseArray(parser: XmlPullParser): JSONArray {
        val array = JSONArray()
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            when (parser.eventType) {
                XmlPullParser.START_TAG -> {
                    if (parser.name == "field") {
                        val type = parser.getAttributeValue(null, "type") ?: "string"
                        array.put(when (type) {
                            "object" -> parseElement(parser)
                            "array" -> parseArray(parser)
                            "null" -> { skipElement(parser); JSONObject.NULL }
                            "boolean" -> readText(parser).toBooleanStrictOrNull() ?: false
                            "number" -> readText(parser).toDoubleOrNull() ?: 0
                            else -> readText(parser)
                        })
                    } else skipElement(parser)
                }
                XmlPullParser.END_TAG -> if (parser.name == "field") return array
            }
        }
        return array
    }

    private fun readText(parser: XmlPullParser): String = parser.nextText()

    private fun skipElement(parser: XmlPullParser) {
        if (parser.eventType != XmlPullParser.START_TAG) return
        var depth = 1
        while (depth > 0) {
            when (parser.next()) {
                XmlPullParser.START_TAG -> depth++
                XmlPullParser.END_TAG -> depth--
                XmlPullParser.END_DOCUMENT -> return
            }
        }
    }
}
