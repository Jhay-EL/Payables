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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import com.app.payables.PayablesApplication
import com.app.payables.data.BackupData
import com.app.payables.theme.AppTheme
import com.app.payables.theme.LocalAppDimensions
import com.app.payables.theme.LocalDashboardTheme
import com.app.payables.theme.computeTopBarAlphaFromContentFade
import com.app.payables.theme.fadeUpTransform
import com.app.payables.theme.pressableCard
import com.app.payables.theme.rememberFadeToTopBarProgress
import com.app.payables.theme.windowYReporter
import com.app.payables.util.GoogleDriveManager
import com.app.payables.util.IconBackupHelper
import com.app.payables.util.SettingsManager
import com.google.gson.Gson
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
import android.graphics.pdf.PdfDocument
import android.graphics.Paint
import android.graphics.Typeface
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupScreen(
    onBack: () -> Unit = {},
) {
    val dims = LocalAppDimensions.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val application = context.applicationContext as PayablesApplication
    val payableRepository = application.payableRepository
    val categoryRepository = application.categoryRepository
    val customPaymentMethodRepository = application.customPaymentMethodRepository
    val settingsManager = remember { SettingsManager(context) }
    val googleDriveManager = remember { GoogleDriveManager(context) }

    var titleInitialY by remember { mutableStateOf<Int?>(null) }
    var titleWindowY by remember { mutableIntStateOf(Int.MAX_VALUE) }
    val fadeProgress = rememberFadeToTopBarProgress(titleInitialY, titleWindowY)
    val topBarAlpha = computeTopBarAlphaFromContentFade(fadeProgress, appearAfterFraction = 0.9f)
    val topBarContainerColor = MaterialTheme.colorScheme.surfaceColorAtElevation(3.dp).copy(alpha = topBarAlpha)
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())

    // Google Sign-In state
    var isSignedIn by remember { mutableStateOf(googleDriveManager.isSignedIn()) }
    var signedInEmail by remember { mutableStateOf(googleDriveManager.getSignedInEmail()) }
    var isBackingUp by remember { mutableStateOf(false) }
    var lastBackupTime by remember { mutableLongStateOf(settingsManager.getLastCloudBackup()) }
    
    // Backup frequency state
    var backupFrequency by remember { mutableStateOf(settingsManager.getCloudBackupFrequency()) }
    var frequencyDropdownExpanded by remember { mutableStateOf(false) }

    val signInLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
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

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                scrollBehavior = scrollBehavior,
                title = { Text(text = "Backup", modifier = Modifier.graphicsLayer(alpha = topBarAlpha)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = topBarContainerColor,
                    scrolledContainerColor = topBarContainerColor
                )
            )
        }
    ) { paddingValues ->
        val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val contentPadding = PaddingValues(
            start = dims.spacing.md,
            end = dims.spacing.md,
            top = dims.spacing.md,
            bottom = bottomInset + dims.spacing.navBarContentBottomMargin
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(contentPadding)
                .verticalScroll(rememberScrollState())
        ) {
            // Invisible anchor to track Y during scroll
            Box(modifier = Modifier.windowYReporter { currentY ->
                if (titleInitialY == null) titleInitialY = currentY
                titleWindowY = currentY
            })

            // Large screen title with fade/scale transform
            Column(
                modifier = Modifier.fadeUpTransform(progress = fadeProgress)
            ) {
                Text(
                    text = "Backup",
                    style = LocalDashboardTheme.current.titleTextStyle,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 1f - fadeProgress),
                    modifier = Modifier.padding(
                        top = dims.titleDimensions.payablesTitleTopPadding,
                        bottom = dims.titleDimensions.payablesTitleToOverviewSpacing
                    )
                )
            }

            // Description
            Text(
                text = "Export your payables data. Choose Excel, JSON, PDF, or sync to Google Drive.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = dims.spacing.section)
            )

            // ===== Google Drive Section =====
            Text(
                text = "Google Drive",
                style = LocalDashboardTheme.current.sectionHeaderTextStyle,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(bottom = dims.spacing.cardToHeader)
            )

            // Google Account Status Card
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 2.dp),
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 5.dp, bottomEnd = 5.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.15f)
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(dims.spacing.card),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f), RoundedCornerShape(16.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.Cloud,
                            contentDescription = null,
                            tint = if (isSignedIn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 16.dp)
                    ) {
                        Text(
                            text = if (isSignedIn) "Google Account" else "Not signed in",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = signedInEmail ?: "Sign in to enable cloud backup",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }

                    if (isSignedIn) {
                        TextButton(
                            onClick = {
                                coroutineScope.launch {
                                    googleDriveManager.signOut()
                                    isSignedIn = false
                                    signedInEmail = null
                                    Toast.makeText(context, "Signed out", Toast.LENGTH_SHORT).show()
                                }
                            }
                        ) {
                            Text("Sign out")
                        }
                    } else {
                        Button(
                            onClick = {
                                signInLauncher.launch(googleDriveManager.getSignInIntent())
                            }
                        ) {
                            Text("Sign in")
                        }
                    }
                }
            }

            // Cloud Backup Card
            val onCloudBackup = {
                if (isSignedIn && !isBackingUp) {
                    isBackingUp = true
                    coroutineScope.launch {
                        try {
                            val json = withContext(Dispatchers.IO) {
                                val payables = payableRepository.getAllPayablesList()
                                val categories = categoryRepository.getNonDefaultCategoriesList()
                                val customPaymentMethods = customPaymentMethodRepository.getAllCustomPaymentMethodsList()
                                val iconFiles = IconBackupHelper.collectIconFiles(context)
                                val importedIconsList = IconBackupHelper.getImportedIconsList(context)

                                val backupData = BackupData(
                                    payables = payables,
                                    categories = categories,
                                    customPaymentMethods = customPaymentMethods,
                                    iconFiles = iconFiles,
                                    importedIconsList = importedIconsList
                                )
                                Gson().toJson(backupData)
                            }

                            val success = googleDriveManager.uploadBackup(json)
                            if (success) {
                                val now = System.currentTimeMillis()
                                settingsManager.setLastCloudBackup(now)
                                lastBackupTime = now
                                Toast.makeText(context, "Backup saved to Google Drive", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, "Backup failed", Toast.LENGTH_SHORT).show()
                            }
                        } catch (e: Exception) {
                            Toast.makeText(context, "Backup failed: ${e.message}", Toast.LENGTH_SHORT).show()
                        } finally {
                            isBackingUp = false
                        }
                    }
                }
            }

            ExportOptionCard(
                title = "Backup to Google Drive",
                subtitle = if (lastBackupTime > 0) {
                    "Last backup: ${SimpleDateFormat("MMM dd, yyyy HH:mm", Locale.getDefault()).format(Date(lastBackupTime))}"
                } else {
                    "No backups yet"
                },
                icon = {
                    if (isBackingUp) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(Icons.Filled.CloudSync, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                },
                onClick = { onCloudBackup() },
                isFirst = false,
                isLast = false,
                enabled = isSignedIn && !isBackingUp
            )

            // Backup Frequency Card
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 2.dp),
                shape = RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp, bottomStart = 24.dp, bottomEnd = 24.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.15f)
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(dims.spacing.card),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "Backup frequency",
                            style = MaterialTheme.typography.titleMedium,
                            color = if (isSignedIn) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                        )
                        Text(
                            text = "Automatically backup when data changes",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (isSignedIn) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }

                    Box {
                        TextButton(
                            onClick = { if (isSignedIn) frequencyDropdownExpanded = true },
                            enabled = isSignedIn
                        ) {
                            Text(
                                text = when (backupFrequency) {
                                    SettingsManager.BACKUP_FREQUENCY_NEVER -> "Never"
                                    SettingsManager.BACKUP_FREQUENCY_ON_CHANGE -> "On change"
                                    SettingsManager.BACKUP_FREQUENCY_DAILY -> "Daily"
                                    SettingsManager.BACKUP_FREQUENCY_WEEKLY -> "Weekly"
                                    else -> "Never"
                                }
                            )
                        }

                        DropdownMenu(
                            expanded = frequencyDropdownExpanded,
                            onDismissRequest = { frequencyDropdownExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Never") },
                                onClick = {
                                    backupFrequency = SettingsManager.BACKUP_FREQUENCY_NEVER
                                    settingsManager.setCloudBackupFrequency(SettingsManager.BACKUP_FREQUENCY_NEVER)
                                    frequencyDropdownExpanded = false
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("On every change") },
                                onClick = {
                                    backupFrequency = SettingsManager.BACKUP_FREQUENCY_ON_CHANGE
                                    settingsManager.setCloudBackupFrequency(SettingsManager.BACKUP_FREQUENCY_ON_CHANGE)
                                    frequencyDropdownExpanded = false
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Daily") },
                                onClick = {
                                    backupFrequency = SettingsManager.BACKUP_FREQUENCY_DAILY
                                    settingsManager.setCloudBackupFrequency(SettingsManager.BACKUP_FREQUENCY_DAILY)
                                    frequencyDropdownExpanded = false
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Weekly") },
                                onClick = {
                                    backupFrequency = SettingsManager.BACKUP_FREQUENCY_WEEKLY
                                    settingsManager.setCloudBackupFrequency(SettingsManager.BACKUP_FREQUENCY_WEEKLY)
                                    frequencyDropdownExpanded = false
                                }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(dims.spacing.section))

            // ===== Local Export Section =====
            SectionHeader()

            var pendingLegacyExport by remember { mutableStateOf<(() -> Unit)?>(null) }
            val storagePermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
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
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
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
                            val json = withContext(Dispatchers.IO) {
                                val payables = payableRepository.getAllPayablesList()
                                val categories = categoryRepository.getNonDefaultCategoriesList()
                                val customPaymentMethods = customPaymentMethodRepository.getAllCustomPaymentMethodsList()
                                val iconFiles = IconBackupHelper.collectIconFiles(context)
                                val importedIconsList = IconBackupHelper.getImportedIconsList(context)

                                val backupData = BackupData(
                                    payables = payables,
                                    categories = categories,
                                    customPaymentMethods = customPaymentMethods,
                                    iconFiles = iconFiles,
                                    importedIconsList = importedIconsList
                                )
                                Gson().toJson(backupData)
                            }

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
                            val filename = "payables_export_$timestamp.csv"
                            val saved = withContext(Dispatchers.IO) {
                                val payables = payableRepository.getAllPayablesList()
                                saveToDownloads(context, filename, "text/csv") { outputStream ->
                                    val header = "Title,Amount,Currency,Due Date,Category,Payment Method,Billing Cycle,Status,Description,Website,Notes,Created Date\n"
                                    outputStream.write(header.toByteArray(Charsets.UTF_8))
                                    payables.forEach { payable ->
                                        outputStream.write(formatPayableForCsv(payable).toByteArray(Charsets.UTF_8))
                                    }
                                }
                            }
                            if (saved) {
                                Toast.makeText(context, "CSV exported to Downloads", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, "Failed to export CSV", Toast.LENGTH_SHORT).show()
                            }
                        } catch (_: Exception) {
                            Toast.makeText(context, "Failed to export CSV", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }

            val onPdfExport = {
                runExportWithStoragePermission {
                    coroutineScope.launch {
                        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
                        val filename = "payables_report_$timestamp.pdf"

                        try {
                            val saved = withContext(Dispatchers.IO) {
                                val payables = payableRepository.getAllPayablesList()
                                val pdfDocument = PdfDocument()
                                try {
                                    val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
                                    var page = pdfDocument.startPage(pageInfo)
                                    var canvas = page.canvas

                                    val titlePaint = Paint().apply {
                                        textSize = 24f
                                        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                                    }
                                    val headerPaint = Paint().apply {
                                        textSize = 14f
                                        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                                    }
                                    val bodyPaint = Paint().apply {
                                        textSize = 10f
                                    }

                                    var yPosition = 50f

                                    fun ensureSpace(needed: Float = 20f) {
                                        if (yPosition + needed > 800f) {
                                            pdfDocument.finishPage(page)
                                            page = pdfDocument.startPage(pageInfo)
                                            canvas = page.canvas
                                            yPosition = 50f
                                        }
                                    }

                                    fun drawSection(sectionTitle: String, items: List<com.app.payables.data.Payable>) {
                                        if (items.isEmpty()) return
                                        ensureSpace(35f)
                                        canvas.drawText("$sectionTitle (${items.size})", 50f, yPosition, headerPaint)
                                        yPosition += 20f
                                        items.forEach { payable ->
                                            formatPayableForPdf(payable).lines().forEach { line ->
                                                ensureSpace(15f)
                                                canvas.drawText(line, 50f, yPosition, bodyPaint)
                                                yPosition += 14f
                                            }
                                            yPosition += 6f
                                        }
                                        yPosition += 14f
                                    }

                                    canvas.drawText("Payables Export", 50f, yPosition, titlePaint)
                                    yPosition += 20f
                                    canvas.drawText(SimpleDateFormat("MMMM dd, yyyy", Locale.getDefault()).format(Date()), 50f, yPosition, bodyPaint)
                                    yPosition += 40f

                                    drawSection("Active", payables.filter { !it.isPaused && !it.isFinished })
                                    drawSection("Paused", payables.filter { it.isPaused })
                                    drawSection("Finished", payables.filter { it.isFinished })

                                    ensureSpace(30f)
                                    yPosition += 10f
                                    canvas.drawText("Total: ${payables.size} payables", 50f, yPosition, headerPaint)

                                    pdfDocument.finishPage(page)

                                    saveToDownloads(context, filename, "application/pdf") { output ->
                                        pdfDocument.writeTo(output)
                                    }
                                } finally {
                                    pdfDocument.close()
                                }
                            }

                            if (saved) {
                                Toast.makeText(context, "PDF exported to Downloads", Toast.LENGTH_SHORT).show()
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
                isLast = false
            )
            ExportOptionCard(
                title = "Excel Export",
                subtitle = "Download a .csv file",
                icon = {
                    Icon(Icons.Filled.GridOn, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                },
                onClick = { onExcelExport() },
                isFirst = false,
                isLast = false
            )
            ExportOptionCard(
                title = "PDF Export",
                subtitle = "Download a .pdf file",
                icon = {
                    Icon(Icons.Filled.PictureAsPdf, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                },
                onClick = { onPdfExport() },
                isFirst = false,
                isLast = true
            )
        }
    }
}

@Composable
private fun SectionHeader() {
    Text(
        text = "Local export",
        style = LocalDashboardTheme.current.sectionHeaderTextStyle,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(bottom = LocalAppDimensions.current.spacing.cardToHeader)
    )
}

@OptIn(ExperimentalMaterial3Api::class)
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
    val corners = when {
        isFirst -> RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 5.dp, bottomEnd = 5.dp)
        isLast -> RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp, bottomStart = 24.dp, bottomEnd = 24.dp)
        else -> RoundedCornerShape(5.dp)
    }

    Card(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 2.dp)
            .pressableCard(interactionSource = interaction),
        shape = corners,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.15f)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        interactionSource = interaction
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(LocalAppDimensions.current.spacing.card),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Leading icon badge
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f), RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center
            ) { icon() }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 16.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.padding(top = 4.dp)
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
    writer: (OutputStream) -> Unit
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

// Helper function to format payable data for CSV
private fun formatPayableForCsv(payable: com.app.payables.data.Payable): String {
    val status = getPayableStatus(payable)
    val billingDate = LocalDate.ofEpochDay(payable.billingDateMillis / com.app.payables.data.Payable.MILLIS_PER_DAY)
    val dueDate = com.app.payables.data.Payable.calculateNextDueDate(billingDate, payable.billingCycle)
    val dueDateFormatted = dueDate.format(DateTimeFormatter.ofPattern("MMM dd, yyyy"))
    val createdDateFormatted = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault()).format(Date(payable.createdAt))
    
    // Escape CSV fields by wrapping in quotes and escaping internal quotes
    fun escapeField(field: String): String {
        return "\"${field.replace("\"", "\"\"")}\""
    }
    
    return "${escapeField(payable.title)},${escapeField(payable.amount)},${escapeField(payable.currency)},${escapeField(dueDateFormatted)},${escapeField(payable.category)},${escapeField(payable.paymentMethod)},${escapeField(payable.billingCycle)},${escapeField(status)},${escapeField(payable.description)},${escapeField(payable.website)},${escapeField(payable.notes)},${escapeField(createdDateFormatted)}\n"
}

// Helper function to format payable data for PDF
private fun formatPayableForPdf(payable: com.app.payables.data.Payable): String {
    val billingDate = LocalDate.ofEpochDay(payable.billingDateMillis / com.app.payables.data.Payable.MILLIS_PER_DAY)
    val dueDate = com.app.payables.data.Payable.calculateNextDueDate(billingDate, payable.billingCycle)
    val dueDateFormatted = dueDate.format(DateTimeFormatter.ofPattern("MMM dd, yyyy"))
    
    var details = "${payable.title} - ${payable.amount} ${payable.currency} - Due: $dueDateFormatted - ${payable.category}"
    
    if (payable.description.isNotBlank()) {
        details += "\nDesc: ${payable.description}"
    }
    if (payable.website.isNotBlank()) {
        details += "\nWeb: ${payable.website}"
    }
    if (payable.notes.isNotBlank()) {
        details += "\nNotes: ${payable.notes}"
    }
    
    return details
}

// Helper function to get payable status
private fun getPayableStatus(payable: com.app.payables.data.Payable): String {
    return when {
        payable.isFinished -> "Finished"
        payable.isPaused -> "Paused"
        else -> "Active"
    }
}

@Preview(showBackground = true, heightDp = 1500)
@Composable
private fun BackupScreenPreview() {
    AppTheme {
        BackupScreen()
    }
}
