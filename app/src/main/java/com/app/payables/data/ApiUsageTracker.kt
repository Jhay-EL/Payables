package com.app.payables.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.MessageDigest
import java.time.LocalDate
import java.time.YearMonth

enum class ApiProvider {
    GEMINI,
    BRANDFETCH,
    FREECURRENCY,
}

enum class ApiCallStatus {
    OK,
    NOT_FOUND,
    RATE_LIMITED,
    INVALID_KEY,
    ERROR,
}

enum class GeminiUsageFeature(val storageKey: String) {
    ADVISOR("advisor"),
    PRICE_TRACKER("price_tracker"),
    KEY_VALIDATION("key_validation"),
    OTHER("other"),
}

@Serializable
data class RemoteQuotaSnapshot(
    val used: Long? = null,
    val limit: Long? = null,
    val remaining: Long? = null,
    val planName: String? = null,
    val renewsAt: String? = null,
    val isApproximate: Boolean = false,
    val isCustomKey: Boolean = false,
    val keyFingerprint: String = "",
    val fetchedAtMs: Long = 0L,
)

@Serializable
data class ProviderUsageStats(
    val dayKey: String = "",
    val monthKey: String = "",
    val requestsToday: Int = 0,
    val requestsThisMonth: Int = 0,
    val totalRequests: Int = 0,
    val rateLimitHitsThisMonth: Int = 0,
    val promptTokensThisMonth: Long = 0L,
    val outputTokensThisMonth: Long = 0L,
    val thoughtTokensThisMonth: Long = 0L,
    val totalTokensThisMonth: Long = 0L,
    val totalTokensAllTime: Long = 0L,
    val geminiFeatureCountsThisMonth: Map<String, Int> = emptyMap(),
    val lastRequestAtMs: Long? = null,
    val lastStatus: ApiCallStatus? = null,
    val lastErrorDetail: String? = null,
    val remoteQuota: RemoteQuotaSnapshot? = null,
)

interface ApiUsageStorage {
    fun read(): String?
    fun write(serialized: String)
    fun clear()
}

class SharedPreferencesApiUsageStorage(context: Context) : ApiUsageStorage {
    private val prefs: SharedPreferences = (context.applicationContext ?: context)
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun read(): String? = prefs.getString(KEY_STATE_JSON, null)

    override fun write(serialized: String) {
        prefs.edit { putString(KEY_STATE_JSON, serialized) }
    }

    override fun clear() {
        prefs.edit { remove(KEY_STATE_JSON) }
    }

    private companion object {
        const val PREFS_NAME = "api_usage_stats"
        const val KEY_STATE_JSON = "usage_state_v1"
    }
}

class InMemoryApiUsageStorage : ApiUsageStorage {
    private var payload: String? = null

    override fun read(): String? = payload

    override fun write(serialized: String) {
        payload = serialized
    }

    override fun clear() {
        payload = null
    }
}

@Serializable
private data class ApiUsageStateEnvelope(
    val providers: Map<String, ProviderUsageStats> = emptyMap(),
)

/**
 * Thread-safe usage and quota store for Gemini, Brandfetch, and FreecurrencyAPI.
 * Persists only aggregate counters, timestamps, and 12-char SHA-256 key fingerprints (never raw keys).
 */
class ApiUsageTracker internal constructor(
    private val storage: ApiUsageStorage,
    private val clock: () -> Long = System::currentTimeMillis,
    private val localDateProvider: () -> LocalDate = LocalDate::now,
) {
    constructor(storage: ApiUsageStorage) : this(
        storage = storage,
        clock = System::currentTimeMillis,
        localDateProvider = LocalDate::now,
    )

    companion object {
        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            encodeDefaults = true
        }

        fun keyFingerprint(rawKey: String?): String {
            val sanitized = rawKey?.replace(Regex("\\s+"), "").orEmpty()
            if (sanitized.isEmpty()) return ""
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(sanitized.toByteArray(Charsets.UTF_8))
            return digest.take(6).joinToString("") { "%02x".format(it) }
        }
    }

    private val lock = Any()
    private val mutableStats = MutableStateFlow(loadInitialState())
    val statsFlow: StateFlow<Map<ApiProvider, ProviderUsageStats>> = mutableStats.asStateFlow()

    fun getStats(provider: ApiProvider): ProviderUsageStats {
        val today = localDateProvider()
        val raw = mutableStats.value[provider] ?: ProviderUsageStats()
        return normalizeRollover(raw, today)
    }

    /**
     * Returns usage stats for [provider] normalized to the current day/month, masking out
     * any cached [RemoteQuotaSnapshot] that belongs to a different API key fingerprint.
     */
    fun getStatsForKey(provider: ApiProvider, activeKey: String?): ProviderUsageStats {
        val normalized = getStats(provider)
        val fp = keyFingerprint(activeKey)
        val matchingRemote = normalized.remoteQuota?.takeIf {
            fp.isNotEmpty() && it.keyFingerprint == fp
        }
        return normalized.copy(remoteQuota = matchingRemote)
    }

    fun recordRequest(
        provider: ApiProvider,
        status: ApiCallStatus,
        errorDetail: String? = null,
        promptTokens: Long = 0L,
        outputTokens: Long = 0L,
        thoughtTokens: Long = 0L,
        totalTokens: Long = 0L,
        geminiFeature: GeminiUsageFeature? = null,
    ) {
        synchronized(lock) {
            val nowMs = clock()
            val today = localDateProvider()
            val current = normalizeRollover(mutableStats.value[provider] ?: ProviderUsageStats(), today)

            val resolvedPrompt = promptTokens.coerceAtLeast(0L)
            val resolvedOutput = outputTokens.coerceAtLeast(0L)
            val resolvedThought = thoughtTokens.coerceAtLeast(0L)
            val resolvedTotal = totalTokens.coerceAtLeast(resolvedPrompt + resolvedOutput + resolvedThought)

            val updatedFeatureCounts = if (geminiFeature != null) {
                current.geminiFeatureCountsThisMonth.toMutableMap().apply {
                    this[geminiFeature.storageKey] = (this[geminiFeature.storageKey] ?: 0) + 1
                }
            } else {
                current.geminiFeatureCountsThisMonth
            }

            val next = current.copy(
                dayKey = today.toString(),
                monthKey = YearMonth.from(today).toString(),
                requestsToday = current.requestsToday + 1,
                requestsThisMonth = current.requestsThisMonth + 1,
                totalRequests = current.totalRequests + 1,
                rateLimitHitsThisMonth = current.rateLimitHitsThisMonth + if (status == ApiCallStatus.RATE_LIMITED) 1 else 0,
                promptTokensThisMonth = current.promptTokensThisMonth + resolvedPrompt,
                outputTokensThisMonth = current.outputTokensThisMonth + resolvedOutput,
                thoughtTokensThisMonth = current.thoughtTokensThisMonth + resolvedThought,
                totalTokensThisMonth = current.totalTokensThisMonth + resolvedTotal,
                totalTokensAllTime = current.totalTokensAllTime + resolvedTotal,
                geminiFeatureCountsThisMonth = updatedFeatureCounts,
                lastRequestAtMs = nowMs,
                lastStatus = status,
                lastErrorDetail = errorDetail?.take(160),
            )

            persistAndPublishLocked(provider, next)
        }
    }

    fun updateRemoteQuota(
        provider: ApiProvider,
        snapshot: RemoteQuotaSnapshot,
    ) {
        synchronized(lock) {
            val today = localDateProvider()
            val current = normalizeRollover(mutableStats.value[provider] ?: ProviderUsageStats(), today)
            val existingQuota = current.remoteQuota
            val mergedSnapshot = if (
                snapshot.isApproximate &&
                existingQuota != null &&
                !existingQuota.isApproximate &&
                existingQuota.keyFingerprint == snapshot.keyFingerprint &&
                snapshot.planName == null
            ) {
                snapshot.copy(
                    planName = existingQuota.planName,
                    renewsAt = existingQuota.renewsAt,
                )
            } else {
                snapshot
            }
            val next = current.copy(
                dayKey = today.toString(),
                monthKey = YearMonth.from(today).toString(),
                remoteQuota = mergedSnapshot,
            )
            persistAndPublishLocked(provider, next)
        }
    }

    fun resetProvider(provider: ApiProvider) {
        synchronized(lock) {
            val existingRemote = mutableStats.value[provider]?.remoteQuota
            val today = localDateProvider()
            val cleared = ProviderUsageStats(
                dayKey = today.toString(),
                monthKey = YearMonth.from(today).toString(),
                remoteQuota = existingRemote,
            )
            persistAndPublishLocked(provider, cleared)
        }
    }

    fun resetAll() {
        synchronized(lock) {
            storage.clear()
            mutableStats.value = emptyMap()
        }
    }

    private fun persistAndPublishLocked(
        provider: ApiProvider,
        stats: ProviderUsageStats,
    ) {
        val nextMap = mutableStats.value.toMutableMap().apply {
            this[provider] = stats
        }
        mutableStats.value = nextMap
        val envelope = ApiUsageStateEnvelope(
            providers = nextMap.mapKeys { it.key.name },
        )
        runCatching {
            storage.write(json.encodeToString(ApiUsageStateEnvelope.serializer(), envelope))
        }
    }

    private fun loadInitialState(): Map<ApiProvider, ProviderUsageStats> {
        val raw = runCatching { storage.read() }.getOrNull().orEmpty()
        if (raw.isBlank()) return emptyMap()
        return try {
            val envelope = json.decodeFromString<ApiUsageStateEnvelope>(raw)
            val today = localDateProvider()
            buildMap {
                envelope.providers.forEach { (key, stats) ->
                    val provider = ApiProvider.entries.firstOrNull { it.name == key } ?: return@forEach
                    put(provider, normalizeRollover(stats, today))
                }
            }
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun normalizeRollover(
        stats: ProviderUsageStats,
        today: LocalDate,
    ): ProviderUsageStats {
        val todayStr = today.toString()
        val monthStr = YearMonth.from(today).toString()
        val sameMonth = stats.monthKey == monthStr
        val sameDay = sameMonth && stats.dayKey == todayStr

        if (sameDay) return stats

        return stats.copy(
            dayKey = todayStr,
            monthKey = monthStr,
            requestsToday = 0,
            requestsThisMonth = if (sameMonth) stats.requestsThisMonth else 0,
            rateLimitHitsThisMonth = if (sameMonth) stats.rateLimitHitsThisMonth else 0,
            promptTokensThisMonth = if (sameMonth) stats.promptTokensThisMonth else 0L,
            outputTokensThisMonth = if (sameMonth) stats.outputTokensThisMonth else 0L,
            thoughtTokensThisMonth = if (sameMonth) stats.thoughtTokensThisMonth else 0L,
            totalTokensThisMonth = if (sameMonth) stats.totalTokensThisMonth else 0L,
            geminiFeatureCountsThisMonth = if (sameMonth) stats.geminiFeatureCountsThisMonth else emptyMap(),
        )
    }
}
