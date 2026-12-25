package com.lechixy.lyri.data.effects

import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/** Fetches the site's lyric themes and motions into [file], for the app to use from its next start. */
class EffectsUpdater(private val http: OkHttpClient, private val file: File, private val url: HttpUrl = EFFECTS_URL.toHttpUrl()) {
    private val tag = File(file.path + ".etag")

    /** Whether a new file was saved. Offline, on an error or with a file the app cannot use, the last good one stays. */
    suspend fun refresh(): Boolean = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().url(url)
            if (file.exists() && tag.exists()) request.header("If-None-Match", tag.readText())
            http.newCall(request.build()).execute().use { response ->
                if (response.code != 200) return@use false
                val source = response.body.source()
                if (source.request(MAX_BYTES + 1)) return@use false
                val text = source.readUtf8()
                if (runCatching { LyricEffects.check(text) }.isFailure) return@use false
                tag.delete()
                save(text)
                response.header("ETag")?.let(tag::writeText)
                true
            }
        } catch (_: IOException) {
            false
        }
    }

    /** Replaces the file in one step, so a start in the middle of it never reads half of it. */
    private fun save(text: String) {
        val part = File(file.path + ".part")
        part.writeText(text)
        if (!part.renameTo(file)) {
            // Windows, where the unit tests run, does not rename onto a file that exists.
            file.delete()
            if (!part.renameTo(file)) throw IOException("Could not save ${file.name}")
        }
    }

    companion object {
        const val EFFECTS_URL = "https://lechixy.netlify.app/lyrics/effects.json"
        const val MAX_BYTES = 4L * 1024 * 1024
    }
}
