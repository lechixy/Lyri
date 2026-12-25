package com.lechixy.lyri.data.lyrics

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

sealed interface LrclibResponse<out T> {
    data class Found<T>(val payload: T) : LrclibResponse<T>
    data object NotFound : LrclibResponse<Nothing>
    data class RateLimited(val retryAfterHeader: String?) : LrclibResponse<Nothing>
    data class Failed(val code: Int) : LrclibResponse<Nothing>
}

class LrclibClient(
    private val http: OkHttpClient,
    private val baseUrl: HttpUrl = "https://lrclib.net/".toHttpUrl(),
) {
    /** Calls `/api/get`; network failures surface as [java.io.IOException]. */
    suspend fun get(query: Map<String, String>): LrclibResponse<JsonObject> = call("api/get", query) { it.jsonObject }

    /** Calls `/api/search` with free [text]: at most 20 songs, each like an answer of [get]. */
    suspend fun search(text: String): LrclibResponse<List<JsonObject>> =
        call("api/search", mapOf("q" to text)) { it.jsonArray.map(JsonElement::jsonObject) }

    private suspend fun <T> call(path: String, query: Map<String, String>, read: (JsonElement) -> T): LrclibResponse<T> {
        val url = baseUrl.newBuilder().addPathSegments(path).apply {
            query.forEach { (name, value) -> addQueryParameter(name, value) }
        }.build()
        val reply = http.read(Request.Builder().url(url).header("Lrclib-Client", CLIENT_NAME).build())
        return when (reply.code) {
            // A proxy page or a body of another shape sent with 200 is a failed request, not lyrics.
            200 -> withContext(Dispatchers.Default) { runCatching { read(Json.parseToJsonElement(reply.body)) } }
                .fold({ LrclibResponse.Found(it) }, { LrclibResponse.Failed(reply.code) })
            404 -> LrclibResponse.NotFound
            429 -> LrclibResponse.RateLimited(reply.retryAfter)
            else -> LrclibResponse.Failed(reply.code)
        }
    }

    companion object {
        const val CLIENT_NAME = "Lyri (https://github.com/lechixy/Lyri)"
    }
}
