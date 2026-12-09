package com.app.payables.util

import com.app.payables.data.CurrencyList
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

/**
 * Centralized locale- and currency-aware formatter and parser.
 *
 * Uses [NumberFormat.getCurrencyInstance] for regional grouping/decimal separators,
 * symbol placement, and currency-specific fraction digits (e.g. 0 decimals for JPY/KRW),
 * while ensuring distinct symbols from [CurrencyList] are preserved when a JVM/ICU locale
 * falls back to an ISO code.
 */
object CurrencyFormatter {

    private data class CurrencyFormatKey(
        val localeTag: String,
        val currencyCode: String,
        val showDecimals: Boolean,
    )

    private data class NumberFormatKey(
        val localeTag: String,
        val minFractionDigits: Int,
        val maxFractionDigits: Int,
    )

    private const val MAX_THREAD_CACHE_ENTRIES = 64

    private val currencyFormatCache = ThreadLocal.withInitial {
        LinkedHashMap<CurrencyFormatKey, NumberFormat>(16, 0.75f, true)
    }

    private val numberFormatCache = ThreadLocal.withInitial {
        LinkedHashMap<NumberFormatKey, NumberFormat>(16, 0.75f, true)
    }

    private val distinctFallbackSymbols: Map<String, String> = mapOf(
        "PHP" to "₱",
        "PLN" to "zł",
        "CZK" to "Kč",
        "HUF" to "Ft",
        "RON" to "lei",
        "BGN" to "лв",
        "HRK" to "kn",
        "MYR" to "RM",
        "IDR" to "Rp",
        "ZAR" to "R",
        "BRL" to "R$",
        "INR" to "₹",
        "KRW" to "₩",
        "TRY" to "₺",
        "RUB" to "₽",
        "THB" to "฿",
        "ILS" to "₪",
    )

    fun currencySymbol(
        currencyCode: String,
        locale: Locale = Locale.getDefault(),
    ): String {
        val code = currencyCode.trim().uppercase(Locale.ROOT)
        if (code.isBlank()) return ""
        return try {
            val javaCurrency = Currency.getInstance(code)
            val resolved = javaCurrency.getSymbol(locale)
            if (resolved.equals(code, ignoreCase = true)) {
                distinctFallbackSymbols[code] ?: CurrencyList.findByCode(code)?.symbol ?: resolved
            } else {
                resolved
            }
        } catch (_: Exception) {
            CurrencyList.findByCode(code)?.symbol ?: code
        }
    }

    fun formatCurrency(
        amount: Double,
        currencyCode: String,
        locale: Locale = Locale.getDefault(),
        showDecimals: Boolean = true,
    ): String {
        val safeAmount = if (amount.isFinite()) amount else 0.0
        val code = currencyCode.trim().uppercase(Locale.ROOT)
        val javaCurrency = try {
            if (code.isNotBlank()) Currency.getInstance(code) else null
        } catch (_: Exception) {
            null
        }

        if (javaCurrency == null) {
            val numberFormatted = formatNumber(
                value = safeAmount,
                minFractionDigits = if (showDecimals) 2 else 0,
                maxFractionDigits = if (showDecimals) 2 else 0,
                locale = locale,
            )
            return if (code.isNotBlank()) "$code $numberFormatted" else numberFormatted
        }

        val cacheKey = CurrencyFormatKey(
            localeTag = locale.toLanguageTag(),
            currencyCode = code,
            showDecimals = showDecimals,
        )
        val cache = currencyFormatCache.get()!!
        val formatter = cache[cacheKey] ?: NumberFormat.getCurrencyInstance(locale).apply {
            currency = javaCurrency
            if (!showDecimals) {
                minimumFractionDigits = 0
                maximumFractionDigits = 0
            } else {
                val defaultFraction = javaCurrency.defaultFractionDigits.coerceAtLeast(0)
                minimumFractionDigits = defaultFraction
                maximumFractionDigits = defaultFraction
            }
            if (this is DecimalFormat) {
                val symbols = decimalFormatSymbols
                if (symbols.currencySymbol.equals(code, ignoreCase = true)) {
                    val distinct = distinctFallbackSymbols[code]
                    if (distinct != null) {
                        symbols.currencySymbol = distinct
                        decimalFormatSymbols = symbols
                    }
                }
            }
        }.also { created ->
            if (cache.size >= MAX_THREAD_CACHE_ENTRIES) {
                cache.entries.firstOrNull()?.key?.let(cache::remove)
            }
            cache[cacheKey] = created
        }

        return ensureAlphabeticSymbolSpacing(formatter.format(safeAmount))
    }

    fun formatCurrency(
        amountText: String,
        currencyCode: String,
        locale: Locale = Locale.getDefault(),
        showDecimals: Boolean = true,
    ): String {
        val parsed = parseAmount(amountText, locale) ?: 0.0
        return formatCurrency(
            amount = parsed,
            currencyCode = currencyCode,
            locale = locale,
            showDecimals = showDecimals,
        )
    }

    fun formatNumber(
        value: Double,
        minFractionDigits: Int = 2,
        maxFractionDigits: Int = 2,
        locale: Locale = Locale.getDefault(),
    ): String {
        val safeValue = if (value.isFinite()) value else 0.0
        val cacheKey = NumberFormatKey(
            localeTag = locale.toLanguageTag(),
            minFractionDigits = minFractionDigits,
            maxFractionDigits = maxFractionDigits,
        )
        val cache = numberFormatCache.get()!!
        val formatter = cache[cacheKey] ?: NumberFormat.getNumberInstance(locale).apply {
            this.minimumFractionDigits = minFractionDigits
            this.maximumFractionDigits = maxFractionDigits
        }.also { created ->
            if (cache.size >= MAX_THREAD_CACHE_ENTRIES) {
                cache.entries.firstOrNull()?.key?.let(cache::remove)
            }
            cache[cacheKey] = created
        }
        return formatter.format(safeValue)
    }

    fun decimalSeparator(locale: Locale = Locale.getDefault()): Char {
        return DecimalFormatSymbols.getInstance(locale).decimalSeparator
    }

    /**
     * Converts a canonical stored amount (e.g. `"1084.56"`) into an editable string
     * using [locale]'s decimal separator without grouping separators (e.g. `"1084,56"` in `de-DE`).
     */
    fun formatForInput(
        canonicalAmount: String,
        locale: Locale = Locale.getDefault(),
    ): String {
        val trimmed = canonicalAmount.trim()
        if (trimmed.isEmpty()) return ""
        val decSep = decimalSeparator(locale)
        return if (decSep == '.') trimmed else trimmed.replace('.', decSep)
    }

    /**
     * Sanitizes live user input in an amount text field so typing or pasting
     * respects [locale]'s decimal separator while stripping grouping separators and extra decimals.
     */
    fun sanitizeAmountInput(
        rawInput: String,
        locale: Locale = Locale.getDefault(),
    ): String {
        val targetDecimal = decimalSeparator(locale)
        val filtered = rawInput.filter { it.isDigit() || (it == '.') || (it == ',') }
        if (filtered.isEmpty()) return ""

        val lastDot = filtered.lastIndexOf('.')
        val lastComma = filtered.lastIndexOf(',')
        val decimalIndex = maxOf(lastDot, lastComma)

        if (decimalIndex < 0) {
            return filtered
        }

        val sepChar = filtered[decimalIndex]
        val separatorCountOfSameChar = filtered.count { it == sepChar }
        val otherSep = if (sepChar == '.') ',' else '.'
        val hasOtherSep = filtered.indexOf(otherSep) >= 0

        // Treat repeated identical separators (e.g. "1.234.567") with no other separator as grouping only
        if (!hasOtherSep && (separatorCountOfSameChar > 1)) {
            return filtered.filter { it.isDigit() }
        }

        val intPart = filtered.substring(0, decimalIndex).filter { it.isDigit() }
        val fracPart = filtered.substring(decimalIndex + 1).filter { it.isDigit() }
        return "$intPart$targetDecimal$fracPart"
    }

    /**
     * Parses either a canonical `"1234.56"` string or a localized string (e.g. `"1.234,56"`, `"12,99"`)
     * into a [Double]. Returns null if blank or invalid.
     */
    fun parseAmount(
        raw: String,
        locale: Locale = Locale.getDefault(),
    ): Double? {
        val canonical = toCanonicalAmountString(raw, locale) ?: return null
        return canonical.toDoubleOrNull()
    }

    /**
     * Normalizes a canonical or localized numeric string into canonical dot-decimal format (e.g. `"1234.56"`).
     * Returns null if no valid numeric value can be extracted.
     */
    fun toCanonicalAmountString(
        raw: String,
        @Suppress("UNUSED_PARAMETER") locale: Locale = Locale.getDefault(),
    ): String? {
        val cleaned = raw.trim().filter { it.isDigit() || (it == '.') || (it == ',') || (it == '-') }
        if (cleaned.isBlank() || (cleaned == "-")) return null

        val isNegative = cleaned.startsWith('-')
        val unsigned = cleaned.filter { it.isDigit() || (it == '.') || (it == ',') }
        if (unsigned.none { it.isDigit() }) return null

        val lastDot = unsigned.lastIndexOf('.')
        val lastComma = unsigned.lastIndexOf(',')

        val normalizedUnsigned = when {
            (lastDot >= 0) && (lastComma >= 0) -> {
                val decimalIdx = maxOf(lastDot, lastComma)
                val intPart = unsigned.substring(0, decimalIdx).filter { it.isDigit() }
                val fracPart = unsigned.substring(decimalIdx + 1).filter { it.isDigit() }
                buildCanonical(intPart, fracPart)
            }
            (lastDot >= 0) || (lastComma >= 0) -> {
                val sep = if (lastDot >= 0) '.' else ','
                val count = unsigned.count { it == sep }
                if (count > 1) {
                    unsigned.filter { it.isDigit() }
                } else {
                    val idx = unsigned.indexOf(sep)
                    val intPart = unsigned.substring(0, idx).filter { it.isDigit() }
                    val fracPart = unsigned.substring(idx + 1).filter { it.isDigit() }
                    buildCanonical(intPart, fracPart)
                }
            }
            else -> unsigned
        }

        if (normalizedUnsigned.isEmpty() || (normalizedUnsigned == ".")) return null
        return if (isNegative) "-$normalizedUnsigned" else normalizedUnsigned
    }

    private fun buildCanonical(intPart: String, fracPart: String): String {
        val safeInt = intPart.ifEmpty { "0" }
        return if (fracPart.isEmpty()) safeInt else "$safeInt.$fracPart"
    }

    private fun ensureAlphabeticSymbolSpacing(formatted: String): String {
        val sb = StringBuilder(formatted.length + 1)
        for (i in formatted.indices) {
            val ch = formatted[i]
            sb.append(ch)
            if ((i + 1) < formatted.length) {
                val next = formatted[i + 1]
                if ((ch.isLetter() && next.isDigit()) || (ch.isDigit() && next.isLetter())) {
                    sb.append('\u00A0')
                }
            }
        }
        return sb.toString()
    }
}
