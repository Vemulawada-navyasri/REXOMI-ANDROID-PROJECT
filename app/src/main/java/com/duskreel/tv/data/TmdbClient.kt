package com.duskreel.tv.data

import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class TmdbException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Blocking TMDB client. Call from a background thread. */
class TmdbClient(private val apiKey: String) {

    private class Entry(val body: String, val at: Long)

    private val cache = object : LinkedHashMap<String, Entry>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?) = size > 60
    }

    fun get(path: String, params: Map<String, String> = emptyMap()): JSONObject {
        if (apiKey.isEmpty()) {
            throw TmdbException("No TMDB API key was configured when this app was built. See README.md.")
        }
        val bearer = apiKey.startsWith("eyJ") // v4 read access token, otherwise a v3 key
        val query = LinkedHashMap(params).apply { put("language", "en-US") }
        if (!bearer) query["api_key"] = apiKey
        val url = "$BASE$path?" + query.entries.joinToString("&") {
            "${it.key}=${URLEncoder.encode(it.value, "UTF-8")}"
        }

        synchronized(cache) {
            cache[url]?.takeIf { System.currentTimeMillis() - it.at < TTL_MS }?.let { return JSONObject(it.body) }
        }

        var connection: HttpURLConnection? = null
        try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/json")
                if (bearer) setRequestProperty("Authorization", "Bearer $apiKey")
            }
            val code = connection.responseCode
            if (code !in 200..299) throw TmdbException(describe(code))
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            synchronized(cache) { cache[url] = Entry(body, System.currentTimeMillis()) }
            return json
        } catch (e: IOException) {
            val detail = "${e.javaClass.simpleName}: ${e.message.orEmpty().take(90)}"
            throw TmdbException("Could not reach TMDB. Check the network connection and try again. ($detail)", e)
        } catch (e: JSONException) {
            throw TmdbException("TMDB sent a response that could not be read.", e)
        } finally {
            connection?.disconnect()
        }
    }

    companion object {
        private const val BASE = "https://api.themoviedb.org/3/"
        private const val TTL_MS = 10 * 60 * 1000L

        fun describe(code: Int): String = when (code) {
            401 -> "TMDB rejected the API key built into this app."
            404 -> "This title was not found on TMDB."
            429 -> "TMDB is receiving too many requests. Wait a moment and try again."
            in 500..599 -> "TMDB is having problems right now. Try again later."
            else -> "TMDB request failed (HTTP $code)."
        }
    }
}
