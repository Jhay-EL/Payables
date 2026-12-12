package com.app.payables

import com.app.payables.data.ApiCallStatus
import com.app.payables.data.ApiProvider
import com.app.payables.data.ApiUsageTracker
import com.app.payables.data.CurrencyApiService
import com.app.payables.data.CurrencyExchangeRepository
import com.app.payables.data.CurrencyFetchResult
import com.app.payables.data.CurrencyList
import com.app.payables.data.CurrencyQuotaResult
import com.app.payables.data.CurrencyRateSource
import com.app.payables.data.ExchangeRate
import com.app.payables.data.ExchangeRateDao
import com.app.payables.data.GeminiResult
import com.app.payables.data.GeminiSubscriptionService
import com.app.payables.data.GeminiUsageFeature
import com.app.payables.data.InMemoryApiUsageStorage
import com.app.payables.data.Payable
import com.app.payables.data.PayableDao
import com.app.payables.data.PayableRepository
import com.app.payables.data.SpendingTimeframe
import com.app.payables.util.BrandSearchOutcome
import com.app.payables.util.BrandfetchQuotaResult
import com.app.payables.util.LogoKitService
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.Closeable
import java.io.InputStreamReader
import java.lang.reflect.Proxy
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.time.LocalDate
import kotlin.concurrent.thread

class ApiConfigAndServicesTest {

    private class FakeExchangeRateDao(
        initialRates: List<ExchangeRate> = emptyList()
    ) : ExchangeRateDao {
        private val state = MutableStateFlow(initialRates)
        var replaceAllCalls = 0
            private set

        override suspend fun getRate(currencyCode: String): ExchangeRate? =
            state.value.firstOrNull { it.currencyCode == currencyCode }

        override fun getAllRates(): Flow<List<ExchangeRate>> = state

        override suspend fun getAllRatesList(): List<ExchangeRate> = state.value

        override suspend fun getLastUpdateTimestamp(): Long? =
            state.value.maxOfOrNull { it.lastUpdatedAt }

        override suspend fun getCachedBaseCurrency(): String? =
            state.value.firstOrNull()?.baseCurrency

        override suspend fun insertAll(rates: List<ExchangeRate>) {
            val merged = state.value.associateBy { it.currencyCode }.toMutableMap()
            rates.forEach { merged[it.currencyCode] = it }
            state.value = merged.values.toList()
        }

        override suspend fun deleteAll() {
            state.value = emptyList()
        }

        override suspend fun replaceAll(rates: List<ExchangeRate>) {
            replaceAllCalls++
            state.value = rates.toList()
        }
    }

    private data class MockHttpResponse(
        val status: Int,
        val body: String,
        val headers: Map<String, String> = emptyMap(),
    )

    private class TinyTestHttpServer(
        private val handler: (path: String, query: String?, authHeader: String?, apiKeyHeader: String?, googKeyHeader: String?) -> MockHttpResponse
    ) : Closeable {
        private val running = AtomicBoolean(true)
        private val serverSocket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        val baseUrl: String get() = "http://127.0.0.1:${serverSocket.localPort}"

        private val acceptThread = thread(isDaemon = true) {
            while (running.get()) {
                val socket = try {
                    serverSocket.accept()
                } catch (_: Exception) {
                    break
                }
                thread(isDaemon = true) {
                    socket.use { client ->
                        val reader = BufferedReader(InputStreamReader(client.getInputStream(), Charsets.UTF_8))
                        val requestLine = reader.readLine() ?: return@use
                        val rawTarget = requestLine.split(" ").getOrNull(1) ?: "/"
                        val path = rawTarget.substringBefore("?")
                        val query = if ("?" in rawTarget) rawTarget.substringAfter("?") else null

                        val headers = mutableMapOf<String, String>()
                        var contentLength = 0
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                            val colonIdx = line.indexOf(':')
                            if (colonIdx > 0) {
                                val name = line.substring(0, colonIdx).trim().lowercase()
                                val value = line.substring(colonIdx + 1).trim()
                                headers[name] = value
                                if (name == "content-length") {
                                    contentLength = value.toIntOrNull() ?: 0
                                }
                            }
                        }
                        if (contentLength > 0) {
                            val bodyChars = CharArray(contentLength)
                            var read = 0
                            while (read < contentLength) {
                                val n = reader.read(bodyChars, read, contentLength - read)
                                if (n <= 0) break
                                read += n
                            }
                        }

                        val mock = handler(
                            path,
                            query,
                            headers["authorization"],
                            headers["apikey"],
                            headers["x-goog-api-key"],
                        )
                        val bytes = mock.body.toByteArray(Charsets.UTF_8)
                        val reason = when (mock.status) {
                            200 -> "OK"
                            401 -> "Unauthorized"
                            403 -> "Forbidden"
                            404 -> "Not Found"
                            422 -> "Unprocessable Entity"
                            429 -> "Too Many Requests"
                            else -> "Error"
                        }
                        val responseHeader = buildString {
                            append("HTTP/1.1 ${mock.status} $reason\r\n")
                            append("Content-Type: application/json; charset=utf-8\r\n")
                            mock.headers.forEach { (k, v) ->
                                append("$k: $v\r\n")
                            }
                            append("Content-Length: ${bytes.size}\r\n")
                            append("Connection: close\r\n\r\n")
                        }
                        val out = client.getOutputStream()
                        out.write(responseHeader.toByteArray(Charsets.US_ASCII))
                        out.write(bytes)
                        out.flush()
                    }
                }
            }
        }

        override fun close() {
            running.set(false)
            try { serverSocket.close() } catch (_: Exception) {}
            acceptThread.interrupt()
        }
    }

    private fun startServer(
        handler: (path: String, query: String?, authHeader: String?, apiKeyHeader: String?) -> Pair<Int, String>
    ): Pair<TinyTestHttpServer, String> {
        val server = TinyTestHttpServer { path, query, authHeader, apiKeyHeader, _ ->
            val (status, body) = handler(path, query, authHeader, apiKeyHeader)
            MockHttpResponse(status, body)
        }
        return server to server.baseUrl
    }

    private fun startServerWithHeaders(
        handler: (path: String, query: String?, authHeader: String?, apiKeyHeader: String?, googKeyHeader: String?) -> MockHttpResponse
    ): Pair<TinyTestHttpServer, String> {
        val server = TinyTestHttpServer(handler)
        return server to server.baseUrl
    }

    @Test
    fun currencyList_matchesFreecurrencySupported33Currencies() {
        assertEquals(33, CurrencyList.all.size)
        assertTrue(CurrencyList.isSupported("EUR"))
        assertTrue(CurrencyList.isSupported("USD"))
        assertTrue(CurrencyList.isSupported("ISK"))
        assertTrue(CurrencyList.isSupported("HRK"))
        assertFalse(CurrencyList.isSupported("AED"))
        assertFalse(CurrencyList.isSupported("TWD"))
        assertFalse(CurrencyList.isSupported("PKR"))
        assertFalse(CurrencyList.isSupported("NGN"))
    }

    @Test
    fun currencyApiService_keyPrecedenceValidationAndErrorClassification() = runBlocking {
        val seenKeys = mutableListOf<String?>()
        val seenCurrencies = mutableListOf<String?>()
        val (server, baseUrl) = startServer { _, query, _, apiKeyHeader ->
            seenKeys.add(apiKeyHeader)
            val baseCurrency = query?.split("&")?.firstOrNull { it.startsWith("base_currency=") }
                ?.substringAfter("=")
            seenCurrencies.add(baseCurrency)
            when (apiKeyHeader) {
                "custom-valid" -> 200 to """{"data":{"EUR":1.0,"USD":1.15}}"""
                "default-valid" -> 200 to """{"data":{"EUR":1.0,"USD":1.10}}"""
                "bad-401" -> 401 to """{"message":"Invalid authentication credentials"}"""
                "bad-403" -> 403 to """{"message":"Forbidden"}"""
                "limit-429" -> 429 to """{"message":"Rate limit"}"""
                else -> 500 to """{}"""
            }
        }

        try {
            val service = CurrencyApiService(baseUrl = "$baseUrl/v1/latest", defaultFallbackKey = "default-valid")

            // Custom key with whitespace is sanitized and overrides default
            val customRes = service.fetchLatestRatesResult("EUR", "  custom-valid \n ")
            assertTrue(customRes is CurrencyFetchResult.Success)
            assertEquals("custom-valid", seenKeys.last())
            assertEquals(1.15, (customRes as CurrencyFetchResult.Success).response.data["USD"] ?: 0.0, 0.0001)

            // Blank custom key falls back to default
            val fallbackRes = service.fetchLatestRatesResult("EUR", "   ")
            assertTrue(fallbackRes is CurrencyFetchResult.Success)
            assertEquals("default-valid", seenKeys.last())

            // validateApiKey never falls back to default on blank input
            assertEquals(CurrencyFetchResult.MissingApiKey, service.validateApiKey("   ", "EUR"))

            // Auth & quota status classification
            assertEquals(CurrencyFetchResult.InvalidApiKey, service.validateApiKey("bad-401", "EUR"))
            assertEquals(CurrencyFetchResult.InvalidApiKey, service.validateApiKey("bad-403", "EUR"))
            assertEquals(CurrencyFetchResult.RateLimitExceeded, service.validateApiKey("limit-429", "EUR"))

            // Unsupported currency short-circuits without hitting server
            val countBeforeUnsupported = seenKeys.size
            val unsupported = service.fetchLatestRatesResult("AED", "custom-valid")
            assertEquals(CurrencyFetchResult.UnsupportedCurrency("AED"), unsupported)
            assertEquals(countBeforeUnsupported, seenKeys.size)

            // Missing both custom and default keys returns MissingApiKey
            val keylessService = CurrencyApiService(baseUrl = "$baseUrl/v1/latest", defaultFallbackKey = "")
            assertEquals(CurrencyFetchResult.MissingApiKey, keylessService.fetchLatestRatesResult("EUR", ""))

            service.close()
            keylessService.close()
        } finally {
            server.close()
        }
    }

    @Test
    fun currencyExchangeRepository_refreshForUpdatedKeyBypassesCacheAndCoalescesConcurrentCalls() = runBlocking {
        val requestCounter = AtomicInteger(0)
        var activeKey = "initial-key"
        val (server, baseUrl) = startServer { _, _, _, apiKeyHeader ->
            val count = requestCounter.incrementAndGet()
            when (apiKeyHeader) {
                "initial-key" -> 200 to """{"data":{"EUR":1.0,"USD":1.10}}"""
                "new-custom-key" -> 200 to """{"data":{"EUR":1.0,"USD":1.25}}"""
                "invalid-key" -> 401 to """{"message":"Unauthorized"}"""
                else -> 500 to """{"count":$count}"""
            }
        }

        try {
            val service = CurrencyApiService(baseUrl = "$baseUrl/v1/latest", defaultFallbackKey = "initial-key")
            val freshTimestamp = System.currentTimeMillis()
            val dao = FakeExchangeRateDao(
                listOf(ExchangeRate("USD", rate = 1.10, baseCurrency = "EUR", lastUpdatedAt = freshTimestamp))
            )
            val repo = CurrencyExchangeRepository(dao, service) { activeKey }

            // Cache is fresh, so ensureRatesUpdated skips network
            assertTrue(repo.ensureRatesUpdated("EUR"))
            assertEquals(0, requestCounter.get())

            // Invalid custom key validation fails and preserves existing cached rates
            val invalidOutcome = repo.validateAndRefreshWithKey("invalid-key", "EUR")
            assertEquals(CurrencyFetchResult.InvalidApiKey, invalidOutcome)
            assertEquals(1.10, dao.getRate("USD")?.rate ?: 0.0, 0.0001)

            // Valid custom key validation atomically updates cached rates immediately
            val validOutcome = repo.validateAndRefreshWithKey("new-custom-key", "EUR")
            assertTrue(validOutcome is CurrencyFetchResult.Success)
            assertEquals(1.25, dao.getRate("USD")?.rate ?: 0.0, 0.0001)
            assertEquals(1, dao.replaceAllCalls)

            // Clearing back to default via refreshForUpdatedApiKey bypasses fresh cache
            activeKey = ""
            val revertedOutcome = repo.refreshForUpdatedApiKey("EUR")
            assertTrue(revertedOutcome is CurrencyFetchResult.Success)
            assertEquals(1.10, dao.getRate("USD")?.rate ?: 0.0, 0.0001)

            // Concurrent ensureRatesUpdated on empty cache only issues 1 HTTP request
            dao.deleteAll()
            requestCounter.set(0)
            val results = (1..5).map {
                async { repo.ensureRatesUpdated("EUR") }
            }.awaitAll()
            assertTrue(results.all { it })
            assertEquals(1, requestCounter.get())

            service.close()
        } finally {
            server.close()
        }
    }

    @Test
    fun currencyExchangeRepository_fallsBackToKeylessFxApisWhenFreecurrencyFailsOrQuotas() = runBlocking {
        var failPrimaryWith429 = true
        var failCdn = false
        var failMirror = false
        val seenPaths = mutableListOf<String>()

        val (server, baseUrl) = startServer { path, query, _, _ ->
            seenPaths.add(path + (query?.let { "?$it" } ?: ""))
            when {
                path == "/v1/latest" && failPrimaryWith429 -> 429 to """{"message":"Quota exceeded"}"""
                path == "/v1/latest" -> 200 to """{"data":{"EUR":1.0,"USD":1.20}}"""
                path == "/cdn/eur.json" && failCdn -> 503 to """{}"""
                path == "/cdn/eur.json" -> 200 to """{"date":"2026-12-12","eur":{"usd":1.08,"rub":95.5,"hrk":7.5345,"btc":0.00001}}"""
                path == "/mirror/eur.json" && failMirror -> 500 to """{}"""
                path == "/mirror/eur.json" -> 200 to """{"date":"2026-12-12","eur":{"usd":1.09,"rub":96.0,"hrk":7.5345}}"""
                path == "/frankfurter/latest" -> 200 to """{"amount":1.0,"base":"EUR","date":"2026-12-12","rates":{"USD":1.11,"RUB":97.0}}"""
                else -> 404 to """{}"""
            }
        }

        try {
            val service = CurrencyApiService(
                baseUrl = "$baseUrl/v1/latest",
                statusUrl = "$baseUrl/v1/status",
                defaultFallbackKey = "fc-key",
                fawazahmed0PrimaryBaseUrl = "$baseUrl/cdn",
                fawazahmed0MirrorBaseUrl = "$baseUrl/mirror",
                frankfurterLatestUrl = "$baseUrl/frankfurter/latest",
            )
            val dao = FakeExchangeRateDao()
            var lastRecordedSource: CurrencyRateSource? = null
            val repo = CurrencyExchangeRepository(
                exchangeRateDao = dao,
                apiService = service,
                customApiKeyProvider = { "" },
                fallbackEnabled = true,
                onRateSourceUpdated = { lastRecordedSource = it },
            )

            // 1. Primary 429 falls back to fawazahmed0 CDN, filtering out unsupported codes like BTC
            val cdnRes = repo.refreshRatesDetailed("EUR")
            assertTrue(cdnRes is CurrencyFetchResult.Success)
            assertEquals(CurrencyRateSource.FAWAZAHMED0, lastRecordedSource)
            assertEquals(1.08, dao.getRate("USD")?.rate ?: 0.0, 0.0001)
            assertEquals(95.5, dao.getRate("RUB")?.rate ?: 0.0, 0.0001)
            assertEquals(7.5345, dao.getRate("HRK")?.rate ?: 0.0, 0.0001)
            assertNull(dao.getRate("BTC"))

            // 2. CDN outage fails over to Cloudflare Pages mirror
            failCdn = true
            val mirrorRes = repo.refreshRatesDetailed("EUR")
            assertTrue(mirrorRes is CurrencyFetchResult.Success)
            assertEquals(CurrencyRateSource.FAWAZAHMED0, lastRecordedSource)
            assertEquals(1.09, dao.getRate("USD")?.rate ?: 0.0, 0.0001)

            // 3. Both fawazahmed0 endpoints down falls back to Frankfurter + fixed HRK peg
            failMirror = true
            val frankfurterRes = repo.refreshRatesDetailed("EUR")
            assertTrue(frankfurterRes is CurrencyFetchResult.Success)
            assertEquals(CurrencyRateSource.FRANKFURTER, lastRecordedSource)
            assertEquals(1.11, dao.getRate("USD")?.rate ?: 0.0, 0.0001)
            assertEquals(7.53450, dao.getRate("HRK")?.rate ?: 0.0, 0.0001)

            // 4. HRK base query on Frankfurter derives cross-rates via EUR peg
            val hrkRes = service.fetchPublicFallbackRates("HRK")
            assertTrue(hrkRes is CurrencyFetchResult.Success)
            val hrkData = (hrkRes as CurrencyFetchResult.Success).response.data
            assertEquals(1.0, hrkData["HRK"] ?: 0.0, 0.0001)
            assertEquals(1.0 / 7.53450, hrkData["EUR"] ?: 0.0, 0.0001)

            service.close()
        } finally {
            server.close()
        }
    }

    @Test
    fun logoKitService_normalizesDomainsParsesJsonAndClassifiesHttpErrors() = runBlocking {
        assertEquals("apple.com", LogoKitService.normalizeDomain("Apple"))
        assertEquals("netflix.com", LogoKitService.normalizeDomain("https://www.netflix.com/browse?track=1"))
        assertEquals("spotify.com", LogoKitService.normalizeDomain("http://spotify.com/"))
        assertEquals("", LogoKitService.normalizeDomain("   "))

        val validPayload = """
            {
              "name": "Netflix",
              "domain": "netflix.com",
              "logos": [
                {
                  "type": "icon",
                  "theme": "dark",
                  "formats": [
                    {"src": "https://cdn.example/netflix.png", "format": "png"}
                  ]
                }
              ],
              "colors": [{"hex": "#E50914", "type": "accent"}]
            }
        """.trimIndent()

        val (server, baseUrl) = startServer { path, _, authHeader, _ ->
            when (authHeader) {
                "Bearer bf-valid" -> {
                    if (path.endsWith("/netflix.com") || path.endsWith("/brandfetch.com")) {
                        200 to validPayload
                    } else {
                        404 to """{"message":"Not found"}"""
                    }
                }
                "Bearer bf-401" -> 401 to """{"message":"Unauthorized"}"""
                "Bearer bf-403" -> 403 to """{"message":"Forbidden"}"""
                "Bearer bf-429" -> 429 to """{"message":"Too Many Requests"}"""
                else -> 500 to """{}"""
            }
        }

        try {
            val apiBase = "$baseUrl/v2/brands/"

            val ok = LogoKitService.searchBrandsWithKey("https://www.netflix.com/browse", " bf-valid \n", apiBase)
            assertTrue(ok is BrandSearchOutcome.Success)
            val brand = (ok as BrandSearchOutcome.Success).results.single()
            assertEquals("Netflix", brand.name)
            assertEquals("#E50914", brand.colors.single().hex)

            val notFound = LogoKitService.searchBrandsWithKey("unknownbrand123", "bf-valid", apiBase)
            assertEquals(BrandSearchOutcome.NotFound("unknownbrand123.com"), notFound)

            assertEquals(BrandSearchOutcome.MissingApiKey, LogoKitService.validateApiKey("   ", apiBase))
            assertEquals(BrandSearchOutcome.InvalidApiKey, LogoKitService.validateApiKey("bf-401", apiBase))
            assertEquals(BrandSearchOutcome.InvalidApiKey, LogoKitService.validateApiKey("bf-403", apiBase))
            assertEquals(BrandSearchOutcome.RateLimitExceeded, LogoKitService.validateApiKey("bf-429", apiBase))
            assertTrue(LogoKitService.validateApiKey("bf-valid", apiBase) is BrandSearchOutcome.Success)

            // Guard against JSON null coercing to literal "null"
            val nullNamePayload = """{"name": null, "domain": "x.com", "logos": []}"""
            assertNull(LogoKitService.parseBrandData(nullNamePayload))
        } finally {
            server.close()
        }
    }

    @Test
    fun payableRepository_convertedInsightsDoesNotFallbackMissingRatesToOne() = runBlocking {
        val payableEur = Payable.create(
            id = "p-eur",
            title = "Rent",
            amount = "100.00",
            billingDate = LocalDate.now(),
            currency = "EUR",
            billingCycle = "Monthly"
        )
        val payableUsd = Payable.create(
            id = "p-usd",
            title = "Cloud",
            amount = "110.00",
            billingDate = LocalDate.now(),
            currency = "USD",
            billingCycle = "Monthly"
        )
        val payableMissingRate = Payable.create(
            id = "p-jpy",
            title = "Legacy",
            amount = "50.00",
            billingDate = LocalDate.now(),
            currency = "JPY",
            billingCycle = "Monthly"
        )

        val proxyDao = Proxy.newProxyInstance(
            PayableDao::class.java.classLoader,
            arrayOf(PayableDao::class.java)
        ) { _, method, _ ->
            if (method.name == "getActivePayables") {
                flowOf(listOf(payableEur, payableUsd, payableMissingRate))
            } else {
                throw UnsupportedOperationException("Unexpected call: ${method.name}")
            }
        } as PayableDao

        val repo = PayableRepository(proxyDao, context = null)
        // Rates cached for EUR, missing JPY completely
        val ratesByCode = mapOf(
            "USD" to ExchangeRate("USD", rate = 1.10, baseCurrency = "EUR", lastUpdatedAt = 0L)
        )

        val monthlyTotal = repo.getAverageCostConverted(
            timeframe = SpendingTimeframe.Monthly,
            mainCurrency = "EUR",
            exchangeRatesByCode = ratesByCode
        ).first()

        // 100 EUR + (110 / 1.10 = 100 EUR) + 50 (raw fallback without bogus toRate/fromRate) = 250.0
        assertEquals(250.0, monthlyTotal, 0.01)

        // When rates are cached for a different base currency (GBP) and EUR is missing from map,
        // USD must NOT be converted at bogus toRate=1.0 / 1.25; saved/raw fallback applies safely.
        val gbpOnlyRates = mapOf(
            "USD" to ExchangeRate("USD", rate = 1.25, baseCurrency = "GBP", lastUpdatedAt = 0L)
        )
        val noBogusConversion = repo.getAverageCostConverted(
            timeframe = SpendingTimeframe.Monthly,
            mainCurrency = "EUR",
            exchangeRatesByCode = gbpOnlyRates
        ).first()
        assertNotNull(noBogusConversion)
        assertEquals(260.0, noBogusConversion, 0.01)
    }

    @Test
    fun apiServices_recordUsageQuotaHeadersAndGeminiTokens() = runBlocking {
        val tracker = ApiUsageTracker(InMemoryApiUsageStorage())
        val (server, baseUrl) = startServerWithHeaders { path, _, authHeader, apiKeyHeader, googKeyHeader ->
            when {
                path == "/v1/status" && apiKeyHeader == "fc-key" -> MockHttpResponse(
                    status = 200,
                    body = """
                        {
                          "quotas": {"month": {"total": 5000, "used": 120, "remaining": 4880}},
                          "plan": {"name": "free", "status": "active", "renews_at": "2027-01-01T00:00:00+00:00"}
                        }
                    """.trimIndent(),
                )
                path == "/v1/latest" && apiKeyHeader == "fc-key" -> MockHttpResponse(
                    status = 200,
                    body = """{"data":{"EUR":1.0,"USD":1.12}}""",
                    headers = mapOf(
                        "x-ratelimit-limit-quota-month" to "5000",
                        "x-ratelimit-remaining-quota-month" to "4879",
                    ),
                )
                path == "/v2/viewer" && authHeader == "Bearer bf-key" -> MockHttpResponse(
                    status = 200,
                    body = """{"name":"Payables Key","usage":{"used":42,"quota":500}}""",
                )
                path.startsWith("/v2/brands/") && authHeader == "Bearer bf-key" -> MockHttpResponse(
                    status = 200,
                    body = """
                        {
                          "name":"Spotify",
                          "domain":"spotify.com",
                          "logos":[{"type":"icon","theme":"dark","formats":[{"src":"https://cdn.example/s.png","format":"png"}]}]
                        }
                    """.trimIndent(),
                    headers = mapOf(
                        "x-api-key-quota" to "500",
                        "x-api-key-approximate-usage" to "43",
                    ),
                )
                path.endsWith(":generateContent") && googKeyHeader == "gem-key" -> MockHttpResponse(
                    status = 200,
                    body = """
                        {
                          "candidates":[{"content":{"parts":[{"text":"Use annual billing."}]},"finishReason":"STOP"}],
                          "usageMetadata":{
                            "promptTokenCount":120,
                            "candidatesTokenCount":30,
                            "thoughtsTokenCount":15,
                            "totalTokenCount":165
                          }
                        }
                    """.trimIndent(),
                )
                path.endsWith(":generateContent") && googKeyHeader == "gem-429" -> MockHttpResponse(
                    status = 429,
                    body = """{"error":{"message":"Quota exceeded"}}""",
                )
                else -> MockHttpResponse(status = 401, body = """{"error":"unauthorized"}""")
            }
        }

        try {
            val currencyService = CurrencyApiService(
                baseUrl = "$baseUrl/v1/latest",
                statusUrl = "$baseUrl/v1/status",
                defaultFallbackKey = "",
                usageTracker = tracker,
            )
            val fcStatus = currencyService.fetchQuotaStatus("fc-key")
            assertTrue(fcStatus is CurrencyQuotaResult.Success)
            // Status check does NOT increment local request counter
            assertEquals(0, tracker.getStatsForKey(ApiProvider.FREECURRENCY, "fc-key").requestsThisMonth)
            assertEquals(4880L, tracker.getStatsForKey(ApiProvider.FREECURRENCY, "fc-key").remoteQuota?.remaining)

            // Subsequent /v1/latest increments local counter AND updates passive headers while preserving plan metadata
            assertTrue(currencyService.fetchLatestRatesResult("EUR", "fc-key") is CurrencyFetchResult.Success)
            val fcAfterLatest = tracker.getStatsForKey(ApiProvider.FREECURRENCY, "fc-key")
            assertEquals(1, fcAfterLatest.requestsThisMonth)
            assertEquals(4879L, fcAfterLatest.remoteQuota?.remaining)
            assertEquals("free", fcAfterLatest.remoteQuota?.planName)

            val bfViewer = LogoKitService.fetchQuotaStatusWithKey(
                apiKey = "bf-key",
                isCustomKey = true,
                viewerUrl = "$baseUrl/v2/viewer",
                usageTracker = tracker,
            )
            assertTrue(bfViewer is BrandfetchQuotaResult.Success)
            assertEquals(0, tracker.getStatsForKey(ApiProvider.BRANDFETCH, "bf-key").requestsThisMonth)
            assertEquals(458L, tracker.getStatsForKey(ApiProvider.BRANDFETCH, "bf-key").remoteQuota?.remaining)

            assertTrue(
                LogoKitService.searchBrandsWithKey(
                    brandInput = "spotify.com",
                    apiKey = "bf-key",
                    apiBase = "$baseUrl/v2/brands/",
                    isCustomKey = true,
                    usageTracker = tracker,
                ) is BrandSearchOutcome.Success,
            )
            val bfAfterSearch = tracker.getStatsForKey(ApiProvider.BRANDFETCH, "bf-key")
            assertEquals(1, bfAfterSearch.requestsThisMonth)
            assertEquals(43L, bfAfterSearch.remoteQuota?.used)
            assertTrue(bfAfterSearch.remoteQuota?.isApproximate == true)

            val geminiService = GeminiSubscriptionService(
                baseUrl = "$baseUrl/v1beta/models",
                usageTracker = tracker,
            )
            val gemOk = geminiService.generateText(
                prompt = "How can I save?",
                apiKey = "gem-key",
                feature = GeminiUsageFeature.ADVISOR,
            )
            assertTrue(gemOk is GeminiResult.Success)
            val gem429 = geminiService.generateText(
                prompt = "Check hike",
                apiKey = "gem-429",
                feature = GeminiUsageFeature.PRICE_TRACKER,
            )
            assertEquals(GeminiResult.RateLimitExceeded, gem429)

            val gemStats = tracker.getStats(ApiProvider.GEMINI)
            assertEquals(2, gemStats.requestsThisMonth)
            assertEquals(1, gemStats.rateLimitHitsThisMonth)
            assertEquals(120L, gemStats.promptTokensThisMonth)
            assertEquals(30L, gemStats.outputTokensThisMonth)
            assertEquals(15L, gemStats.thoughtTokensThisMonth)
            assertEquals(165L, gemStats.totalTokensThisMonth)
            assertEquals(1, gemStats.geminiFeatureCountsThisMonth[GeminiUsageFeature.ADVISOR.storageKey])
            assertEquals(1, gemStats.geminiFeatureCountsThisMonth[GeminiUsageFeature.PRICE_TRACKER.storageKey])
            assertEquals(ApiCallStatus.RATE_LIMITED, gemStats.lastStatus)

            currencyService.close()
        } finally {
            server.close()
        }
    }
}
