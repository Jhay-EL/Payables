package com.app.payables.util

import android.util.Log

object NotificationErrorHandler {
    private const val TAG = "NotificationErrorHandler"

    /**
     * Handle notification send failures
     */
    fun handleNotificationSendError(payableTitle: String, error: Exception) {
        Log.e(TAG, "Failed to send notification for $payableTitle", error)
    }
}
