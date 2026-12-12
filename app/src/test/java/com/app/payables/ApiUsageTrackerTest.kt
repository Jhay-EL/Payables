package com.app.payables

import com.app.payables.data.ApiCallStatus
import com.app.payables.data.ApiProvider
import com.app.payables.data.ApiUsageTracker
import com.app.payables.data.GeminiUsageFeature
import com.app.payables.data.InMemoryApiUsageStorage
import com.app.payables.data.RemoteQuotaSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class ApiUsageTrackerTest {

    @Test
    fun tracker_handlesDailyAndMonthlyRolloverAndPersistsAcrossInstances() {
        val storage = InMemoryApiUsageStorage()
        var currentDay = LocalDate.of(2026, 12, 12)
        var currentTimeMs = 1_000L

        val tracker = ApiUsageTracker(
            storage = storage,
            clock = { currentTimeMs },
            localDateProvider = { currentDay },
        )

        tracker.recordRequest(
            provider = ApiProvider.GEMINI,
            status = ApiCallStatus.OK,
            promptTokens = 100L,
            outputTokens = 40L,
            thoughtTokens = 20L,
            totalTokens = 160L,
            geminiFeature = GeminiUsageFeature.ADVISOR,
        )
        tracker.recordRequest(
            provider = ApiProvider.GEMINI,
            status = ApiCallStatus.RATE_LIMITED,
            errorDetail = "HTTP 429",
            geminiFeature = GeminiUsageFeature.PRICE_TRACKER,
        )

        val day1 = tracker.getStats(ApiProvider.GEMINI)
        assertEquals(2, day1.requestsToday)
        assertEquals(2, day1.requestsThisMonth)
        assertEquals(2, day1.totalRequests)
        assertEquals(1, day1.rateLimitHitsThisMonth)
        assertEquals(100L, day1.promptTokensThisMonth)
        assertEquals(40L, day1.outputTokensThisMonth)
        assertEquals(20L, day1.thoughtTokensThisMonth)
        assertEquals(160L, day1.totalTokensThisMonth)
        assertEquals(1, day1.geminiFeatureCountsThisMonth[GeminiUsageFeature.ADVISOR.storageKey])
        assertEquals(1, day1.geminiFeatureCountsThisMonth[GeminiUsageFeature.PRICE_TRACKER.storageKey])

        // Rehydrate from serialized storage on next day in same month
        currentDay = LocalDate.of(2026, 12, 13)
        currentTimeMs = 2_000L
        val reloadedSameMonth = ApiUsageTracker(
            storage = storage,
            clock = { currentTimeMs },
            localDateProvider = { currentDay },
        )
        val day2 = reloadedSameMonth.getStats(ApiProvider.GEMINI)
        assertEquals(0, day2.requestsToday)
        assertEquals(2, day2.requestsThisMonth)
        assertEquals(2, day2.totalRequests)
        assertEquals(160L, day2.totalTokensThisMonth)

        // Advance to next month: monthly counters reset, all-time totals remain
        currentDay = LocalDate.of(2027, 1, 1)
        val nextMonth = reloadedSameMonth.getStats(ApiProvider.GEMINI)
        assertEquals(0, nextMonth.requestsToday)
        assertEquals(0, nextMonth.requestsThisMonth)
        assertEquals(0, nextMonth.rateLimitHitsThisMonth)
        assertEquals(0L, nextMonth.totalTokensThisMonth)
        assertEquals(2, nextMonth.totalRequests)
        assertEquals(160L, nextMonth.totalTokensAllTime)
        assertTrueEmpty(nextMonth.geminiFeatureCountsThisMonth)
    }

    @Test
    fun tracker_separatesRemoteQuotaByKeyFingerprintAndResetsCleanly() {
        val storage = InMemoryApiUsageStorage()
        val tracker = ApiUsageTracker(storage = storage)

        val keyA = "key-alpha"
        val keyB = "key-beta"
        assertNotEquals(ApiUsageTracker.keyFingerprint(keyA), ApiUsageTracker.keyFingerprint(keyB))
        assertEquals("", ApiUsageTracker.keyFingerprint("   "))

        tracker.recordRequest(ApiProvider.FREECURRENCY, ApiCallStatus.OK)
        tracker.updateRemoteQuota(
            ApiProvider.FREECURRENCY,
            RemoteQuotaSnapshot(
                used = 12L,
                limit = 5000L,
                remaining = 4988L,
                planName = "free",
                isCustomKey = true,
                keyFingerprint = ApiUsageTracker.keyFingerprint(keyA),
                fetchedAtMs = 5_000L,
            ),
        )

        val matching = tracker.getStatsForKey(ApiProvider.FREECURRENCY, keyA)
        assertNotNull(matching.remoteQuota)
        assertEquals(4988L, matching.remoteQuota?.remaining)

        // Different key does not inherit keyA's remote quota
        val mismatched = tracker.getStatsForKey(ApiProvider.FREECURRENCY, keyB)
        assertNull(mismatched.remoteQuota)
        assertEquals(1, mismatched.requestsThisMonth)

        // Resetting provider clears local counts while keeping valid remoteQuota
        tracker.resetProvider(ApiProvider.FREECURRENCY)
        val afterReset = tracker.getStatsForKey(ApiProvider.FREECURRENCY, keyA)
        assertEquals(0, afterReset.totalRequests)
        assertNotNull(afterReset.remoteQuota)

        tracker.resetAll()
        assertEquals(0, tracker.getStats(ApiProvider.FREECURRENCY).totalRequests)
        assertNull(tracker.getStats(ApiProvider.FREECURRENCY).remoteQuota)
    }

    private fun assertTrueEmpty(map: Map<*, *>) {
        assertEquals(0, map.size)
    }
}
