package com.app.payables.data

import kotlinx.serialization.Serializable
import java.util.UUID

/**
 * Supported email providers for on-device IMAP scanning.
 */
@Serializable
enum class EmailProvider(
    val displayName: String,
    val defaultHost: String,
    val defaultPort: Int,
    val setupHint: String,
) {
    GMAIL(
        displayName = "Gmail",
        defaultHost = "imap.gmail.com",
        defaultPort = 993,
        setupHint = "Enable 2-Step Verification in your Google Account, then generate a 16-character App Password under Security -> App passwords.",
    ),
    OUTLOOK(
        displayName = "Outlook / Hotmail",
        defaultHost = "outlook.office365.com",
        defaultPort = 993,
        setupHint = "Sign in with Microsoft OAuth 2.0 to grant read-only Mail.Read access.",
    ),
    CUSTOM_IMAP(
        displayName = "Custom IMAP",
        defaultHost = "",
        defaultPort = 993,
        setupHint = "Enter your email provider's IMAP SSL host (e.g. imap.mail.yahoo.com or imap.mail.me.com, port 993) and your App Password.",
    ),
}

@Serializable
enum class EmailAuthMode {
    GOOGLE_OAUTH,
    MICROSOFT_OAUTH,
    IMAP_PASSWORD,
}

/**
 * Persisted configuration for a connected email account (stored in EncryptedSharedPreferences).
 */
@Serializable
data class EmailAccountConfig(
    val id: String = UUID.randomUUID().toString(),
    val provider: EmailProvider,
    val email: String,
    val password: String = "",
    val authMode: EmailAuthMode = EmailAuthMode.IMAP_PASSWORD,
    val oauthAccessToken: String = "",
    val oauthRefreshToken: String = "",
    val oauthExpiresAtMillis: Long = 0L,
    val oauthClientId: String = "",
    val imapHost: String = provider.defaultHost,
    val imapPort: Int = provider.defaultPort,
    val label: String = "",
    val enabled: Boolean = true,
) {
    val effectiveHost: String
        get() = imapHost.trim().ifEmpty { provider.defaultHost }

    val effectivePort: Int
        get() = imapPort.takeIf { it in 1..65535 } ?: provider.defaultPort

    val displayLabel: String
        get() = label.trim().ifEmpty { "${provider.displayName} (${email.trim()})" }

    val authBadge: String
        get() = when (authMode) {
            EmailAuthMode.GOOGLE_OAUTH -> "Google Sign-In"
            EmailAuthMode.MICROSOFT_OAUTH -> "Microsoft Sign-In"
            EmailAuthMode.IMAP_PASSWORD -> "IMAP App Password"
        }
}

/**
 * Compact, PII-redacted email candidate ready for Gemini structured extraction.
 */
@Serializable
data class FilteredEmailMessage(
    val messageId: String,
    val accountEmail: String,
    val sender: String,
    val subject: String,
    val dateIso: String, // YYYY-MM-DD
    val bodySnippet: String,
)

/**
 * Structured subscription/bill candidate returned by Gemini.
 */
@Serializable
data class DetectedSubscription(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val amount: String,
    val currency: String = "EUR",
    val billingCycle: String = "Monthly", // Weekly, Monthly, Quarterly, Yearly
    val billingDate: String, // YYYY-MM-DD
    val endDate: String? = null, // Optional YYYY-MM-DD
    val isRecurring: Boolean = true,
    val suggestedCategory: String = "Not set",
    val paymentMethod: String = "Not set",
    val website: String = "",
    val description: String = "",
    val notes: String = "",
    val brandColorHex: String = "",
    val brandColorsCsv: String? = null,
    val customIconUri: String? = null,
    val iconName: String = "Payment",
    val confidence: Double = 0.8,
    val sourceSubject: String = "",
    val sourceSender: String = "",
    val sourceDate: String = "",
    val receiptCount: Int = 1,
)

enum class SubscriptionMatchStatus {
    NEW,
    PRICE_CHANGED,
    ALREADY_TRACKED,
}

/**
 * Deduplicated review item presented on EmailScanReviewScreen.
 */
data class ReviewedSubscriptionItem(
    val detected: DetectedSubscription,
    val status: SubscriptionMatchStatus,
    val matchedPayableId: String? = null,
    val matchedPayableTitle: String? = null,
    val matchedPayableAmount: String? = null,
    val matchedPayableCurrency: String? = null,
    val selected: Boolean = status == SubscriptionMatchStatus.NEW,
)

/**
 * Live progress updates during an email scan session.
 */
sealed class ScanProgress {
    data object Idle : ScanProgress()
    data class Connecting(val accountLabel: String, val accountIndex: Int, val totalAccounts: Int) : ScanProgress()
    data class Fetching(val accountLabel: String, val matchedCount: Int) : ScanProgress()
    data class Analyzing(val batchIndex: Int, val totalBatches: Int, val totalCandidates: Int) : ScanProgress()
    data class Enriching(val completed: Int, val total: Int) : ScanProgress()
    data class Completed(val summary: ScanSummary) : ScanProgress()
    data class Failed(val message: String) : ScanProgress()
}

data class ScanSummary(
    val accountsScanned: Int,
    val emailsMatched: Int,
    val emailsAnalyzed: Int,
    val items: List<ReviewedSubscriptionItem>,
    val warnings: List<String> = emptyList(),
)
