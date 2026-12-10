package com.app.payables.data

import android.util.Log
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

data class CurrencyRegionProfile(
    val currencyCode: String,
    val regionName: String,
    val googleCountryCode: String,
    val queryLanguageCode: String,
    val queryRegionTerms: List<String>,
    val localMarkers: List<String>,
)

/**
 * Fetches and pre-filters public Google News RSS feeds for subscription price increase news
 * scoped strictly to each payable's currency region/country.
 * Requires no API key and runs directly on-device via Ktor.
 */
class PriceIncreaseNewsClient internal constructor(
    private val rssBaseUrl: String,
) {
    constructor() : this(GOOGLE_NEWS_RSS_SEARCH_URL)

    companion object {
        private const val TAG = "PriceIncreaseNewsClient"
        private const val GOOGLE_NEWS_RSS_SEARCH_URL = "https://news.google.com/rss/search"
        private const val LOOKBACK_DAYS = 60L
        private const val MAX_ARTICLES_PER_SERVICE = 4
        private const val USER_AGENT = "Payables-Android/1.0"

        private val EUROZONE_COUNTRIES = setOf(
            "AT", "BE", "CY", "DE", "EE", "ES", "FI", "FR", "GR", "HR",
            "IE", "IT", "LT", "LU", "LV", "MT", "NL", "PT", "SI", "SK",
        )

        private val NOISE_SUFFIXES = setOf(
            "subscription",
            "plan",
            "membership",
            "monthly",
            "yearly",
            "annual",
            "weekly",
            "quarterly",
            "account",
            "bill",
            "service",
        )

        private val PRICE_HIKE_KEYWORDS = listOf(
            "price increase",
            "price hike",
            "price rise",
            "prices rising",
            "raising prices",
            "raises price",
            "raising price",
            "raise prices",
            "hikes price",
            "hikes prices",
            "more expensive",
            "subscription cost",
            "monthly fee",
            "rate increase",
            "price change",
            "price jump",
            "new pricing",
            "cost more",
        )

        private val GENERIC_PERSONAL_NAMES = setOf(
            "rent",
            "mortgage",
            "utilities",
            "electricity",
            "water",
            "gas",
            "internet",
            "groceries",
            "loan",
            "car payment",
            "insurance",
            "tax",
            "taxes",
            "allowance",
            "gym",
            "phone",
        )

        private val FOREIGN_REGION_EXCLUSIONS: Map<String, List<String>> = mapOf(
            "USD" to listOf("united states", "u.s.", "u.s ", "us plans", "in the us", "for us ", "nyc", "new york", "america"),
            "GBP" to listOf("united kingdom", "u.k.", "uk plans", "uk subscribers", "uk price", "in the uk", "britain", "british"),
            "CAD" to listOf("canada", "canadian"),
            "AUD" to listOf("australia", "australian"),
            "NZD" to listOf("new zealand"),
            "PHP" to listOf("philippines", "philippine", "manila"),
            "EUR" to listOf("eurozone", "european union", "in europe", "europe price", "germany", "france", "italy", "spain", "netherlands", "ireland"),
            "JPY" to listOf("japan", "japanese"),
            "KRW" to listOf("south korea", "korea", "korean"),
            "INR" to listOf("india", "indian"),
            "SGD" to listOf("singapore"),
            "MYR" to listOf("malaysia", "malaysian"),
            "HKD" to listOf("hong kong"),
            "MXN" to listOf("mexico", "mexican"),
            "BRL" to listOf("brazil", "brazilian"),
            "ZAR" to listOf("south africa"),
            "CHF" to listOf("switzerland", "swiss"),
            "SEK" to listOf("sweden", "swedish"),
            "NOK" to listOf("norway", "norwegian"),
            "DKK" to listOf("denmark", "danish"),
            "PLN" to listOf("poland", "polish"),
            "TRY" to listOf("turkey", "turkish", "türkiye"),
            "THB" to listOf("thailand", "thai"),
            "IDR" to listOf("indonesia", "indonesian"),
            "CNY" to listOf("china", "chinese"),
            "RUB" to listOf("russia", "russian"),
            "HUF" to listOf("hungary", "hungarian"),
            "CZK" to listOf("czech", "czechia"),
            "ILS" to listOf("israel", "israeli"),
            "RON" to listOf("romania", "romanian"),
            "BGN" to listOf("bulgaria", "bulgarian"),
            "HRK" to listOf("croatia", "croatian"),
            "ISK" to listOf("iceland", "icelandic"),
        )

        private val EXPLICIT_SYMBOL_TO_CURRENCY: List<Pair<String, String>> = listOf(
            "€" to "EUR",
            "£" to "GBP",
            "₱" to "PHP",
            "₹" to "INR",
            "₩" to "KRW",
            "₺" to "TRY",
            "₽" to "RUB",
            "₪" to "ILS",
            "฿" to "THB",
            "r$" to "BRL",
        )

        private val EXPLICIT_CODE_REGEX = Regex(
            """\b(USD|EUR|GBP|CAD|AUD|PHP|JPY|INR|SGD|MYR|CHF|CNY|HKD|NZD|SEK|NOK|DKK|KRW|MXN|RUB|ZAR|TRY|BRL|PLN|THB|IDR|HUF|CZK|ILS|RON|BGN|HRK|ISK)\b""",
            RegexOption.IGNORE_CASE,
        )

        private val QUALIFIED_DOLLAR_REGEX = Regex(
            """\b(US|CA|AU|SG|HK|NZ|MX)\s?\$""",
            RegexOption.IGNORE_CASE,
        )

        private val BARE_DOLLAR_AMOUNT_REGEX = Regex("""\$\s*\d+(?:[.,]\d{1,2})?""")

        /**
         * Resolves the country/region profile for a payable's [currencyCode], using [appLocale]
         * only to pick a preferred Eurozone country when the payable's currency is `EUR`.
         */
        fun resolveRegionProfile(
            currencyCode: String,
            appLocale: Locale = Locale.getDefault(),
        ): CurrencyRegionProfile {
            val code = currencyCode.trim().uppercase(Locale.ROOT)
            val appCountry = appLocale.country.trim().uppercase(Locale.ROOT)
            return when (code) {
                "USD" -> CurrencyRegionProfile(
                    currencyCode = "USD",
                    regionName = "United States",
                    googleCountryCode = "US",
                    queryLanguageCode = "en",
                    queryRegionTerms = listOf("US", "United States", "USD"),
                    localMarkers = listOf("united states", "u.s.", "us ", "america", "usd", "$"),
                )
                "EUR" -> {
                    val euroCountry = if (appCountry in EUROZONE_COUNTRIES) appCountry else "IE"
                    val euroLang = if (appCountry in EUROZONE_COUNTRIES && appLocale.language.isNotBlank()) {
                        appLocale.language
                    } else {
                        "en"
                    }
                    CurrencyRegionProfile(
                        currencyCode = "EUR",
                        regionName = "Europe (EUR)",
                        googleCountryCode = euroCountry,
                        queryLanguageCode = euroLang,
                        queryRegionTerms = listOf("Europe", "EU", "Eurozone", "EUR"),
                        localMarkers = listOf(
                            "europe", "european", "eurozone", "eu ", "eur", "€",
                            "germany", "france", "italy", "spain", "netherlands",
                            "ireland", "belgium", "austria", "portugal", "finland",
                        ),
                    )
                }
                "GBP" -> CurrencyRegionProfile(
                    currencyCode = "GBP",
                    regionName = "United Kingdom",
                    googleCountryCode = "GB",
                    queryLanguageCode = "en",
                    queryRegionTerms = listOf("UK", "United Kingdom", "GBP"),
                    localMarkers = listOf("uk", "u.k.", "united kingdom", "britain", "british", "gbp", "£"),
                )
                "PHP" -> CurrencyRegionProfile(
                    currencyCode = "PHP",
                    regionName = "Philippines",
                    googleCountryCode = "PH",
                    queryLanguageCode = "en",
                    queryRegionTerms = listOf("Philippines", "PHP"),
                    localMarkers = listOf("philippines", "philippine", "php", "₱", "peso", "manila"),
                )
                "CAD" -> CurrencyRegionProfile(
                    currencyCode = "CAD",
                    regionName = "Canada",
                    googleCountryCode = "CA",
                    queryLanguageCode = "en",
                    queryRegionTerms = listOf("Canada", "CAD"),
                    localMarkers = listOf("canada", "canadian", "cad", "c$"),
                )
                "AUD" -> CurrencyRegionProfile(
                    currencyCode = "AUD",
                    regionName = "Australia",
                    googleCountryCode = "AU",
                    queryLanguageCode = "en",
                    queryRegionTerms = listOf("Australia", "AUD"),
                    localMarkers = listOf("australia", "australian", "aud", "a$"),
                )
                "NZD" -> CurrencyRegionProfile(
                    currencyCode = "NZD",
                    regionName = "New Zealand",
                    googleCountryCode = "NZ",
                    queryLanguageCode = "en",
                    queryRegionTerms = listOf("New Zealand", "NZD"),
                    localMarkers = listOf("new zealand", "nzd", "nz$"),
                )
                "SGD" -> CurrencyRegionProfile(
                    currencyCode = "SGD",
                    regionName = "Singapore",
                    googleCountryCode = "SG",
                    queryLanguageCode = "en",
                    queryRegionTerms = listOf("Singapore", "SGD"),
                    localMarkers = listOf("singapore", "sgd", "s$"),
                )
                "MYR" -> CurrencyRegionProfile(
                    currencyCode = "MYR",
                    regionName = "Malaysia",
                    googleCountryCode = "MY",
                    queryLanguageCode = "en",
                    queryRegionTerms = listOf("Malaysia", "MYR"),
                    localMarkers = listOf("malaysia", "malaysian", "myr", "rm"),
                )
                "INR" -> CurrencyRegionProfile(
                    currencyCode = "INR",
                    regionName = "India",
                    googleCountryCode = "IN",
                    queryLanguageCode = "en",
                    queryRegionTerms = listOf("India", "INR"),
                    localMarkers = listOf("india", "indian", "inr", "₹", "rupee"),
                )
                "HKD" -> CurrencyRegionProfile(
                    currencyCode = "HKD",
                    regionName = "Hong Kong",
                    googleCountryCode = "HK",
                    queryLanguageCode = "en",
                    queryRegionTerms = listOf("Hong Kong", "HKD"),
                    localMarkers = listOf("hong kong", "hkd", "hk$"),
                )
                "ZAR" -> CurrencyRegionProfile(
                    currencyCode = "ZAR",
                    regionName = "South Africa",
                    googleCountryCode = "ZA",
                    queryLanguageCode = "en",
                    queryRegionTerms = listOf("South Africa", "ZAR"),
                    localMarkers = listOf("south africa", "zar", "rand"),
                )
                "JPY" -> CurrencyRegionProfile(
                    currencyCode = "JPY",
                    regionName = "Japan",
                    googleCountryCode = "JP",
                    queryLanguageCode = "en",
                    queryRegionTerms = listOf("Japan", "JPY"),
                    localMarkers = listOf("japan", "japanese", "jpy", "¥", "yen"),
                )
                "KRW" -> CurrencyRegionProfile(
                    currencyCode = "KRW",
                    regionName = "South Korea",
                    googleCountryCode = "KR",
                    queryLanguageCode = "en",
                    queryRegionTerms = listOf("South Korea", "Korea", "KRW"),
                    localMarkers = listOf("korea", "korean", "krw", "₩", "won"),
                )
                "CNY" -> CurrencyRegionProfile(
                    currencyCode = "CNY",
                    regionName = "China",
                    googleCountryCode = "CN",
                    queryLanguageCode = "en",
                    queryRegionTerms = listOf("China", "CNY"),
                    localMarkers = listOf("china", "chinese", "cny", "rmb", "yuan", "¥"),
                )
                "CHF" -> CurrencyRegionProfile(
                    currencyCode = "CHF",
                    regionName = "Switzerland",
                    googleCountryCode = "CH",
                    queryLanguageCode = "en",
                    queryRegionTerms = listOf("Switzerland", "CHF"),
                    localMarkers = listOf("switzerland", "swiss", "chf"),
                )
                "SEK" -> CurrencyRegionProfile(
                    currencyCode = "SEK",
                    regionName = "Sweden",
                    googleCountryCode = "SE",
                    queryLanguageCode = "en",
                    queryRegionTerms = listOf("Sweden", "SEK"),
                    localMarkers = listOf("sweden", "swedish", "sek", "kr"),
                )
                "NOK" -> CurrencyRegionProfile(
                    currencyCode = "NOK",
                    regionName = "Norway",
                    googleCountryCode = "NO",
                    queryLanguageCode = "en",
                    queryRegionTerms = listOf("Norway", "NOK"),
                    localMarkers = listOf("norway", "norwegian", "nok", "kr"),
                )
                "DKK" -> CurrencyRegionProfile(
                    currencyCode = "DKK",
                    regionName = "Denmark",
                    googleCountryCode = "DK",
                    queryLanguageCode = "en",
                    queryRegionTerms = listOf("Denmark", "DKK"),
                    localMarkers = listOf("denmark", "danish", "dkk", "kr"),
                )
                "MXN" -> CurrencyRegionProfile(
                    currencyCode = "MXN",
                    regionName = "Mexico",
                    googleCountryCode = "MX",
                    queryLanguageCode = "en",
                    queryRegionTerms = listOf("Mexico", "MXN"),
                    localMarkers = listOf("mexico", "mexican", "mxn", "mx$"),
                )
                "BRL" -> CurrencyRegionProfile(
                    currencyCode = "BRL",
                    regionName = "Brazil",
                    googleCountryCode = "BR",
                    queryLanguageCode = "en",
                    queryRegionTerms = listOf("Brazil", "BRL"),
                    localMarkers = listOf("brazil", "brazilian", "brl", "r$"),
                )
                "PLN" -> CurrencyRegionProfile(
                    currencyCode = "PLN",
                    regionName = "Poland",
                    googleCountryCode = "PL",
                    queryLanguageCode = "en",
                    queryRegionTerms = listOf("Poland", "PLN"),
                    localMarkers = listOf("poland", "polish", "pln", "zł", "zloty"),
                )
                "TRY" -> CurrencyRegionProfile(
                    currencyCode = "TRY",
                    regionName = "Turkey",
                    googleCountryCode = "TR",
                    queryLanguageCode = "en",
                    queryRegionTerms = listOf("Turkey", "Türkiye", "TRY"),
                    localMarkers = listOf("turkey", "turkish", "türkiye", "try", "₺", "lira"),
                )
                "THB" -> CurrencyRegionProfile(
                    currencyCode = "THB",
                    regionName = "Thailand",
                    googleCountryCode = "TH",
                    queryLanguageCode = "en",
                    queryRegionTerms = listOf("Thailand", "THB"),
                    localMarkers = listOf("thailand", "thai", "thb", "฿", "baht"),
                )
                "IDR" -> CurrencyRegionProfile(
                    currencyCode = "IDR",
                    regionName = "Indonesia",
                    googleCountryCode = "ID",
                    queryLanguageCode = "en",
                    queryRegionTerms = listOf("Indonesia", "IDR"),
                    localMarkers = listOf("indonesia", "indonesian", "idr", "rupiah"),
                )
                "RUB" -> CurrencyRegionProfile(
                    currencyCode = "RUB",
                    regionName = "Russia",
                    googleCountryCode = "RU",
                    queryLanguageCode = "en",
                    queryRegionTerms = listOf("Russia", "RUB"),
                    localMarkers = listOf("russia", "russian", "rub", "₽", "ruble"),
                )
                "HUF" -> CurrencyRegionProfile(
                    currencyCode = "HUF",
                    regionName = "Hungary",
                    googleCountryCode = "HU",
                    queryLanguageCode = "en",
                    queryRegionTerms = listOf("Hungary", "HUF"),
                    localMarkers = listOf("hungary", "hungarian", "huf", "forint"),
                )
                "CZK" -> CurrencyRegionProfile(
                    currencyCode = "CZK",
                    regionName = "Czechia",
                    googleCountryCode = "CZ",
                    queryLanguageCode = "en",
                    queryRegionTerms = listOf("Czech", "Czechia", "CZK"),
                    localMarkers = listOf("czech", "czechia", "czk", "kč"),
                )
                "ILS" -> CurrencyRegionProfile(
                    currencyCode = "ILS",
                    regionName = "Israel",
                    googleCountryCode = "IL",
                    queryLanguageCode = "en",
                    queryRegionTerms = listOf("Israel", "ILS"),
                    localMarkers = listOf("israel", "israeli", "ils", "₪", "shekel"),
                )
                "RON" -> CurrencyRegionProfile(
                    currencyCode = "RON",
                    regionName = "Romania",
                    googleCountryCode = "RO",
                    queryLanguageCode = "en",
                    queryRegionTerms = listOf("Romania", "RON"),
                    localMarkers = listOf("romania", "romanian", "ron", "lei"),
                )
                "BGN" -> CurrencyRegionProfile(
                    currencyCode = "BGN",
                    regionName = "Bulgaria",
                    googleCountryCode = "BG",
                    queryLanguageCode = "en",
                    queryRegionTerms = listOf("Bulgaria", "BGN"),
                    localMarkers = listOf("bulgaria", "bulgarian", "bgn", "лв"),
                )
                "HRK" -> CurrencyRegionProfile(
                    currencyCode = "HRK",
                    regionName = "Croatia",
                    googleCountryCode = "HR",
                    queryLanguageCode = "en",
                    queryRegionTerms = listOf("Croatia", "HRK"),
                    localMarkers = listOf("croatia", "croatian", "hrk"),
                )
                "ISK" -> CurrencyRegionProfile(
                    currencyCode = "ISK",
                    regionName = "Iceland",
                    googleCountryCode = "IS",
                    queryLanguageCode = "en",
                    queryRegionTerms = listOf("Iceland", "ISK"),
                    localMarkers = listOf("iceland", "icelandic", "isk"),
                )
                else -> {
                    val currencyName = CurrencyList.findByCode(code)?.name ?: code
                    CurrencyRegionProfile(
                        currencyCode = code.ifBlank { "USD" },
                        regionName = currencyName,
                        googleCountryCode = appCountry.ifBlank { "US" },
                        queryLanguageCode = appLocale.language.ifBlank { "en" },
                        queryRegionTerms = listOf(code, currencyName).filter { it.isNotBlank() }.distinct(),
                        localMarkers = listOf(code.lowercase(Locale.ROOT), currencyName.lowercase(Locale.ROOT)).filter { it.isNotBlank() },
                    )
                }
            }
        }

        internal fun normalizeServiceQueryName(rawTitle: String): String {
            val withoutParens = rawTitle.replace(Regex("""\([^)]*\)"""), " ").trim()
            val tokens = withoutParens
                .split(Regex("""\s+"""))
                .asSequence()
                .filter { it.isNotBlank() }
                .toMutableList()
            while ((tokens.size > 1) && (tokens.last().lowercase(Locale.ROOT) in NOISE_SUFFIXES)) {
                tokens.removeAt(tokens.lastIndex)
            }
            return tokens.joinToString(" ").trim()
        }

        internal fun isTrackableServiceName(rawTitle: String): Boolean {
            val cleaned = normalizeServiceQueryName(rawTitle)
            return (cleaned.length >= 2) && (cleaned.lowercase(Locale.ROOT) !in GENERIC_PERSONAL_NAMES)
        }

        internal fun buildSearchQuery(
            serviceName: String,
            regionProfile: CurrencyRegionProfile,
        ): String {
            val safeName = serviceName.replace("\"", "").trim()
            val regionClause = regionProfile.queryRegionTerms
                .joinToString(" OR ") { term -> "\"${term.replace("\"", "")}\"" }
            return "\"$safeName\" (\"price increase\" OR \"price hike\" OR \"raising prices\" OR \"price rise\" OR \"price change\") ($regionClause) when:${LOOKBACK_DAYS}d"
        }

        internal fun stripHtml(raw: String): String {
            return raw
                .replace(Regex("""<[^>]+>"""), " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&nbsp;", " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
        }

        internal fun parseRssDateMillis(pubDateRaw: String, fallbackMillis: Long): Long {
            val trimmed = pubDateRaw.trim()
            if (trimmed.isEmpty()) return fallbackMillis
            return try {
                ZonedDateTime.parse(trimmed, DateTimeFormatter.RFC_1123_DATE_TIME)
                    .toInstant()
                    .toEpochMilli()
            } catch (_: Exception) {
                try {
                    Instant.parse(trimmed).toEpochMilli()
                } catch (_: Exception) {
                    fallbackMillis
                }
            }
        }

        internal fun parseRssXml(
            xml: String,
            nowMillis: Long = System.currentTimeMillis(),
        ): List<RssNewsArticle> {
            if (xml.isBlank()) return emptyList()
            val results = mutableListOf<RssNewsArticle>()
            val factory = XmlPullParserFactory.newInstance().apply {
                isNamespaceAware = false
            }
            val parser = factory.newPullParser().apply {
                setInput(StringReader(xml))
            }

            var insideItem = false
            var title = ""
            var link = ""
            var pubDate = ""
            var sourceName = ""
            var description = ""
            var currentTag = ""

            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        val tag = parser.name?.lowercase(Locale.ROOT).orEmpty()
                        currentTag = tag
                        if (tag == "item") {
                            insideItem = true
                            title = ""
                            link = ""
                            pubDate = ""
                            sourceName = ""
                            description = ""
                        }
                    }
                    XmlPullParser.TEXT -> {
                        if (insideItem) {
                            val text = parser.text.orEmpty()
                            when (currentTag) {
                                "title" -> title += text
                                "link" -> link += text
                                "pubdate" -> pubDate += text
                                "source" -> sourceName += text
                                "description" -> description += text
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        val tag = parser.name?.lowercase(Locale.ROOT).orEmpty()
                        if ((tag == "item") && insideItem) {
                            insideItem = false
                            val cleanTitle = stripHtml(title)
                            val cleanLink = link.trim()
                            val cleanDesc = stripHtml(description)
                            val cleanSource = stripHtml(sourceName).ifBlank {
                                // Google News titles often end with " - Publisher"
                                cleanTitle.substringAfterLast(" - ", "").trim()
                            }
                            if (cleanTitle.isNotBlank() && cleanLink.isNotBlank()) {
                                results.add(
                                    RssNewsArticle(
                                        title = cleanTitle,
                                        link = cleanLink,
                                        pubDateRaw = pubDate.trim(),
                                        publishedAtMillis = parseRssDateMillis(pubDate, nowMillis),
                                        sourceName = cleanSource.ifBlank { "Google News" },
                                        snippet = cleanDesc.take(400),
                                    ),
                                )
                            }
                        }
                        currentTag = ""
                    }
                }
                eventType = parser.next()
            }
            return results
        }

        /**
         * Returns true if [haystackLower] explicitly references another currency or another country/region
         * without referencing the payable's own [regionProfile].
         */
        internal fun hasForeignRegionOrCurrencyConflict(
            haystackLower: String,
            regionProfile: CurrencyRegionProfile,
        ): Boolean {
            val targetCode = regionProfile.currencyCode
            val mentionsTargetRegion = regionProfile.localMarkers.any { marker ->
                haystackLower.contains(marker)
            }
            if (mentionsTargetRegion) {
                return false
            }

            // Check explicit ISO codes (e.g. USD, GBP, EUR) different from targetCode
            val hasForeignCode = EXPLICIT_CODE_REGEX.findAll(haystackLower).any { match ->
                !match.groupValues[1].equals(targetCode, ignoreCase = true)
            }
            if (hasForeignCode) return true

            // Check explicit unambiguous currency symbols (€, £, ₱, ₹, etc.)
            val hasForeignSymbol = EXPLICIT_SYMBOL_TO_CURRENCY.any { (symbol, code) ->
                (code != targetCode) && haystackLower.contains(symbol)
            }
            if (hasForeignSymbol) return true

            // Check qualified dollars like CA$, AU$, S$, HK$, US$
            val hasForeignQualifiedDollar = QUALIFIED_DOLLAR_REGEX.findAll(haystackLower).any { match ->
                val prefix = match.groupValues[1].uppercase(Locale.ROOT)
                val expectedPrefix = when (targetCode) {
                    "USD" -> "US"
                    "CAD" -> "CA"
                    "AUD" -> "AU"
                    "SGD" -> "SG"
                    "HKD" -> "HK"
                    "NZD" -> "NZ"
                    "MXN" -> "MX"
                    else -> ""
                }
                prefix != expectedPrefix
            }
            if (hasForeignQualifiedDollar) return true

            // Bare $ amount (e.g. "$26.99", "$5") is foreign when target currency is non-dollar (e.g. PHP, EUR, GBP)
            val isDollarCurrency = targetCode in setOf("USD", "CAD", "AUD", "SGD", "HKD", "NZD", "MXN")
            if (!isDollarCurrency && BARE_DOLLAR_AMOUNT_REGEX.containsMatchIn(haystackLower)) {
                return true
            }

            // Check explicit foreign country/city markers (e.g. "US plans", "NYC", "United Kingdom")
            val hasForeignCountryMarker = FOREIGN_REGION_EXCLUSIONS.any { (code, markers) ->
                (code != targetCode) && markers.any { marker -> haystackLower.contains(marker) }
            }
            return hasForeignCountryMarker
        }

        internal fun filterRelevantArticles(
            articles: List<RssNewsArticle>,
            serviceName: String,
            regionProfile: CurrencyRegionProfile,
            nowMillis: Long = System.currentTimeMillis(),
        ): List<RssNewsArticle> {
            val cutoffMillis = nowMillis - (LOOKBACK_DAYS * 24L * 60L * 60L * 1000L)
            val serviceTokens = serviceName
                .lowercase(Locale.ROOT)
                .split(Regex("""\s+"""))
                .filter { it.length >= 2 }

            return articles
                .asSequence()
                .filter { (_, _, _, publishedAtMillis) -> publishedAtMillis >= cutoffMillis }
                .filter { (title, _, _, _, _, snippet) ->
                    val haystack = "$title $snippet".lowercase(Locale.ROOT)
                    val mentionsService = serviceTokens.any { token -> haystack.contains(token) }
                    val mentionsPriceChange = PRICE_HIKE_KEYWORDS.any { kw -> haystack.contains(kw) }
                    val hasForeignConflict = hasForeignRegionOrCurrencyConflict(haystack, regionProfile)
                    mentionsService && mentionsPriceChange && !hasForeignConflict
                }
                .sortedByDescending(RssNewsArticle::publishedAtMillis)
                .distinctBy { (title) -> title.lowercase(Locale.ROOT) }
                .take(MAX_ARTICLES_PER_SERVICE)
                .toList()
        }
    }

    private val client = HttpClient(CIO) {
        install(HttpTimeout) {
            connectTimeoutMillis = 10_000
            requestTimeoutMillis = 20_000
            socketTimeoutMillis = 20_000
        }
    }

    suspend fun fetchPriceIncreaseCandidates(
        serviceName: String,
        currencyCode: String,
        locale: Locale = Locale.getDefault(),
    ): Pair<CurrencyRegionProfile, List<RssNewsArticle>> = withContext(Dispatchers.IO) {
        val regionProfile = resolveRegionProfile(currencyCode = currencyCode, appLocale = locale)
        val cleanedName = normalizeServiceQueryName(serviceName)
        if (!isTrackableServiceName(cleanedName)) return@withContext regionProfile to emptyList()

        val query = buildSearchQuery(cleanedName, regionProfile)
        val encodedQuery = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
        val lang = regionProfile.queryLanguageCode.ifBlank { "en" }
        val country = regionProfile.googleCountryCode.ifBlank { "US" }
        val url = "$rssBaseUrl?q=$encodedQuery&hl=$lang-$country&gl=$country&ceid=$country:$lang"

        try {
            val response = client.get(url) {
                header("User-Agent", USER_AGENT)
            }
            if (response.status != HttpStatusCode.OK) {
                safeLogWarn("Google News RSS returned ${response.status.value} for $cleanedName ($country)")
                return@withContext regionProfile to emptyList()
            }
            val xml = response.bodyAsText()
            val parsed = parseRssXml(xml)
            regionProfile to filterRelevantArticles(parsed, cleanedName, regionProfile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            safeLogWarn("Failed fetching RSS for $cleanedName ($country): ${e.message}")
            regionProfile to emptyList()
        }
    }

    private fun safeLogWarn(message: String) {
        try {
            Log.w(TAG, message)
        } catch (_: Throwable) {
            // Safe no-op in pure JVM unit tests
        }
    }
}
