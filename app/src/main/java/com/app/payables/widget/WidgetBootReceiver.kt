package com.app.payables.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.app.payables.PayablesApplication
import com.app.payables.work.WidgetRefreshWorker
import kotlinx.coroutines.launch

/**
 * Receiver that restores widget updates, periodic scheduling, and notification alarms
 * across boot, package updates, time/timezone changes, and daily midnight rollovers.
 */
class WidgetBootReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "WidgetBootReceiver"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val isBootOrUpdate = (action == Intent.ACTION_BOOT_COMPLETED) ||
            (action == Intent.ACTION_MY_PACKAGE_REPLACED)
        val isWidgetRefreshEvent = isBootOrUpdate ||
            (action == Intent.ACTION_TIME_CHANGED) ||
            (action == Intent.ACTION_TIMEZONE_CHANGED) ||
            (action == WidgetUtils.ACTION_MIDNIGHT_WIDGET_REFRESH)

        if (!isWidgetRefreshEvent) return

        Log.d(TAG, "Received $action - refreshing widgets and syncing schedules")
        WidgetRefreshWorker.syncSchedulingWithActiveWidgets(context)
        if (WidgetUtils.hasAnyActiveWidgets(context)) {
            WidgetRefreshWorker.enqueueImmediate(context)
        }

        if (isBootOrUpdate) {
            rescheduleNotificationAlarms(context)
        }
    }

    private fun rescheduleNotificationAlarms(context: Context) {
        try {
            val app = context.applicationContext as PayablesApplication
            val repository = app.payableRepository

            val pendingResult = goAsync()
            app.applicationScope.launch {
                try {
                    Log.d(TAG, "Rescheduling all notification alarms after boot...")
                    repository.rescheduleAllAlarms()
                    Log.d(TAG, "Successfully rescheduled all notification alarms")
                } catch (e: Exception) {
                    Log.e(TAG, "Error rescheduling notification alarms", e)
                } finally {
                    pendingResult.finish()
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error accessing application for alarm rescheduling", e)
        }
    }
}
