package com.app.payables.data

import android.content.Intent
import android.net.Uri
import android.util.Base64
import androidx.core.net.toUri
import com.app.payables.BuildConfig
import com.app.payables.util.SettingsManager
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.forms.FormDataContent
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID

sealed class OutlookSignInResult {
    data class Success(val account: EmailAccountConfig) : OutlookSignInResult()
    data class Failure(val message: String) : OutlookSignInResult()
}

/**
 * Official Microsoft OAuth 2.0 (Authorization Code + PKCE) + Microsoft Graph Mail.Read client.
 * Launches the official Microsoft login page in the browser and receives the redirect at
 * `com.app.payables://oauth/outlook`.
 */
class OutlookOAuthScannerClient {

    companion object {
        const val REDIRECT_URI = "com.app.payables://oauth/outlook"
        private const val AUTH_ENDPOINT = "https://login.microsoftonline.com/common/oauth2/v2.0/authorize"
        private const val TOKEN_ENDPOINT = "https://login.microsoftonline.com/common/oauth2/v2.0/token"
        private const val GRAPH_API_BASE = "https://graph.microsoft.com/v1.0/me"
        private const val SCOPES = "openid email offline_access https://graph.microsoft.com/Mail.Read"
        private const val DEFAULT_MAX_CANDIDATES = 80

        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }
    }

    private data class PendingPkceAuth(
        val codeVerifier: String,
        val state: String,
        val clientId: String,
    )

    private val client = HttpClient(CIO) {
        install(HttpTimeout) {
            connectTimeoutMillis = 10_000
            requestTimeoutMillis = 30_000
            socketTimeoutMillis = 30_000
        }
    }

    @Volatile
    private var pendingAuth: PendingPkceAuth? = null

    private val _redirectUris = MutableSharedFlow<Uri>(extraBufferCapacity = 2)
    val redirectUris: SharedFlow<Uri> = _redirectUris.asSharedFlow()

    fun defaultClientId(): String = BuildConfig.OUTLOOK_CLIENT_ID.trim()

    fun onOAuthRedirect(uri: Uri) {
        if ((uri.scheme == "com.app.payables") && (uri.host == "oauth") && (uri.path?.startsWith("/outlook") == true)) {
            _redirectUris.tryEmit(uri)
        }
    }

    /**
     * Builds an ACTION_VIEW Intent for Microsoft's official OAuth 2.0 login & consent page using PKCE.
     */
    fun buildAuthorizationIntent(clientId: String): Intent {
        val trimmedClientId = clientId.trim()
        val verifier = generateCodeVerifier()
        val challenge = generateCodeChallenge(verifier)
        val state = UUID.randomUUID().toString()
        pendingAuth = PendingPkceAuth(
            codeVerifier = verifier,
            state = state,
            clientId = trimmedClientId,
        )

        val authUri = AUTH_ENDPOINT.toUri().buildUpon()
            .appendQueryParameter("client_id", trimmedClientId)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .appendQueryParameter("response_mode", "query")
            .appendQueryParameter("scope", SCOPES)
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("state", state)
            .appendQueryParameter("prompt", "select_account")
            .build()

        return Intent(Intent.ACTION_VIEW, authUri)
    }

    /**
     * Completes the PKCE token exchange when the browser redirects back to `com.app.payables://oauth/outlook`.
     */
    suspend fun completeAuthorization(uri: Uri): OutlookSignInResult = withContext(Dispatchers.IO) {
        val pending = pendingAuth
            ?: return@withContext OutlookSignInResult.Failure("No pending Microsoft sign-in session.")
        pendingAuth = null

        val error = uri.getQueryParameter("error")
        if (!error.isNullOrBlank()) {
            val desc = uri.getQueryParameter("error_description")
            return@withContext OutlookSignInResult.Failure(desc ?: "Microsoft sign-in cancelled ($error).")
        }

        val returnedState = uri.getQueryParameter("state")
        if (returnedState != pending.state) {
            return@withContext OutlookSignInResult.Failure("OAuth state mismatch. Please try signing in again.")
        }

        val code = uri.getQueryParameter("code")
        if (code.isNullOrBlank()) {
            return@withContext OutlookSignInResult.Failure("Authorization code missing from Microsoft redirect.")
        }

        try {
            val tokenResponse = client.post(TOKEN_ENDPOINT) {
                setBody(
                    FormDataContent(
                        Parameters.build {
                            append("client_id", pending.clientId)
                            append("grant_type", "authorization_code")
                            append("code", code)
                            append("redirect_uri", REDIRECT_URI)
                            append("code_verifier", pending.codeVerifier)
                            append("scope", SCOPES)
                        },
                    ),
                )
            }
            val tokenBody = tokenResponse.bodyAsText()
            if (tokenResponse.status != HttpStatusCode.OK) {
                val err = runCatching { json.decodeFromString<MicrosoftErrorResponse>(tokenBody) }.getOrNull()
                return@withContext OutlookSignInResult.Failure(
                    err?.errorDescription ?: "Token exchange failed (${tokenResponse.status.value}).",
                )
            }

            val tokens = json.decodeFromString<MicrosoftTokenResponse>(tokenBody)
            val accessToken = tokens.accessToken.orEmpty()
            if (accessToken.isBlank()) {
                return@withContext OutlookSignInResult.Failure("Microsoft did not return an access token.")
            }

            val meResponse = client.get(GRAPH_API_BASE) {
                header("Authorization", "Bearer $accessToken")
            }
            val email = if (meResponse.status == HttpStatusCode.OK) {
                val me = runCatching {
                    json.decodeFromString<MicrosoftUserResponse>(meResponse.bodyAsText())
                }.getOrNull()
                me?.mail?.takeIf { it.isNotBlank() }
                    ?: me?.userPrincipalName?.takeIf { it.isNotBlank() }
                    ?: "outlook-account"
            } else {
                "outlook-account"
            }

            val expiresAt = System.currentTimeMillis() + ((tokens.expiresIn ?: 3600L) * 1000L)
            OutlookSignInResult.Success(
                EmailAccountConfig(
                    provider = EmailProvider.OUTLOOK,
                    email = email,
                    authMode = EmailAuthMode.MICROSOFT_OAUTH,
                    oauthAccessToken = accessToken,
                    oauthRefreshToken = tokens.refreshToken.orEmpty(),
                    oauthExpiresAtMillis = expiresAt,
                    oauthClientId = pending.clientId,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            OutlookSignInResult.Failure(e.message ?: "Microsoft sign-in failed.")
        }
    }

    suspend fun testConnection(
        account: EmailAccountConfig,
        settingsManager: SettingsManager,
    ): ImapConnectionResult = withContext(Dispatchers.IO) {
        val activeAccount = ensureFreshToken(account, settingsManager)
            ?: return@withContext ImapConnectionResult.AuthenticationFailed(
                "Microsoft session expired. Reconnect your Outlook account.",
            )

        try {
            val response = client.get("$GRAPH_API_BASE/mailFolders/inbox") {
                header("Authorization", "Bearer ${activeAccount.oauthAccessToken}")
            }
            when (response.status) {
                HttpStatusCode.OK -> {
                    val folder = runCatching {
                        json.decodeFromString<MicrosoftMailFolderResponse>(response.bodyAsText())
                    }.getOrNull()
                    ImapConnectionResult.Success(folder?.totalItemCount ?: 0)
                }
                HttpStatusCode.Unauthorized -> {
                    ImapConnectionResult.AuthenticationFailed("Microsoft authorization expired. Reconnect Outlook.")
                }
                else -> {
                    ImapConnectionResult.ConnectionError("Microsoft Graph error (${response.status.value}).")
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ImapConnectionResult.ConnectionError(e.message ?: "Could not connect to Outlook.")
        }
    }

    suspend fun fetchBillingCandidates(
        account: EmailAccountConfig,
        windowMonths: Int,
        settingsManager: SettingsManager,
        maxCandidates: Int = DEFAULT_MAX_CANDIDATES,
        onMatchedProgress: (Int) -> Unit = {},
    ): ImapFetchResult = withContext(Dispatchers.IO) {
        val activeAccount = ensureFreshToken(account, settingsManager)
            ?: return@withContext ImapFetchResult.Error(
                "Microsoft session expired for ${account.email}. Reconnect Outlook in settings.",
            )

        try {
            val cutoffIso = LocalDate.now()
                .minusMonths(windowMonths.coerceIn(1, 24).toLong())
                .atStartOfDay(ZoneOffset.UTC)
                .format(DateTimeFormatter.ISO_INSTANT)

            val response = client.get("$GRAPH_API_BASE/messages") {
                header("Authorization", "Bearer ${activeAccount.oauthAccessToken}")
                parameter($$"$top", maxCandidates.coerceAtMost(100))
                parameter($$"$select", "id,subject,from,receivedDateTime,body,bodyPreview")
                parameter($$"$filter", "receivedDateTime ge $cutoffIso")
                parameter($$"$orderby", "receivedDateTime desc")
            }
            val bodyText = response.bodyAsText()
            if (response.status != HttpStatusCode.OK) {
                return@withContext ImapFetchResult.Error(
                    when (response.status) {
                        HttpStatusCode.Unauthorized -> "Microsoft session expired for ${account.email}. Reconnect Outlook."
                        else -> "Microsoft Graph error (${response.status.value}) while reading mail."
                    },
                )
            }

            val payload = json.decodeFromString<MicrosoftMessagesResponse>(bodyText)
            val candidates = mutableListOf<FilteredEmailMessage>()

            for ((id, rawSubject, receivedDateTime, bodyPreview, from, body) in payload.value.orEmpty()) {
                coroutineContext.ensureActive()
                if (candidates.size >= maxCandidates) break

                val subject = rawSubject?.trim().orEmpty()
                val senderName = from?.emailAddress?.name?.trim().orEmpty()
                val senderAddr = from?.emailAddress?.address?.trim().orEmpty()
                val sender = if (senderName.isNotEmpty() && senderAddr.isNotEmpty()) {
                    "$senderName <$senderAddr>"
                } else {
                    senderAddr.ifEmpty { senderName }
                }
                val dateIso = receivedDateTime?.take(10)?.takeIf { it.length == 10 }
                    ?: LocalDate.now().toString()

                val isHtml = body?.contentType.equals("html", ignoreCase = true)
                val rawBody = body?.content?.takeIf { it.isNotBlank() } ?: bodyPreview.orEmpty()
                val plainForCheck = if (isHtml) EmailPreFilter.stripHtmlToPlainText(rawBody) else rawBody

                if (!EmailPreFilter.isBillingCandidate(subject, sender, plainForCheck)) {
                    continue
                }

                val snippet = EmailPreFilter.prepareSnippet(rawBody = rawBody, isHtml = isHtml)
                if (snippet.isBlank() && subject.isBlank()) continue

                candidates.add(
                    FilteredEmailMessage(
                        messageId = id,
                        accountEmail = activeAccount.email,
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
        } catch (e: Exception) {
            ImapFetchResult.Error(e.message ?: "Failed to scan Outlook (${account.email}).")
        }
    }

    private suspend fun ensureFreshToken(
        account: EmailAccountConfig,
        settingsManager: SettingsManager,
    ): EmailAccountConfig? {
        val now = System.currentTimeMillis()
        if (account.oauthAccessToken.isNotBlank() && account.oauthExpiresAtMillis > now + 60_000L) {
            return account
        }
        val refreshToken = account.oauthRefreshToken
        val clientId = account.oauthClientId.ifBlank { defaultClientId() }
        if (refreshToken.isBlank() || clientId.isBlank()) {
            return account.takeIf { it.oauthAccessToken.isNotBlank() }
        }

        return try {
            val response = client.post(TOKEN_ENDPOINT) {
                setBody(
                    FormDataContent(
                        Parameters.build {
                            append("client_id", clientId)
                            append("grant_type", "refresh_token")
                            append("refresh_token", refreshToken)
                            append("scope", SCOPES)
                        },
                    ),
                )
            }
            if (response.status != HttpStatusCode.OK) return null
            val tokens = json.decodeFromString<MicrosoftTokenResponse>(response.bodyAsText())
            val newAccess = tokens.accessToken ?: return null
            val updated = account.copy(
                oauthAccessToken = newAccess,
                oauthRefreshToken = tokens.refreshToken?.takeIf { it.isNotBlank() } ?: refreshToken,
                oauthExpiresAtMillis = System.currentTimeMillis() + ((tokens.expiresIn ?: 3600L) * 1000L),
            )
            // Persist refreshed token back into EncryptedSharedPreferences
            val existing = EmailAccountStore.loadAccounts(settingsManager)
            EmailAccountStore.saveAccounts(
                settingsManager,
                existing.map { if (it.id == updated.id) updated else it },
            )
            updated
        } catch (_: Exception) {
            null
        }
    }

    private fun generateCodeVerifier(): String {
        val bytes = ByteArray(32)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun generateCodeChallenge(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }
}

@Serializable
private data class MicrosoftTokenResponse(
    @SerialName("access_token") val accessToken: String? = null,
    @SerialName("refresh_token") val refreshToken: String? = null,
    @SerialName("expires_in") val expiresIn: Long? = null,
)

@Serializable
private data class MicrosoftErrorResponse(
    @SerialName("error_description") val errorDescription: String? = null,
)

@Serializable
private data class MicrosoftUserResponse(
    val mail: String? = null,
    val userPrincipalName: String? = null,
)

@Serializable
private data class MicrosoftMailFolderResponse(
    val totalItemCount: Int? = null,
)

@Serializable
private data class MicrosoftMessagesResponse(
    val value: List<MicrosoftMessageDto>? = null,
)

@Serializable
private data class MicrosoftMessageDto(
    val id: String,
    val subject: String? = null,
    val receivedDateTime: String? = null,
    val bodyPreview: String? = null,
    val from: MicrosoftRecipientDto? = null,
    val body: MicrosoftBodyDto? = null,
)

@Serializable
private data class MicrosoftRecipientDto(
    val emailAddress: MicrosoftEmailAddressDto? = null,
)

@Serializable
private data class MicrosoftEmailAddressDto(
    val name: String? = null,
    val address: String? = null,
)

@Serializable
private data class MicrosoftBodyDto(
    val contentType: String? = null,
    val content: String? = null,
)
