package com.lechixy.lyri.data.translate

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.MlKit
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentifier
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Google Translate's models on the device: the lyrics stay here. Each language is downloaded once, over Wi-Fi unless the user says otherwise.
 * ML Kit tells Google how it is used, so it starts with the first song to translate and not with the app; see the manifest. */
class MlKitTranslator(private val context: Context) : Translator {
    private val started by lazy { MlKit.initialize(context.applicationContext) }
    private val identifier by lazy { started.let { LanguageIdentification.getClient() } }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    /** What is being downloaded; also the lock for it. A download goes on when the song that asked for it is over. */
    private val downloads = HashMap<String, Deferred<Unit>>()
    private val wanted = MutableStateFlow(emptySet<String>())

    /** Those of them that may come over any network. */
    private val overMobile = MutableStateFlow(emptySet<String>())

    private enum class Connection { None, Mobile, Wifi }

    @OptIn(ExperimentalCoroutinesApi::class)
    override val downloading: Flow<LanguageDownload?> = wanted.flatMapLatest { languages ->
        if (languages.isEmpty()) flowOf(null) else combine(connection(), overMobile) { connection, allowed ->
            val waiting = connection == Connection.None || connection == Connection.Mobile && !allowed.containsAll(languages)
            LanguageDownload(languages, waiting, mobile = connection == Connection.Mobile)
        }
    }.distinctUntilChanged()

    override fun downloadOverMobile() = overMobile.update { it + wanted.value }

    private val deleted = MutableStateFlow(0)

    /** Also anew when a download ends. English is a part of ML Kit and stays. */
    @OptIn(ExperimentalCoroutinesApi::class)
    override val downloaded: Flow<Set<String>> = combine(wanted, deleted, ::Pair).mapLatest {
        started
        RemoteModelManager.getInstance().getDownloadedModels(TranslateRemoteModel::class.java).result().map { it.language }.toSet() - TranslateLanguage.ENGLISH
    }

    override suspend fun delete(language: String) {
        started
        RemoteModelManager.getInstance().deleteDownloadedModel(TranslateRemoteModel.Builder(language).build()).result()
        deleted.update { it + 1 }
    }

    private fun connection(): Flow<Connection> = callbackFlow {
        val network = context.getSystemService(ConnectivityManager::class.java)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                trySend(if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) Connection.Wifi else Connection.Mobile)
            }
            override fun onLost(network: Network) {
                trySend(Connection.None)
            }
        }
        // The callback says nothing while there is no network at all.
        if (network.activeNetwork == null) trySend(Connection.None)
        network.registerDefaultNetworkCallback(callback)
        awaitClose { network.unregisterNetworkCallback(callback) }
    }.distinctUntilChanged()

    /** Downloads [model] once there is Wi-Fi, or any network that the user allows; also when that is only later. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun download(models: RemoteModelManager, model: TranslateRemoteModel, language: String) {
        var started = false
        combine(connection(), overMobile) { connection, allowed ->
            // Once begun over Wi-Fi it waits by itself for that to come back.
            if (connection != Connection.None && language in allowed) true else if (connection == Connection.Wifi) false else null
        }.filterNotNull().distinctUntilChanged().mapLatest { anyNetwork ->
            // The one that waits for Wi-Fi would stand in the way of the other.
            if (started) models.deleteDownloadedModel(model).result()
            started = true
            models.download(model, DownloadConditions.Builder().apply { if (!anyNetwork) requireWifi() }.build()).result()
        }.first()
    }

    /** Returns once [language] is on the device. */
    private suspend fun ensure(language: String) {
        val models = RemoteModelManager.getInstance()
        val model = TranslateRemoteModel.Builder(language).build()
        if (models.isModelDownloaded(model).result()) return
        synchronized(downloads) {
            downloads.getOrPut(language) {
                scope.async {
                    wanted.update { it + language }
                    try {
                        download(models, model, language)
                    } finally {
                        overMobile.update { it - language }
                        wanted.update { it - language }
                        synchronized(downloads) { downloads -= language }
                    }
                    Unit
                }
            }
        }.await()
    }

    override suspend fun languageOf(text: String): String? =
        // "ja-Latn" is Japanese in Latin letters, which the models do not know.
        identifier.identifyLanguage(text).result().takeIf { it != LanguageIdentifier.UNDETERMINED_LANGUAGE_TAG && !it.endsWith("-Latn") }?.substringBefore('-')

    override suspend fun translate(lines: List<String>, from: String, to: String): List<String>? {
        started
        val source = TranslateLanguage.fromLanguageTag(from) ?: return null
        val target = TranslateLanguage.fromLanguageTag(to) ?: return null
        coroutineScope { for (language in setOf(source, target)) launch { ensure(language) } }
        return Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(source).setTargetLanguage(target).build()).use { client ->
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

/** The languages that lyrics can be translated into, as two letters. */
val TranslationLanguages: List<String> get() = TranslateLanguage.getAllLanguages()
