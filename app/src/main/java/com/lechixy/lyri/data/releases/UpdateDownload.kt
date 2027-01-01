package com.lechixy.lyri.data.releases

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest

private const val DIGEST_PREFIX = "sha256:"
private const val DOWNLOADS_URL = "${ReleaseConfig.RELEASES_URL}/download/"

/** The release's APK for the first of [abis] it has one for, else the universal one; only with a digest to check it by. */
fun updateAsset(release: GitHubRelease, abis: List<String>): GitHubAsset? = (abis + "universal")
    .firstNotNullOfOrNull { abi -> release.assets.firstOrNull { it.name.endsWith("_${abi}_release.apk") } }
    ?.takeIf { it.sha256 != null && it.size > 0 && it.downloadUrl.startsWith(DOWNLOADS_URL) }

/** The asset's SHA-256 in lower case hex, as GitHub computed it on upload. */
internal val GitHubAsset.sha256: String?
    get() = digest?.takeIf { it.startsWith(DIGEST_PREFIX) }?.removePrefix(DIGEST_PREFIX)?.lowercase()
        ?.takeIf { it.matches(Regex("[0-9a-f]{64}")) }

/**
 * Downloads [asset] to [target], which only ever exists complete and with the right digest. One that is already there
 * is used again. [onProgress] gets whole percents.
 */
internal suspend fun downloadUpdate(http: OkHttpClient, asset: GitHubAsset, target: File, onProgress: (Int) -> Unit) = withContext(Dispatchers.IO) {
    val expected = asset.sha256 ?: throw IOException("No digest for ${asset.name}")
    if (target.length() == asset.size && target.sha256() == expected) return@withContext
    target.parentFile?.apply { deleteRecursively(); mkdirs() }
    val part = File(target.path + ".part")
    val digest = MessageDigest.getInstance("SHA-256")
    val call = http.newCall(Request.Builder().url(asset.downloadUrl).build())
    // Reading blocks, so a cancelled download has to end the call itself.
    val cancelling = launch(start = CoroutineStart.UNDISPATCHED) {
        try { awaitCancellation() } finally { call.cancel() }
    }
    try {
        call.execute().use { response ->
            if (!response.isSuccessful) throw IOException("GitHub answered ${response.code}")
            var written = 0L
            var shown = -1
            part.outputStream().use { output ->
                response.body.byteStream().use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        ensureActive()
                        written += count
                        if (written > asset.size) throw IOException("${asset.name} is larger than announced")
                        digest.update(buffer, 0, count)
                        output.write(buffer, 0, count)
                        val percent = (written * 100 / asset.size).toInt()
                        if (percent != shown) { shown = percent; onProgress(percent) }
                    }
                }
            }
        }
        if (digest.hex() != expected) throw IOException("${asset.name} does not match its digest")
        if (!part.renameTo(target)) throw IOException("Could not save ${asset.name}")
    } catch (failure: IOException) {
        // What ending the call looks like from here.
        ensureActive()
        throw failure
    } finally {
        cancelling.cancel()
        part.delete()
    }
}

private fun File.sha256(): String {
    val digest = MessageDigest.getInstance("SHA-256")
    inputStream().use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
    }
    return digest.hex()
}

private fun MessageDigest.hex() = digest().joinToString("") { "%02x".format(it) }
