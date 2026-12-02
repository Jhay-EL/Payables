package com.app.payables

import com.app.payables.data.CurrencyApiService
import com.app.payables.data.CurrencyExchangeRepository
import com.app.payables.data.CurrencyFetchResult
import com.app.payables.data.CurrencyList
import com.app.payables.data.ExchangeRate
import com.app.payables.data.ExchangeRateDao
import com.app.payables.data.Payable
import com.app.payables.data.PayableDao
import com.app.payables.data.PayableRepository
import com.app.payables.data.SpendingTimeframe
import com.app.payables.util.BrandSearchOutcome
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

    private class TinyTestHttpServer(
        private val handler: (path: String, query: String?, authHeader: String?, apiKeyHeader: String?) -> Pair<Int, String>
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
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                            val colonIdx = line.indexOf(':')
                            if (colonIdx > 0) {
                                headers[line.substring(0, colonIdx).trim().lowercase()] =
                                    line.substring(colonIdx + 1).trim()
                            }
                        }

                        val (status, body) = handler(path, query, headers["authorization"], headers["apikey"])
                        val bytes = body.toByteArray(Charsets.UTF_8)
                        val reason = when (status) {
                            200 -> "OK"
                            401 -> "Unauthorized"
                            403 -> "Forbidden"
                            404 -> "Not Found"
                            422 -> "Unprocessable Entity"
                            429 -> "Too Many Requests"
                            else -> "Error"
                        }
                        val responseHeader = buildString {
                            append("HTTP/1.1 $status $reason\r\n")
                            append("Content-Type: application/json; charset=utf-8\r\n")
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
}
