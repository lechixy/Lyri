package com.lechixy.lyri.data.releases

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.buffer
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.security.MessageDigest

class UpdateDownloadTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    private val bytes = ByteArray(300_000) { it.toByte() }
    private val digest = "sha256:" + MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    private var requests = 0

    private fun asset(abi: String, size: Long = bytes.size.toLong(), digest: String? = this.digest, host: String = "https://github.com") =
        "lyri_2.0.0_${abi}_release.apk".let { GitHubAsset(it, size, "$host/lechixy/Lyri/releases/download/v2.0.0/$it", digest) }

    private fun http(code: Int = 200, body: ByteArray = bytes) = OkHttpClient.Builder().addInterceptor { chain ->
        requests++
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("").body(body.toResponseBody()).build()
    }.build()

    private fun target() = File(temporaryFolder.root, "update/lyri.apk")

    private fun assertFails(http: OkHttpClient, asset: GitHubAsset) {
        assertThrows(IOException::class.java) { runBlocking { downloadUpdate(http, asset, target()) {} } }
        assertEquals("Nothing unverified is left behind", emptyList<String>(), target().parentFile?.list()?.toList().orEmpty())
    }

    @Test fun picksTheApkForTheDevice() {
        val release = GitHubRelease("v2.0.0", assets = listOf("x86_64", "universal", "x86", "armeabi-v7a", "arm64-v8a").map { asset(it) } + GitHubAsset("sha256sums.txt"))
        fun picked(vararg abis: String) = updateAsset(release, abis.toList())?.name
        assertEquals("lyri_2.0.0_arm64-v8a_release.apk", picked("arm64-v8a", "armeabi-v7a"))
        assertEquals("lyri_2.0.0_x86_release.apk", picked("x86"))
        assertEquals("lyri_2.0.0_x86_64_release.apk", picked("x86_64", "x86"))
        assertEquals("lyri_2.0.0_universal_release.apk", picked("riscv64"))
    }

    @Test fun offersNothingItCouldNotVerify() {
        fun offered(asset: GitHubAsset) = updateAsset(GitHubRelease("v2.0.0", assets = listOf(asset)), listOf("x86"))
        assertNotNull(offered(asset("x86")))
        assertNull(offered(asset("x86", digest = null)))
        assertNull(offered(asset("x86", digest = "sha256:abc")))
        assertNull(offered(asset("x86", host = "https://example.com")))
        assertNull(updateAsset(GitHubRelease("v2.0.0"), listOf("x86")))
    }

    @Test fun readsAssetsAndHistoryCachedBeforeThereWereAny() {
        val json = Json { ignoreUnknownKeys = true }
        val release = json.decodeFromString<GitHubRelease>("""{"tag_name":"v2","assets":[{"id":1,"name":"a.apk","size":5,"browser_download_url":"https://x","digest":"$digest"}]}""")
        assertEquals(GitHubAsset("a.apk", 5, "https://x", digest), release.assets.single())
        assertEquals(emptyList<GitHubAsset>(), json.decodeFromString<GitHubRelease>("""{"tag_name":"v2"}""").assets)
    }

    @Test fun downloadsOnceAndReportsProgress() = runBlocking {
        val progress = mutableListOf<Int>()
        downloadUpdate(http(), asset("x86"), target()) { progress += it }
        assertArrayEquals(bytes, target().readBytes())
        assertEquals(100, progress.last())
        assertEquals(progress.distinct().sorted(), progress)
        downloadUpdate(http(), asset("x86"), target()) {}
        assertEquals(1, requests)
    }

    @Test fun cancellingEndsTheDownload() = runBlocking {
        val job = launch(Dispatchers.Default, start = CoroutineStart.LAZY) { downloadUpdate(http(), asset("x86"), target()) { throw CancellationException() } }
        job.join()
        assertTrue(job.isCancelled)
        assertFalse(target().exists())
        // One that hangs in the middle of a read.
        val reading = CompletableDeferred<Unit>()
        val stuck = object : okio.ForwardingSource(okio.Buffer().write(bytes)) {
            @Volatile var ended = false
            override fun read(sink: okio.Buffer, byteCount: Long): Long {
                reading.complete(Unit)
                while (!ended) Thread.sleep(5)
                throw IOException("Canceled")
            }
        }
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("")
                .body(stuck.buffer().asResponseBody(null, bytes.size.toLong())).build()
        }.eventListener(object : EventListener() { override fun canceled(call: Call) { stuck.ended = true } }).build()
        var failure: Throwable? = null
        val hanging = launch(Dispatchers.Default) { try { downloadUpdate(client, asset("x86"), target()) {} } catch (e: Throwable) { failure = e; throw e } }
        reading.await()
        withTimeout(5_000) { hanging.cancelAndJoin() }
        assertTrue("$failure", failure is CancellationException)
    }

    @Test fun rejectsWhatIsNotTheAnnouncedFile() {
        assertFails(http(code = 404), asset("x86"))
        assertFails(http(body = bytes.copyOf().also { it[7] = 9 }), asset("x86"))
        assertFails(http(body = bytes.copyOf(1000)), asset("x86"))
        assertFails(http(), asset("x86", size = 1000))
    }
}
