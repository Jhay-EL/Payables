package com.app.payables.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.RemoteViews
import androidx.annotation.LayoutRes
import com.app.payables.MainActivity
import com.app.payables.PayablesApplication
import com.app.payables.data.ExchangeRate
import com.app.payables.work.WidgetRefreshWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Shared base for all Payables AppWidgetProviders, handling single-pass `goAsync()`
 * coroutine updates and `ACTION_WIDGET_UPDATE` broadcasts consistently.
 */
abstract class BasePayableWidgetProvider : AppWidgetProvider() {

    @get:LayoutRes
    protected abstract val layoutResId: Int

    protected open val targetAspectRatio: Float? = null
    protected open val targetWidthDp: Float = 250f

    protected abstract fun setupPlaceholderClick(context: Context, views: RemoteViews)

    protected abstract suspend fun updateWithRealData(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
    )

    internal suspend fun refreshWidgets(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        if (appWidgetIds.isEmpty()) return
        WidgetUtils.withUpdateLock {
            for (appWidgetId in appWidgetIds) {
                updateWithRealData(context, appWidgetManager, appWidgetId)
            }
        }
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetRefreshWorker.syncSchedulingWithActiveWidgets(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        WidgetRefreshWorker.syncSchedulingWithActiveWidgets(context)
    }

    override fun onRestored(context: Context, oldWidgetIds: IntArray?, newWidgetIds: IntArray?) {
        super.onRestored(context, oldWidgetIds, newWidgetIds)
        WidgetRefreshWorker.syncSchedulingWithActiveWidgets(context)
        if ((newWidgetIds != null) && newWidgetIds.isNotEmpty()) {
            onUpdate(context, AppWidgetManager.getInstance(context), newWidgetIds)
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle?,
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        onUpdate(context, appWidgetManager, intArrayOf(appWidgetId))
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        if (appWidgetIds.isEmpty()) return
        WidgetRefreshWorker.syncSchedulingWithActiveWidgets(context)

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                refreshWidgets(context, appWidgetManager, appWidgetIds)
            } catch (t: Throwable) {
                Log.e("BasePayableWidget", "Failed updating widgets ${appWidgetIds.contentToString()}", t)
            } finally {
                pendingResult?.finish()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == WidgetUtils.ACTION_WIDGET_UPDATE) {
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val componentName = ComponentName(context, this::class.java)
            val existingIds = appWidgetManager.getAppWidgetIds(componentName)
            val extraId = intent.getIntExtra(
                AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID,
            )
            val targetIds = if (extraId != AppWidgetManager.INVALID_APPWIDGET_ID && extraId !in existingIds) {
                existingIds + extraId
            } else {
                existingIds
            }
            if (targetIds.isNotEmpty()) {
                onUpdate(context, appWidgetManager, targetIds)
            }
        }
    }

    protected fun buildPayableClickPendingIntent(
        context: Context,
        payableId: String?,
        extraKey: String,
        emptyRequestCode: Int,
    ): PendingIntent {
        val appIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            payableId?.let { id -> putExtra(extraKey, id) }
        }
        val requestCode = if (payableId != null) {
            ("${this::class.java.simpleName}:$payableId").hashCode()
        } else {
            emptyRequestCode
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            appIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    protected suspend fun updateNextDueWidget(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        extraPayableIdKey: String,
        emptyRequestCode: Int,
        bindData: (RemoteViews, WidgetUtils.NextDueSummary, Int) -> Unit,
    ) {
        val views = RemoteViews(context.packageName, layoutResId)
        try {
            val app = context.applicationContext as? PayablesApplication
            if (app == null) {
                setupPlaceholderClick(context, views)
                appWidgetManager.updateAppWidget(appWidgetId, views)
                return
            }

            val settings = app.settingsManager
            val textColor = runCatching { WidgetUtils.getResolvedTextColor(context, settings) }
                .onFailure { Log.e("BasePayableWidget", "Failed resolving text color", it) }
                .getOrDefault(android.graphics.Color.WHITE)
            runCatching {
                WidgetUtils.applyBackgroundStyling(
                    context = context,
                    views = views,
                    settings = settings,
                    targetAspectRatio = targetAspectRatio,
                    targetWidthDp = targetWidthDp,
                )
            }.onFailure { Log.e("BasePayableWidget", "Failed applying background styling", it) }

            val payables = app.database.payableDao().getActivePayablesList()
            val ratesByCode = app.database.exchangeRateDao().getAllRatesList().associateBy(ExchangeRate::currencyCode)
            val mainCurrency = settings.getDefaultCurrency()
            val summary = WidgetUtils.buildNextDueSummary(payables, mainCurrency, ratesByCode)

            val pendingIntent = buildPayableClickPendingIntent(
                context = context,
                payableId = summary.payable?.id,
                extraKey = extraPayableIdKey,
                emptyRequestCode = emptyRequestCode,
            )
            views.setOnClickPendingIntent(android.R.id.background, pendingIntent)
            bindData(views, summary, textColor)
            Log.d(
                "BasePayableWidget",
                "Updating ${this::class.java.simpleName} $appWidgetId: active=${payables.size}, next=${summary.payable?.title}, amount=${summary.formattedAmount}",
            )
            appWidgetManager.updateAppWidget(appWidgetId, views)
        } catch (t: Throwable) {
            Log.e("BasePayableWidget", "Failed updating ${this::class.java.simpleName} $appWidgetId", t)
        }
    }
}
