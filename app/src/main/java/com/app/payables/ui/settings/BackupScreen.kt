@file:Suppress("AssignedValueIsNeverRead")

package com.app.payables.ui.settings

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.tooling.preview.Preview
import com.app.payables.PayablesApplication
import com.app.payables.data.BackupRestoreManager
import com.app.payables.theme.*
import com.app.payables.util.GoogleDriveManager
import com.app.payables.util.PayablesExportGenerator
import com.app.payables.util.SettingsManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.os.Environment

@Composable
fun BackupScreen(
    onBack: () -> Unit = {},
) {
    val (spacing) = LocalAppDimensions.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val application = context.applicationContext as PayablesApplication
    val payableRepository = application.payableRepository
    val categoryRepository = application.categoryRepository
    val customPaymentMethodRepository = application.customPaymentMethodRepository
    val settingsManager = remember { SettingsManager(context) }
    val googleDriveManager = remember { application.googleDriveManager }

    // Google Sign-In state
    var isSignedIn by remember { mutableStateOf(googleDriveManager.isSignedIn()) }
    var signedInEmail by remember { mutableStateOf(googleDriveManager.getSignedInEmail()) }
    var isBackingUp by remember { mutableStateOf(value = false) }
    var lastBackupTime by remember { mutableLongStateOf(settingsManager.getLastCloudBackup()) }

    // Backup frequency state
    var backupFrequency by remember { mutableStateOf(settingsManager.getCloudBackupFrequency()) }
    var frequencyDropdownExpanded by remember { mutableStateOf(value = false) }

    var pendingCloudRetry by remember { mutableStateOf<(() -> Unit)?>(null) }
    val consentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val retry = pendingCloudRetry
        pendingCloudRetry = null
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            retry?.invoke()
        } else {
            Toast.makeText(context, "Google Drive permission was not granted", Toast.LENGTH_SHORT).show()
        }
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
                    Toast.makeText(context, "Signed in as ${signInResult.account.email}", Toast.LENGTH_SHORT).show()
                }
                is GoogleDriveManager.SignInResult.Failure -> {
                    Toast.makeText(context, signInResult.message, Toast.LENGTH_LONG).show()
                }
            }
        }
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
                title = "Backup",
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
                text = "Backup",
                titleTransitionState = titleTransitionState,
            )

            // Description
            Text(
                text = "Export your payables data. Choose Excel, JSON, PDF, or sync to Google Drive.",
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
                            text = signedInEmail ?: "Sign in to enable cloud backup",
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
                                    Toast.makeText(context, "Signed out", Toast.LENGTH_SHORT).show()
                                }
                            },
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Text("Sign out")
                        }
                    } else {
                        AppButton(
                            onClick = {
                                signInLauncher.launch(googleDriveManager.getSignInIntent())
                            },
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Text("Sign in")
                        }
                    }
                }
            }

            // Cloud Backup Card
            lateinit var triggerCloudBackup: () -> Unit
            triggerCloudBackup = {
                if (isSignedIn && !isBackingUp) {
                    isBackingUp = true
                    coroutineScope.launch {
                        try {
                            val json = BackupRestoreManager.createBackupJson(
                                context = context,
                                payableRepository = payableRepository,
                                categoryRepository = categoryRepository,
                                customPaymentMethodRepository = customPaymentMethodRepository,
                            )

                            when (val uploadResult = googleDriveManager.uploadBackup(json)) {
                                is GoogleDriveManager.UploadResult.Success -> {
                                    val now = System.currentTimeMillis()
                                    settingsManager.setLastCloudBackup(now)
                                    lastBackupTime = now
                                    Toast.makeText(context, "Backup saved to Google Drive", Toast.LENGTH_SHORT).show()
                                }
                                is GoogleDriveManager.UploadResult.NeedsConsent -> {
                                    pendingCloudRetry = { triggerCloudBackup() }
                                    consentLauncher.launch(uploadResult.intent)
                                }
                                is GoogleDriveManager.UploadResult.NotSignedIn -> {
                                    isSignedIn = false
                                    signedInEmail = null
                                    Toast.makeText(context, "Please sign in to Google Drive again", Toast.LENGTH_SHORT).show()
                                }
                                is GoogleDriveManager.UploadResult.Failure -> {
                                    Toast.makeText(context, "Backup failed: ${uploadResult.message}", Toast.LENGTH_LONG).show()
                                }
                            }
                        } catch (e: Exception) {
                            Toast.makeText(context, "Backup failed: ${e.message}", Toast.LENGTH_SHORT).show()
                        } finally {
                            isBackingUp = false
                        }
                    }
                }
            }
            val onCloudBackup = triggerCloudBackup

            val platformLocale = LocalLocale.current.platformLocale
            ExportOptionCard(
                title = "Backup to Google Drive",
                subtitle = if (lastBackupTime > 0) {
                    "Last backup: ${SimpleDateFormat("MMM dd, yyyy HH:mm", platformLocale).format(Date(lastBackupTime))}"
                } else {
                    "No backups yet"
                },
                icon = {
                    if (isBackingUp) {
                        AppLoadingIndicator(
                            modifier = Modifier.size(24.dp),
                        )
                    } else {
                        Icon(Icons.Filled.CloudSync, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                },
                onClick = { onCloudBackup() },
                isFirst = false,
                isLast = false,
                enabled = isSignedIn && !isBackingUp,
            )

            // Backup Frequency Card
            AppGroupedStaticCard(
                isFirst = false,
                isLast = true,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(spacing.card),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = "Backup frequency",
                            style = MaterialTheme.typography.titleMedium,
                            color = if (isSignedIn) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                        )
                        Text(
                            text = when (backupFrequency) {
                                SettingsManager.BACKUP_FREQUENCY_ON_CHANGE -> "Automatically backup when data changes"
                                SettingsManager.BACKUP_FREQUENCY_DAILY -> "Automatically backup once a day"
                                SettingsManager.BACKUP_FREQUENCY_WEEKLY -> "Automatically backup once a week"
                                else -> "Automatic cloud backups are disabled"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (isSignedIn) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }

                    Box {
                        AppTextButton(
                            onClick = { if (isSignedIn) frequencyDropdownExpanded = true },
                            shapes = ButtonDefaults.shapes(),
                            enabled = isSignedIn,
                        ) {
                            Text(
                                text = when (backupFrequency) {
                                    SettingsManager.BACKUP_FREQUENCY_NEVER -> "Never"
                                    SettingsManager.BACKUP_FREQUENCY_ON_CHANGE -> "On change"
                                    SettingsManager.BACKUP_FREQUENCY_DAILY -> "Daily"
                                    SettingsManager.BACKUP_FREQUENCY_WEEKLY -> "Weekly"
                                    else -> "Never"
                                },
                            )
                        }

                        AppDropdownMenu(
                            expanded = frequencyDropdownExpanded,
                            onDismissRequest = { frequencyDropdownExpanded = false },
                            shape = MaterialTheme.shapes.large,
                        ) {
                            DropdownMenuItem(
                                text = { Text("Never") },
                                onClick = {
                                    backupFrequency = SettingsManager.BACKUP_FREQUENCY_NEVER
                                    settingsManager.setCloudBackupFrequency(SettingsManager.BACKUP_FREQUENCY_NEVER)
                                    frequencyDropdownExpanded = false
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("On every change") },
                                onClick = {
                                    backupFrequency = SettingsManager.BACKUP_FREQUENCY_ON_CHANGE
                                    settingsManager.setCloudBackupFrequency(SettingsManager.BACKUP_FREQUENCY_ON_CHANGE)
                                    frequencyDropdownExpanded = false
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Daily") },
                                onClick = {
                                    backupFrequency = SettingsManager.BACKUP_FREQUENCY_DAILY
                                    settingsManager.setCloudBackupFrequency(SettingsManager.BACKUP_FREQUENCY_DAILY)
                                    frequencyDropdownExpanded = false
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Weekly") },
                                onClick = {
                                    backupFrequency = SettingsManager.BACKUP_FREQUENCY_WEEKLY
                                    settingsManager.setCloudBackupFrequency(SettingsManager.BACKUP_FREQUENCY_WEEKLY)
                                    frequencyDropdownExpanded = false
                                },
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(spacing.section))

            // ===== Local Export Section =====
            SectionHeader()

            var pendingLegacyExport by remember { mutableStateOf<(() -> Unit)?>(null) }
            val storagePermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission(),
            ) { granted ->
                val action = pendingLegacyExport
                pendingLegacyExport = null
                if (granted) {
                    action?.invoke()
                } else {
                    Toast.makeText(context, "Storage permission is required to save to Downloads", Toast.LENGTH_SHORT).show()
                }
            }

            fun runExportWithStoragePermission(exportAction: () -> Unit) {
                if ((Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) &&
                    (ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED)
                ) {
                    pendingLegacyExport = exportAction
                    storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                } else {
                    exportAction()
                }
            }

            val onJsonExport = {
                runExportWithStoragePermission {
                    coroutineScope.launch {
                        try {
                            val json = BackupRestoreManager.createBackupJson(
                                context = context,
                                payableRepository = payableRepository,
                                categoryRepository = categoryRepository,
                                customPaymentMethodRepository = customPaymentMethodRepository,
                            )

                            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
                            val filename = "payables_backup_$timestamp.json"
                            val saved = withContext(Dispatchers.IO) {
                                saveToDownloads(context, filename, "application/json") { output ->
                                    output.write(json.toByteArray(Charsets.UTF_8))
                                }
                            }
                            if (saved) {
                                Toast.makeText(context, "Backup saved to Downloads", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, "Failed to save backup", Toast.LENGTH_SHORT).show()
                            }
                        } catch (_: Exception) {
                            Toast.makeText(context, "Failed to save backup", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }

            val onExcelExport = {
                runExportWithStoragePermission {
                    coroutineScope.launch {
                        try {
                            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
                            val filename = "payables_export_$timestamp.xlsx"
                            val mainCurrency = settingsManager.getDefaultCurrency()
                            val saved = withContext(Dispatchers.IO) {
                                val payables = payableRepository.getAllPayablesList()
                                saveToDownloads(
                                    context = context,
                                    filename = filename,
                                    mimeType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                ) { outputStream ->
                                    PayablesExportGenerator.writeExcelWorkbook(
                                        payables = payables,
                                        mainCurrency = mainCurrency,
                                        outputStream = outputStream,
                                    )
                                }
                            }
                            if (saved) {
                                Toast.makeText(context, "Excel workbook exported to Downloads", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, "Failed to export Excel workbook", Toast.LENGTH_SHORT).show()
                            }
                        } catch (e: Exception) {
                            Toast.makeText(context, "Failed to export Excel workbook: ${e.message}", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }

            val onPdfExport = {
                runExportWithStoragePermission {
                    coroutineScope.launch {
                        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
                        val filename = "payables_report_$timestamp.pdf"
                        val mainCurrency = settingsManager.getDefaultCurrency()

                        try {
                            val saved = withContext(Dispatchers.IO) {
                                val payables = payableRepository.getAllPayablesList()
                                saveToDownloads(context, filename, "application/pdf") { output ->
                                    PayablesExportGenerator.writePdfReport(
                                        payables = payables,
                                        mainCurrency = mainCurrency,
                                        outputStream = output,
                                    )
                                }
                            }

                            if (saved) {
                                Toast.makeText(context, "PDF report exported to Downloads", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, "Failed to export PDF", Toast.LENGTH_SHORT).show()
                            }
                        } catch (e: Exception) {
                            Toast.makeText(context, "Failed to export PDF: ${e.message}", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }

            ExportOptionCard(
                title = "JSON Export",
                subtitle = "Download a .json file",
                icon = {
                    Icon(Icons.Filled.Code, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                },
                onClick = { onJsonExport() },
                isFirst = true,
                isLast = false,
            )
            ExportOptionCard(
                title = "Excel Export",
                subtitle = "Download a formatted .xlsx workbook",
                icon = {
                    Icon(Icons.Filled.GridOn, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                },
                onClick = { onExcelExport() },
                isFirst = false,
                isLast = false,
            )
            ExportOptionCard(
                title = "PDF Export",
                subtitle = "Download a formatted .pdf report",
                icon = {
                    Icon(Icons.Filled.PictureAsPdf, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                },
                onClick = { onPdfExport() },
                isFirst = false,
                isLast = true,
            )

            Spacer(modifier = Modifier.height(appBarScreenBottomPadding()))
        }
    }
}

@Composable
private fun SectionHeader() {
    AppSectionHeader(text = "Local export")
}

@Composable
private fun ExportOptionCard(
    title: String,
    subtitle: String,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
    isFirst: Boolean,
    isLast: Boolean,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    AppGroupedCard(
        onClick = onClick,
        isFirst = isFirst,
        isLast = isLast,
        enabled = enabled,
        interactionSource = interaction,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(LocalAppDimensions.current.spacing.card),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Leading icon badge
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

/**
 * Writes an exported file into the public Downloads folder using MediaStore on Android 10+
 * (Scoped Storage) or direct file output on Android 8–9.
 */
private fun saveToDownloads(
    context: Context,
    filename: String,
    mimeType: String,
    writer: (OutputStream) -> Unit,
): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, filename)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
        try {
            resolver.openOutputStream(uri)?.use(writer) ?: run {
                resolver.delete(uri, null, null)
                return false
            }
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            true
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    } else {
        @Suppress("DEPRECATION")
        val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        if (!downloadsDir.exists()) downloadsDir.mkdirs()
        val file = File(downloadsDir, filename)
        FileOutputStream(file).use(writer)
        true
    }
}

@Preview(showBackground = true, heightDp = 1500)
@Composable
private fun BackupScreenPreview() {
    AppTheme {
        BackupScreen()
    }
}
