@file:Suppress("AssignedValueIsNeverRead")

package com.app.payables.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.app.payables.MainActivity
import com.app.payables.PayablesApplication
import com.app.payables.R
import com.app.payables.data.AiChatTurn
import com.app.payables.data.ExchangeRate
import com.app.payables.data.GeminiResult
import com.app.payables.data.NanoAvailability
import com.app.payables.data.SpendingInsightsCalculator
import com.app.payables.theme.AppButton
import com.app.payables.theme.AppFilledTonalIconButton
import com.app.payables.theme.AppGradientPreset
import com.app.payables.theme.AppIconBadge
import com.app.payables.theme.AppIconButton
import com.app.payables.theme.AppTheme
import com.app.payables.theme.LocalAdaptiveLayoutInfo
import com.app.payables.theme.LocalAppDimensions
import com.app.payables.theme.LocalFrostedGlassConfig
import com.app.payables.theme.LocalUseFrostedGlassCards
import com.app.payables.theme.rememberAdaptiveLayoutInfo
import com.app.payables.ui.security.AppLockGateOverlay
import com.app.payables.ui.settings.AppThemeChoice
import com.app.payables.ui.settings.ProminentDisclosureDialog
import com.app.payables.util.AppLanguageManager
import com.app.payables.util.AppShortcutManager
import com.app.payables.util.SettingsManager
import com.app.payables.util.storedColorToComposeColor
import com.app.payables.util.suppressNextAppLock
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.util.UUID

private data class PopupChatEntry(
    val id: String = UUID.randomUUID().toString(),
    val question: String,
    val answer: String? = null,
    val isError: Boolean = false,
)

/**
 * Translucent floating popup Activity launched from the homescreen "Ask AI" app shortcut.
 * Renders directly over the homescreen with text chat and voice input/output.
 */
class AskAiPopupActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        AppShortcutManager.reportShortcutUsed(this, AppShortcutManager.SHORTCUT_ID_ASK_AI)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                window.attributes = window.attributes.apply {
                    blurBehindRadius = 32
                }
            }
        }

        val app = applicationContext as? PayablesApplication
        val initialSettingsManager = app?.settingsManager ?: SettingsManager(this)
        applyRecentsPrivacyFlag(initialSettingsManager.isHideInRecentsEnabled())
        app?.appLockSessionManager?.initializeIfNeeded(initialSettingsManager.isAppLockEnabled())

        setContent {
            val activity = this@AskAiPopupActivity
            val payablesApp = activity.applicationContext as? PayablesApplication
            val settingsManager = remember { payablesApp?.settingsManager ?: SettingsManager(activity) }
            val appLockSessionManager = payablesApp?.appLockSessionManager
            val isAppLocked by (
                appLockSessionManager?.isLocked?.collectAsState()
                    ?: remember { mutableStateOf(false) }
                )

            val themeChoice = remember {
                val saved = settingsManager.getAppTheme()
                AppThemeChoice.entries.firstOrNull { it.name == saved } ?: AppThemeChoice.System
            }
            val colorPaletteMode = remember { settingsManager.getColorPaletteMode() }
            val customPaletteColorArgb = remember { settingsManager.getCustomPaletteColorArgb() }
            val useGradientBackground = remember { settingsManager.isGradientBackgroundEnabled() }
            val gradientPreset = remember {
                AppGradientPreset.fromStoredValue(settingsManager.getGradientBackgroundPreset())
            }
            val frostedGlassConfig = remember { settingsManager.getFrostedGlassConfig() }

            val useDarkTheme = when (themeChoice) {
                AppThemeChoice.Light -> false
                AppThemeChoice.Dark -> true
                AppThemeChoice.System -> isSystemInDarkTheme()
            }
            val adaptiveInfo = rememberAdaptiveLayoutInfo(activity)

            AppTheme(
                darkTheme = useDarkTheme,
                colorPaletteMode = colorPaletteMode,
                customSeedColor = storedColorToComposeColor(customPaletteColorArgb),
            ) {
                CompositionLocalProvider(
                    LocalAdaptiveLayoutInfo provides adaptiveInfo,
                    LocalUseFrostedGlassCards provides frostedGlassConfig.cardsEffective,
                    LocalFrostedGlassConfig provides frostedGlassConfig,
                ) {
                    if (isAppLocked) {
                        AppLockGateOverlay(
                            settingsManager = settingsManager,
                            useGradientBackground = useGradientBackground,
                            gradientPreset = gradientPreset,
                            onUnlocked = { appLockSessionManager?.unlock() },
                        )
                    } else {
                        AskAiFloatingPopupContent(
                            onDismiss = { activity.finish() },
                            onOpenAiSettings = {
                                val intent = Intent(activity, MainActivity::class.java).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                    putExtra(MainActivity.EXTRA_OPEN_AI_ENGINE_SETTINGS, true)
                                }
                                activity.startActivity(intent)
                                activity.finish()
                            },
                            onOpenFullAdvisor = {
                                val intent = Intent(activity, MainActivity::class.java).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                    putExtra(MainActivity.EXTRA_OPEN_AI_ADVISOR, true)
                                }
                                activity.startActivity(intent)
                                activity.finish()
                            },
                        )
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val app = applicationContext as? PayablesApplication
        val settingsManager = app?.settingsManager ?: SettingsManager(this)
        applyRecentsPrivacyFlag(settingsManager.isHideInRecentsEnabled())
        AppShortcutManager.syncShortcutsAsync(this)
        app?.appLockSessionManager?.onAppForegrounded(
            elapsedRealtimeMs = SystemClock.elapsedRealtime(),
            isLockEnabled = settingsManager.isAppLockEnabled(),
            timeout = settingsManager.getAppLockTimeout(),
        )
    }

    override fun onStop() {
        super.onStop()
        val app = applicationContext as? PayablesApplication
        app?.appLockSessionManager?.onAppBackgrounded(
            elapsedRealtimeMs = SystemClock.elapsedRealtime(),
            isChangingConfigurations = isChangingConfigurations,
        )
    }

    private fun applyRecentsPrivacyFlag(enabled: Boolean) {
        if (enabled) {
            window.setFlags(
                WindowManager.LayoutParams.FLAG_SECURE,
                WindowManager.LayoutParams.FLAG_SECURE,
            )
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}

@Composable
private fun AskAiFloatingPopupContent(
    onDismiss: () -> Unit,
    onOpenAiSettings: () -> Unit,
    onOpenFullAdvisor: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val (_, radii, iconSizes) = LocalAppDimensions.current
    val app = context.applicationContext as? PayablesApplication
    val settingsManager = remember { app?.settingsManager ?: SettingsManager(context) }
    val payableRepository = app?.payableRepository
    val currencyExchangeRepository = app?.currencyExchangeRepository
    val advisorService = app?.aiSubscriptionAdvisorService
    val geminiNanoService = app?.geminiNanoSubscriptionService
    val coroutineScope = rememberCoroutineScope()

    val mainCurrency = remember { settingsManager.getDefaultCurrency() }
    val activeEngineLabel = remember { settingsManager.getActiveAiEngineDisplayName() }
    val isOnDeviceMode = remember { settingsManager.isOnDeviceAiEnabled() }
    val isLocalModelMode = remember { settingsManager.isLocalModelAiEnabled() }
    val hasApiKey = remember { settingsManager.hasGeminiApiKey() }
    val localModelReady = remember { settingsManager.hasReadyLocalAiModel() }

    var nanoReady by remember { mutableStateOf(!isOnDeviceMode) }
    var aiReadyResolved by remember { mutableStateOf(!isOnDeviceMode) }

    LaunchedEffect(Unit) {
        if (isOnDeviceMode) {
            nanoReady = geminiNanoService?.checkAvailability() is NanoAvailability.Available
            aiReadyResolved = true
            AppShortcutManager.syncShortcutsAsync(context)
        }
    }

    val isAiReady = when {
        isLocalModelMode -> localModelReady
        isOnDeviceMode -> nanoReady
        else -> hasApiKey
    }

    val exchangeRates by remember(currencyExchangeRepository) {
        currencyExchangeRepository?.getAllRates() ?: flowOf(emptyList())
    }.collectAsState(initial = currencyExchangeRepository?.cachedRates ?: emptyList())
    val exchangeRatesByCode by remember(exchangeRates) {
        derivedStateOf { exchangeRates.associateBy(ExchangeRate::currencyCode) }
    }

    val rawAllPayables by remember(payableRepository) {
        payableRepository?.getAllPayables() ?: flowOf(emptyList())
    }.collectAsState(initial = payableRepository?.cachedPayables ?: emptyList())

    val allPayables by remember(rawAllPayables, mainCurrency, exchangeRatesByCode) {
        derivedStateOf {
            rawAllPayables.map { it.toEnrichedPayableItemData(mainCurrency, exchangeRatesByCode) }
        }
    }
    val activePayables by remember(allPayables) {
        derivedStateOf {
            allPayables.asSequence()
                .filter { !it.isPaused && !it.isFinished }
                .sortedByDescending { SpendingInsightsCalculator.monthlyEquivalentCost(it) }
                .toList()
        }
    }

    // Chat state
    val chatEntries = remember { mutableStateListOf<PopupChatEntry>() }
    var inputText by remember { mutableStateOf("") }
    var isAsking by remember { mutableStateOf(false) }

    // Consent dialog state for Cloud AI
    var showCloudConsentDialog by remember { mutableStateOf(false) }
    var pendingConsentAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    // Voice input (SpeechRecognizer + system RecognizerIntent fallback) & TTS output state
    var isListening by remember { mutableStateOf(false) }
    var partialVoiceText by remember { mutableStateOf("") }
    var voiceStatusMessage by remember { mutableStateOf<String?>(null) }
    var autoSpeakReplies by remember { mutableStateOf(false) }
    var speakingEntryId by remember { mutableStateOf<String?>(null) }
    var ttsReady by remember { mutableStateOf(false) }
    var speechRecognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }

    val listState = rememberLazyListState()
    LaunchedEffect(chatEntries.size, chatEntries.lastOrNull()?.answer) {
        if (chatEntries.isNotEmpty()) {
            listState.animateScrollToItem(chatEntries.lastIndex)
        }
    }

    var textToSpeech by remember { mutableStateOf<TextToSpeech?>(null) }
    DisposableEffect(Unit) {
        val mainExecutor = ContextCompat.getMainExecutor(context)
        val ttsInstance = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                mainExecutor.execute { ttsReady = true }
            }
        }.apply {
            setOnUtteranceProgressListener(
                object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        mainExecutor.execute { speakingEntryId = utteranceId }
                    }

                    override fun onDone(utteranceId: String?) {
                        mainExecutor.execute {
                            if (speakingEntryId == utteranceId) {
                                speakingEntryId = null
                            }
                        }
                    }

                    @Suppress("OVERRIDE_DEPRECATION")
                    override fun onError(utteranceId: String?) {
                        mainExecutor.execute {
                            if (speakingEntryId == utteranceId) {
                                speakingEntryId = null
                            }
                        }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        mainExecutor.execute {
                            if (speakingEntryId == utteranceId) {
                                speakingEntryId = null
                            }
                        }
                    }
                },
            )
        }
        textToSpeech = ttsInstance
        onDispose {
            runCatching { speechRecognizer?.destroy() }
            speechRecognizer = null
            runCatching {
                ttsInstance.stop()
                ttsInstance.shutdown()
            }
            textToSpeech = null
        }
    }

    LaunchedEffect(ttsReady) {
        if (ttsReady) {
            textToSpeech?.language = AppLanguageManager.getEffectiveLocale(context)
        }
    }

    fun stopSpeaking() {
        runCatching { textToSpeech?.stop() }
        speakingEntryId = null
    }

    fun speakAnswer(entryId: String, text: String) {
        val tts = textToSpeech
        if (!ttsReady || (tts == null) || text.isBlank()) return
        if (speakingEntryId == entryId) {
            stopSpeaking()
            return
        }
        stopSpeaking()
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, entryId)
    }

    fun runWithCloudConsentIfNeeded(action: () -> Unit) {
        val requiresConsent = !isOnDeviceMode && !isLocalModelMode &&
            !settingsManager.hasCloudAiDisclosureConsent()
        if (requiresConsent) {
            pendingConsentAction = action
            showCloudConsentDialog = true
        } else {
            action()
        }
    }

    fun submitQuestionInternal(rawPrompt: String, viaVoice: Boolean) {
        val cleaned = rawPrompt.trim()
        if (cleaned.isEmpty() || (advisorService == null) || isAsking || !isAiReady || activePayables.isEmpty()) {
            return
        }
        if (viaVoice) {
            autoSpeakReplies = true
        }
        voiceStatusMessage = null
        inputText = ""
        stopSpeaking()

        val historyTurns = chatEntries.mapNotNull { entry ->
            val ans = entry.answer
            if (!entry.isError && !ans.isNullOrBlank()) {
                AiChatTurn(question = entry.question, answer = ans)
            } else {
                null
            }
        }
        val entryId = UUID.randomUUID().toString()
        chatEntries.add(PopupChatEntry(id = entryId, question = cleaned))
        isAsking = true

        coroutineScope.launch {
            val result = advisorService.askQuestion(
                question = cleaned,
                activePayables = activePayables,
                allPayables = allPayables,
                mainCurrency = mainCurrency,
                settingsManager = settingsManager,
                conversationHistory = historyTurns,
            )
            val idx = chatEntries.indexOfFirst { it.id == entryId }
            when (result) {
                is GeminiResult.Success -> {
                    val answerText = result.value.answer
                    if (idx >= 0) {
                        chatEntries[idx] = chatEntries[idx].copy(answer = answerText, isError = false)
                    }
                    if (autoSpeakReplies) {
                        speakAnswer(entryId, answerText)
                    }
                }
                is GeminiResult.MissingApiKey -> {
                    if (idx >= 0) {
                        chatEntries[idx] = chatEntries[idx].copy(
                            answer = resources.getString(R.string.advisor_ask_error_missing_api_key),
                            isError = true,
                        )
                    }
                }
                is GeminiResult.InvalidApiKey -> {
                    if (idx >= 0) {
                        chatEntries[idx] = chatEntries[idx].copy(
                            answer = result.detail ?: resources.getString(R.string.advisor_error_invalid_api_key),
                            isError = true,
                        )
                    }
                }
                is GeminiResult.RateLimitExceeded -> {
                    if (idx >= 0) {
                        chatEntries[idx] = chatEntries[idx].copy(
                            answer = resources.getString(R.string.advisor_ask_error_rate_limit),
                            isError = true,
                        )
                    }
                }
                is GeminiResult.HttpError -> {
                    if (idx >= 0) {
                        chatEntries[idx] = chatEntries[idx].copy(
                            answer = resources.getString(
                                R.string.advisor_ask_error_http,
                                result.statusCode,
                                result.detail.orEmpty(),
                            ),
                            isError = true,
                        )
                    }
                }
                is GeminiResult.NetworkError -> {
                    if (idx >= 0) {
                        chatEntries[idx] = chatEntries[idx].copy(
                            answer = result.message ?: resources.getString(R.string.advisor_ask_error_network),
                            isError = true,
                        )
                    }
                }
                is GeminiResult.ParseError -> {
                    if (idx >= 0) {
                        chatEntries[idx] = chatEntries[idx].copy(
                            answer = result.message ?: resources.getString(R.string.advisor_ask_error_parse),
                            isError = true,
                        )
                    }
                }
            }
            isAsking = false
        }
    }

    fun submitQuestion(rawPrompt: String, viaVoice: Boolean = false) {
        if (!isAiReady || activePayables.isEmpty() || isAsking) return
        val cleaned = rawPrompt.trim()
        if (cleaned.isEmpty()) return
        runWithCloudConsentIfNeeded {
            submitQuestionInternal(cleaned, viaVoice = viaVoice)
        }
    }

    val speechIntentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { activityResult ->
        val matches = activityResult.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
        val spoken = matches?.firstOrNull()?.trim().orEmpty()
        if (spoken.isNotEmpty()) {
            submitQuestion(spoken, viaVoice = true)
        }
    }

    fun launchSystemSpeechIntent(): Boolean {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, AppLanguageManager.getEffectiveLanguageTag(context))
            putExtra(RecognizerIntent.EXTRA_PROMPT, resources.getString(R.string.ask_ai_popup_voice_listening))
        }
        return if (intent.resolveActivity(context.packageManager) != null) {
            context.suppressNextAppLock()
            speechIntentLauncher.launch(intent)
            true
        } else {
            false
        }
    }

    fun stopInlineListening() {
        runCatching { speechRecognizer?.stopListening() }
        isListening = false
    }

    fun startInlineListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            if (!launchSystemSpeechIntent()) {
                voiceStatusMessage = resources.getString(R.string.ask_ai_popup_voice_unavailable)
            }
            return
        }
        stopSpeaking()
        voiceStatusMessage = null
        partialVoiceText = ""

        runCatching { speechRecognizer?.destroy() }
        val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
        speechRecognizer = recognizer

        recognizer.setRecognitionListener(
            object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    isListening = true
                }

                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {
                    isListening = false
                }

                override fun onError(error: Int) {
                    isListening = false
                    partialVoiceText = ""
                    when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                        -> voiceStatusMessage = resources.getString(R.string.ask_ai_popup_voice_no_match)
                        SpeechRecognizer.ERROR_CLIENT -> Unit
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                            voiceStatusMessage = resources.getString(R.string.ask_ai_popup_voice_permission_hint)
                        }
                        else -> {
                            if (!launchSystemSpeechIntent()) {
                                voiceStatusMessage = resources.getString(R.string.ask_ai_popup_voice_unavailable)
                            }
                        }
                    }
                }

                override fun onResults(results: Bundle?) {
                    isListening = false
                    val spoken = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    partialVoiceText = ""
                    if (spoken.isNotEmpty()) {
                        submitQuestion(spoken, viaVoice = true)
                    } else {
                        voiceStatusMessage = resources.getString(R.string.ask_ai_popup_voice_no_match)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    if (partial.isNotEmpty()) {
                        partialVoiceText = partial
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            },
        )

        val recognizerIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, AppLanguageManager.getEffectiveLanguageTag(context))
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        isListening = true
        runCatching {
            recognizer.startListening(recognizerIntent)
        }.onFailure {
            isListening = false
            if (!launchSystemSpeechIntent()) {
                voiceStatusMessage = resources.getString(R.string.ask_ai_popup_voice_unavailable)
            }
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            startInlineListening()
        } else if (!launchSystemSpeechIntent()) {
            voiceStatusMessage = resources.getString(R.string.ask_ai_popup_voice_permission_hint)
        }
    }

    fun handleMicTap() {
        if (isListening) {
            stopInlineListening()
            return
        }
        if (isAsking || !isAiReady || activePayables.isEmpty()) return
        val hasMicPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (hasMicPerm) {
            startInlineListening()
        } else if (SpeechRecognizer.isRecognitionAvailable(context)) {
            context.suppressNextAppLock()
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else if (!launchSystemSpeechIntent()) {
            voiceStatusMessage = resources.getString(R.string.ask_ai_popup_voice_unavailable)
        }
    }

    BackHandler(enabled = true) {
        if (isListening) {
            stopInlineListening()
        } else {
            onDismiss()
        }
    }

    var showCard by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { showCard = true }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.42f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 12.dp, vertical = 14.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        AnimatedVisibility(
            visible = showCard,
            enter = fadeIn(tween(180)) + scaleIn(
                initialScale = 0.94f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
            ),
            exit = fadeOut(tween(120)),
        ) {
            val useExpandedChatPopup = aiReadyResolved && isAiReady && activePayables.isNotEmpty()
            Surface(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .then(
                        if (useExpandedChatPopup) {
                            Modifier
                                .fillMaxHeight(0.84f)
                                .heightIn(min = 380.dp, max = 780.dp)
                        } else {
                            Modifier
                        },
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 6.dp,
                shadowElevation = 16.dp,
            ) {
                Column(
                    modifier = if (useExpandedChatPopup) Modifier.fillMaxSize() else Modifier.fillMaxWidth(),
                ) {
                    // Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 18.dp, end = 10.dp, top = 16.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        AppIconBadge(
                            backgroundColor = MaterialTheme.colorScheme.primaryContainer,
                            size = 40.dp,
                            cornerRadius = 14.dp,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp),
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.ask_ai_popup_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = activeEngineLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        if (isAiReady && activePayables.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    val next = !autoSpeakReplies
                                    autoSpeakReplies = next
                                    if (!next) stopSpeaking()
                                },
                            ) {
                                Icon(
                                    imageVector = if (autoSpeakReplies) {
                                        Icons.AutoMirrored.Filled.VolumeUp
                                    } else {
                                        Icons.AutoMirrored.Filled.VolumeOff
                                    },
                                    contentDescription = stringResource(
                                        if (autoSpeakReplies) {
                                            R.string.ask_ai_popup_cd_auto_tts_on
                                        } else {
                                            R.string.ask_ai_popup_cd_auto_tts_off
                                        },
                                    ),
                                    tint = if (autoSpeakReplies) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                            IconButton(onClick = onOpenFullAdvisor) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                    contentDescription = stringResource(R.string.ask_ai_popup_open_full_advisor),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        AppIconButton(
                            onClick = onDismiss,
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = stringResource(R.string.ask_ai_popup_cd_close),
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    if (!aiReadyResolved) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                        }
                    } else if (!isAiReady) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            AppIconBadge(
                                backgroundColor = MaterialTheme.colorScheme.errorContainer,
                                size = iconSizes.heroBadgeContainer,
                                cornerRadius = radii.lg,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Tune,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(iconSizes.lg),
                                )
                            }
                            Text(
                                text = stringResource(R.string.ask_ai_popup_not_configured_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = stringResource(R.string.ask_ai_popup_not_configured_body),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            AppButton(
                                onClick = onOpenAiSettings,
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(stringResource(R.string.ask_ai_popup_open_ai_settings))
                            }
                        }
                    } else if (activePayables.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.ask_ai_popup_empty_payables),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        // Scrollable chat area
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (chatEntries.isEmpty()) {
                                item(key = "welcome_suggestions") {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.ask_ai_popup_subtitle_empty),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        val suggestions = listOf(
                                            stringResource(R.string.ask_ai_popup_quick_due_soon),
                                            stringResource(R.string.ask_ai_popup_quick_monthly_total),
                                            stringResource(R.string.ask_ai_popup_quick_cut_bill),
                                        )
                                        FlowRow(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            suggestions.forEach { suggestion ->
                                                AssistChip(
                                                    onClick = { submitQuestion(suggestion) },
                                                    enabled = !isAsking,
                                                    shape = CircleShape,
                                                    label = {
                                                        Text(
                                                            text = suggestion,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                            } else {
                                items(chatEntries, key = { it.id }) { entry ->
                                    PopupChatTurnBubble(
                                        entry = entry,
                                        isSpeakingThis = speakingEntryId == entry.id,
                                        ttsReady = ttsReady,
                                        onToggleSpeak = {
                                            entry.answer?.let { speakAnswer(entry.id, it) }
                                        },
                                        onCopy = { answerText ->
                                            val clipboard = context.getSystemService(ClipboardManager::class.java)
                                            @Suppress("UsePropertyAccessSyntax")
                                            clipboard?.setPrimaryClip(ClipData.newPlainText("Payables AI", answerText))
                                        },
                                    )
                                }
                            }
                        }

                        // Voice listening status banner
                        AnimatedVisibility(
                            visible = isListening || !voiceStatusMessage.isNullOrBlank(),
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut(),
                        ) {
                            if (isListening) {
                                VoiceListeningBanner(
                                    partialText = partialVoiceText,
                                    onStop = { stopInlineListening() },
                                )
                            } else if (!voiceStatusMessage.isNullOrBlank()) {
                                Text(
                                    text = voiceStatusMessage.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 18.dp, vertical = 6.dp),
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

                        // Composer bar (Text input + Mic + Send)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = if (isListening && partialVoiceText.isNotEmpty()) partialVoiceText else inputText,
                                onValueChange = {
                                    if (!isListening) {
                                        inputText = it
                                        voiceStatusMessage = null
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                readOnly = isListening,
                                enabled = !isAsking,
                                shape = RoundedCornerShape(24.dp),
                                placeholder = {
                                    Text(
                                        text = stringResource(R.string.advisor_ask_placeholder),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(
                                    onSend = {
                                        if (inputText.isNotBlank() && !isAsking && !isListening) {
                                            submitQuestion(inputText)
                                        }
                                    },
                                ),
                            )

                            AppFilledTonalIconButton(
                                onClick = { handleMicTap() },
                                enabled = !isAsking,
                                shapes = IconButtonDefaults.shapes(),
                                colors = if (isListening) {
                                    IconButtonDefaults.filledTonalIconButtonColors(
                                        containerColor = MaterialTheme.colorScheme.errorContainer,
                                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                } else {
                                    IconButtonDefaults.filledTonalIconButtonColors()
                                },
                                modifier = Modifier.size(46.dp),
                            ) {
                                Icon(
                                    imageVector = if (isListening) Icons.Filled.Stop else Icons.Filled.Mic,
                                    contentDescription = stringResource(
                                        if (isListening) R.string.ask_ai_popup_cd_stop_listening else R.string.ask_ai_popup_cd_mic,
                                    ),
                                )
                            }

                            FilledIconButton(
                                onClick = { submitQuestion(inputText) },
                                enabled = !isAsking && !isListening && inputText.isNotBlank(),
                                shapes = IconButtonDefaults.shapes(),
                                modifier = Modifier.size(46.dp),
                            ) {
                                if (isAsking) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Send,
                                        contentDescription = stringResource(R.string.advisor_cd_ask_ai),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCloudConsentDialog) {
        ProminentDisclosureDialog(
            titleRes = R.string.cloud_ai_consent_title,
            bodyRes = R.string.cloud_ai_consent_body,
            agreeRes = R.string.cloud_ai_consent_agree,
            cancelRes = R.string.cloud_ai_consent_cancel,
            onAgree = {
                settingsManager.setCloudAiDisclosureConsent(accepted = true)
                showCloudConsentDialog = false
                val action = pendingConsentAction
                pendingConsentAction = null
                action?.invoke()
            },
        ) {
            showCloudConsentDialog = false
            pendingConsentAction = null
        }
    }
}

@Composable
private fun PopupChatTurnBubble(
    entry: PopupChatEntry,
    isSpeakingThis: Boolean,
    ttsReady: Boolean,
    onToggleSpeak: () -> Unit,
    onCopy: (String) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // User bubble (right-aligned)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            Surface(
                modifier = Modifier.widthIn(max = 360.dp),
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
            ) {
                Text(
                    text = entry.question,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }

        // AI bubble (left-aligned)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Start,
        ) {
            Surface(
                modifier = Modifier.widthIn(max = 460.dp),
                shape = RoundedCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 20.dp),
                color = if (entry.isError) {
                    MaterialTheme.colorScheme.errorContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
            ) {
                val answer = entry.answer
                if (answer == null) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                        Text(
                            text = stringResource(R.string.common_loading),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier.padding(start = 14.dp, end = 10.dp, top = 12.dp, bottom = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = answer,
                            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                            color = if (entry.isError) {
                                MaterialTheme.colorScheme.onErrorContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                        if (!entry.isError) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (ttsReady) {
                                    IconButton(
                                        onClick = onToggleSpeak,
                                        modifier = Modifier.size(30.dp),
                                    ) {
                                        Icon(
                                            imageVector = if (isSpeakingThis) {
                                                Icons.Filled.Stop
                                            } else {
                                                Icons.AutoMirrored.Filled.VolumeUp
                                            },
                                            contentDescription = stringResource(
                                                if (isSpeakingThis) {
                                                    R.string.ask_ai_popup_cd_stop_speaking
                                                } else {
                                                    R.string.ask_ai_popup_cd_speak_answer
                                                },
                                            ),
                                            tint = if (isSpeakingThis) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { onCopy(answer) },
                                    modifier = Modifier.size(30.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.ContentCopy,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(15.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VoiceListeningBanner(
    partialText: String,
    onStop: () -> Unit,
) {
    val infiniteTransition = rememberInfiniteTransition(label = "voicePulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(650, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "voicePulseScale",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
            .clickable(onClick = onStop)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .scale(pulseScale)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Mic,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(16.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = partialText.ifBlank { stringResource(R.string.ask_ai_popup_voice_listening) },
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.ask_ai_popup_voice_tap_to_stop),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f),
            )
        }
    }
}
