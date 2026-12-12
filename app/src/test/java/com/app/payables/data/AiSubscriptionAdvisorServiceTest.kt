package com.app.payables.data

import com.app.payables.ui.PayableItemData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class AiSubscriptionAdvisorServiceTest {

    private fun samplePayable(
        id: String,
        title: String,
        amount: String,
        cycle: String = "Monthly",
        category: String = "Entertainment",
        notes: String = "",
    ): PayableItemData {
        return Payable.create(
            id = id,
            title = title,
            amount = amount,
            billingCycle = cycle,
            currency = "EUR",
            category = category,
            notes = notes,
            billingDate = LocalDate.of(2026, 1, 10),
        ).toPayableItemData(today = LocalDate.of(2026, 12, 9))
    }

    @Test
    fun `calculateWhatIfSavings computes exact monthly yearly and percent savings`() {
        val payables = listOf(
            samplePayable("1", "Netflix", "15.00", "Monthly"),
            samplePayable("2", "Spotify", "10.00", "Monthly"),
            samplePayable("3", "Amazon Prime", "60.00", "Yearly"), // ~5.00/mo
        )

        val result = AiSubscriptionAdvisorService.calculateWhatIfSavings(
            activePayables = payables,
            cancelIds = setOf("1", "3"),
        )

        assertEquals(30.0, result.currentMonthlyTotal, 0.15)
        assertEquals(20.0, result.monthlySavings, 0.15)
        assertEquals(10.0, result.projectedMonthlyTotal, 0.15)
        assertEquals(240.0, result.yearlySavings, 1.5)
        assertEquals(66.6, result.percentReduction, 1.0)
    }

    @Test
    fun `buildPrivacySafeSnapshot excludes private user notes`() {
        val payables = listOf(
            samplePayable("1", "Netflix", "15.00", notes = "Secret PIN 9999 shared with family"),
        )
        val snapshot = AiSubscriptionAdvisorService.buildPrivacySafeSnapshot(
            activePayables = payables,
            allPayables = payables,
            mainCurrency = "EUR",
        )
        assertTrue(snapshot.contains("Netflix"))
        assertFalse(snapshot.contains("Secret PIN 9999"))
    }

    @Test
    fun `parseAdvisorReportJson overrides hallucinated AI savings with exact calculator math`() {
        val payables = listOf(
            samplePayable("p-netflix", "Netflix", "14.99", "Monthly"),
            samplePayable("p-disney", "Disney+", "10.00", "Monthly"),
        )
        val aiJson = """
            {
              "executiveSummary": "You spend €24.99/mo on two overlapping streaming services.",
              "spendingVerdict": "Optimization Opportunity",
              "flaggedSubscriptions": [
                {
                  "payableId": "p-disney",
                  "title": "Disney+",
                  "reason": "Overlaps with Netflix in Entertainment.",
                  "flagType": "OVERLAP",
                  "monthlySavings": 999.00
                }
              ],
              "savingTips": [
                {
                  "title": "Rotate streaming platforms",
                  "detail": "Keep one active per month.",
                  "estimatedMonthlySavings": 10.0,
                  "relatedPayableIds": ["p-disney", "p-netflix"]
                }
              ]
            }
        """.trimIndent()

        val report = AiSubscriptionAdvisorService.parseAdvisorReportJson(
            rawJson = aiJson,
            activePayables = payables,
            mainCurrency = "EUR",
            engineLabel = "Cloud · Gemini 4 Hydrogen",
        )

        assertEquals("Optimization Opportunity", report.spendingVerdict)
        assertEquals(1, report.flaggedSubscriptions.size)
        // Must use real €10.00/mo from SpendingInsightsCalculator, not the hallucinated 999.00
        assertEquals(10.0, report.flaggedSubscriptions[0].monthlySavings, 0.01)
        assertEquals(120.0, report.flaggedSubscriptions[0].yearlySavings, 0.01)
        assertEquals(10.0, report.potentialMonthlySavings, 0.01)
        assertEquals(120.0, report.potentialYearlySavings, 0.01)
    }

    @Test
    fun `buildChatPrompt includes due schedule and recent conversation while excluding private notes`() {
        val payables = listOf(
            samplePayable("1", "Netflix", "15.99", "Monthly", notes = "Private card PIN 4321"),
        )
        val history = listOf(
            AiChatTurn(question = "How much is Netflix?", answer = "Netflix is 15.99 EUR/month."),
            AiChatTurn(question = "And yearly?", answer = "Around 191.88 EUR/year."),
            AiChatTurn(question = "What category?", answer = "Entertainment."),
        )

        val compactPrompt = AiSubscriptionAdvisorService.buildChatPrompt(
            question = "When is it due?",
            activePayables = payables,
            allPayables = payables,
            mainCurrency = "EUR",
            isCompactContext = true,
            conversationHistory = history,
            languageInstruction = "Write in English.",
            today = LocalDate.of(2026, 12, 12),
        )

        assertTrue(compactPrompt.contains("Today's date: 2026-12-12"))
        assertTrue(compactPrompt.contains("Active due schedule:"))
        assertTrue(compactPrompt.contains("Netflix: 15.99 EUR"))
        assertFalse(compactPrompt.contains("Private card PIN 4321"))
        // Compact context keeps only last 2 turns
        assertFalse(compactPrompt.contains("How much is Netflix?"))
        assertTrue(compactPrompt.contains("And yearly?"))
        assertTrue(compactPrompt.contains("What category?"))
        assertTrue(compactPrompt.contains("User question: When is it due?"))
    }

    @Test
    fun `sanitizePlainTextResponse removes markdown bold asterisks and formats bullets cleanly`() {
        val raw = """
            ### Spending Summary
            Your total is **€142.50** per month.
            * **Netflix**: €15.99/mo
            * *Spotify*: €10.99/mo
            **Unclosed bold text
            Math stays 2 * 3 = 6
        """.trimIndent()

        val cleaned = AiSubscriptionAdvisorService.sanitizePlainTextResponse(raw)

        assertFalse(cleaned.contains("**"))
        assertFalse(cleaned.contains("###"))
        assertTrue(cleaned.contains("Spending Summary"))
        assertTrue(cleaned.contains("Your total is €142.50 per month."))
        assertTrue(cleaned.contains("• Netflix: €15.99/mo"))
        assertTrue(cleaned.contains("• Spotify: €10.99/mo"))
        assertTrue(cleaned.contains("Unclosed bold text"))
        assertTrue(cleaned.contains("Math stays 2 * 3 = 6"))
    }
}
