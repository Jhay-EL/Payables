package com.app.payables.widget

import android.content.Context
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import com.app.payables.PayablesApplication
import com.app.payables.R
import com.app.payables.data.Category
import kotlinx.coroutines.runBlocking

class PayableWidgetListFactory(private val context: Context) : RemoteViewsService.RemoteViewsFactory {

    private var payables: List<WidgetUtils.PayableWithDueDate> = emptyList()
    private var categoryColorsByName: Map<String, Long> = emptyMap()

    override fun onCreate() {
        // No-op
    }

    override fun onDataSetChanged() {
        val app = (context.applicationContext as? PayablesApplication) ?: return
        val dao = app.database.payableDao()
        val categoryDao = app.database.categoryDao()
        val showAllActive = app.settingsManager.getWidgetShowTomorrow()

        runBlocking {
            try {
                val allPayables = dao.getActivePayablesList()
                val categories = categoryDao.getAllCategoriesList()
                categoryColorsByName = categories.associateBy(Category::name, Category::colorValue)
                payables = WidgetUtils.getUpcomingPayables(allPayables, showAllActive)
            } catch (e: Exception) {
                e.printStackTrace()
                payables = emptyList()
                categoryColorsByName = emptyMap()
            }
        }
    }

    override fun onDestroy() {
        payables = emptyList()
        categoryColorsByName = emptyMap()
    }

    override fun getCount(): Int = payables.size

    override fun getViewAt(position: Int): RemoteViews {
        if ((position < 0) || (position >= payables.size)) {
            return RemoteViews(context.packageName, R.layout.widget_payable_list_item)
        }

        val app = context.applicationContext as? PayablesApplication
        val textColor = app?.settingsManager?.let { WidgetUtils.getResolvedTextColor(context, it) }
            ?: android.graphics.Color.WHITE

        val (payable, dueDate) = payables[position]
        return WidgetUtils.buildUpcomingItemRemoteViews(
            context = context,
            payable = payable,
            dueDate = dueDate,
            textColor = textColor,
            categoryColorsByName = categoryColorsByName,
        )
    }

    override fun getLoadingView(): RemoteViews? = null

    override fun getViewTypeCount(): Int = 1

    override fun getItemId(position: Int): Long = position.toLong()

    override fun hasStableIds(): Boolean = true
}
