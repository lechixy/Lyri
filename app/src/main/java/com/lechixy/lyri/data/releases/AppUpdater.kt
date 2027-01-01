package com.lechixy.lyri.data.releases

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.lechixy.lyri.BuildConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

sealed interface UpdateState {
    data object Idle : UpdateState
    /** Android first wants the user to allow installs from this app. */
    data object NeedsPermission : UpdateState
    data class Downloading(val percent: Int) : UpdateState
    /** Handed to Android, which closes the app when it is done. */
    data object Installing : UpdateState
    /** Android asks the user itself; [prompt] is its question. */
    data class Confirm(val prompt: Intent) : UpdateState
    data class Failed(val reason: UpdateFailure) : UpdateState

    val busy get() = this is Downloading || this is Installing || this is Confirm
}

/** [Incompatible]: signed with another key or for another app, so it can never replace this one. */
enum class UpdateFailure { Download, Space, Incompatible, Install }

private class UpdateException(val reason: UpdateFailure) : Exception(reason.name)

/** Downloads a release's APK from GitHub and has Android install it over this app. */
@Singleton
class AppUpdater @Inject constructor(@param:ApplicationContext private val context: Context, client: OkHttpClient) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val http = client.newBuilder().followSslRedirects(false).build()
    private val installer get() = context.packageManager.packageInstaller
    private val folder = File(context.cacheDir, "update")
    private val updateState = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state = updateState.asStateFlow()
    private var job: Job? = null
    private var sessionId: Int? = null

    private val results = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = onResult(intent)
    }

    init {
        ContextCompat.registerReceiver(context, results, IntentFilter(ACTION_RESULT), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    /** The APK [start] would install; without one the release can only be opened on GitHub. A debug build is another app. */
    fun asset(release: GitHubRelease): GitHubAsset? =
        if (BuildConfig.DEBUG) null else updateAsset(release, Build.SUPPORTED_ABIS.toList())

    fun start(asset: GitHubAsset) {
        if (updateState.value.busy) return
        if (!context.packageManager.canRequestPackageInstalls()) {
            updateState.value = UpdateState.NeedsPermission
            return
        }
        updateState.value = UpdateState.Downloading(0)
        job = scope.launch {
            try {
                val apk = File(folder, asset.name)
                // The file, and Android's own copy of it.
                if (context.cacheDir.usableSpace < asset.size * 2) throw UpdateException(UpdateFailure.Space)
                downloadUpdate(http, asset, apk) { updateState.value = UpdateState.Downloading(it) }
                updateState.value = UpdateState.Installing
                withContext(Dispatchers.IO) {
                    check(apk)
                    install(apk)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: UpdateException) {
                fail(failure.reason)
            } catch (_: IOException) {
                ensureActive()
                fail(if (updateState.value is UpdateState.Downloading) UpdateFailure.Download else UpdateFailure.Install)
            } catch (_: SecurityException) {
                fail(UpdateFailure.Install)
            }
        }
    }

    /** Android's question is on the screen. */
    fun confirming() { if (updateState.value is UpdateState.Confirm) updateState.value = UpdateState.Installing }

    fun cancel() {
        job?.cancel()
        abandon()
        updateState.value = UpdateState.Idle
    }

    /** An update that has been installed leaves its download behind. */
    suspend fun discardDownloads() = withContext(Dispatchers.IO) { folder.deleteRecursively() }

    private fun fail(reason: UpdateFailure) {
        abandon()
        updateState.value = UpdateState.Failed(reason)
    }

    private fun abandon() {
        // Android has already closed a session that failed.
        sessionId?.let { id -> runCatching { installer.abandonSession(id) } }
        sessionId = null
    }

    /** Android refuses these too, but does not say as clearly why. */
    private fun check(apk: File) {
        val packages = context.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val update = packages.getPackageArchiveInfo(apk.path, flags) ?: throw UpdateException(UpdateFailure.Install)
        val signers = update.signers()
        if (update.packageName != context.packageName ||
            (signers.isNotEmpty() && packages.getPackageInfo(context.packageName, flags).signers().none { it in signers })
        ) throw UpdateException(UpdateFailure.Incompatible)
    }

    private fun PackageInfo.signers() = signingInfo?.let { info ->
        if (info.hasMultipleSigners()) info.apkContentsSigners else info.signingCertificateHistory
    }?.toSet().orEmpty()

    private fun install(apk: File) {
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(apk.length())
            setInstallReason(PackageManager.INSTALL_REASON_USER)
            // Android still asks where it has to, for example before version 12.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        sessionId = id
        installer.openSession(id).use { session ->
            session.openWrite("update", 0, apk.length()).use { output ->
                apk.inputStream().use { it.copyTo(output) }
                session.fsync(output)
            }
            val result = Intent(ACTION_RESULT).setPackage(context.packageName)
            // Android adds the outcome to the intent, so it has to be mutable.
            val pending = PendingIntent.getBroadcast(context, id, result, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
            session.commit(pending.intentSender)
        }
    }

    private fun onResult(intent: Intent) {
        if (intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1) != sessionId) return
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val prompt = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                if (prompt == null) fail(UpdateFailure.Install) else updateState.value = UpdateState.Confirm(prompt)
            }
            PackageInstaller.STATUS_SUCCESS -> updateState.value = UpdateState.Idle
            // The user said no to Android's question.
            PackageInstaller.STATUS_FAILURE_ABORTED -> { sessionId = null; updateState.value = UpdateState.Idle }
            PackageInstaller.STATUS_FAILURE_STORAGE -> fail(UpdateFailure.Space)
            PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> fail(UpdateFailure.Incompatible)
            else -> fail(UpdateFailure.Install)
        }
    }

    private companion object {
        const val ACTION_RESULT = "${BuildConfig.APPLICATION_ID}.UPDATE_RESULT"
    }
}
