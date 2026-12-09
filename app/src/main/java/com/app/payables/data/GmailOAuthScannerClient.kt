@file:Suppress("DEPRECATION")

package com.app.payables.data

import android.content.Context
import android.content.Intent
import android.util.Base64
import com.google.android.gms.auth.UserRecoverableAuthException
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.api.client.googleapis.extensions.android.gms.auth.GoogleAccountCredential
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.coroutines.resume

sealed class GmailSignInResult {
    data class Success(val email: String) : GmailSignInResult()
    data class Failure(val message: String) : GmailSignInResult()
}

sealed class GmailTestResult {
    data class Success(val totalMessages: Int) : GmailTestResult()
    data class NeedsConsent(val intent: Intent) : GmailTestResult()
    data class Failure(val message: String) : GmailTestResult()
}

/**
 * Official Google Sign-In + Gmail REST API (gmail.readonly) client.
 * Lets users sign in to Google directly and approve read-only email access without App Passwords.
 */
class GmailOAuthScannerClient(private val context: Context) {

    companion object {
        const val GMAIL_READONLY_SCOPE = "https://www.googleapis.com/auth/gmail.readonly"
        private const val GMAIL_API_BASE = "https://gmail.googleapis.com/gmail/v1/users/me"
        private const val DEFAULT_MAX_CANDIDATES = 80

        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }
    }

    private val client = HttpClient(CIO) {
        install(HttpTimeout) {
            connectTimeoutMillis = 10_000
            requestTimeoutMillis = 30_000
            socketTimeoutMillis = 30_000
        }
    }

    private val signInOptions: GoogleSignInOptions by lazy {
        GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .requestScopes(Scope(GMAIL_READONLY_SCOPE))
            .build()
    }

    /**
     * Signs out any cached GoogleSignInClient selection so the Google account chooser
     * is always displayed when the user taps "Continue with Google".
     */
    suspend fun prepareAccountPickerIntent(): Intent {
        val signInClient = GoogleSignIn.getClient(context, signInOptions)
        suspendCancellableCoroutine { cont ->
            signInClient.signOut().addOnCompleteListener {
                if (cont.isActive) cont.resume(Unit)
            }
        }
        return signInClient.signInIntent
    }

    suspend fun handleSignInResult(data: Intent?): GmailSignInResult = withContext(Dispatchers.IO) {
        try {
            val task = GoogleSignIn.getSignedInAccountFromIntent(data)
            val account = task.getResult(ApiException::class.java)
            val email = account?.email?.trim().orEmpty()
            if (email.isEmpty()) {
                return@withContext GmailSignInResult.Failure("Google account email was not returned.")
            }
            if (!GoogleSignIn.hasPermissions(account, Scope(GMAIL_READONLY_SCOPE))) {
                return@withContext GmailSignInResult.Failure(
                    "Gmail read-only permission was not granted. Please approve email access to scan.",
                )
            }
            GmailSignInResult.Success(email)
        } catch (e: ApiException) {
            if (e.statusCode == 12501) {
                GmailSignInResult.Failure("Google sign-in was cancelled.")
            } else {
                GmailSignInResult.Failure("Google sign-in failed (code ${e.statusCode}).")
            }
        } catch (e: Exception) {
            GmailSignInResult.Failure(e.message ?: "Google sign-in failed.")
        }
    }

    suspend fun testConnection(accountEmail: String): GmailTestResult = withContext(Dispatchers.IO) {
        try {
            val token = obtainAccessToken(accountEmail)
            val response = client.get("$GMAIL_API_BASE/profile") {
                header("Authorization", "Bearer $token")
            }
            val body = response.bodyAsText()
            when (response.status) {
                HttpStatusCode.OK -> {
                    val profile = json.decodeFromString<GmailProfileResponse>(body)
                    GmailTestResult.Success(profile.messagesTotal ?: 0)
                }
                HttpStatusCode.Unauthorized ->
                    GmailTestResult.Failure("Google authorization expired. Sign in to Gmail again.")
                HttpStatusCode.Forbidden -> {
                    val detail = runCatching {
                        json.decodeFromString<GmailApiErrorEnvelope>(body).error?.message
                    }.getOrNull()
                    GmailTestResult.Failure(
                        detail?.takeIf { it.isNotBlank() }
                            ?: "Gmail API access denied. Enable Gmail API in Google Cloud Console.",
                    )
                }
                else ->
                    GmailTestResult.Failure("Gmail API error (${response.status.value}).")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: UserRecoverableAuthException) {
            val intent = e.intent
            if (intent != null) {
                GmailTestResult.NeedsConsent(intent)
            } else {
                GmailTestResult.Failure("Additional Google consent is required.")
            }
        } catch (e: Exception) {
            GmailTestResult.Failure(e.message ?: "Could not connect to Gmail.")
        }
    }

    suspend fun fetchBillingCandidates(
        account: EmailAccountConfig,
        windowMonths: Int,
        maxCandidates: Int = DEFAULT_MAX_CANDIDATES,
        onMatchedProgress: (Int) -> Unit = {},
    ): ImapFetchResult = withContext(Dispatchers.IO) {
        try {
            val token = obtainAccessToken(account.email)
            val days = (windowMonths.coerceIn(1, 24) * 30)
            val query = "newer_than:${days}d (subscription OR receipt OR invoice OR renewal OR billing OR payment OR membership OR charged OR plan OR abbonamento OR fattura OR ricevuta)"

            val listResponse = client.get("$GMAIL_API_BASE/messages") {
                header("Authorization", "Bearer $token")
                parameter("q", query)
                parameter("maxResults", maxCandidates.coerceAtMost(100))
            }
            val listBody = listResponse.bodyAsText()
            if (listResponse.status != HttpStatusCode.OK) {
                return@withContext ImapFetchResult.Error(
                    when (listResponse.status) {
                        HttpStatusCode.Unauthorized -> "Gmail session expired for ${account.email}. Reconnect via Google Sign-In."
                        HttpStatusCode.Forbidden -> "Gmail API access denied. Enable Gmail API in your Google Cloud project."
                        else -> "Gmail API error (${listResponse.status.value}) while listing emails."
                    },
                )
            }

            val listPayload = json.decodeFromString<GmailListMessagesResponse>(listBody)
            val refs = listPayload.messages.orEmpty()
            if (refs.isEmpty()) {
                return@withContext ImapFetchResult.Success(emptyList())
            }

            val candidates = mutableListOf<FilteredEmailMessage>()
            for ((id) in refs) {
                coroutineContext.ensureActive()
                if (candidates.size >= maxCandidates) break

                val msgResponse = client.get("$GMAIL_API_BASE/messages/$id") {
                    header("Authorization", "Bearer $token")
                    parameter("format", "full")
                }
                if (msgResponse.status != HttpStatusCode.OK) continue

                val msg = runCatching {
                    json.decodeFromString<GmailMessageResponse>(msgResponse.bodyAsText())
                }.getOrNull() ?: continue

                val headers = msg.payload?.headers.orEmpty()
                val subject = headers.firstOrNull { it.name.equals("Subject", ignoreCase = true) }?.value?.trim().orEmpty()
                val sender = headers.firstOrNull { it.name.equals("From", ignoreCase = true) }?.value?.trim().orEmpty()
                val dateIso = msg.internalDate?.toLongOrNull()?.let { millis ->
                    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate().toString()
                } ?: LocalDate.now().toString()

                val (rawBody, isHtml) = extractBodyFromPayload(msg.payload, msg.snippet.orEmpty())
                val plainForCheck = if (isHtml) EmailPreFilter.stripHtmlToPlainText(rawBody) else rawBody

                if (!EmailPreFilter.isBillingCandidate(subject, sender, plainForCheck)) {
                    continue
                }

                val snippet = EmailPreFilter.prepareSnippet(rawBody = rawBody, isHtml = isHtml)
                if (snippet.isBlank() && subject.isBlank()) continue

                candidates.add(
                    FilteredEmailMessage(
                        messageId = msg.id,
                        accountEmail = account.email,
                        sender = sender,
                        subject = subject,
                        dateIso = dateIso,
                        bodySnippet = snippet,
                    ),
                )
                onMatchedProgress(candidates.size)
            }

            ImapFetchResult.Success(EmailPreFilter.deduplicateCandidates(candidates))
        } catch (e: CancellationException) {
            throw e
        } catch (_: UserRecoverableAuthException) {
            ImapFetchResult.Error("Gmail permission needs to be re-approved for ${account.email}. Tap Test Connection in settings.")
        } catch (e: Exception) {
            ImapFetchResult.Error(e.message ?: "Failed to scan Gmail (${account.email}).")
        }
    }

    private fun obtainAccessToken(accountEmail: String): String {
        val credential = GoogleAccountCredential.usingOAuth2(
            context,
            listOf(GMAIL_READONLY_SCOPE),
        )
        credential.selectedAccountName = accountEmail.trim()
        return credential.token
    }

    private fun extractBodyFromPayload(payload: GmailPayload?, fallbackSnippet: String): Pair<String, Boolean> {
        if (payload == null) return fallbackSnippet to false

        var plainText: String? = null
        var htmlText: String? = null

        fun walk(part: GmailPayload) {
            val mime = part.mimeType.orEmpty().lowercase()
            val data = part.body?.data
            if (!data.isNullOrBlank()) {
                val decoded = decodeBase64Url(data)
                if ((mime == "text/plain") && (plainText == null)) {
                    plainText = decoded
                } else if ((mime == "text/html") && (htmlText == null)) {
                    htmlText = decoded
                }
            }
            part.parts?.forEach { walk(it) }
        }

        walk(payload)
        val resolvedPlain = plainText?.takeIf { it.isNotBlank() }
        val resolvedHtml = htmlText?.takeIf { it.isNotBlank() }
        return when {
            resolvedPlain != null -> resolvedPlain to false
            resolvedHtml != null -> resolvedHtml to true
            else -> fallbackSnippet to false
        }
    }

    private fun decodeBase64Url(encoded: String): String {
        return try {
            val bytes = Base64.decode(encoded, Base64.URL_SAFE or Base64.NO_WRAP)
            String(bytes, Charsets.UTF_8)
        } catch (_: Exception) {
            ""
        }
    }
}

@Serializable
private data class GmailApiErrorEnvelope(
    val error: GmailApiErrorDetail? = null,
)

@Serializable
private data class GmailApiErrorDetail(
    val message: String? = null,
)

@Serializable
private data class GmailProfileResponse(
    val emailAddress: String? = null,
    val messagesTotal: Int? = null,
)

@Serializable
private data class GmailListMessagesResponse(
    val messages: List<GmailMessageRef>? = null,
)

@Serializable
private data class GmailMessageRef(
    val id: String,
)

@Serializable
private data class GmailMessageResponse(
    val id: String,
    val snippet: String? = null,
    val internalDate: String? = null,
    val payload: GmailPayload? = null,
)

@Serializable
private data class GmailPayload(
    val mimeType: String? = null,
    val headers: List<GmailHeader>? = null,
    val body: GmailBody? = null,
    val parts: List<GmailPayload>? = null,
)

@Serializable
private data class GmailHeader(
    val name: String,
    val value: String,
)

@Serializable
private data class GmailBody(
    val data: String? = null,
)
