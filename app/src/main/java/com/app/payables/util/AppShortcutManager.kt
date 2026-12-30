package com.app.payables.util

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.net.toUri
import com.app.payables.MainActivity
import com.app.payables.PayablesApplication
import com.app.payables.R
import com.app.payables.data.GeminiNanoSubscriptionService
import com.app.payables.data.NanoAvailability
import com.app.payables.ui.AskAiPopupActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Manages Android launcher long-press app shortcuts ("Add Payable", "Spending Insights",
 * and conditionally "Ask AI" when an AI engine is properly configured).
 */
object AppShortcutManager {

    private const val TAG = "AppShortcutManager"

    const val SHORTCUT_ID_ADD_PAYABLE = "shortcut_add_payable"
    const val SHORTCUT_ID_SPENDING_INSIGHTS = "shortcut_spending_insights"
    const val SHORTCUT_ID_ASK_AI = "shortcut_ask_ai"

    const val URI_ADD_PAYABLE = "payables://shortcut/add_payable"
    const val URI_SPENDING_INSIGHTS = "payables://shortcut/insights"
    const val URI_ASK_AI = "payables://shortcut/ask_ai"

    private val syncMutex = Mutex()
    private val fallbackScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    internal fun resolveShortcutIds(isAiConfigured: Boolean): List<String> {
        return buildList {
            add(SHORTCUT_ID_ADD_PAYABLE)
            add(SHORTCUT_ID_SPENDING_INSIGHTS)
            if (isAiConfigured) {
                add(SHORTCUT_ID_ASK_AI)
            }
        }
    }

    /**
     * Checks whether the currently selected AI engine is fully configured and ready to answer queries.
     */
    suspend fun isAiEngineReady(context: Context): Boolean {
        val app = context.applicationContext as? PayablesApplication
        val settingsManager = app?.settingsManager ?: SettingsManager(context)
        return when {
            settingsManager.isLocalModelAiEnabled() -> settingsManager.hasReadyLocalAiModel()
            settingsManager.isOnDeviceAiEnabled() -> {
                val nanoService = app?.geminiNanoSubscriptionService ?: GeminiNanoSubscriptionService()
                nanoService.checkAvailability() is NanoAvailability.Available
            }
            else -> settingsManager.hasGeminiApiKey()
        }
    }

    /**
     * Asynchronously refreshes launcher shortcuts on the application scope.
     */
    fun syncShortcutsAsync(context: Context) {
        val appContext = context.applicationContext ?: context
        val scope = (appContext as? PayablesApplication)?.applicationScope ?: fallbackScope
        scope.launch(Dispatchers.IO) {
            syncShortcuts(appContext)
        }
    }

    /**
     * Publishes or updates dynamic launcher shortcuts and updates pinned-shortcut enablement
     * for "Ask AI" based on whether the active AI engine is properly configured.
     */
    suspend fun syncShortcuts(context: Context) = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            runCatching {
                val appContext = context.applicationContext ?: context
                val aiReady = isAiEngineReady(appContext)
                val locCtx = AppLanguageManager.localizedContext(appContext)
                val activeLauncherComponent = ComponentName(
                    appContext.packageName,
                    AppIconManager.getActiveIcon(appContext).aliasClassName,
                )

                val addPayableShortcut = ShortcutInfoCompat.Builder(appContext, SHORTCUT_ID_ADD_PAYABLE)
                    .setShortLabel(locCtx.getString(R.string.shortcut_add_payable_short))
                    .setLongLabel(locCtx.getString(R.string.shortcut_add_payable_long))
                    .setIcon(IconCompat.createWithResource(appContext, R.drawable.ic_shortcut_add_payable))
                    .setActivity(activeLauncherComponent)
                    .setRank(0)
                    .setIntent(
                        Intent(Intent.ACTION_VIEW, URI_ADD_PAYABLE.toUri()).apply {
                            setClass(appContext, MainActivity::class.java)
                            putExtra(MainActivity.EXTRA_SHORTCUT_DESTINATION, MainActivity.SHORTCUT_ADD_PAYABLE)
                        },
                    )
                    .build()

                val insightsShortcut = ShortcutInfoCompat.Builder(appContext, SHORTCUT_ID_SPENDING_INSIGHTS)
                    .setShortLabel(locCtx.getString(R.string.shortcut_insights_short))
                    .setLongLabel(locCtx.getString(R.string.shortcut_insights_long))
                    .setIcon(IconCompat.createWithResource(appContext, R.drawable.ic_shortcut_spending_insights))
                    .setActivity(activeLauncherComponent)
                    .setRank(1)
                    .setIntent(
                        Intent(Intent.ACTION_VIEW, URI_SPENDING_INSIGHTS.toUri()).apply {
                            setClass(appContext, MainActivity::class.java)
                            putExtra(MainActivity.EXTRA_SHORTCUT_DESTINATION, MainActivity.SHORTCUT_SPENDING_INSIGHTS)
                        },
                    )
                    .build()

                val askAiShortcut = ShortcutInfoCompat.Builder(appContext, SHORTCUT_ID_ASK_AI)
                    .setShortLabel(locCtx.getString(R.string.shortcut_ask_ai_short))
                    .setLongLabel(locCtx.getString(R.string.shortcut_ask_ai_long))
                    .setIcon(IconCompat.createWithResource(appContext, R.drawable.ic_shortcut_ask_ai))
                    .setActivity(activeLauncherComponent)
                    .setRank(2)
                    .setIntent(
                        Intent(Intent.ACTION_VIEW, URI_ASK_AI.toUri()).apply {
                            setClass(appContext, AskAiPopupActivity::class.java)
                        },
                    )
                    .build()

                val dynamicList = if (aiReady) {
                    listOf(addPayableShortcut, insightsShortcut, askAiShortcut)
                } else {
                    listOf(addPayableShortcut, insightsShortcut)
                }

                ShortcutManagerCompat.setDynamicShortcuts(appContext, dynamicList)

                if (aiReady) {
                    ShortcutManagerCompat.enableShortcuts(appContext, listOf(askAiShortcut))
                } else {
                    ShortcutManagerCompat.disableShortcuts(
                        appContext,
                        listOf(SHORTCUT_ID_ASK_AI),
                        locCtx.getString(R.string.shortcut_ask_ai_disabled_msg),
                    )
                }
            }.onFailure { error ->
                Log.w(TAG, "Failed to sync launcher shortcuts", error)
            }
        }
    }

    /**
     * Reports dynamic shortcut usage to Android so launchers can rank active shortcuts accurately.
     */
    fun reportShortcutUsed(context: Context, shortcutId: String) {
        runCatching {
            ShortcutManagerCompat.reportShortcutUsed(context.applicationContext, shortcutId)
        }
    }
}
