package com.app.payables.util

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast

object NotificationErrorHandler {
    private const val TAG = "NotificationErrorHandler"

    /**
     * Show error when notification permission is missing (safe from any thread).
     */
    fun showPermissionErrorDialog(context: Context) {
        Log.w(TAG, "Notification permission not granted")
        val showToast = {
            Toast.makeText(
                context.applicationContext,
                "Notification permission is required to receive payable reminders. Please enable it in app settings.",
                Toast.LENGTH_LONG
            ).show()
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            showToast()
        } else {
            Handler(Looper.getMainLooper()).post(showToast)
        }
    }

    /**
     * Handle notification send failures
     */
    fun handleNotificationSendError(payableTitle: String, error: Exception) {
        Log.e(TAG, "Failed to send notification for $payableTitle", error)
    }
}
