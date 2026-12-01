package com.app.payables.widget

import android.content.Context
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import com.app.payables.PayablesApplication
import com.app.payables.R
import com.app.payables.data.Payable
import com.app.payables.util.storedColorToArgb
import kotlinx.coroutines.runBlocking
import java.time.LocalDate
import java.time.temporal.ChronoUnit

class PayableWidgetListFactory(private val context: Context) : RemoteViewsService.RemoteViewsFactory {

    private var payables: List<Pair<Payable, LocalDate>> = emptyList()

    override fun onCreate() {
        // No-op
    }

    override fun onDataSetChanged() {
        val app = context.applicationContext as? PayablesApplication ?: return
        val dao = app.database.payableDao()
        val showAllActive = app.settingsManager.getWidgetShowTomorrow()

        runBlocking {
            try {
                val allPayables = dao.getActivePayablesList()
                val today = LocalDate.now()
                val monthEnd = today.plusMonths(1)

                payables = allPayables.mapNotNull { payable ->
                    val dueDate = Payable.calculateNextDueDate(
                        LocalDate.ofEpochDay(payable.billingDateMillis / Payable.MILLIS_PER_DAY),
                        payable.billingCycle
                    )
                    if (showAllActive || (!dueDate.isBefore(today) && dueDate.isBefore(monthEnd))) {
                        Pair(payable, dueDate)
                    } else {
                        null
                    }
                }.sortedBy { it.second.toEpochDay() }
            } catch (e: Exception) {
                e.printStackTrace()
                payables = emptyList()
            }
        }
    }

    override fun onDestroy() {
        payables = emptyList()
    }

    override fun getCount(): Int = payables.size

    override fun getViewAt(position: Int): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_payable_list_item)

        if (position < 0 || position >= payables.size) {
            return views
        }

        val app = context.applicationContext as? PayablesApplication
        val textColor = app?.settingsManager?.let { WidgetUtils.getResolvedTextColor(it) }
            ?: android.graphics.Color.WHITE

        val (payable, dueDate) = payables[position]
        val today = LocalDate.now()
        val daysUntil = ChronoUnit.DAYS.between(today, dueDate)

        views.setTextViewText(R.id.item_title, payable.title)
        views.setTextViewText(R.id.item_due, WidgetUtils.formatDueText(daysUntil))

        views.setTextColor(R.id.item_title, textColor)
        views.setTextColor(R.id.item_due, WidgetUtils.withAlpha(textColor, 0x80))

        val argbColor = storedColorToArgb(payable.colorValue)
        views.setInt(R.id.item_dot, "setColorFilter", argbColor)

        return views
    }

    override fun getLoadingView(): RemoteViews? = null

    override fun getViewTypeCount(): Int = 1

    override fun getItemId(position: Int): Long = position.toLong()

    override fun hasStableIds(): Boolean = true
}
