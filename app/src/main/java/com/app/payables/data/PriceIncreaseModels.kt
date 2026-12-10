package com.app.payables.data

import kotlinx.serialization.Serializable

@Serializable
enum class PriceIncreaseAnalysisMode {
    ON_DEVICE_NANO,
    ON_DEVICE_LOCAL_MODEL,
    CLOUD_GEMINI,
    LOCAL_HEURISTIC,
}

data class RssNewsArticle(
    val title: String,
    val link: String,
    val pubDateRaw: String,
    val publishedAtMillis: Long,
    val sourceName: String,
    val snippet: String,
)

@Serializable
data class PriceIncreaseAlert(
    val id: String,
    val payableId: String,
    val payableName: String,
    val currentPrice: String,
    val currentCurrency: String,
    val billingCycle: String,
    val headline: String,
    val summary: String,
    val sourceName: String,
    val sourceUrl: String,
    val publishedAtMillis: Long,
    val detectedNewPrice: String? = null,
    val detectedCurrency: String? = null,
    val effectiveDateText: String? = null,
    val regionName: String? = null,
    val analysisMode: PriceIncreaseAnalysisMode = PriceIncreaseAnalysisMode.LOCAL_HEURISTIC,
    val detectedAtMillis: Long = System.currentTimeMillis(),
    val isRead: Boolean = false,
    val isDismissed: Boolean = false,
)

data class PriceIncreaseScanResult(
    val scannedServicesCount: Int,
    val totalActiveAlerts: Int,
    val newlyDiscoveredAlerts: List<PriceIncreaseAlert>,
    val analysisMode: PriceIncreaseAnalysisMode,
    val scannedAtMillis: Long,
)
