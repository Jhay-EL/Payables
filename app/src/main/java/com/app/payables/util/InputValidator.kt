@file:Suppress("unused")

package com.app.payables.util

import android.util.Patterns

data class ValidationResult(
    val successful: Boolean,
    val errorMessage: String? = null,
)

object InputValidator {

    fun validateTitle(title: String): ValidationResult {
        if (title.isBlank()) {
            return ValidationResult(
                successful = false,
                errorMessage = "Title cannot be empty",
            )
        }
        return ValidationResult(successful = true)
    }

    fun validateAmount(amount: String): ValidationResult {
        if (amount.isBlank()) {
            return ValidationResult(
                successful = false,
                errorMessage = "Amount cannot be empty",
            )
        }
        val doubleAmount = CurrencyFormatter.parseAmount(amount) ?: return ValidationResult(
            successful = false,
            errorMessage = "Invalid amount format",
        )
        if (doubleAmount <= 0) {
            return ValidationResult(
                successful = false,
                errorMessage = "Amount must be greater than 0",
            )
        }
        return ValidationResult(successful = true)
    }

    fun validateUrl(url: String): ValidationResult {
        val trimmed = url.trim()
        if (trimmed.isBlank()) {
            return ValidationResult(successful = true) // Optional field
        }
        // Basic web URL regex or use Patterns.WEB_URL if available/reliable
        // Using Patterns.WEB_URL which is standard Android
        if (!Patterns.WEB_URL.matcher(trimmed).matches()) {
            return ValidationResult(
                successful = false,
                errorMessage = "Invalid URL format",
            )
        }
        return ValidationResult(successful = true)
    }
}
