package com.lechixy.lyri.screens.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lechixy.lyri.components.ReleaseDialog
import com.lechixy.lyri.data.releases.AppUpdater
import com.lechixy.lyri.data.releases.ReleaseDialogMode
import com.lechixy.lyri.data.releases.ReleaseDialogRequest
import com.lechixy.lyri.data.releases.UpdateState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class UpdateViewModel @Inject constructor(val updater: AppUpdater) : ViewModel()

/** Shows [request], and installs the update it offers where that is possible. */
@Composable
internal fun ReleaseDialogHost(request: ReleaseDialogRequest, onDismiss: () -> Unit) {
    if (request.mode == ReleaseDialogMode.UpdateAvailable) UpdateDialogHost(request, onDismiss)
    else ReleaseDialog(request, onDismiss)
}

@Composable
private fun UpdateDialogHost(request: ReleaseDialogRequest, onDismiss: () -> Unit, viewModel: UpdateViewModel = hiltViewModel()) {
    val updater = viewModel.updater
    val context = LocalContext.current
    val asset = remember(request.release) { updater.asset(request.release) }
    val state by updater.state.collectAsStateWithLifecycle()
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        // Back from Android's settings: go on if it is allowed now, else wait for the next tap.
        if (asset != null && context.packageManager.canRequestPackageInstalls()) updater.start(asset)
    }
    val prompt = (state as? UpdateState.Confirm)?.prompt
    LifecycleResumeEffect(prompt) {
        if (prompt != null) {
            updater.confirming()
            context.startActivity(prompt)
        }
        onPauseOrDispose { }
    }
    // A dark screen would soon cut the download off.
    val view = LocalView.current
    if (state.busy) DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    ReleaseDialog(
        request,
        onDismiss = { updater.cancel(); onDismiss() },
        updateState = state,
        updateSize = asset?.size,
        onUpdate = asset?.let {
            {
                if (state == UpdateState.NeedsPermission) try {
                    permission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri()))
                } catch (_: ActivityNotFoundException) {
                    permission.launch(Intent(Settings.ACTION_SECURITY_SETTINGS))
                } else updater.start(it)
            }
        },
    )
}
