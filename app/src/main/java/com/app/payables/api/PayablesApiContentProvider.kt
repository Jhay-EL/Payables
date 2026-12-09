package com.app.payables.api

import android.content.ContentProvider
import android.content.ContentValues
import android.content.UriMatcher
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import com.app.payables.PayablesApplication
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString

/**
 * Opt-in, permission-protected read-only ContentProvider API (`content://com.app.payables.api/v1/...`)
 * enabling authorized 3rd-party Android apps, automation tools (Tasker / Modes & Routines), and
 * external local AI agents to query subscription totals and upcoming bills.
 *
 * Protected by `com.app.payables.permission.READ_PAYABLES` (dangerous runtime permission)
 * and gated by the user's opt-in toggle in Settings -> AI Agents & External API.
 */
class PayablesApiContentProvider : ContentProvider() {

    companion object {
        const val AUTHORITY = "com.app.payables.api"
        private const val CODE_SUMMARY = 1
        private const val CODE_PAYABLES = 2
        private const val CODE_UPCOMING = 3
        private const val CODE_CATEGORIES = 4

        const val METHOD_GET_SUMMARY_JSON = "getSummaryJson"
        const val METHOD_GET_PAYABLES_JSON = "getPayablesJson"
        const val METHOD_GET_UPCOMING_JSON = "getUpcomingJson"
        const val METHOD_SIMULATE_SAVINGS_JSON = "simulateSavingsJson"

        private val uriMatcher = UriMatcher(UriMatcher.NO_MATCH).apply {
            addURI(AUTHORITY, "v1/summary", CODE_SUMMARY)
            addURI(AUTHORITY, "v1/payables", CODE_PAYABLES)
            addURI(AUTHORITY, "v1/upcoming", CODE_UPCOMING)
            addURI(AUTHORITY, "v1/categories", CODE_CATEGORIES)
        }
    }

    override fun onCreate(): Boolean = true

    private fun queryService(): PayablesQueryService? {
        return (context?.applicationContext as? PayablesApplication)?.payablesQueryService
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? {
        val service = queryService() ?: return null
        if (!service.isApiEnabled()) {
            return MatrixCursor(arrayOf("error")).apply {
                addRow(arrayOf("External API is disabled in Payables Settings."))
            }
        }

        return runBlocking {
            when (uriMatcher.match(uri)) {
                CODE_SUMMARY -> {
                    val s = service.getSpendingSummary()
                    MatrixCursor(
                        arrayOf(
                            "currency",
                            "monthly_total",
                            "yearly_total",
                            "due_remaining_this_month",
                            "due_next_month",
                            "paid_this_month",
                            "active_count",
                            "paused_count",
                            "finished_count",
                            "top_category_name",
                            "top_category_monthly_total",
                            "generated_at_iso",
                        ),
                    ).apply {
                        addRow(
                            arrayOf<Any>(
                                s.currency,
                                s.monthlyTotal,
                                s.yearlyTotal,
                                s.dueRemainingThisMonth,
                                s.dueNextMonth,
                                s.paidThisMonth,
                                s.activeCount,
                                s.pausedCount,
                                s.finishedCount,
                                s.topCategoryName ?: "",
                                s.topCategoryMonthlyTotal,
                                s.generatedAtIso,
                            ),
                        )
                    }
                }

                CODE_PAYABLES -> {
                    val status = uri.getQueryParameter("status") ?: "active"
                    val category = uri.getQueryParameter("category")
                    val dueWithinDays = uri.getQueryParameter("dueWithinDays")?.toIntOrNull()
                    val search = uri.getQueryParameter("search")
                    val items = service.getPayables(
                        status = status,
                        category = category,
                        dueWithinDays = dueWithinDays,
                        query = search,
                        enforceDetailScope = true,
                    )
                    buildPayablesCursor(items)
                }

                CODE_UPCOMING -> {
                    val days = uri.getQueryParameter("days")?.toIntOrNull() ?: 30
                    val items = service.getUpcomingPayments(
                        daysAhead = days,
                        enforceDetailScope = true,
                    )
                    buildPayablesCursor(items)
                }

                CODE_CATEGORIES -> {
                    val categories = service.getCategoryBreakdown()
                    MatrixCursor(
                        arrayOf("category", "monthly_total", "yearly_total", "active_count", "currency"),
                    ).apply {
                        categories.forEach { c ->
                            addRow(arrayOf<Any>(c.category, c.monthlyTotal, c.yearlyTotal, c.activeCount, c.currency))
                        }
                    }
                }

                else -> null
            }
        }
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val result = Bundle()
        val service = queryService()
        if (service == null || !service.isApiEnabled()) {
            result.putBoolean("enabled", false)
            result.putString("error", "External API is disabled in Payables Settings.")
            return result
        }

        result.putBoolean("enabled", true)
        runBlocking {
            when (method) {
                METHOD_GET_SUMMARY_JSON -> {
                    val summary = service.getSpendingSummary()
                    result.putString("json", PayablesQueryService.json.encodeToString(summary))
                }
                METHOD_GET_PAYABLES_JSON -> {
                    val status = extras?.getString("status") ?: "active"
                    val category = extras?.getString("category")
                    val query = extras?.getString("search") ?: arg
                    val items = service.getPayables(
                        status = status,
                        category = category,
                        query = query,
                        enforceDetailScope = true,
                    )
                    result.putString("json", PayablesQueryService.json.encodeToString(items))
                }
                METHOD_GET_UPCOMING_JSON -> {
                    val days = extras?.getInt("days", 30) ?: arg?.toIntOrNull() ?: 30
                    val items = service.getUpcomingPayments(daysAhead = days, enforceDetailScope = true)
                    result.putString("json", PayablesQueryService.json.encodeToString(items))
                }
                METHOD_SIMULATE_SAVINGS_JSON -> {
                    val names = extras?.getStringArrayList("names")
                        ?: arg?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }
                        ?: emptyList()
                    if (!service.isDetailSharingEnabled()) {
                        result.putString("error", "Totals-Only privacy mode is enabled.")
                    } else {
                        val savings = service.simulateCancellationSavings(names)
                        result.putString("json", PayablesQueryService.json.encodeToString(savings))
                    }
                }
                else -> {
                    result.putString("error", "Unsupported API method: $method")
                }
            }
        }
        return result
    }

    override fun getType(uri: Uri): String? = when (uriMatcher.match(uri)) {
        CODE_SUMMARY -> "vnd.android.cursor.item/vnd.$AUTHORITY.summary"
        CODE_PAYABLES -> "vnd.android.cursor.dir/vnd.$AUTHORITY.payables"
        CODE_UPCOMING -> "vnd.android.cursor.dir/vnd.$AUTHORITY.upcoming"
        CODE_CATEGORIES -> "vnd.android.cursor.dir/vnd.$AUTHORITY.categories"
        else -> null
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? {
        throw UnsupportedOperationException("Payables ContentProvider API is read-only.")
    }

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
        throw UnsupportedOperationException("Payables ContentProvider API is read-only.")
    }

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int {
        throw UnsupportedOperationException("Payables ContentProvider API is read-only.")
    }

    private fun buildPayablesCursor(items: List<PayableApiItemDto>): Cursor {
        return MatrixCursor(
            arrayOf(
                "id",
                "title",
                "description",
                "amount",
                "currency",
                "converted_amount",
                "main_currency",
                "monthly_equivalent",
                "billing_cycle",
                "is_recurring",
                "next_due_date_iso",
                "days_until_due",
                "category",
                "status",
            ),
        ).apply {
            items.forEach { item ->
                addRow(
                    arrayOf<Any>(
                        item.id,
                        item.title,
                        item.description,
                        item.amount,
                        item.currency,
                        item.convertedAmount,
                        item.mainCurrency,
                        item.monthlyEquivalent,
                        item.billingCycle,
                        if (item.isRecurring) 1 else 0,
                        item.nextDueDateIso,
                        item.daysUntilDue,
                        item.category,
                        item.status,
                    ),
                )
            }
        }
    }
}
