@file:Suppress("unused")

package com.app.payables.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.app.payables.MainActivity
import com.app.payables.PayablesApplication
import com.app.payables.R
import com.app.payables.data.Payable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

class PayableWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (appWidgetId in appWidgetIds) {
            val views = RemoteViews(context.packageName, R.layout.widget_payables)
            setupClickIntent(context, views)
            appWidgetManager.updateAppWidget(appWidgetId, views)

            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    updateWithRealData(context, appWidgetManager, appWidgetId)
                } catch (e: Exception) {
                    e.printStackTrace()
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == "com.app.payables.ACTION_WIDGET_UPDATE") {
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val componentName = ComponentName(context, PayableWidgetProvider::class.java)
            val appWidgetIds = appWidgetManager.getAppWidgetIds(componentName)
            onUpdate(context, appWidgetManager, appWidgetIds)
        }
    }

    private fun setupClickIntent(context: Context, views: RemoteViews) {
        val appIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("widget_show_all_payables", true)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            4,
            appIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_root, pendingIntent)
    }

    private suspend fun updateWithRealData(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
        val views = RemoteViews(context.packageName, R.layout.widget_payables)
        setupClickIntent(context, views)

        try {
            val app = context.applicationContext as? PayablesApplication
            if (app == null) {
                appWidgetManager.updateAppWidget(appWidgetId, views)
                return
            }

            val dao = app.database.payableDao()
            val ratesByCode = app.database.exchangeRateDao().getAllRatesList().associateBy { it.currencyCode }
            val settings = app.settingsManager

            applyWidgetStyling(context, views, settings)

            val payables = dao.getActivePayablesList()
            val today = LocalDate.now()
            val mainCurrency = settings.getDefaultCurrency()
            val currencySymbol = WidgetUtils.getCurrencySymbol(mainCurrency)

            val sortedPayables = payables.sortedBy {
                Payable.calculateNextDueDate(
                    LocalDate.ofEpochDay(it.billingDateMillis / Payable.MILLIS_PER_DAY),
                    it.billingCycle
                ).toEpochDay()
            }

            val showTomorrow = settings.getWidgetShowTomorrow()
            val nextDue = sortedPayables.firstOrNull()

            if (showTomorrow && nextDue != null) {
                val amount = WidgetUtils.convertPayableAmount(nextDue, mainCurrency, ratesByCode)
                views.setTextViewText(R.id.text_total_amount, "$currencySymbol ${String.format(Locale.getDefault(), "%.2f", amount)}")
                views.setTextViewText(R.id.text_total_label, "Next Due")
                views.setTextViewText(R.id.text_count, payables.size.toString())
                views.setTextViewText(R.id.text_count_label, "Total Active")
            } else {
                val monthEnd = today.plusMonths(1)
                val thisMonthPayables = payables.filter {
                    val dueDate = Payable.calculateNextDueDate(
                        LocalDate.ofEpochDay(it.billingDateMillis / Payable.MILLIS_PER_DAY),
                        it.billingCycle
                    )
                    !dueDate.isBefore(today) && dueDate.isBefore(monthEnd)
                }

                val totalThisMonth = thisMonthPayables.sumOf {
                    WidgetUtils.convertPayableAmount(it, mainCurrency, ratesByCode)
                }
                val monthName = today.month.getDisplayName(TextStyle.FULL, Locale.getDefault())

                views.setTextViewText(R.id.text_total_amount, "$currencySymbol ${String.format(Locale.getDefault(), "%.2f", totalThisMonth)}")
                views.setTextViewText(R.id.text_total_label, "$monthName ${today.year}")
                views.setTextViewText(R.id.text_count, thisMonthPayables.size.toString())
                views.setTextViewText(R.id.text_count_label, "Due Soon")
            }

            val showCount = settings.getWidgetShowCount()
            views.setViewVisibility(R.id.text_count, if (showCount) View.VISIBLE else View.INVISIBLE)
            views.setViewVisibility(R.id.text_count_label, if (showCount) View.VISIBLE else View.INVISIBLE)

            val showUpcoming = settings.getWidgetShowUpcoming()
            views.setViewVisibility(R.id.list_payables, if (showUpcoming) View.VISIBLE else View.GONE)

            val intent = Intent(context, PayableWidgetListService::class.java)
            views.setRemoteAdapter(R.id.list_payables, intent)
            views.setEmptyView(R.id.list_payables, R.id.text_empty)
            views.setViewVisibility(R.id.text_empty, if (payables.isEmpty() && showUpcoming) View.VISIBLE else View.GONE)
        } catch (e: Exception) {
            e.printStackTrace()
        }

        appWidgetManager.notifyAppWidgetViewDataChanged(appWidgetId, R.id.list_payables)
        appWidgetManager.updateAppWidget(appWidgetId, views)
    }

    private fun applyWidgetStyling(context: Context, views: RemoteViews, settings: com.app.payables.util.SettingsManager) {
        val textColor = WidgetUtils.getResolvedTextColor(settings)
        val secondaryColor = WidgetUtils.withAlpha(textColor, 0xCC)

        views.setTextColor(R.id.text_total_amount, textColor)
        views.setTextColor(R.id.text_count, textColor)
        views.setTextColor(R.id.text_total_label, secondaryColor)
        views.setTextColor(R.id.text_count_label, secondaryColor)
        views.setTextColor(R.id.text_empty, secondaryColor)

        WidgetUtils.applyBackgroundStyling(context, views, settings)
    }
}
