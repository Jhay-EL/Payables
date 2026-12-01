@file:Suppress("unused")

package com.app.payables.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.app.payables.MainActivity
import com.app.payables.PayablesApplication
import com.app.payables.R
import com.app.payables.data.Payable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.temporal.ChronoUnit

class PayableWidgetProvider2x2 : AppWidgetProvider() {

    companion object {
        const val EXTRA_PAYABLE_ID = "widget_payable_id"
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (appWidgetId in appWidgetIds) {
            val views = RemoteViews(context.packageName, R.layout.widget_payables_2x2)
            setupClickIntent(context, views, null)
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
            val componentName = ComponentName(context, PayableWidgetProvider2x2::class.java)
            val appWidgetIds = appWidgetManager.getAppWidgetIds(componentName)
            onUpdate(context, appWidgetManager, appWidgetIds)
        }
    }

    private fun setupClickIntent(context: Context, views: RemoteViews, payableId: String?) {
        val appIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (payableId != null) {
                putExtra(EXTRA_PAYABLE_ID, payableId)
            }
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            payableId?.hashCode() ?: 0,
            appIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_root, pendingIntent)
    }

    private suspend fun updateWithRealData(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
        val views = RemoteViews(context.packageName, R.layout.widget_payables_2x2)

        try {
            val app = context.applicationContext as? PayablesApplication
            if (app == null) {
                appWidgetManager.updateAppWidget(appWidgetId, views)
                return
            }

            val dao = app.database.payableDao()
            val settings = app.settingsManager

            applyWidgetStyling(context, views, settings)

            val payables = dao.getActivePayablesList()
            val today = LocalDate.now()

            val nextDue = payables.minByOrNull {
                Payable.calculateNextDueDate(
                    LocalDate.ofEpochDay(it.billingDateMillis / Payable.MILLIS_PER_DAY),
                    it.billingCycle
                ).toEpochDay()
            }

            if (nextDue != null) {
                val dueDate = Payable.calculateNextDueDate(
                    LocalDate.ofEpochDay(nextDue.billingDateMillis / Payable.MILLIS_PER_DAY),
                    nextDue.billingCycle
                )
                val daysUntil = ChronoUnit.DAYS.between(today, dueDate)
                val currencySymbol = WidgetUtils.getCurrencySymbol(nextDue.currency)

                setupClickIntent(context, views, nextDue.id)

                views.setTextViewText(R.id.text_amount, "$currencySymbol ${nextDue.amount}")
                views.setTextViewText(R.id.text_title, nextDue.title)
                views.setTextViewText(R.id.text_due_date, WidgetUtils.formatDueText(daysUntil, capitalizeUnit = true))
            } else {
                val mainCurrency = settings.getDefaultCurrency()
                setupClickIntent(context, views, null)
                views.setTextViewText(R.id.text_amount, "${WidgetUtils.getCurrencySymbol(mainCurrency)} 0.00")
                views.setTextViewText(R.id.text_title, "No Payables")
                views.setTextViewText(R.id.text_due_date, "")
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        appWidgetManager.updateAppWidget(appWidgetId, views)
    }

    private fun applyWidgetStyling(context: Context, views: RemoteViews, settings: com.app.payables.util.SettingsManager) {
        val textColor = WidgetUtils.getResolvedTextColor(settings)
        views.setTextColor(R.id.text_amount, textColor)
        views.setTextColor(R.id.text_title, textColor)
        views.setTextColor(R.id.text_due_date, WidgetUtils.withAlpha(textColor, 0xCC))

        WidgetUtils.applyBackgroundStyling(context, views, settings)
    }
}
