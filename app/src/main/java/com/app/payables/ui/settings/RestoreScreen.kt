@file:Suppress("AssignedValueIsNeverRead")

package com.app.payables.ui.settings

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Code
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.app.payables.PayablesApplication
import com.app.payables.data.BackupData
import com.app.payables.data.BackupRestoreManager
import com.app.payables.data.ConflictResolution
import com.app.payables.data.RestoreConflictItem
import com.app.payables.data.RestoreMode
import com.app.payables.data.RestoreSummary
import com.app.payables.theme.*
import com.app.payables.util.GoogleDriveManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Date

@Composable
fun RestoreScreen(
    onBack: () -> Unit = {},
) {
    val (spacing) = LocalAppDimensions.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val application = context.applicationContext as PayablesApplication
    val database = application.database
    val payableRepository = application.payableRepository
    val googleDriveManager = remember { application.googleDriveManager }

    var pendingConflict by remember { mutableStateOf<RestoreConflictPrompt?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            pendingConflict?.decision?.complete(ConflictResolution.Cancel)
            pendingConflict = null
        }
    }

    suspend fun askConflictResolution(
        item: RestoreConflictItem,
        remainingConflicts: Int,
    ): ConflictResolution {
        val decision = CompletableDeferred<ConflictResolution>()
        pendingConflict = RestoreConflictPrompt(item, remainingConflicts, decision)
        return try {
            decision.await()
        } finally {
            if (pendingConflict?.decision === decision) {
                pendingConflict = null
            }
        }
    }

    // Google Sign-In state
    var isSignedIn by remember { mutableStateOf(googleDriveManager.isSignedIn()) }
    var signedInEmail by remember { mutableStateOf(googleDriveManager.getSignedInEmail()) }
    var isRestoring by remember { mutableStateOf(value = false) }
    var lastBackupInfo by remember { mutableStateOf<GoogleDriveManager.BackupInfo?>(null) }
    var driveStatusError by remember { mutableStateOf<String?>(null) }

    var pendingConsentRetry by remember { mutableStateOf<(() -> Unit)?>(null) }
    val consentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val retry = pendingConsentRetry
        pendingConsentRetry = null
        if (result.resultCode == Activity.RESULT_OK) {
            retry?.invoke()
        } else {
            Toast.makeText(context, "Google Drive permission was not granted", Toast.LENGTH_SHORT).show()
        }
    }

    suspend fun refreshBackupInfo() {
        if (!isSignedIn) {
            lastBackupInfo = null
            driveStatusError = null
            return
        }
        when (val infoResult = googleDriveManager.getBackupInfo()) {
            is GoogleDriveManager.BackupInfoResult.Found -> {
                lastBackupInfo = infoResult.info
                driveStatusError = null
            }
            is GoogleDriveManager.BackupInfoResult.NotFound -> {
                lastBackupInfo = null
                driveStatusError = null
            }
            is GoogleDriveManager.BackupInfoResult.NotSignedIn -> {
                isSignedIn = false
                signedInEmail = null
                lastBackupInfo = null
                driveStatusError = null
            }
            is GoogleDriveManager.BackupInfoResult.NeedsConsent -> {
                lastBackupInfo = null
                driveStatusError = "Additional Google Drive permission required"
                pendingConsentRetry = {
                    coroutineScope.launch { refreshBackupInfo() }
                }
                consentLauncher.launch(infoResult.intent)
            }
            is GoogleDriveManager.BackupInfoResult.Failure -> {
                lastBackupInfo = null
                driveStatusError = infoResult.message
            }
        }
    }

    // Load backup info when signed in
    LaunchedEffect(isSignedIn) {
        refreshBackupInfo()
    }

    val signInLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        // Google Sign-In can succeed regardless of result code, check the intent data
        coroutineScope.launch {
            when (val signInResult = googleDriveManager.handleSignInResult(result.data)) {
                is GoogleDriveManager.SignInResult.Success -> {
                    isSignedIn = true
                    signedInEmail = signInResult.account.email
                    refreshBackupInfo()
                    Toast.makeText(context, "Signed in as ${signInResult.account.email}", Toast.LENGTH_SHORT).show()
                }
                is GoogleDriveManager.SignInResult.Failure -> {
                    Toast.makeText(context, signInResult.message, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    suspend fun runRestore(backupData: BackupData, sourceLabel: String) {
        if (backupData.isEmpty()) {
            Toast.makeText(context, "Backup file contains no data", Toast.LENGTH_SHORT).show()
            return
        }

        val summary: RestoreSummary? = application.applicationScope.async {
            BackupRestoreManager.restoreBackup(
                context = application,
                database = database,
                payableRepository = payableRepository,
                backupData = backupData,
                mode = RestoreMode.MERGE,
                resolveConflict = ::askConflictResolution,
            )
        }.await()

        if (summary == null) {
            Toast.makeText(context, "Restore cancelled", Toast.LENGTH_SHORT).show()
            return
        }

        val message = formatRestoreSummaryToast(summary, sourceLabel)
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    val scrollState = rememberScrollState()
    val titleTransitionState = rememberTitleTransitionState(scrollState = scrollState)
    rememberTitleMagnetEffect(scrollState = scrollState)
    val titleFlingBehavior = rememberTitleFlingBehavior(scrollState = scrollState)
    val topBarScrollBehavior = rememberPinnedTopBarScrollBehavior()

    AppTopBarScaffold(
        scrollBehavior = topBarScrollBehavior,
        topBar = {
            AppCollapsingTopBar(
                title = "Restore",
                titleTransitionState = titleTransitionState,
                scrollBehavior = topBarScrollBehavior,
                onBack = onBack,
            )
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding())
                .padding(horizontal = spacing.md)
                .verticalScroll(
                    state = scrollState,
                    flingBehavior = titleFlingBehavior,
                ),
        ) {
            AppHeroTitle(
                text = "Restore",
                titleTransitionState = titleTransitionState,
            )

            Text(
                text = "Restore your payables data from Google Drive or a local .JSON file.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = spacing.section),
            )

            // ===== Google Drive Section =====
            AppSectionHeader(text = "Google Drive")

            // Google Account Status Card
            AppGroupedStaticCard(
                isFirst = true,
                isLast = false,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(spacing.card),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppIconBadge(
                        backgroundColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = ICON_BADGE_ALPHA),
                    ) {
                        Icon(
                            Icons.Filled.Cloud,
                            contentDescription = null,
                            tint = if (isSignedIn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 16.dp),
                    ) {
                        Text(
                            text = if (isSignedIn) "Google Account" else "Not signed in",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = signedInEmail ?: "Sign in to restore from cloud",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }

                    if (isSignedIn) {
                        AppTextButton(
                            onClick = {
                                coroutineScope.launch {
                                    googleDriveManager.signOut()
                                    isSignedIn = false
                                    signedInEmail = null
                                    lastBackupInfo = null
                                    driveStatusError = null
                                    Toast.makeText(context, "Signed out", Toast.LENGTH_SHORT).show()
                                }
                            },
                            enabled = !isRestoring,
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Text("Sign out")
                        }
                    } else {
                        AppButton(
                            onClick = {
                                signInLauncher.launch(googleDriveManager.getSignInIntent())
                            },
                            enabled = !isRestoring,
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Text("Sign in")
                        }
                    }
                }
            }

            // Cloud Restore Card
            var triggerCloudRestore: () -> Unit = {}
            triggerCloudRestore = {
                if (isSignedIn && !isRestoring && (lastBackupInfo != null)) {
                    isRestoring = true
                    coroutineScope.launch {
                        try {
                            when (val downloadResult = googleDriveManager.downloadBackup()) {
                                is GoogleDriveManager.DownloadResult.Success -> {
                                    val backupData = withContext(Dispatchers.IO) {
                                        BackupData.fromJsonOrNull(downloadResult.jsonData)
                                    }
                                    if (backupData == null) {
                                        Toast.makeText(context, "Invalid backup file", Toast.LENGTH_SHORT).show()
                                    } else {
                                        runRestore(backupData, "Google Drive")
                                    }
                                }
                                is GoogleDriveManager.DownloadResult.NotFound -> {
                                    lastBackupInfo = null
                                    Toast.makeText(context, "No backup found on Google Drive", Toast.LENGTH_SHORT).show()
                                }
                                is GoogleDriveManager.DownloadResult.NotSignedIn -> {
                                    isSignedIn = false
                                    signedInEmail = null
                                    lastBackupInfo = null
                                    Toast.makeText(context, "Please sign in to Google Drive again", Toast.LENGTH_SHORT).show()
                                }
                                is GoogleDriveManager.DownloadResult.NeedsConsent -> {
                                    pendingConsentRetry = { triggerCloudRestore() }
                                    consentLauncher.launch(downloadResult.intent)
                                }
                                is GoogleDriveManager.DownloadResult.Failure -> {
                                    Toast.makeText(context, "Restore failed: ${downloadResult.message}", Toast.LENGTH_LONG).show()
                                }
                            }
                        } catch (e: Exception) {
                            Toast.makeText(context, "Restore failed: ${e.message}", Toast.LENGTH_SHORT).show()
                        } finally {
                            isRestoring = false
                        }
                    }
                }
            }

            val platformLocale = LocalLocale.current.platformLocale
            RestoreOptionCard(
                title = "Restore from Google Drive",
                subtitle = when {
                    lastBackupInfo != null ->
                        "Last backup: ${SimpleDateFormat("MMM dd, yyyy HH:mm", platformLocale).format(Date(lastBackupInfo!!.modifiedTime))}"
                    driveStatusError != null -> driveStatusError!!
                    isSignedIn -> "No backups found"
                    else -> "Sign in to see available backups"
                },
                icon = {
                    if (isRestoring) {
                        AppLoadingIndicator(
                            modifier = Modifier.size(24.dp),
                        )
                    } else {
                        Icon(Icons.Filled.CloudDownload, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                },
                onClick = { triggerCloudRestore() },
                isFirst = false,
                enabled = isSignedIn && !isRestoring && (lastBackupInfo != null),
            )

            Spacer(modifier = Modifier.height(spacing.section))

            // ===== Local Restore Section =====
            SectionHeader()

            val filePicker = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument(),
            ) { uri ->
                uri?.let {
                    if (isRestoring) return@let
                    isRestoring = true
                    coroutineScope.launch {
                        try {
                            val backupData = withContext(Dispatchers.IO) {
                                context.contentResolver.openInputStream(uri)?.use { inputStream ->
                                    BufferedReader(InputStreamReader(inputStream)).use { reader ->
                                        val json = reader.readText()
                                        BackupData.fromJsonOrNull(json)
                                    }
                                }
                            }
                            if (backupData == null) {
                                Toast.makeText(context, "Invalid or unsupported backup file", Toast.LENGTH_SHORT).show()
                            } else {
                                runRestore(backupData, "local backup")
                            }
                        } catch (e: Exception) {
                            Toast.makeText(context, "Failed to restore backup: ${e.localizedMessage ?: "Unknown error"}", Toast.LENGTH_SHORT).show()
                        } finally {
                            isRestoring = false
                        }
                    }
                }
            }

            RestoreOptionCard(
                title = "JSON Restore",
                subtitle = if (isRestoring) "Restoring backup..." else "Select a .json file",
                icon = {
                    if (isRestoring) {
                        AppLoadingIndicator(
                            modifier = Modifier.size(24.dp),
                        )
                    } else {
                        Icon(Icons.Filled.Code, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                    }
                },
                onClick = {
                    filePicker.launch(
                        arrayOf(
                            "application/json",
                            "text/plain",
                            "application/octet-stream",
                        ),
                    )
                },
                isFirst = true,
                enabled = !isRestoring,
            )

            pendingConflict?.let { activeConflict ->
                var applyToAll by remember(activeConflict) { mutableStateOf(value = false) }
                AppAlertDialog(
                    onDismissRequest = {
                        activeConflict.decision.complete(ConflictResolution.Cancel)
                        pendingConflict = null
                    },
                    properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = false),
                    title = {
                        Text(
                            if (activeConflict.remainingConflicts > 1) {
                                "Conflict Detected (${activeConflict.remainingConflicts} left)"
                            } else {
                                "Conflict Detected"
                            },
                        )
                    },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("A ${activeConflict.item.label} already exists. Overwrite?")
                            if (activeConflict.remainingConflicts > 1) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { applyToAll = !applyToAll },
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(
                                        checked = applyToAll,
                                        onCheckedChange = { applyToAll = it },
                                    )
                                    Text(
                                        text = "Apply to all ${activeConflict.remainingConflicts} conflicts",
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.padding(start = 4.dp),
                                    )
                                }
                            }
                        }
                    },
                    confirmButton = {
                        AppTextButton(
                            onClick = {
                                activeConflict.decision.complete(ConflictResolution.Overwrite(applyToAll))
                                pendingConflict = null
                            },
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Text("Overwrite")
                        }
                    },
                    dismissButton = {
                        AppTextButton(
                            onClick = {
                                activeConflict.decision.complete(ConflictResolution.Skip(applyToAll))
                                pendingConflict = null
                            },
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Text("Skip")
                        }
                    },
                )
            }

            Spacer(modifier = Modifier.height(appBarScreenBottomPadding()))
        }
    }
}

private fun formatRestoreSummaryToast(summary: RestoreSummary, sourceLabel: String): String {
    val restoredTotal = summary.payablesRestored + summary.categoriesRestored + summary.paymentMethodsRestored
    return when {
        (restoredTotal == 0) && (summary.iconsRestored == 0) && (summary.skippedCount > 0) ->
            "Nothing restored (${summary.skippedCount} skipped)"
        summary.skippedCount > 0 ->
            "Restored from $sourceLabel (${summary.payablesRestored} payables, ${summary.skippedCount} skipped)"
        else ->
            "Restore completed from $sourceLabel (${summary.payablesRestored} payables)"
    }
}

@Composable
private fun SectionHeader() {
    AppSectionHeader(text = "Local restore")
}

@Composable
private fun RestoreOptionCard(
    title: String,
    subtitle: String,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
    isFirst: Boolean,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    AppGroupedCard(
        onClick = onClick,
        isFirst = isFirst,
        isLast = true,
        enabled = enabled,
        interactionSource = interaction,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(LocalAppDimensions.current.spacing.card),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIconBadge(
                backgroundColor = MaterialTheme.colorScheme.primaryContainer,
            ) { icon() }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 16.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

private data class RestoreConflictPrompt(
    val item: RestoreConflictItem,
    val remainingConflicts: Int,
    val decision: CompletableDeferred<ConflictResolution>,
)

@Preview(showBackground = true, heightDp = 1500)
@Composable
private fun RestoreScreenPreview() {
    AppTheme {
        RestoreScreen()
    }
}
