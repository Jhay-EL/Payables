@file:Suppress("unused")

package com.app.payables.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import com.app.payables.MainActivity
import com.app.payables.PayablesApplication
import com.app.payables.R
import com.app.payables.data.Category
import com.app.payables.data.ExchangeRate

class PayableWidgetProvider : BasePayableWidgetProvider() {

    companion object {
        private const val MAX_COLLECTION_ITEMS = 50
        private const val WIDGET_CLICK_REQUEST_CODE = 4
        private const val ITEM_CLICK_REQUEST_CODE = 401
    }

    override val layoutResId: Int = R.layout.widget_payables
    override val targetAspectRatio: Float = 2f
    override val targetWidthDp: Float = 250f

    override fun setupPlaceholderClick(context: Context, views: RemoteViews) {
        setupClickIntent(context, views)
    }

    private fun setupClickIntent(context: Context, views: RemoteViews) {
        val appIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("widget_show_all_payables", true)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            WIDGET_CLICK_REQUEST_CODE,
            appIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        views.setOnClickPendingIntent(android.R.id.background, pendingIntent)
    }

    private fun setupItemClickTemplate(context: Context, views: RemoteViews) {
        val templateIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val mutabilityFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_MUTABLE
        } else {
            0
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            ITEM_CLICK_REQUEST_CODE,
            templateIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or mutabilityFlag,
        )
        views.setPendingIntentTemplate(R.id.list_payables, pendingIntent)
    }

    override suspend fun updateWithRealData(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
    ) {
        val views = RemoteViews(context.packageName, R.layout.widget_payables)
        setupClickIntent(context, views)
        var shouldNotifyLegacyList = false

        try {
            val app = context.applicationContext as? PayablesApplication
            if (app == null) {
                appWidgetManager.updateAppWidget(appWidgetId, views)
                return
            }

            val dao = app.database.payableDao()
            val categoryDao = app.database.categoryDao()
            val ratesByCode = app.database.exchangeRateDao().getAllRatesList().associateBy(ExchangeRate::currencyCode)
            val settings = app.settingsManager
            val textColor = runCatching { WidgetUtils.getResolvedTextColor(context, settings) }
                .onFailure { Log.e("PayableWidgetProvider", "Failed resolving text color", it) }
                .getOrDefault(android.graphics.Color.WHITE)

            runCatching { applyWidgetStyling(context, views, settings, textColor) }
                .onFailure { Log.e("PayableWidgetProvider", "Failed applying widget styling", it) }

            val payables = dao.getActivePayablesList()
            val categoryColorsByName = categoryDao.getAllCategoriesList().associateBy(Category::name, Category::colorValue)
            val mainCurrency = settings.getDefaultCurrency()
            val showTomorrow = settings.getWidgetShowTomorrow()
            val payablesFilter = settings.getWidgetPayablesFilter()
            val (formattedAmount, primaryLabel, count, countLabel, upcomingPayables) = WidgetUtils.buildFourByTwoSummary(
                payables = payables,
                mainCurrency = mainCurrency,
                ratesByCode = ratesByCode,
                showTomorrow = showTomorrow,
                payablesFilter = payablesFilter,
                context = context,
            )

            views.setTextViewText(R.id.text_total_amount, formattedAmount)
            views.setTextViewText(R.id.text_total_label, primaryLabel)
            views.setTextViewText(R.id.text_count, count.toString())
            views.setTextViewText(R.id.text_count_label, countLabel)

            val showCount = settings.getWidgetShowCount()
            views.setViewVisibility(R.id.text_count, if (showCount) View.VISIBLE else View.INVISIBLE)
            views.setViewVisibility(R.id.text_count_label, if (showCount) View.VISIBLE else View.INVISIBLE)

            val showUpcoming = settings.getWidgetShowUpcoming()
            if (showUpcoming) {
                views.setViewVisibility(R.id.list_payables, View.VISIBLE)
                runCatching { setupItemClickTemplate(context, views) }
                    .onFailure { Log.e("PayableWidgetProvider", "Failed setting item click template", it) }
                var populatedCollection = false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    populatedCollection = runCatching {
                        val itemsBuilder = RemoteViews.RemoteCollectionItems.Builder()
                            .setHasStableIds(true)
                            .setViewTypeCount(1)
                        upcomingPayables.take(MAX_COLLECTION_ITEMS).forEachIndexed { index, (payable, dueDate) ->
                            val itemViews = WidgetUtils.buildUpcomingItemRemoteViews(
                                context = context,
                                payable = payable,
                                dueDate = dueDate,
                                textColor = textColor,
                                categoryColorsByName = categoryColorsByName,
                            )
                            itemsBuilder.addItem(index.toLong(), itemViews)
                        }
                        views.setRemoteAdapter(R.id.list_payables, itemsBuilder.build())
                        true
                    }.onFailure {
                        Log.e("PayableWidgetProvider", "RemoteCollectionItems failed, falling back to RemoteViewsService", it)
                    }.getOrDefault(false)
                }
                if (!populatedCollection) {
                    @Suppress("DEPRECATION")
                    val intent = Intent(context, PayableWidgetListService::class.java)
                    @Suppress("DEPRECATION")
                    views.setRemoteAdapter(R.id.list_payables, intent)
                    shouldNotifyLegacyList = true
                }
                views.setEmptyView(R.id.list_payables, R.id.text_empty)
                views.setViewVisibility(
                    R.id.text_empty,
                    if (upcomingPayables.isEmpty()) View.VISIBLE else View.GONE,
                )
            } else {
                views.setViewVisibility(R.id.list_payables, View.GONE)
                views.setViewVisibility(R.id.text_empty, View.GONE)
            }

            Log.d(
                "PayableWidgetProvider",
                "Updating widget $appWidgetId: active=${payables.size}, upcoming=${upcomingPayables.size}, total=$formattedAmount",
            )
            appWidgetManager.updateAppWidget(appWidgetId, views)
            if (shouldNotifyLegacyList) {
                @Suppress("DEPRECATION")
                appWidgetManager.notifyAppWidgetViewDataChanged(appWidgetId, R.id.list_payables)
            }
        } catch (t: Throwable) {
            Log.e("PayableWidgetProvider", "Failed updating widget $appWidgetId", t)
        }
    }

    private fun applyWidgetStyling(
        context: Context,
        views: RemoteViews,
        settings: com.app.payables.util.SettingsManager,
        textColor: Int,
    ) {
        val secondaryColor = WidgetUtils.withAlpha(textColor, 0xCC)

        views.setTextColor(R.id.text_total_amount, textColor)
        views.setTextColor(R.id.text_count, textColor)
        views.setTextColor(R.id.text_total_label, secondaryColor)
        views.setTextColor(R.id.text_count_label, secondaryColor)
        views.setTextColor(R.id.text_empty, secondaryColor)

        WidgetUtils.applyBackgroundStyling(
            context = context,
            views = views,
            settings = settings,
            targetAspectRatio = targetAspectRatio,
            targetWidthDp = targetWidthDp,
        )
    }
}
