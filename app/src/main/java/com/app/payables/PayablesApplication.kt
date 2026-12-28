@file:Suppress("unused")

package com.app.payables

import android.app.Application
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.SvgDecoder
import com.app.payables.api.AgentPendingPayableStore
import com.app.payables.api.PayablesQueryService
import com.app.payables.data.AiSubscriptionAdvisorService
import com.app.payables.data.ApiUsageTracker
import com.app.payables.data.AppDatabase
import com.app.payables.data.CategoryRepository
import com.app.payables.data.CurrencyApiService
import com.app.payables.data.CurrencyExchangeRepository
import com.app.payables.data.CustomPaymentMethodRepository
import com.app.payables.data.GeminiNanoSubscriptionService
import com.app.payables.data.GeminiSubscriptionService
import com.app.payables.data.GmailOAuthScannerClient
import com.app.payables.data.ImapEmailScannerClient
import com.app.payables.data.LocalLlmSubscriptionService
import com.app.payables.data.NanoAvailability
import com.app.payables.data.OutlookOAuthScannerClient
import com.app.payables.data.PayableRepository
import com.app.payables.data.PriceIncreaseAlertStore
import com.app.payables.data.PriceIncreaseNewsClient
import com.app.payables.data.PriceIncreaseTrackerService
import com.app.payables.data.SharedPreferencesApiUsageStorage
import com.app.payables.data.TheSVGCatalogService
import com.app.payables.util.AppLockSessionManager
import com.app.payables.util.AppShortcutManager
import com.app.payables.util.GoogleDriveManager
import com.app.payables.util.SettingsManager
import com.app.payables.work.AiSummaryNotificationWorker
import com.app.payables.work.CloudBackupSyncWorker
import com.app.payables.work.ExchangeRateSyncWorker
import com.app.payables.work.PayableStatusWorker
import com.app.payables.work.PriceIncreaseScanWorker
import com.app.payables.work.WidgetRefreshWorker
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class PayablesApplication : Application(), ImageLoaderFactory {
    
    // Database instance
    val database by lazy { AppDatabase.getDatabase(this) }
    
    // API Usage Tracker & API Services
    val apiUsageTracker by lazy { ApiUsageTracker(SharedPreferencesApiUsageStorage(this)) }
    val currencyApiService by lazy { CurrencyApiService(usageTracker = apiUsageTracker) }
    val geminiSubscriptionService by lazy { GeminiSubscriptionService(usageTracker = apiUsageTracker) }
    val geminiNanoSubscriptionService by lazy { GeminiNanoSubscriptionService() }
    val localLlmSubscriptionService by lazy { LocalLlmSubscriptionService(this) }
    val aiSubscriptionAdvisorService by lazy {
        AiSubscriptionAdvisorService(
            cloudService = geminiSubscriptionService,
            nanoService = geminiNanoSubscriptionService,
            localLlmService = localLlmSubscriptionService,
        )
    }
    val priceIncreaseNewsClient by lazy { PriceIncreaseNewsClient() }
    val priceIncreaseAlertStore by lazy { PriceIncreaseAlertStore(settingsManager) }
    val priceIncreaseTrackerService by lazy {
        PriceIncreaseTrackerService(
            newsClient = priceIncreaseNewsClient,
            cloudService = geminiSubscriptionService,
            nanoService = geminiNanoSubscriptionService,
            alertStore = priceIncreaseAlertStore,
            localLlmService = localLlmSubscriptionService,
        )
    }
    val imapEmailScannerClient by lazy { ImapEmailScannerClient() }
    val gmailOAuthScannerClient by lazy { GmailOAuthScannerClient(this) }
    val outlookOAuthScannerClient by lazy { OutlookOAuthScannerClient() }
    val agentPendingPayableStore by lazy {
        AgentPendingPayableStore(settingsManager)
    }
    val payablesQueryService by lazy {
        PayablesQueryService(
            payableRepository = payableRepository,
            categoryRepository = categoryRepository,
            currencyExchangeRepository = currencyExchangeRepository,
            settingsManager = settingsManager,
            pendingPayableStore = agentPendingPayableStore,
        )
    }
    
    // Repository instances
    val categoryRepository by lazy { CategoryRepository(database.categoryDao(), this, database.payableDao(), database) }
    val payableRepository by lazy { PayableRepository(database.payableDao(), this) }
    val customPaymentMethodRepository by lazy { CustomPaymentMethodRepository(database.customPaymentMethodDao(), this, database.payableDao()) }
    val currencyExchangeRepository by lazy {
        CurrencyExchangeRepository(
            exchangeRateDao = database.exchangeRateDao(),
            apiService = currencyApiService,
            settingsManager = settingsManager,
            hasForeignPayablesProvider = { mainCurrency ->
                database.payableDao().hasForeignCurrencyPayables(mainCurrency)
            },
        )
    }
    
    // Utility managers
    val settingsManager by lazy { SettingsManager(this) }
    val theSvgCatalogService by lazy { TheSVGCatalogService(this, settingsManager) }
    val appLockSessionManager by lazy { AppLockSessionManager() }
    val googleDriveManager by lazy { GoogleDriveManager(this) }
    
    // Application-scoped coroutine scope for long-running operations
    // Uses SupervisorJob so one failed coroutine doesn't cancel all others
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val defaultAiEngineMutex = Mutex()

    override fun onCreate() {
        super.onCreate()
        setupRecurringWork()
        applicationScope.launch(Dispatchers.IO) {
            resolveDefaultAiEngineIfNeeded()
            AppShortcutManager.syncShortcuts(this@PayablesApplication)
        }
    }

    /**
     * On fresh install (when no AI engine preference has been saved yet), defaults to
     * On-Device Gemini Nano if supported by the device, or Cloud (API Key) otherwise.
     */
    suspend fun resolveDefaultAiEngineIfNeeded() = withContext(Dispatchers.IO) {
        defaultAiEngineMutex.withLock {
            if (settingsManager.hasExplicitAiEngineSelection()) return@withLock
            val defaultEngine = if (settingsManager.hasGeminiApiKey()) {
                SettingsManager.AI_ENGINE_CLOUD
            } else {
                val status = geminiNanoSubscriptionService.checkAvailability()
                if (status !is NanoAvailability.Unavailable) {
                    SettingsManager.AI_ENGINE_ON_DEVICE
                } else {
                    SettingsManager.AI_ENGINE_CLOUD
                }
            }
            if (!settingsManager.hasExplicitAiEngineSelection()) {
                settingsManager.setEmailScannerAiEngine(defaultEngine)
            }
        }
    }

    private fun setupRecurringWork() {
        // Payable status worker - runs daily, no network required
        val payableStatusRequest = PeriodicWorkRequestBuilder<PayableStatusWorker>(1, TimeUnit.DAYS)
            .build()

        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "payable-status-worker",
            ExistingPeriodicWorkPolicy.KEEP,
            payableStatusRequest,
        )
        
        // Exchange rate sync worker - runs every 48 hours, requires network, skips when fresh or single-currency
        val exchangeRateConstraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
            
        val exchangeRateSyncRequest = PeriodicWorkRequestBuilder<ExchangeRateSyncWorker>(
            48, TimeUnit.HOURS,
        )
            .setConstraints(exchangeRateConstraints)
            .setInitialDelay(12, TimeUnit.HOURS)
            .build()
            
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            ExchangeRateSyncWorker.WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            exchangeRateSyncRequest,
        )
        
        // Cloud backup sync worker - runs daily by default, requires network
        // Actual frequency is checked inside the worker based on user settings
        val cloudBackupConstraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
            
        val cloudBackupRequest = PeriodicWorkRequestBuilder<CloudBackupSyncWorker>(
            24, TimeUnit.HOURS,
        )
            .setConstraints(cloudBackupConstraints)
            .setInitialDelay(5, TimeUnit.MINUTES)
            .build()
            
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            CloudBackupSyncWorker.WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            cloudBackupRequest,
        )

        WidgetRefreshWorker.syncSchedulingWithActiveWidgets(this)
        AiSummaryNotificationWorker.syncScheduling(this)
        PriceIncreaseScanWorker.syncScheduling(this)
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .components {
                add(SvgDecoder.Factory())
            }
            .build()
    }
}
