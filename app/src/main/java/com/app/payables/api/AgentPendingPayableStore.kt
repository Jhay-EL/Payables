package com.app.payables.api

import com.app.payables.util.SettingsManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

/**
 * A payable drafted by an external OS AI agent (Android AppFunctions) awaiting user review
 * before being inserted into the Room database.
 */
@Serializable
data class PendingAgentPayableDraft(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val amount: String,
    val currency: String,
    val billingDateIso: String,
    val billingCycle: String = "Monthly",
    val isRecurring: Boolean = true,
    val category: String = "Not set",
    val description: String = "",
    val paymentMethod: String = "Not set",
    val website: String = "",
    val notes: String = "",
    val endDateIso: String? = null,
    val iconName: String = "Payment",
    val customIconUri: String? = null,
    val colorArgb: Long? = null,
    val brandColors: String? = null,
    val createdAtMillis: Long = System.currentTimeMillis(),
)

/**
 * Persists pending AI-agent-submitted payable drafts in [SettingsManager] so they survive
 * process death and can be reviewed, edited, approved, or discarded by the user.
 */
class AgentPendingPayableStore(
    private val settingsManager: SettingsManager,
) {
    companion object {
        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    }

    private val lock = Any()
    private val _drafts = MutableStateFlow(loadFromPrefs())
    val drafts: StateFlow<List<PendingAgentPayableDraft>> = _drafts.asStateFlow()

    fun getAll(): List<PendingAgentPayableDraft> = _drafts.value

    fun add(draft: PendingAgentPayableDraft): PendingAgentPayableDraft {
        synchronized(lock) {
            val updated = listOf(draft) + _drafts.value.filterNot { it.id == draft.id }
            persist(updated)
            return draft
        }
    }

    fun update(draft: PendingAgentPayableDraft) {
        synchronized(lock) {
            val updated = _drafts.value.map { existing ->
                if (existing.id == draft.id) draft else existing
            }
            persist(updated)
        }
    }

    fun remove(draftId: String) {
        synchronized(lock) {
            val updated = _drafts.value.filterNot { it.id == draftId }
            persist(updated)
        }
    }

    fun clear() {
        synchronized(lock) {
            persist(emptyList())
        }
    }

    fun reload() {
        synchronized(lock) {
            _drafts.value = loadFromPrefs()
        }
    }

    private fun loadFromPrefs(): List<PendingAgentPayableDraft> {
        val raw = settingsManager.getPendingAgentPayableDraftsJson()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            json.decodeFromString<List<PendingAgentPayableDraft>>(raw)
        }.getOrDefault(emptyList())
    }

    private fun persist(list: List<PendingAgentPayableDraft>) {
        val encoded = if (list.isEmpty()) "" else json.encodeToString(list)
        settingsManager.setPendingAgentPayableDraftsJson(encoded)
        _drafts.value = list
    }
}
