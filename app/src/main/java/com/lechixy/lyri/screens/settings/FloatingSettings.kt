package com.lechixy.lyri.screens.settings

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lechixy.lyri.R
import com.lechixy.lyri.components.PredictiveAlertDialog
import com.lechixy.lyri.components.settings.SettingAction
import com.lechixy.lyri.components.settings.SettingDropdown
import com.lechixy.lyri.components.settings.SettingSwitch
import com.lechixy.lyri.data.settings.LocalSettingsRepository
import com.lechixy.lyri.data.settings.OverlaySize
import com.lechixy.lyri.data.settings.SettingsKeys
import com.lechixy.lyri.screens.library.BackupResult
import com.lechixy.lyri.screens.library.LibraryViewModel
import com.lechixy.lyri.service.LyricsOverlayService
import com.lechixy.lyri.util.openOverlayAccess
import kotlinx.coroutines.launch

/** The overlay's switch. It is [on] only with the system's permission, which switching it on asks for. */
internal class OverlaySwitch(val on: Boolean, val allowed: Boolean, val onChange: (Boolean) -> Unit)

@Composable
internal fun rememberOverlaySwitch(
    /** False where something else asks for the notifications. */
    asksForNotifications: Boolean = true,
): OverlaySwitch {
    val context = LocalContext.current
    val repository = LocalSettingsRepository.current
    val scope = rememberCoroutineScope()
    val wanted by remember(repository) { repository.get(SettingsKeys.OVERLAY) }.collectAsStateWithLifecycle(false)
    var allowed by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    LifecycleResumeEffect(context) {
        allowed = Settings.canDrawOverlays(context)
        onPauseOrDispose { }
    }
    // Only the service's notification needs this; the overlay works without it.
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    return OverlaySwitch(wanted && allowed, allowed) { checked ->
        scope.launch {
            repository.set(SettingsKeys.OVERLAY, checked)
            if (!checked) return@launch
            if (!allowed) return@launch context.openOverlayAccess()
            LyricsOverlayService.start(context)
            if (asksForNotifications && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

/** The overlay's switch and how the overlay looks. */
@Composable
internal fun OverlaySettings() {
    val overlay = rememberOverlaySwitch()
    val on = overlay.on
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingSwitch(
            title = stringResource(R.string.settings_overlay),
            checked = on,
            onCheckedChange = overlay.onChange,
            description = stringResource(if (overlay.allowed) R.string.settings_overlay_summary else R.string.settings_overlay_permission),
            icon = R.drawable.ic_apps,
        )
        SettingDropdown(
            SettingsKeys.OVERLAY_SIZE, stringResource(R.string.settings_overlay_size), enabled = on,
            options = OverlaySize.entries.map { it.name to stringResource(it.label) },
        )
        SettingDropdown(
            SettingsKeys.OVERLAY_OPACITY, stringResource(R.string.settings_overlay_opacity), enabled = on,
            options = listOf(0, 40, 70, 100).map { it to if (it == 0) stringResource(R.string.settings_overlay_opacity_none) else java.text.NumberFormat.getPercentInstance().format(it / 100.0) },
        )
        SettingSwitch(SettingsKeys.OVERLAY_NEXT_LINE, stringResource(R.string.settings_overlay_next_line), enabled = on)
        SettingSwitch(
            SettingsKeys.OVERLAY_LOCKED, stringResource(R.string.settings_overlay_locked),
            description = stringResource(R.string.settings_overlay_locked_summary), enabled = on,
        )
    }
}

internal val OverlaySize.label: Int get() = when (this) {
    OverlaySize.Small -> R.string.overlay_size_small
    OverlaySize.Medium -> R.string.overlay_size_medium
    OverlaySize.Large -> R.string.overlay_size_large
}

private const val BACKUP_NAME = "lyri-library.json"

@Composable
internal fun LibraryBackupSettings(viewModel: LibraryViewModel = hiltViewModel()) {
    val context = LocalContext.current
    var resetting by remember { mutableStateOf(false) }
    val report = { result: BackupResult -> Toast.makeText(context, result.message, Toast.LENGTH_SHORT).show() }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> if (uri != null) viewModel.export(uri, report) }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) viewModel.import(uri, report) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingAction(stringResource(R.string.library_export), { export.launch(BACKUP_NAME) }, description = stringResource(R.string.library_export_summary), icon = R.drawable.ic_nav_library)
        SettingAction(stringResource(R.string.library_import), { import.launch(arrayOf("application/json", "text/*", "application/octet-stream")) }, description = stringResource(R.string.library_import_summary), icon = R.drawable.ic_add)
        SettingAction(stringResource(R.string.library_reset_all), { resetting = true }, description = stringResource(R.string.library_reset_all_summary), icon = R.drawable.ic_reset)
    }
    if (resetting) PredictiveAlertDialog(
        { resetting = false },
        confirmButton = {
            TextButton({
                resetting = false
                viewModel.resetAll()
            }) { Text(stringResource(R.string.library_reset)) }
        },
        title = { Text(stringResource(R.string.library_reset_all)) },
        text = { Text(stringResource(R.string.library_reset_all_message)) },
        dismissButton = { TextButton({ resetting = false }) { Text(stringResource(R.string.action_cancel)) } },
    )
}

private val BackupResult.message: Int get() = when (this) {
    BackupResult.Exported -> R.string.library_exported
    BackupResult.Imported -> R.string.library_imported
    BackupResult.ExportFailed -> R.string.library_export_failed
    BackupResult.ImportFailed -> R.string.library_import_failed
    BackupResult.Newer -> R.string.library_import_newer
}
