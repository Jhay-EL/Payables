@file:Suppress("unused")

package com.app.payables.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.widget.RemoteViews
import com.app.payables.R
import com.app.payables.util.AppLanguageManager

class PayableWidgetProvider2x1 : BasePayableWidgetProvider() {

    companion object {
        const val EXTRA_PAYABLE_ID = WidgetUtils.EXTRA_PAYABLE_ID
        private const val EMPTY_REQUEST_CODE = 201
    }

    override val layoutResId: Int = R.layout.widget_payables_2x1
    override val targetAspectRatio: Float = 2f
    override val targetWidthDp: Float = 110f

    override fun setupPlaceholderClick(context: Context, views: RemoteViews) {
        val pendingIntent = buildPayableClickPendingIntent(
            context = context,
            payableId = null,
            extraKey = EXTRA_PAYABLE_ID,
            emptyRequestCode = EMPTY_REQUEST_CODE,
        )
        views.setOnClickPendingIntent(android.R.id.background, pendingIntent)
    }

    override suspend fun updateWithRealData(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
    ) {
        updateNextDueWidget(
            context = context,
            appWidgetManager = appWidgetManager,
            appWidgetId = appWidgetId,
            extraPayableIdKey = EXTRA_PAYABLE_ID,
            emptyRequestCode = EMPTY_REQUEST_CODE,
        ) { views, (payable, _, daysUntil, formattedAmount), textColor ->
            views.setTextColor(R.id.text_label, WidgetUtils.withAlpha(textColor, 0xCC))
            views.setTextColor(R.id.text_amount, textColor)

            views.setTextViewText(R.id.text_amount, formattedAmount)
            if ((payable != null) && (daysUntil != null)) {
                views.setTextViewText(
                    R.id.text_label,
                    WidgetUtils.formatDueText(daysUntil, withDuePrefix = true, context = context),
                )
            } else {
                views.setTextViewText(
                    R.id.text_label,
                    AppLanguageManager.localizedContext(context).getString(R.string.widget_ui_no_payables),
                )
            }
        }
    }
}
