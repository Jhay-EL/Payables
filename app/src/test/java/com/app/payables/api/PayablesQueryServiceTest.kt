package com.app.payables.api

import com.app.payables.data.Payable
import com.app.payables.ui.PayableItemData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PayablesQueryServiceTest {

    private val today = LocalDate.of(2026, 12, 9)

    private fun makePayable(
        id: String,
        title: String,
        amount: String,
        cycle: String = "Monthly",
        category: String = "Entertainment",
        billingDate: LocalDate = LocalDate.of(2026, 12, 15),
        isPaused: Boolean = false,
        isFinished: Boolean = false,
    ): Pair<Payable, PayableItemData> {
        val entity = Payable.create(
            id = id,
            title = title,
            amount = amount,
            billingCycle = cycle,
            currency = "EUR",
            category = category,
            billingDate = billingDate,
            isPaused = isPaused,
            isFinished = isFinished,
        )
        return entity to entity.toPayableItemData(today = today)
    }

    @Test
    fun `buildSummary computes monthly yearly counts and top category accurately`() {
        val items = listOf(
            makePayable("1", "Netflix", "15.00", category = "Entertainment").second,
            makePayable("2", "Spotify", "10.00", category = "Entertainment").second,
            makePayable("3", "iCloud+", "5.00", category = "Cloud").second,
            makePayable("4", "Gym", "30.00", category = "Health", isPaused = true).second,
        )

        val summary = PayablesQueryService.buildSummary(items, mainCurrency = "EUR", today = today)

        assertEquals("EUR", summary.currency)
        assertEquals(30.0, summary.monthlyTotal, 0.01)
        assertEquals(360.0, summary.yearlyTotal, 0.01)
        assertEquals(3, summary.activeCount)
        assertEquals(1, summary.pausedCount)
        assertEquals(0, summary.finishedCount)
        assertEquals("Entertainment", summary.topCategoryName)
        assertEquals(25.0, summary.topCategoryMonthlyTotal, 0.01)
    }

    @Test
    fun `filterItems filters by status category dueWithinDays and search query`() {
        val pairs = listOf(
            makePayable("1", "Netflix", "15.00", category = "Entertainment", billingDate = LocalDate.of(2026, 12, 12)),
            makePayable("2", "Spotify", "10.00", category = "Music", billingDate = LocalDate.of(2026, 12, 28)),
            makePayable("3", "Gym", "30.00", category = "Health", isPaused = true),
        )
        val dtos = pairs.map { (e, ui) ->
            PayablesQueryService.mapEntityToApiItem(e, ui, mainCurrency = "EUR", today = today)
        }

        val dueSoon = PayablesQueryService.filterItems(dtos, status = "active", dueWithinDays = 7)
        assertEquals(1, dueSoon.size)
        assertEquals("Netflix", dueSoon.first().title)

        val pausedOnly = PayablesQueryService.filterItems(dtos, status = "paused")
        assertEquals(1, pausedOnly.size)
        assertEquals("Gym", pausedOnly.first().title)

        val searchMusic = PayablesQueryService.filterItems(dtos, status = "active", query = "spot")
        assertEquals(1, searchMusic.size)
        assertEquals("Spotify", searchMusic.first().title)
    }

    @Test
    fun `computeCancellationSavings matches partial names and reports unmatched queries`() {
        val items = listOf(
            makePayable("1", "Netflix Premium", "15.00").second,
            makePayable("2", "Spotify", "10.00").second,
        )

        val result = PayablesQueryService.computeCancellationSavings(
            activePayables = items,
            subscriptionNames = listOf("netflix", "Hulu"),
            mainCurrency = "EUR",
        )

        assertEquals(listOf("Netflix Premium"), result.matchedTitles)
        assertEquals(listOf("Hulu"), result.unmatchedQueries)
        assertEquals(15.0, result.monthlySavings, 0.01)
        assertEquals(180.0, result.yearlySavings, 0.01)
        assertEquals(10.0, result.projectedMonthlyTotal, 0.01)
        assertTrue(result.currentMonthlyTotal == 25.0)
    }
}
