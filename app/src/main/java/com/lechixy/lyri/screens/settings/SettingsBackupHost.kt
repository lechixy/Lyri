package com.lechixy.lyri.screens.settings

import android.content.Intent
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lechixy.lyri.R
import com.lechixy.lyri.components.PredictiveAlertDialog
import com.lechixy.lyri.data.settings.SettingsBackupManager
import com.lechixy.lyri.data.settings.SettingsBackupManager.StartupBackup
import com.lechixy.lyri.data.settings.UnsupportedBackupVersion
import com.lechixy.lyri.util.LanguageUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** What the settings and the tour can do with the backup. */
internal data class SettingsBackupActions(
    val enabled: Boolean,
    val customLocationSelected: Boolean,
    val defaultPath: String,
    val importSettings: () -> Unit,
    val exportSettings: () -> Unit,
    val chooseAutomaticLocation: () -> Unit,
    val tourImportEnabled: Boolean,
    val tourImport: () -> Unit,
    /** Null when no earlier backup was found. */
    val restoreFoundBackup: (() -> Unit)?,
    /** Ends the offer without a restore, then calls back; not when that could not be stored. */
    val finishStartupRestore: (onDone: () -> Unit) -> Unit,
)

internal val LocalSettingsBackupActions = compositionLocalOf<SettingsBackupActions?> { null }

/** Holds the file pickers and dialogs of the backup. Outside the tour, which has a page for it, a new install is asked about an earlier backup once. */
@Composable
internal fun SettingsBackupHost(backup: SettingsBackupManager, onTour: Boolean, content: @Composable (restorePending: Boolean) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Null until it is known.
    var offerRestore by remember(backup) { mutableStateOf<StartupBackup?>(null) }
    var choosingRestoreFile by rememberSaveable { mutableStateOf(false) }
    var choosingLocation by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val customLocation by backup.customLocation.collectAsStateWithLifecycle()

    LaunchedEffect(backup) { offerRestore = backup.startupRestoreOffer() }

    fun toast(message: Int) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()

    fun imported(language: String?) {
        toast(R.string.settings_backup_imported)
        if (language != null && language != LanguageUtils.getCurrentAppLanguage(context)) LanguageUtils.updateAppLocale(context, language)
    }

    fun run(errorMessage: Int, operation: suspend () -> Unit) {
        busy = true
        scope.launch {
            try {
                operation()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: UnsupportedBackupVersion) {
                toast(R.string.settings_backup_unsupported_version)
            } catch (_: Exception) {
                toast(errorMessage)
            } finally {
                busy = false
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) run(R.string.settings_backup_import_failed) { imported(backup.importFrom(uri)) }
    }
    val restorePicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        choosingRestoreFile = false
        result.data?.data?.let { uri ->
            run(R.string.settings_backup_import_failed) {
                val language = backup.restorePickedBackup(uri)
                offerRestore = StartupBackup.None
                imported(language)
            }
        }
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(SettingsBackupManager.MIME_TYPE)) { uri ->
        if (uri != null) run(R.string.settings_backup_export_failed) {
            backup.exportTo(uri)
            toast(R.string.settings_backup_exported)
        }
    }
    val locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(SettingsBackupManager.MIME_TYPE)) { uri ->
        if (uri != null) run(R.string.settings_backup_location_failed) {
            backup.setAutomaticLocation(uri)
            toast(R.string.settings_backup_location_saved)
        }
    }

    fun chooseRestoreFile() {
        val folder = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:${backup.defaultPath.substringBeforeLast('/')}")
        choosingRestoreFile = true
        restorePicker.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            // Writing too, so the file can go on being the automatic backup.
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            putExtra(DocumentsContract.EXTRA_INITIAL_URI, folder)
        })
    }

    fun restoreFound() = run(R.string.settings_backup_import_failed) {
        val language = backup.restoreFoundBackup()
        offerRestore = StartupBackup.None
        imported(language)
    }

    fun skipRestore(onDone: () -> Unit) {
        if (offerRestore == StartupBackup.None) return onDone()
        run(R.string.settings_backup_restore_choice_failed) {
            backup.finishStartupRestore(preserveBackup = true)
            offerRestore = StartupBackup.None
            onDone()
        }
    }

    CompositionLocalProvider(
        LocalSettingsBackupActions provides SettingsBackupActions(
            enabled = !busy && offerRestore == StartupBackup.None,
            customLocationSelected = customLocation != null,
            defaultPath = backup.defaultPath,
            importSettings = { importLauncher.launch(arrayOf("*/*")) },
            exportSettings = { exportLauncher.launch(backup.fileName) },
            chooseAutomaticLocation = { choosingLocation = true },
            tourImportEnabled = !busy && !choosingRestoreFile && offerRestore != null,
            tourImport = { if (offerRestore == StartupBackup.None) importLauncher.launch(arrayOf("*/*")) else chooseRestoreFile() },
            restoreFoundBackup = if (offerRestore is StartupBackup.Found) ::restoreFound else null,
            finishStartupRestore = ::skipRestore,
        ),
    ) { content(offerRestore != StartupBackup.None || choosingLocation) }

    val offer = offerRestore
    if (!onTour && offer != null && offer != StartupBackup.None && !busy && !choosingRestoreFile) {
        val found = offer is StartupBackup.Found
        PredictiveAlertDialog(
            onDismissRequest = { skipRestore { } },
            title = { Text(stringResource(R.string.settings_backup_restore_title)) },
            text = {
                Column {
                    Text(stringResource(if (found) R.string.settings_backup_restore_message else R.string.settings_backup_find_message, backup.defaultPath))
                    if (found) TextButton(::chooseRestoreFile) { Text(stringResource(R.string.settings_backup_choose_file)) }
                }
            },
            confirmButton = {
                TextButton({ if (found) restoreFound() else chooseRestoreFile() }) {
                    Text(stringResource(if (found) R.string.settings_backup_restore else R.string.settings_backup_choose_file))
                }
            },
            dismissButton = { TextButton({ skipRestore { } }) { Text(stringResource(R.string.settings_backup_skip)) } },
        )
    }

    if (choosingLocation) PredictiveAlertDialog(
        onDismissRequest = { choosingLocation = false },
        title = { Text(stringResource(R.string.settings_backup_location)) },
        text = { Text(stringResource(R.string.settings_backup_location_message, backup.fileName)) },
        confirmButton = {
            TextButton({
                choosingLocation = false
                locationLauncher.launch(backup.fileName)
            }) { Text(stringResource(R.string.settings_backup_location_choose)) }
        },
        dismissButton = {
            TextButton({
                choosingLocation = false
                run(R.string.settings_backup_location_failed) {
                    backup.setAutomaticLocation(null)
                    toast(R.string.settings_backup_location_saved)
                }
            }) { Text(stringResource(R.string.settings_backup_location_default)) }
        },
    )
}
