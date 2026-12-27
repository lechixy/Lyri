package com.lechixy.lyri.data.translate

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateRemoteModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import org.junit.Assume.assumeTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The first run downloads the languages, so it needs Wi-Fi. */
@RunWith(AndroidJUnit4::class)
class MlKitTranslatorTest {
    private companion object {
        /** One for all, as in the app: ML Kit starts only once. */
        val translator by lazy { MlKitTranslator(InstrumentationRegistry.getInstrumentation().targetContext) }
    }

    @Test fun tellsLanguagesAndTranslates() = runBlocking {
        assertEquals("en", translator.languageOf("The night is long and the road is dark"))
        assertEquals("tr", translator.languageOf("Geceler uzun, yollar karanlık"))
        val lines = withTimeout(90_000) { translator.translate(listOf("The night is long", "I love you"), "en", "tr") }.orEmpty()
        assertEquals(2, lines.size)
        assertTrue(lines.toString(), "gece" in lines[0].lowercase() && "sev" in lines[1].lowercase())
        assertEquals(null, translator.translate(listOf("x"), "xx", "tr"))
    }

    /** A song in Japanese and English. A language that is not here yet is said to be downloaded. */
    @Test fun aSongInTwoLanguages() = runBlocking {
        val seen = java.util.concurrent.CopyOnWriteArrayList<LanguageDownload?>()
        val watching = launch(Dispatchers.Default) { translator.downloading.collect { seen += it } }
        val lines = listOf("君のそばにいるよ", "I will stay with you tonight", "世界中の誰よりも", "Never let me go", "夜に咲いた花 in the dark")
        val found = withTimeout(90_000) { LyricsTranslator(flowOf("tr"), translator).of(lines).first { it.size == lines.size } }
        android.util.Log.i("MlKitTranslator", "$found $seen")
        assertEquals(lines.toSet(), found.keys)
        watching.cancel()
    }

    /** The list of languages follows what is downloaded and deleted. */
    @Test fun aDownloadedLanguageIsListedUntilItIsDeleted() = runBlocking {
        withTimeout(80_000) {
            assertEquals(1, translator.translate(listOf("Quérote moito"), "gl", "en")?.size)
            assertEquals(true, "gl" in translator.downloaded.first())
            assertEquals(false, "en" in translator.downloaded.first())
            val gone = async(Dispatchers.Default) { translator.downloaded.first { "gl" !in it } }
            translator.delete("gl")
            gone.await()
        }
        Unit
    }

    /** Without Wi-Fi a language waits until the user lets it come over mobile data. Only runs on a device without Wi-Fi. */
    @Test fun mobileDataIsUsedOnlyWhenAllowed() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val network = context.getSystemService(ConnectivityManager::class.java)
        assumeTrue(network.getNetworkCapabilities(network.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true)
        translator.languageOf("Quérote moito")
        val model = TranslateRemoteModel.Builder("gl").build()
        Tasks.await(RemoteModelManager.getInstance().deleteDownloadedModel(model))
        val asked = async(Dispatchers.Default) { translator.translate(listOf("Quérote moito"), "gl", "en") }
        val waiting = withTimeout(10_000) { translator.downloading.first { it != null } }
        assertEquals(LanguageDownload(setOf("gl"), waiting = true, mobile = true), waiting)
        delay(4_000)
        assertTrue(asked.isActive)
        translator.downloadOverMobile()
        assertEquals(false, withTimeout(10_000) { translator.downloading.first { it?.waiting != true } }?.waiting ?: false)
        assertEquals(1, withTimeout(70_000) { asked.await() }?.size)
        Tasks.await(RemoteModelManager.getInstance().deleteDownloadedModel(model))
        Unit
    }
}
