package com.app.payables.widget

import android.content.Intent
import android.widget.RemoteViewsService

class PayableWidgetListService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        return PayableWidgetListFactory(applicationContext)
    }
}
