package com.app.payables.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/**
 * Data class representing the complete backup of app data.
 * @param payables List of all payable records
 * @param categories List of custom categories
 * @param customPaymentMethods List of custom payment methods
 * @param iconFiles Map of icon filename to Base64 encoded file content (for BrandFetch logos and custom icons)
 * @param importedIconsList List of icon URIs from ImportedIconsStore (for tracking which icons to restore)
 */
@Serializable
data class BackupData(
    val payables: List<Payable> = emptyList(),
    val categories: List<Category> = emptyList(),
    val customPaymentMethods: List<CustomPaymentMethod> = emptyList(),
    val iconFiles: Map<String, String> = emptyMap(), // filename -> Base64 encoded content
    val importedIconsList: List<String> = emptyList(), // List of icon URIs from ImportedIconsStore
) {
    fun isEmpty(): Boolean =
        payables.isEmpty() &&
            categories.isEmpty() &&
            customPaymentMethods.isEmpty() &&
            iconFiles.isEmpty() &&
            importedIconsList.isEmpty()

    companion object {
        private val KNOWN_ROOT_KEYS = setOf(
            "payables",
            "categories",
            "customPaymentMethods",
            "iconFiles",
            "importedIconsList",
        )

        private val jsonCodec = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            coerceInputValues = true
            isLenient = true
        }

        fun toJson(backupData: BackupData): String {
            return jsonCodec.encodeToString(backupData)
        }

        /**
         * Parses a backup JSON string safely using kotlinx. serialization so missing fields
         * fall back to Kotlin default values and never produce nulls in non-nullable properties.
         * Returns null if the input is blank, malformed, or does not represent a backup object.
         */
        fun fromJsonOrNull(rawJson: String): BackupData? {
            if (rawJson.isBlank()) return null
            return try {
                val element = jsonCodec.parseToJsonElement(rawJson)
                val obj = (element as? JsonObject) ?: return null
                if (obj.keys.none { it in KNOWN_ROOT_KEYS }) {
                    return null
                }
                jsonCodec.decodeFromJsonElement(serializer(), obj)
            } catch (_: Exception) {
                null
            }
        }
    }
}
