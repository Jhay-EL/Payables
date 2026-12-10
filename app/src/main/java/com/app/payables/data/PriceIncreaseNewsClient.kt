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

/**
 * Fetches and pre-filters public Google News RSS feeds for subscription price increase news.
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

        internal fun buildSearchQuery(serviceName: String): String {
            val safeName = serviceName.replace("\"", "").trim()
            return "\"$safeName\" (\"price increase\" OR \"price hike\" OR \"raising prices\" OR \"price rise\" OR \"price change\") when:${LOOKBACK_DAYS}d"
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

        internal fun filterRelevantArticles(
            articles: List<RssNewsArticle>,
            serviceName: String,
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
                    mentionsService && mentionsPriceChange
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
        locale: Locale = Locale.getDefault(),
    ): List<RssNewsArticle> = withContext(Dispatchers.IO) {
        val cleanedName = normalizeServiceQueryName(serviceName)
        if (!isTrackableServiceName(cleanedName)) return@withContext emptyList()

        val query = buildSearchQuery(cleanedName)
        val encodedQuery = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
        val lang = locale.language.ifBlank { "en" }
        val country = locale.country.ifBlank { "US" }
        val url = "$rssBaseUrl?q=$encodedQuery&hl=$lang-$country&gl=$country&ceid=$country:$lang"

        try {
            val response = client.get(url) {
                header("User-Agent", USER_AGENT)
            }
            if (response.status != HttpStatusCode.OK) {
                safeLogWarn("Google News RSS returned ${response.status.value} for $cleanedName")
                return@withContext emptyList()
            }
            val xml = response.bodyAsText()
            val parsed = parseRssXml(xml)
            filterRelevantArticles(parsed, cleanedName)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            safeLogWarn("Failed fetching RSS for $cleanedName: ${e.message}")
            emptyList()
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
