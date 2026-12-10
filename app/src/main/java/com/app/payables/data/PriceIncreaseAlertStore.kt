package com.app.payables.data

import com.app.payables.util.SettingsManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Persists detected subscription price-increase alerts in [SettingsManager] and exposes a live
 * [StateFlow] for Dashboard badges, Insights, and notifications.
 */
class PriceIncreaseAlertStore(
    private val settingsManager: SettingsManager,
) {
    companion object {
        private const val MAX_STORED_ALERTS = 60

        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    }

    private val lock = Any()
    private val _alerts = MutableStateFlow(loadFromPrefs())
    val alerts: StateFlow<List<PriceIncreaseAlert>> = _alerts.asStateFlow()

    /**
     * Merges newly scanned alerts into the store, preserving read/dismissed flags for existing IDs,
     * and returns only the brand-new, non-dismissed alerts discovered in this scan.
     */
    fun mergeScanResults(incoming: List<PriceIncreaseAlert>): List<PriceIncreaseAlert> {
        synchronized(lock) {
            val existingById = _alerts.value.associateBy(PriceIncreaseAlert::id)
            val newlyDiscovered = mutableListOf<PriceIncreaseAlert>()
            val mergedMap = LinkedHashMap<String, PriceIncreaseAlert>()

            for (alert in incoming) {
                val existing = existingById[alert.id]
                if (existing != null) {
                    mergedMap[alert.id] = alert.copy(
                        isRead = existing.isRead,
                        isDismissed = existing.isDismissed,
                        detectedAtMillis = existing.detectedAtMillis,
                    )
                } else {
                    mergedMap[alert.id] = alert
                    newlyDiscovered.add(alert)
                }
            }

            // Retain dismissed alert IDs so dismissed items stay hidden across future scans
            for (old in _alerts.value) {
                if ((old.id !in mergedMap) && old.isDismissed && (old.regionName != null)) {
                    mergedMap[old.id] = old
                }
            }

            val sorted = mergedMap.values
                .asSequence()
                .sortedWith(
                    compareByDescending(PriceIncreaseAlert::publishedAtMillis)
                        .thenByDescending(PriceIncreaseAlert::detectedAtMillis),
                )
                .take(MAX_STORED_ALERTS)
                .toList()

            persist(sorted)
            return newlyDiscovered
        }
    }

    fun markAllRead() {
        synchronized(lock) {
            val updated = _alerts.value.map { alert ->
                if (alert.isRead) alert else alert.copy(isRead = true)
            }
            persist(updated)
        }
    }

    fun dismissAlert(alertId: String) {
        synchronized(lock) {
            val updated = _alerts.value.map { alert ->
                if (alert.id == alertId) alert.copy(isDismissed = true, isRead = true) else alert
            }
            persist(updated)
        }
    }

    private fun loadFromPrefs(): List<PriceIncreaseAlert> {
        val raw = settingsManager.getPriceIncreaseAlertsJson()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            json.decodeFromString<List<PriceIncreaseAlert>>(raw)
                .filter { alert ->
                    val currencyMatches = (alert.detectedCurrency == null) ||
                        alert.detectedCurrency.equals(alert.currentCurrency, ignoreCase = true)
                    currencyMatches && (alert.regionName != null)
                }
        }.getOrDefault(emptyList())
    }

    private fun persist(list: List<PriceIncreaseAlert>) {
        val encoded = if (list.isEmpty()) "" else json.encodeToString(list)
        settingsManager.setPriceIncreaseAlertsJson(encoded)
        _alerts.value = list
    }
}
