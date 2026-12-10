package com.app.payables.util

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.app.payables.R
import java.util.Locale

/**
 * Translates canonical English storage keys (billing cycles, default categories,
 * default payment methods, and "Not set") into localized display strings without
 * modifying persisted Room database values or backup files.
 */
object LocalizedLabelMapper {

    fun billingCycleLabel(context: Context, cycle: String): String {
        val resId = billingCycleResId(cycle) ?: return cycle
        return context.getString(resId)
    }

    @Composable
    fun billingCycleLabel(cycle: String): String {
        val resId = billingCycleResId(cycle) ?: return cycle
        return stringResource(resId)
    }

    fun billingCycleShortLabel(context: Context, cycle: String): String {
        val resId = billingCycleShortResId(cycle) ?: return cycle
        return context.getString(resId)
    }

    @Composable
    fun billingCycleShortLabel(cycle: String): String {
        val resId = billingCycleShortResId(cycle) ?: return cycle
        return stringResource(resId)
    }

    fun categoryLabel(context: Context, category: String): String {
        val resId = categoryResId(category) ?: return category
        return context.getString(resId)
    }

    @Composable
    fun categoryLabel(category: String): String {
        val resId = categoryResId(category) ?: return category
        return stringResource(resId)
    }

    fun paymentMethodLabel(context: Context, method: String): String {
        val resId = paymentMethodResId(method) ?: return method
        return context.getString(resId)
    }

    @Composable
    fun paymentMethodLabel(method: String): String {
        val resId = paymentMethodResId(method) ?: return method
        return stringResource(resId)
    }

    private fun billingCycleResId(cycle: String): Int? = when (cycle.trim().lowercase(Locale.ROOT)) {
        "daily" -> R.string.billing_cycle_daily
        "weekly" -> R.string.billing_cycle_weekly
        "biweekly", "bi-weekly" -> R.string.billing_cycle_biweekly
        "monthly" -> R.string.billing_cycle_monthly
        "quarterly" -> R.string.billing_cycle_quarterly
        "yearly", "annually", "annual" -> R.string.billing_cycle_yearly
        "one-time", "one time", "once" -> R.string.billing_cycle_one_time
        else -> null
    }

    private fun billingCycleShortResId(cycle: String): Int? = when (cycle.trim().lowercase(Locale.ROOT)) {
        "daily" -> R.string.billing_cycle_short_daily
        "weekly" -> R.string.billing_cycle_short_weekly
        "biweekly", "bi-weekly" -> R.string.billing_cycle_short_biweekly
        "monthly" -> R.string.billing_cycle_short_monthly
        "quarterly" -> R.string.billing_cycle_short_quarterly
        "yearly", "annually", "annual" -> R.string.billing_cycle_short_yearly
        "one-time", "one time", "once" -> R.string.billing_cycle_short_one_time
        else -> null
    }

    private fun categoryResId(category: String): Int? = when (category.trim().lowercase(Locale.ROOT)) {
        "not set", "" -> R.string.label_not_set
        "uncategorized" -> R.string.label_uncategorized
        "all" -> R.string.label_all
        "streaming" -> R.string.category_default_streaming
        "utilities" -> R.string.category_default_utilities
        "cloud", "cloud storage" -> R.string.category_default_cloud
        "housing", "rent" -> R.string.category_default_housing
        "mobile", "phone" -> R.string.category_default_mobile
        "finance", "banking" -> R.string.category_default_finance
        "shopping" -> R.string.category_default_shopping
        "insurance", "security" -> R.string.category_default_insurance
        "fitness", "health" -> R.string.category_default_fitness
        "food", "food & dining" -> R.string.category_default_food
        "transport", "transportation" -> R.string.category_default_transport
        "gaming" -> R.string.category_default_gaming
        "music" -> R.string.category_default_music
        "software", "productivity" -> R.string.category_default_software
        "internet" -> R.string.category_default_internet
        "education" -> R.string.category_default_education
        "other" -> R.string.category_default_other
        else -> null
    }

    private fun paymentMethodResId(method: String): Int? = when (method.trim().lowercase(Locale.ROOT)) {
        "not set", "" -> R.string.label_not_set
        "credit card" -> R.string.payment_method_credit_card
        "debit card" -> R.string.payment_method_debit_card
        "bank transfer" -> R.string.payment_method_bank_transfer
        "cash" -> R.string.payment_method_cash
        else -> null
    }
}
