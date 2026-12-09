@file:Suppress("unused")

package com.app.payables.work

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.app.payables.PayablesApplication
import com.app.payables.data.CurrencyFetchResult
import com.app.payables.widget.WidgetUtils

/**
 * WorkManager worker for syncing exchange rates in the background.
 *
 * Runs periodically (every 48 hours) and skips network requests whenever cached rates are still
 * fresh, no foreign-currency payables exist, or an error/rate-limit cooldown is active.
 */
class ExchangeRateSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    companion object {
        private const val TAG = "ExchangeRateSyncWorker"
        const val WORK_NAME = "exchange_rate_sync"
    }

    override suspend fun doWork(): Result {
        Log.d(TAG, "Starting exchange rate sync")

        return try {
            val application = applicationContext as PayablesApplication
            val repository = application.currencyExchangeRepository
            val settingsManager = application.settingsManager

            val mainCurrency = settingsManager.getDefaultCurrency()
            Log.d(TAG, "Checking exchange rates for main currency: $mainCurrency")

            when (val result = repository.ensureRatesUpdatedDetailed(mainCurrency)) {
                null -> {
                    Log.d(TAG, "Exchange rate sync skipped (fresh cache, no foreign payables, or cooldown)")
                    Result.success()
                }
                is CurrencyFetchResult.Success -> {
                    WidgetUtils.notifyAllWidgetsUpdated(applicationContext)
                    Log.d(TAG, "Exchange rate sync completed successfully")
                    Result.success()
                }
                is CurrencyFetchResult.RateLimitExceeded -> {
                    Log.w(TAG, "Exchange rate sync hit 429 rate limit; deferring until next scheduled window")
                    Result.success()
                }
                is CurrencyFetchResult.MissingApiKey,
                is CurrencyFetchResult.InvalidApiKey,
                is CurrencyFetchResult.UnsupportedCurrency -> {
                    Log.w(TAG, "Exchange rate sync stopped due to permanent configuration error: $result")
                    Result.failure()
                }
                is CurrencyFetchResult.NetworkError,
                is CurrencyFetchResult.HttpError -> {
                    Log.w(TAG, "Exchange rate sync failed transiently ($result), will retry")
                    Result.retry()
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Exchange rate sync error", e)
            Result.failure()
        }
    }
}
