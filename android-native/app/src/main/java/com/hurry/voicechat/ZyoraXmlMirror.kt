package com.hurry.voicechat

import android.os.SystemClock
import android.util.Xml
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.net.HttpURLConnection
import java.net.URL
import java.io.StringReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Reads the MongoDB-backed XML mirror.
 *
 * The mirror is a relatively large aggregate snapshot. Keep a short in-memory
 * snapshot and coalesce concurrent callers so room/profile/leaderboard screens
 * do not download and parse the same full document repeatedly. Failed fetches
 * are never cached; callers may continue using their existing API fallbacks.
 */
internal object ZyoraXmlMirror {
    private const val CACHE_TTL_MS = 60_000L
    private val fetchMutex = Mutex()

    @Volatile private var cachedRoot: JSONObject? = null
    @Volatile private var cachedAtElapsedMs: Long = 0L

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
            val parser = Xml.newPullParser()
            parser.setInput(StringReader(connection.inputStream.bufferedReader().use { it.readText() }))
            while (parser.eventType != XmlPullParser.START_TAG && parser.eventType != XmlPullParser.END_DOCUMENT) parser.next()
            if (parser.eventType != XmlPullParser.START_TAG) return@runCatching null
            parseElement(parser)
        } finally { connection.disconnect() }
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
