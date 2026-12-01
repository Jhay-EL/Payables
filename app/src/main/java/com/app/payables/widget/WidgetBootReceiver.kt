package com.app.payables.widget

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import com.app.payables.PayablesApplication
import kotlinx.coroutines.launch

/**
 * Receiver that triggers widget updates and reschedules notification alarms
 * after device boot or app update.
 * This ensures widgets display data and notification alarms are restored
 * even if the app was force-stopped or the device was restarted.
 */
class WidgetBootReceiver : BroadcastReceiver() {
    
    companion object {
        private const val TAG = "WidgetBootReceiver"
    }
    
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            
            Log.d(TAG, "Received ${intent.action} - updating widgets and rescheduling alarms")
            
            // Update all widgets
            updateWidgets(context)
            
            // Reschedule all notification alarms (they are lost after reboot)
            rescheduleNotificationAlarms(context)
        }
    }
    
    private fun updateWidgets(context: Context) {
        val appWidgetManager = AppWidgetManager.getInstance(context)
        
        // Update 4x2 widget
        val provider4x2 = ComponentName(context, PayableWidgetProvider::class.java)
        val ids4x2 = appWidgetManager.getAppWidgetIds(provider4x2)
        if (ids4x2.isNotEmpty()) {
            val updateIntent = Intent(context, PayableWidgetProvider::class.java).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids4x2)
            }
            context.sendBroadcast(updateIntent)
        }
        
        // Update 2x2 widget
        val provider2x2 = ComponentName(context, PayableWidgetProvider2x2::class.java)
        val ids2x2 = appWidgetManager.getAppWidgetIds(provider2x2)
        if (ids2x2.isNotEmpty()) {
            val updateIntent = Intent(context, PayableWidgetProvider2x2::class.java).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids2x2)
            }
            context.sendBroadcast(updateIntent)
        }
        
        // Update 2x1 widget
        val provider2x1 = ComponentName(context, PayableWidgetProvider2x1::class.java)
        val ids2x1 = appWidgetManager.getAppWidgetIds(provider2x1)
        if (ids2x1.isNotEmpty()) {
            val updateIntent = Intent(context, PayableWidgetProvider2x1::class.java).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids2x1)
            }
            context.sendBroadcast(updateIntent)
        }
        
        Log.d(TAG, "Widget update broadcasts sent")
    }
    
    private fun rescheduleNotificationAlarms(context: Context) {
        try {
            val app = context.applicationContext as PayablesApplication
            val repository = app.payableRepository
            
            // Use goAsync for long-running operations in BroadcastReceiver
            val pendingResult = goAsync()
            
            // Use application-scoped coroutine for proper lifecycle management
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
