package com.app.payables.data

data class Currency(
    val code: String,
    val name: String,
    val symbol: String,
)

object CurrencyList {
    /**
     * All 33 ISO-4217 currencies supported by FreecurrencyAPI v1.
     */
    val all: List<Currency> = listOf(
        Currency("USD", "United States Dollar", "$"),
        Currency("EUR", "Euro", "€"),
        Currency("JPY", "Japanese Yen", "¥"),
        Currency("GBP", "British Pound", "£"),
        Currency("AUD", "Australian Dollar", "$"),
        Currency("CAD", "Canadian Dollar", "$"),
        Currency("CHF", "Swiss Franc", "CHF"),
        Currency("CNY", "Chinese Yuan", "¥"),
        Currency("HKD", "Hong Kong Dollar", "$"),
        Currency("NZD", "New Zealand Dollar", "$"),
        Currency("SEK", "Swedish Krona", "kr"),
        Currency("KRW", "South Korean Won", "₩"),
        Currency("SGD", "Singapore Dollar", "$"),
        Currency("NOK", "Norwegian Krone", "kr"),
        Currency("MXN", "Mexican Peso", "$"),
        Currency("INR", "Indian Rupee", "₹"),
        Currency("RUB", "Russian Ruble", "₽"),
        Currency("ZAR", "South African Rand", "R"),
        Currency("TRY", "Turkish Lira", "₺"),
        Currency("BRL", "Brazilian Real", "R$"),
        Currency("DKK", "Danish Krone", "kr"),
        Currency("PLN", "Polish Zloty", "zł"),
        Currency("THB", "Thai Baht", "฿"),
        Currency("IDR", "Indonesian Rupiah", "Rp"),
        Currency("HUF", "Hungarian Forint", "Ft"),
        Currency("CZK", "Czech Koruna", "Kč"),
        Currency("ILS", "Israeli New Shekel", "₪"),
        Currency("MYR", "Malaysian Ringgit", "RM"),
        Currency("PHP", "Philippine Peso", "₱"),
        Currency("RON", "Romanian Leu", "lei"),
        Currency("BGN", "Bulgarian Lev", "лв"),
        Currency("HRK", "Croatian Kuna", "kn"),
        Currency("ISK", "Icelandic Króna", "kr"),
    )

    val supportedCodes: Set<String> = all.asSequence().map { (code) -> code }.toSet()

    fun isSupported(code: String): Boolean = code.trim().uppercase() in supportedCodes

    fun findByCode(code: String): Currency? {
        val normalized = code.trim().uppercase()
        return all.firstOrNull { (code) -> code == normalized }
    }

    fun search(query: String): List<Currency> {
        if (query.isBlank()) return all
        val q = query.trim().lowercase()
        return all.filter { (code, name, symbol) ->
            code.lowercase().contains(q) ||
                name.lowercase().contains(q) ||
                symbol.lowercase().contains(q)
        }
    }
}


