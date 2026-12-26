package com.lechixy.lyri.data.translate

import android.content.Context
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.MlKit
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentifier
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Google Translate's models on the device: the lyrics stay here. Each language is downloaded once, over Wi-Fi.
 * ML Kit tells Google how it is used, so it starts with the first song to translate and not with the app; see the manifest. */
class MlKitTranslator(context: Context) : Translator {
    private val started by lazy { MlKit.initialize(context.applicationContext) }
    private val identifier by lazy { started.let { LanguageIdentification.getClient() } }

    override suspend fun languageOf(text: String): String? =
        // "ja-Latn" is Japanese in Latin letters, which the models do not know.
        identifier.identifyLanguage(text).result().takeIf { it != LanguageIdentifier.UNDETERMINED_LANGUAGE_TAG && !it.endsWith("-Latn") }?.substringBefore('-')

    override suspend fun translate(lines: List<String>, from: String, to: String): List<String>? {
        started
        val source = TranslateLanguage.fromLanguageTag(from) ?: return null
        val target = TranslateLanguage.fromLanguageTag(to) ?: return null
        return Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(source).setTargetLanguage(target).build()).use { client ->
            client.downloadModelIfNeeded(DownloadConditions.Builder().requireWifi().build()).result()
            lines.map { client.translate(it).result() }
        }
    }
}

private suspend fun <T> Task<T>.result(): T = suspendCancellableCoroutine { continuation ->
    addOnCompleteListener(Runnable::run) { task ->
        val error = task.exception
        when {
            error != null -> continuation.resumeWithException(error)
            task.isCanceled -> continuation.cancel()
            else -> continuation.resume(task.result)
        }
    }
}
