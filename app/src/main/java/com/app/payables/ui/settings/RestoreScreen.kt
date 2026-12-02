@file:Suppress("AssignedValueIsNeverRead")

package com.app.payables.ui.settings

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Code
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.tooling.preview.Preview
import com.app.payables.PayablesApplication
import com.app.payables.data.BackupData
import com.app.payables.theme.*
import com.app.payables.util.GoogleDriveManager
import com.app.payables.util.IconBackupHelper
import com.google.gson.Gson
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.InputStreamReader
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import com.app.payables.data.Category
import com.app.payables.data.CategoryRepository
import com.app.payables.data.CustomPaymentMethod
import com.app.payables.data.CustomPaymentMethodRepository
import com.app.payables.data.Payable
import com.app.payables.data.PayableRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RestoreScreen(
    onBack: () -> Unit = {},
) {
    val dims = LocalAppDimensions.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val application = context.applicationContext as PayablesApplication
    val payableRepository = application.payableRepository
    val categoryRepository = application.categoryRepository
    val customPaymentMethodRepository = application.customPaymentMethodRepository
    val googleDriveManager = remember { GoogleDriveManager(context) }

    var pendingConflict by remember { mutableStateOf<RestoreConflict?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            pendingConflict?.decision?.complete(false)
            pendingConflict = null
        }
    }

    suspend fun askConflictOverwrite(item: Any): Boolean {
        val decision = CompletableDeferred<Boolean>()
        pendingConflict = RestoreConflict(item, decision)
        return try {
            decision.await()
        } finally {
            if (pendingConflict?.decision === decision) {
                pendingConflict = null
            }
        }
    }
    val titleState = rememberCollapsingTitleState()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())

    // Google Sign-In state
    var isSignedIn by remember { mutableStateOf(googleDriveManager.isSignedIn()) }
    var signedInEmail by remember { mutableStateOf(googleDriveManager.getSignedInEmail()) }
    var isRestoring by remember { mutableStateOf(false) }
    var lastBackupInfo by remember { mutableStateOf<GoogleDriveManager.BackupInfo?>(null) }

    // Load backup info when signed in
    LaunchedEffect(isSignedIn) {
        lastBackupInfo = if (isSignedIn) {
            googleDriveManager.getBackupInfo()
        } else {
            null
        }
    }

    val signInLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        // Google Sign-In can succeed regardless of result code, check the intent data
        coroutineScope.launch {
            when (val signInResult = googleDriveManager.handleSignInResult(result.data)) {
                is GoogleDriveManager.SignInResult.Success -> {
                    isSignedIn = true
                    signedInEmail = signInResult.account.email
                    lastBackupInfo = googleDriveManager.getBackupInfo()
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
            AppCollapsingTopBar(
                title = "Restore",
                topBarAlpha = titleState.topBarAlpha,
                scrollBehavior = scrollBehavior,
                onBack = onBack,
            )
        }
    ) { paddingValues ->
        val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val contentPadding = PaddingValues(
            start = dims.spacing.md,
            end = dims.spacing.md,
            top = dims.spacing.default,
            bottom = bottomInset + dims.spacing.navBarContentBottomMargin
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(contentPadding)
                .verticalScroll(rememberScrollState())
        ) {
            AppHeroTitle(
                text = "Restore",
                state = titleState,
            )

            Text(
                text = "Restore your payables data from Google Drive or a local .JSON file.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = dims.spacing.section)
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
                        .padding(dims.spacing.card),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AppIconBadge(
                        backgroundColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = ICON_BADGE_ALPHA),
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
                            text = signedInEmail ?: "Sign in to restore from cloud",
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
                                    lastBackupInfo = null
                                    Toast.makeText(context, "Signed out", Toast.LENGTH_SHORT).show()
                                }
                            },
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Text("Sign out")
                        }
                    } else {
                        Button(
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

            // Cloud Restore Card
            val onCloudRestore = {
                if (isSignedIn && !isRestoring && lastBackupInfo != null) {
                    isRestoring = true
                    coroutineScope.launch {
                        try {
                            val json = googleDriveManager.downloadBackup()
                            if (json != null) {
                                val backupData = withContext(Dispatchers.IO) {
                                    Gson().fromJson(json, BackupData::class.java)
                                }
                                if (backupData == null) {
                                    Toast.makeText(context, "Invalid backup file", Toast.LENGTH_SHORT).show()
                                } else {
                                    performBackupRestore(
                                        context = context,
                                        backupData = backupData,
                                        payableRepository = payableRepository,
                                        categoryRepository = categoryRepository,
                                        customPaymentMethodRepository = customPaymentMethodRepository,
                                        onConflict = ::askConflictOverwrite
                                    )
                                    Toast.makeText(context, "Restore completed from Google Drive", Toast.LENGTH_SHORT).show()
                                }
                            } else {
                                Toast.makeText(context, "No backup found on Google Drive", Toast.LENGTH_SHORT).show()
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
                subtitle = if (lastBackupInfo != null) {
                    "Last backup: ${SimpleDateFormat("MMM dd, yyyy HH:mm", platformLocale).format(Date(lastBackupInfo!!.modifiedTime))}"
                } else if (isSignedIn) {
                    "No backups found"
                } else {
                    "Sign in to see available backups"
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
                onClick = { onCloudRestore() },
                isFirst = false,
                isLast = true,
                enabled = isSignedIn && !isRestoring && lastBackupInfo != null
            )

            Spacer(modifier = Modifier.height(dims.spacing.section))

            // ===== Local Restore Section =====
            SectionHeader()

            val filePicker = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument(),
                onResult = { uri ->
                    uri?.let {
                        coroutineScope.launch {
                            try {
                                val backupData = withContext(Dispatchers.IO) {
                                    context.contentResolver.openInputStream(uri)?.use { inputStream ->
                                        BufferedReader(InputStreamReader(inputStream)).use { reader ->
                                            val json = reader.readText()
                                            Gson().fromJson(json, BackupData::class.java)
                                        }
                                    }
                                }
                                if (backupData == null) {
                                    Toast.makeText(context, "Failed to restore backup", Toast.LENGTH_SHORT).show()
                                    return@launch
                                }
                                performBackupRestore(
                                    context = context,
                                    backupData = backupData,
                                    payableRepository = payableRepository,
                                    categoryRepository = categoryRepository,
                                    customPaymentMethodRepository = customPaymentMethodRepository,
                                    onConflict = ::askConflictOverwrite
                                )
                                Toast.makeText(context, "Restore completed - notifications scheduled", Toast.LENGTH_SHORT).show()
                            } catch (_: Exception) {
                                Toast.makeText(context, "Failed to restore backup", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
            )

            RestoreOptionCard(
                title = "JSON Restore",
                subtitle = "Select a .json file",
                icon = {
                    Icon(Icons.Filled.Code, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                },
                onClick = { filePicker.launch(arrayOf("application/json")) },
                isFirst = true,
                isLast = true
            )

            pendingConflict?.let { activeConflict ->
                val conflictLabel = when (val item = activeConflict.item) {
                    is Payable -> "payable \"${item.title}\""
                    is Category -> "category \"${item.name}\""
                    is CustomPaymentMethod -> "payment method \"${item.name}\""
                    else -> "item"
                }
                AlertDialog(
                    onDismissRequest = {
                        activeConflict.decision.complete(false)
                        pendingConflict = null
                    },
                    title = { Text("Conflict Detected") },
                    text = { Text("A $conflictLabel with the same ID already exists. Overwrite?") },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                activeConflict.decision.complete(true)
                                pendingConflict = null
                            },
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Text("Overwrite")
                        }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = {
                                activeConflict.decision.complete(false)
                                pendingConflict = null
                            },
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Text("Skip")
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun SectionHeader() {
    AppSectionHeader(text = "Local restore")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RestoreOptionCard(
    title: String,
    subtitle: String,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
    isFirst: Boolean,
    isLast: Boolean,
    enabled: Boolean = true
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
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIconBadge(
                backgroundColor = MaterialTheme.colorScheme.primaryContainer,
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

private data class RestoreConflict(
    val item: Any,
    val decision: CompletableDeferred<Boolean>
)

private suspend fun performBackupRestore(
    context: android.content.Context,
    backupData: BackupData,
    payableRepository: PayableRepository,
    categoryRepository: CategoryRepository,
    customPaymentMethodRepository: CustomPaymentMethodRepository,
    onConflict: suspend (Any) -> Boolean
) {
    for (payable in backupData.payables) {
        val existing = payableRepository.getPayableById(payable.id)
        if (existing != null) {
            if (onConflict(payable)) {
                payableRepository.updatePayable(payable)
            }
        } else {
            payableRepository.insertPayable(payable)
        }
    }
    for (category in backupData.categories) {
        val existing = categoryRepository.getCategoryById(category.id)
        if (existing != null) {
            if (existing.isDefault || onConflict(category)) {
                categoryRepository.updateCategory(category)
            }
        } else {
            categoryRepository.insertCategory(category.toCategoryData())
        }
    }
    for (paymentMethod in backupData.customPaymentMethods) {
        val existing = customPaymentMethodRepository.getCustomPaymentMethodById(paymentMethod.id)
        if (existing != null) {
            if (onConflict(paymentMethod)) {
                customPaymentMethodRepository.updateCustomPaymentMethod(paymentMethod)
            }
        } else {
            customPaymentMethodRepository.insertCustomPaymentMethod(paymentMethod)
        }
    }

    withContext(Dispatchers.IO) {
        IconBackupHelper.restoreIconFiles(
            context,
            backupData.iconFiles,
            backupData.importedIconsList
        )
    }

    payableRepository.rescheduleAllAlarms()
    com.app.payables.widget.WidgetUtils.notifyAllWidgetsUpdated(context)
}

@Preview(showBackground = true, heightDp = 1500)
@Composable
private fun RestoreScreenPreview() {
    AppTheme {
        RestoreScreen()
    }
}
