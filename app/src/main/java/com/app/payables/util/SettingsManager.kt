@file:Suppress("unused")

package com.app.payables.util

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import com.app.payables.theme.AppColorPaletteMode
import com.app.payables.theme.CustomColorPreset
import com.app.payables.theme.FrostedGlassConfig
import com.app.payables.data.CurrencyList
import com.app.payables.widget.WidgetPayablesFilter

class SettingsManager(context: Context) {
    private val appContext = context.applicationContext ?: context
    // Encrypted Preferences
    private val prefs: SharedPreferences

    init {
        val secureFileName = "secret_payables_prefs"
        val oldFileName = "app_settings"

        // Try to initialize EncryptedSharedPreferences with error handling for keystore corruption
        prefs = try {
            // Master Key Alias for encryption (1.0.0 API)
            val masterKeyAlias = androidx.security.crypto.MasterKeys.getOrCreate(
                androidx.security.crypto.MasterKeys.AES256_GCM_SPEC,
            )

            // Initialize EncryptedSharedPreferences (1.0.0 API)
            EncryptedSharedPreferences.create(
                secureFileName,
                masterKeyAlias,
                appContext,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        } catch (e: Exception) {
            // Handle corrupted keystore or encrypted preferences
            android.util.Log.e("SettingsManager", "EncryptedSharedPreferences failed, recreating...", e)

            // Delete corrupted encrypted preferences file
            try {
                appContext.deleteSharedPreferences(secureFileName)
                android.util.Log.i("SettingsManager", "Deleted corrupted preferences file")
            } catch (deleteException: Exception) {
                android.util.Log.w("SettingsManager", "Could not delete corrupted file", deleteException)
            }

            // Recreate with new master key
            try {
                val masterKeyAlias = androidx.security.crypto.MasterKeys.getOrCreate(
                    androidx.security.crypto.MasterKeys.AES256_GCM_SPEC,
                )

                EncryptedSharedPreferences.create(
                    secureFileName,
                    masterKeyAlias,
                    appContext,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
                )
            } catch (retryException: Exception) {
                // If still failing, fall back to regular SharedPreferences
                android.util.Log.e("SettingsManager", "Failed to recreate encrypted prefs, using plaintext fallback", retryException)
                appContext.getSharedPreferences("app_settings_fallback", Context.MODE_PRIVATE)
            }
        }

        // Migration Logic: Check for old plaintext prefs
        val oldPrefs = appContext.getSharedPreferences(oldFileName, Context.MODE_PRIVATE)
        // Use safe call on .all as it can be null in some contexts (like Preview)
        val allOldPrefs = oldPrefs.all
        if (!allOldPrefs.isNullOrEmpty()) {
            android.util.Log.i("SettingsManager", "Migrating plaintext preferences to encrypted storage...")
            // Copy all values to secure prefs
            prefs.edit {
                allOldPrefs.forEach { (key, value) ->
                    when (value) {
                        is String -> putString(key, value)
                        is Int -> putInt(key, value)
                        is Boolean -> putBoolean(key, value)
                        is Float -> putFloat(key, value)
                        is Long -> putLong(key, value)
                        is Set<*> -> {
                            @Suppress("UNCHECKED_CAST")
                            putStringSet(key, value as Set<String>)
                        }
                    }
                }
            }
            // Clear old prefs to remove sensitive data from plaintext file
            oldPrefs.edit { clear() }
            android.util.Log.i("SettingsManager", "Migration complete. Old preferences cleared.")
        }
    }


    // Widget Settings
    fun setWidgetTransparency(transparency: Float) {
        prefs.edit { putFloat(KEY_WIDGET_TRANSPARENCY, transparency) }
    }

    fun getWidgetTransparency(): Float {
        return prefs.getFloat(KEY_WIDGET_TRANSPARENCY, 0.15f)
    }

    fun hasWidgetBackgroundColor(): Boolean = prefs.contains(KEY_WIDGET_BACKGROUND_COLOR)

    fun setWidgetBackgroundColor(color: Long) {
        prefs.edit { putLong(KEY_WIDGET_BACKGROUND_COLOR, color) }
    }

    fun getWidgetBackgroundColor(): Long {
        // Default to 32-bit ARGB surface variant light
        return prefs.getLong(KEY_WIDGET_BACKGROUND_COLOR, 0xFFE7E0EC)
    }

    fun hasWidgetTextColor(): Boolean = prefs.contains(KEY_WIDGET_TEXT_COLOR)

    fun setWidgetTextColor(color: Long) {
        prefs.edit { putLong(KEY_WIDGET_TEXT_COLOR, color) }
    }

    fun getWidgetTextColor(): Long {
        return prefs.getLong(KEY_WIDGET_TEXT_COLOR, 0xFF1D1B20)
    }

    fun setWidgetBackgroundImageUri(uri: String?) {
        prefs.edit { putString(KEY_WIDGET_BACKGROUND_IMAGE_URI, uri) }
    }

    fun getWidgetBackgroundImageUri(): String? {
        return prefs.getString(KEY_WIDGET_BACKGROUND_IMAGE_URI, null)
    }

    fun setWidgetBackgroundBlur(blur: Float) {
        prefs.edit { putFloat(KEY_WIDGET_BACKGROUND_BLUR, blur) }
    }

    fun getWidgetBackgroundBlur(): Float {
        return prefs.getFloat(KEY_WIDGET_BACKGROUND_BLUR, 0f)
    }

    fun setWidgetShowTomorrow(show: Boolean) {
        prefs.edit { putBoolean(KEY_WIDGET_SHOW_TOMORROW, show) }
    }

    fun getWidgetShowTomorrow(): Boolean {
        return prefs.getBoolean(KEY_WIDGET_SHOW_TOMORROW, true)
    }

    fun setWidgetShowUpcoming(show: Boolean) {
        prefs.edit { putBoolean(KEY_WIDGET_SHOW_UPCOMING, show) }
    }

    fun getWidgetShowUpcoming(): Boolean {
        return prefs.getBoolean(KEY_WIDGET_SHOW_UPCOMING, true)
    }

    fun setWidgetShowCount(show: Boolean) {
        prefs.edit { putBoolean(KEY_WIDGET_SHOW_COUNT, show) }
    }

    fun getWidgetShowCount(): Boolean {
        return prefs.getBoolean(KEY_WIDGET_SHOW_COUNT, true)
    }

    fun setWidgetPayablesFilter(filter: WidgetPayablesFilter) {
        prefs.edit { putString(KEY_WIDGET_PAYABLES_FILTER, filter.storageKey) }
    }

    fun getWidgetPayablesFilter(): WidgetPayablesFilter {
        val stored = prefs.getString(KEY_WIDGET_PAYABLES_FILTER, null)
        if (stored != null) return WidgetPayablesFilter.fromStoredValue(stored)
        return if (getWidgetShowTomorrow()) WidgetPayablesFilter.All else WidgetPayablesFilter.ThisMonth
    }

    fun clearWidgetCustomization() {
        prefs.edit {
            remove(KEY_WIDGET_TRANSPARENCY)
            remove(KEY_WIDGET_BACKGROUND_COLOR)
            remove(KEY_WIDGET_TEXT_COLOR)
            remove(KEY_WIDGET_BACKGROUND_IMAGE_URI)
            remove(KEY_WIDGET_BACKGROUND_BLUR)
            remove(KEY_WIDGET_SHOW_TOMORROW)
            remove(KEY_WIDGET_SHOW_UPCOMING)
            remove(KEY_WIDGET_SHOW_COUNT)
            remove(KEY_WIDGET_PAYABLES_FILTER)
        }
    }

    companion object {
        const val KEY_DEFAULT_CURRENCY = "default_currency"
        const val KEY_NOTIFICATION_HOUR = "notification_hour"
        const val KEY_NOTIFICATION_MINUTE = "notification_minute"
        const val KEY_REMINDER_PREFERENCE = "reminder_preference"
        const val KEY_ADVANCE_REMINDER_ENABLED = "advance_reminder_enabled"
        const val KEY_ADVANCE_REMINDER_DAYS = "advance_reminder_days"
        const val KEY_ADVANCE_REMINDER_HOUR = "advance_reminder_hour"
        const val KEY_ADVANCE_REMINDER_MINUTE = "advance_reminder_minute"
        const val KEY_DUE_DATE_NOTIFICATION_ENABLED = "due_date_notification_enabled"
        const val DEFAULT_ADVANCE_REMINDER_ENABLED = true
        const val DEFAULT_ADVANCE_REMINDER_DAYS = 3
        const val DEFAULT_ADVANCE_REMINDER_HOUR = 8
        const val DEFAULT_ADVANCE_REMINDER_MINUTE = 30
        const val DEFAULT_DUE_DATE_NOTIFICATION_ENABLED = true
        const val DEFAULT_DUE_NOTIFICATION_HOUR = 9
        const val DEFAULT_DUE_NOTIFICATION_MINUTE = 0
        const val DEFAULT_DUE_NOTIFICATION_SHOW_AMOUNT = true
        const val DEFAULT_DUE_NOTIFICATION_QUICK_ACTIONS = true
        const val KEY_PERMISSIONS_REQUESTED = "permissions_requested"
        const val KEY_PUSH_NOTIFICATIONS_ENABLED = "push_notifications_enabled"
        const val KEY_SHOW_ON_LOCKSCREEN = "show_on_lockscreen"
        const val KEY_NOTIFICATION_SOUND_MODE = "notification_sound_mode"
        const val KEY_NOTIFICATION_SOUND_URI = "notification_sound_uri"
        const val KEY_NOTIFICATION_SOUND_TITLE = "notification_sound_title"
        const val KEY_NOTIFICATION_CHANNEL_VERSION = "notification_channel_version"
        const val NOTIFICATION_SOUND_APP_DEFAULT = "app_default"
        const val NOTIFICATION_SOUND_SYSTEM_DEFAULT = "system_default"
        const val NOTIFICATION_SOUND_CUSTOM = "custom"
        const val NOTIFICATION_SOUND_SILENT = "silent"
        private const val PREFS_NOTIFICATION_CYCLE_STATE = "notification_cycle_state"
        private const val PREFIX_ADVANCE_CYCLE = "adv_"
        
        // Cloud backup settings
        const val KEY_CLOUD_BACKUP_ENABLED = "cloud_backup_enabled"
        const val KEY_CLOUD_BACKUP_FREQUENCY = "cloud_backup_frequency"
        const val KEY_LAST_CLOUD_BACKUP = "last_cloud_backup_timestamp"
        
        // Backup frequency options
        const val BACKUP_FREQUENCY_NEVER = "never"
        const val BACKUP_FREQUENCY_ON_CHANGE = "on_change"
        const val BACKUP_FREQUENCY_DAILY = "daily"
        const val BACKUP_FREQUENCY_WEEKLY = "weekly"

        // Custom API Keys & Brand Logo Source
        const val KEY_CUSTOM_BRANDFETCH_KEY = "custom_brandfetch_key"
        const val KEY_BRAND_LOGO_PROVIDER = "brand_logo_provider"
        const val KEY_THESVG_LAST_CHECKED_MS = "thesvg_last_checked_ms"
        const val KEY_THESVG_LAST_UPDATED_MS = "thesvg_last_updated_ms"
        const val KEY_CUSTOM_FREECURRENCY_KEY = "custom_freecurrency_key"
        const val KEY_LAST_CURRENCY_RATE_SOURCE = "last_currency_rate_source"
        const val KEY_LAST_CURRENCY_RATE_AT_MS = "last_currency_rate_at_ms"

        // AI Email Scanner Settings (BYOK Gemini, On-Device Gemini Nano & Local LiteRT-LM Model)
        const val KEY_EMAIL_SCANNER_AI_ENGINE = "email_scanner_ai_engine"
        const val KEY_GEMINI_API_KEY = "gemini_api_key"
        const val KEY_GEMINI_MODEL = "gemini_model"
        const val KEY_LOCAL_AI_MODEL_PATH = "local_ai_model_path"
        const val KEY_LOCAL_AI_MODEL_NAME = "local_ai_model_name"
        const val KEY_LOCAL_AI_MODEL_SIZE_BYTES = "local_ai_model_size_bytes"
        const val KEY_LOCAL_AI_MODEL_BACKEND = "local_ai_model_backend"
        const val KEY_EMAIL_ACCOUNTS_JSON = "email_scanner_accounts_json"
        const val KEY_EMAIL_SCAN_WINDOW_MONTHS = "email_scanner_window_months"

        // AI Advisor cache, Consent & External Agent API Settings
        const val KEY_AI_ADVISOR_CACHE_JSON = "ai_advisor_cache_json"
        const val KEY_AI_ADVISOR_CACHE_FINGERPRINT = "ai_advisor_cache_fingerprint"
        const val KEY_CLOUD_AI_CONSENT_ACCEPTED = "cloud_ai_disclosure_consent_accepted"
        const val KEY_GMAIL_OAUTH_CONSENT_ACCEPTED = "gmail_oauth_disclosure_consent_accepted"
        const val KEY_EXTERNAL_API_ENABLED = "external_api_enabled"
        const val KEY_EXTERNAL_API_SHARE_DETAILS = "external_api_share_details"
        const val KEY_EXTERNAL_API_ALLOW_WRITES = "external_api_allow_writes"
        const val KEY_PENDING_AGENT_PAYABLE_DRAFTS_JSON = "pending_agent_payable_drafts_json"

        // AI Summary Notification Settings
        const val KEY_AI_WEEKLY_SUMMARY_ENABLED = "ai_weekly_summary_enabled"
        const val KEY_AI_MONTHLY_SUMMARY_ENABLED = "ai_monthly_summary_enabled"
        const val KEY_LAST_WEEKLY_SUMMARY_KEY = "last_weekly_summary_key"
        const val KEY_LAST_MONTHLY_SUMMARY_KEY = "last_monthly_summary_key"

        // Subscription Price Increase Tracker Settings
        const val KEY_PRICE_INCREASE_ALERTS_JSON = "price_increase_alerts_json"
        const val KEY_PRICE_INCREASE_NOTIFS_ENABLED = "price_increase_notifs_enabled"
        const val KEY_PRICE_INCREASE_LAST_SCAN_MILLIS = "price_increase_last_scan_millis"
        const val KEY_PRICE_INCREASE_LAST_SCAN_MODE = "price_increase_last_scan_mode"

        // Device Calendar Sync (Samsung Now Brief & System Calendar)
        const val KEY_CALENDAR_SYNC_ENABLED = "calendar_sync_enabled"
        const val KEY_CALENDAR_SYNC_LAST_MILLIS = "calendar_sync_last_millis"
        const val KEY_CALENDAR_SYNC_LAST_COUNT = "calendar_sync_last_count"
        const val KEY_CALENDAR_SYNC_DEDICATED_ID = "calendar_sync_dedicated_id"

        // Due-Date Notification Style & Content Options
        const val KEY_DUE_NOTIFICATION_STYLE = "due_notification_style"
        const val KEY_DUE_NOTIFICATION_SHOW_AMOUNT = "due_notification_show_amount"
        const val KEY_DUE_NOTIFICATION_QUICK_ACTIONS = "due_notification_quick_actions"
        const val DUE_STYLE_STANDARD = "standard"
        const val DUE_STYLE_URGENT = "urgent"
        const val DUE_STYLE_SILENT = "silent"

        const val AI_ENGINE_CLOUD = "cloud"
        const val AI_ENGINE_ON_DEVICE = "on_device"
        const val AI_ENGINE_LOCAL_MODEL = "local_model"
        const val LOCAL_AI_BACKEND_CPU = "cpu"
        const val LOCAL_AI_BACKEND_GPU = "gpu"
        const val DEFAULT_GEMINI_MODEL = "gemini-4-hydrogen"
        const val GEMINI_MODEL_FLASH_LITE = "gemini-3.5-flash-lite"
        const val GEMINI_MODEL_38_FLASH = "gemini-3.8-flash"
        const val GEMINI_MODEL_31_FLASH_LITE = "gemini-3.1-flash-lite"
        const val GEMINI_MODEL_4_NEON = "gemini-4-neon"
        const val GEMINI_MODEL_4_CARBON = "gemini-4-carbon"
        const val DEFAULT_EMAIL_SCAN_WINDOW_MONTHS = 6

        val SUPPORTED_GEMINI_MODELS: List<Pair<String, String>> = listOf(
            DEFAULT_GEMINI_MODEL to "4 Hydrogen",
            GEMINI_MODEL_FLASH_LITE to "3.5 Flash-Lite",
            GEMINI_MODEL_38_FLASH to "3.8 Flash",
            GEMINI_MODEL_31_FLASH_LITE to "3.1 Flash-Lite",
            GEMINI_MODEL_4_NEON to "4 Neon",
            GEMINI_MODEL_4_CARBON to "4 Carbon",
        )

        // Widget Settings
        const val KEY_WIDGET_TRANSPARENCY = "widget_transparency"
        const val KEY_WIDGET_BACKGROUND_COLOR = "widget_background_color"
        const val KEY_WIDGET_TEXT_COLOR = "widget_text_color"
        const val KEY_WIDGET_BACKGROUND_IMAGE_URI = "widget_background_image_uri"
        const val KEY_WIDGET_BACKGROUND_BLUR = "widget_background_blur"
        const val KEY_WIDGET_SHOW_TOMORROW = "widget_show_tomorrow"
        const val KEY_WIDGET_PAYABLES_FILTER = "widget_payables_filter"
        const val KEY_WIDGET_SHOW_UPCOMING = "widget_show_upcoming"
        const val KEY_WIDGET_SHOW_COUNT = "widget_show_count"

        // Appearance & Dashboard Settings
        const val DEFAULT_APP_THEME = "System"
        const val DEFAULT_USE_DYNAMIC_COLOR = true
        const val DEFAULT_USE_GRADIENT_BACKGROUND = false
        const val DEFAULT_USE_FROSTED_GLASS_DESIGN = false
        const val KEY_APP_THEME = "app_theme"
        const val KEY_USE_DYNAMIC_COLOR = "use_dynamic_color"
        const val KEY_COLOR_PALETTE_MODE = "color_palette_mode"
        const val KEY_CUSTOM_PALETTE_COLOR_ARGB = "custom_palette_color_argb"
        const val KEY_USE_GRADIENT_BACKGROUND = "use_gradient_background"
        const val KEY_GRADIENT_BACKGROUND_PRESET = "gradient_background_preset"
        const val KEY_USE_FROSTED_GLASS_CARDS = "use_frosted_glass_cards"
        const val KEY_USE_FROSTED_GLASS_DESIGN = "use_frosted_glass_design"
        const val KEY_FROSTED_GLASS_CARDS_SURFACE = "frosted_glass_cards_surface"
        const val KEY_FROSTED_GLASS_CARD_ICONS = "frosted_glass_card_icons"
        const val KEY_FROSTED_GLASS_BUTTONS = "frosted_glass_buttons"
        const val KEY_FROSTED_GLASS_MENUS = "frosted_glass_menus"
        const val KEY_FROSTED_GLASS_SHEETS_DIALOGS = "frosted_glass_sheets_dialogs"
        const val KEY_HIDE_CATEGORIES = "dashboard_hide_categories"
        const val KEY_HIDE_PAUSED_FINISHED = "dashboard_hide_paused_finished"
        const val KEY_HIDE_INSIGHTS = "dashboard_hide_insights"
        const val KEY_HIDE_UPCOMING_PAYMENTS = "dashboard_hide_upcoming_payments"

        // App Security & Lock Settings
        const val KEY_SECURITY_LOCK_METHOD = "security_lock_method"
        const val KEY_SECURITY_BIOMETRIC_QUICK_UNLOCK = "security_biometric_quick_unlock"
        const val KEY_SECURITY_LOCK_TIMEOUT = "security_lock_timeout"
        const val KEY_SECURITY_HIDE_IN_RECENTS = "security_hide_in_recents"
        const val KEY_SECURITY_CREDENTIAL_HASH = "security_credential_hash"
        const val KEY_SECURITY_CREDENTIAL_SALT = "security_credential_salt"
    }

    fun setAppTheme(themeName: String) {
        prefs.edit { putString(KEY_APP_THEME, themeName) }
    }

    fun getAppTheme(): String {
        return prefs.getString(KEY_APP_THEME, DEFAULT_APP_THEME) ?: DEFAULT_APP_THEME
    }

    fun setUseDynamicColor(enabled: Boolean) {
        val mode = if (enabled) AppColorPaletteMode.System else AppColorPaletteMode.Default
        prefs.edit {
            putBoolean(KEY_USE_DYNAMIC_COLOR, enabled)
            putString(KEY_COLOR_PALETTE_MODE, mode.storageKey)
        }
    }

    fun isDynamicColorEnabled(): Boolean {
        return getColorPaletteMode() == AppColorPaletteMode.System
    }

    fun setColorPaletteMode(mode: AppColorPaletteMode) {
        prefs.edit {
            putString(KEY_COLOR_PALETTE_MODE, mode.storageKey)
            putBoolean(KEY_USE_DYNAMIC_COLOR, mode == AppColorPaletteMode.System)
        }
    }

    fun getColorPaletteMode(): AppColorPaletteMode {
        val legacyDynamic = prefs.getBoolean(KEY_USE_DYNAMIC_COLOR, DEFAULT_USE_DYNAMIC_COLOR)
        return if (prefs.contains(KEY_COLOR_PALETTE_MODE)) {
            AppColorPaletteMode.fromStoredValue(
                value = prefs.getString(KEY_COLOR_PALETTE_MODE, null),
                legacyDynamicFallback = legacyDynamic,
            )
        } else if (legacyDynamic) {
            AppColorPaletteMode.System
        } else {
            AppColorPaletteMode.Default
        }
    }

    fun setCustomPaletteColorArgb(argb: Long) {
        prefs.edit { putLong(KEY_CUSTOM_PALETTE_COLOR_ARGB, argb) }
    }

    fun getCustomPaletteColorArgb(): Long {
        return prefs.getLong(KEY_CUSTOM_PALETTE_COLOR_ARGB, CustomColorPreset.Cobalt.argb)
    }

    fun setGradientBackgroundEnabled(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_USE_GRADIENT_BACKGROUND, enabled) }
    }

    fun isGradientBackgroundEnabled(): Boolean {
        return prefs.getBoolean(KEY_USE_GRADIENT_BACKGROUND, DEFAULT_USE_GRADIENT_BACKGROUND)
    }

    fun setGradientBackgroundPreset(presetName: String) {
        prefs.edit { putString(KEY_GRADIENT_BACKGROUND_PRESET, presetName) }
    }

    fun getGradientBackgroundPreset(): String {
        return prefs.getString(KEY_GRADIENT_BACKGROUND_PRESET, "Adaptive") ?: "Adaptive"
    }

    fun setFrostedGlassCardsEnabled(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_USE_FROSTED_GLASS_CARDS, enabled) }
    }

    fun isFrostedGlassCardsEnabled(): Boolean {
        return prefs.getBoolean(KEY_USE_FROSTED_GLASS_CARDS, DEFAULT_USE_FROSTED_GLASS_DESIGN)
    }

    fun isFrostedGlassDesignEnabled(): Boolean {
        return if (prefs.contains(KEY_USE_FROSTED_GLASS_DESIGN)) {
            prefs.getBoolean(KEY_USE_FROSTED_GLASS_DESIGN, DEFAULT_USE_FROSTED_GLASS_DESIGN)
        } else {
            prefs.getBoolean(KEY_USE_FROSTED_GLASS_CARDS, DEFAULT_USE_FROSTED_GLASS_DESIGN)
        }
    }

    fun getFrostedGlassConfig(): FrostedGlassConfig = FrostedGlassConfig(
        enabled = isFrostedGlassDesignEnabled(),
        cards = prefs.getBoolean(KEY_FROSTED_GLASS_CARDS_SURFACE, true),
        buttons = prefs.getBoolean(KEY_FROSTED_GLASS_BUTTONS, true),
        menus = prefs.getBoolean(KEY_FROSTED_GLASS_MENUS, true),
        sheetsAndDialogs = prefs.getBoolean(KEY_FROSTED_GLASS_SHEETS_DIALOGS, true),
        cardIcons = prefs.getBoolean(KEY_FROSTED_GLASS_CARD_ICONS, true),
    )

    fun setFrostedGlassConfig(config: FrostedGlassConfig) {
        prefs.edit {
            putBoolean(KEY_USE_FROSTED_GLASS_DESIGN, config.enabled)
            putBoolean(KEY_FROSTED_GLASS_CARDS_SURFACE, config.cards)
            putBoolean(KEY_FROSTED_GLASS_CARD_ICONS, config.cardIcons)
            putBoolean(KEY_FROSTED_GLASS_BUTTONS, config.buttons)
            putBoolean(KEY_FROSTED_GLASS_MENUS, config.menus)
            putBoolean(KEY_FROSTED_GLASS_SHEETS_DIALOGS, config.sheetsAndDialogs)
        }
    }

    fun setDashboardHideCategories(hide: Boolean) {
        prefs.edit { putBoolean(KEY_HIDE_CATEGORIES, hide) }
    }

    fun getDashboardHideCategories(): Boolean = prefs.getBoolean(KEY_HIDE_CATEGORIES, false)

    fun setDashboardHidePausedFinished(hide: Boolean) {
        prefs.edit { putBoolean(KEY_HIDE_PAUSED_FINISHED, hide) }
    }

    fun getDashboardHidePausedFinished(): Boolean = prefs.getBoolean(KEY_HIDE_PAUSED_FINISHED, false)

    fun setDashboardHideInsights(hide: Boolean) {
        prefs.edit { putBoolean(KEY_HIDE_INSIGHTS, hide) }
    }

    fun getDashboardHideInsights(): Boolean = prefs.getBoolean(KEY_HIDE_INSIGHTS, false)

    fun setDashboardHideUpcomingPayments(hide: Boolean) {
        prefs.edit { putBoolean(KEY_HIDE_UPCOMING_PAYMENTS, hide) }
    }

    fun getDashboardHideUpcomingPayments(): Boolean = prefs.getBoolean(KEY_HIDE_UPCOMING_PAYMENTS, false)

    fun setDefaultCurrency(currencyCode: String) {
        val normalized = currencyCode.trim().uppercase()
        if (CurrencyList.isSupported(normalized)) {
            prefs.edit {
                putString(KEY_DEFAULT_CURRENCY, normalized)
            }
        }
    }

    fun getDefaultCurrency(): String {
        val saved = prefs.getString(KEY_DEFAULT_CURRENCY, "EUR") ?: "EUR" // Default to EUR
        return if (CurrencyList.isSupported(saved)) saved.trim().uppercase() else "EUR"
    }

    fun setNotificationTime(hour: Int, minute: Int) {
        prefs.edit {
            putInt(KEY_NOTIFICATION_HOUR, hour)
            putInt(KEY_NOTIFICATION_MINUTE, minute)
        }
    }

    fun getNotificationTime(): Pair<Int, Int> {
        val hour = prefs.getInt(KEY_NOTIFICATION_HOUR, DEFAULT_DUE_NOTIFICATION_HOUR)
        val minute = prefs.getInt(KEY_NOTIFICATION_MINUTE, DEFAULT_DUE_NOTIFICATION_MINUTE)
        return Pair(hour, minute)
    }

    fun setDueDateNotificationEnabled(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_DUE_DATE_NOTIFICATION_ENABLED, enabled) }
    }

    fun isDueDateNotificationEnabled(): Boolean {
        return prefs.getBoolean(KEY_DUE_DATE_NOTIFICATION_ENABLED, DEFAULT_DUE_DATE_NOTIFICATION_ENABLED)
    }

    fun setAdvanceReminderEnabled(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_ADVANCE_REMINDER_ENABLED, enabled) }
    }

    fun isAdvanceReminderEnabled(): Boolean {
        if (prefs.contains(KEY_ADVANCE_REMINDER_ENABLED)) {
            return prefs.getBoolean(KEY_ADVANCE_REMINDER_ENABLED, DEFAULT_ADVANCE_REMINDER_ENABLED)
        }
        // Migrate legacy reminder preference only if the user explicitly saved one
        if (prefs.contains(KEY_REMINDER_PREFERENCE)) {
            return prefs.getInt(KEY_REMINDER_PREFERENCE, 0) > 0
        }
        return DEFAULT_ADVANCE_REMINDER_ENABLED
    }

    fun setAdvanceReminderDays(daysBefore: Int) {
        val sanitized = daysBefore.coerceAtLeast(1)
        prefs.edit {
            putInt(KEY_ADVANCE_REMINDER_DAYS, sanitized)
            putInt(KEY_REMINDER_PREFERENCE, sanitized)
        }
    }

    fun getAdvanceReminderDays(): Int {
        if (prefs.contains(KEY_ADVANCE_REMINDER_DAYS)) {
            return prefs.getInt(KEY_ADVANCE_REMINDER_DAYS, DEFAULT_ADVANCE_REMINDER_DAYS).coerceAtLeast(1)
        }
        val legacy = prefs.getInt(KEY_REMINDER_PREFERENCE, 0)
        return if (legacy > 0) legacy else DEFAULT_ADVANCE_REMINDER_DAYS
    }

    fun setAdvanceReminderTime(hour: Int, minute: Int) {
        prefs.edit {
            putInt(KEY_ADVANCE_REMINDER_HOUR, hour)
            putInt(KEY_ADVANCE_REMINDER_MINUTE, minute)
        }
    }

    fun getAdvanceReminderTime(): Pair<Int, Int> {
        val hour = prefs.getInt(KEY_ADVANCE_REMINDER_HOUR, DEFAULT_ADVANCE_REMINDER_HOUR)
        val minute = prefs.getInt(KEY_ADVANCE_REMINDER_MINUTE, DEFAULT_ADVANCE_REMINDER_MINUTE)
        return Pair(hour, minute)
    }

    fun setReminderPreference(daysBefore: Int) {
        if (daysBefore <= 0) {
            prefs.edit {
                putInt(KEY_REMINDER_PREFERENCE, 0)
                putBoolean(KEY_ADVANCE_REMINDER_ENABLED, false)
            }
        } else {
            prefs.edit {
                putInt(KEY_REMINDER_PREFERENCE, daysBefore)
                putInt(KEY_ADVANCE_REMINDER_DAYS, daysBefore)
                putBoolean(KEY_ADVANCE_REMINDER_ENABLED, true)
            }
        }
    }

    fun getReminderPreference(): Int {
        return if (isAdvanceReminderEnabled()) getAdvanceReminderDays() else 0
    }

    fun hasRequestedPermissions(): Boolean {
        return prefs.getBoolean(KEY_PERMISSIONS_REQUESTED, false)
    }

    fun setPermissionsRequested() {
        prefs.edit {
            putBoolean(KEY_PERMISSIONS_REQUESTED, true)
        }
    }

    fun setPushNotificationsEnabled(enabled: Boolean) {
        prefs.edit {
            putBoolean(KEY_PUSH_NOTIFICATIONS_ENABLED, enabled)
        }
    }

    fun isPushNotificationsEnabled(): Boolean {
        return prefs.getBoolean(KEY_PUSH_NOTIFICATIONS_ENABLED, true) // Default to true
    }

    fun setShowOnLockscreen(enabled: Boolean) {
        prefs.edit {
            putBoolean(KEY_SHOW_ON_LOCKSCREEN, enabled)
        }
    }

    fun getShowOnLockscreen(): Boolean {
        return prefs.getBoolean(KEY_SHOW_ON_LOCKSCREEN, true) // Default to true
    }

    fun getNotificationChannelVersion(): Int {
        return prefs.getInt(KEY_NOTIFICATION_CHANNEL_VERSION, 1).coerceAtLeast(1)
    }

    private fun incrementNotificationChannelVersion(): Int {
        val nextVersion = getNotificationChannelVersion() + 1
        prefs.edit { putInt(KEY_NOTIFICATION_CHANNEL_VERSION, nextVersion) }
        return nextVersion
    }

    fun getNotificationSoundMode(): String {
        return when (prefs.getString(KEY_NOTIFICATION_SOUND_MODE, NOTIFICATION_SOUND_APP_DEFAULT)) {
            NOTIFICATION_SOUND_SYSTEM_DEFAULT -> NOTIFICATION_SOUND_SYSTEM_DEFAULT
            NOTIFICATION_SOUND_CUSTOM -> NOTIFICATION_SOUND_CUSTOM
            NOTIFICATION_SOUND_SILENT -> NOTIFICATION_SOUND_SILENT
            else -> NOTIFICATION_SOUND_APP_DEFAULT
        }
    }

    fun setNotificationSoundMode(mode: String) {
        val normalized = when (mode) {
            NOTIFICATION_SOUND_SYSTEM_DEFAULT,
            NOTIFICATION_SOUND_CUSTOM,
            NOTIFICATION_SOUND_SILENT,
            -> mode
            else -> NOTIFICATION_SOUND_APP_DEFAULT
        }
        prefs.edit { putString(KEY_NOTIFICATION_SOUND_MODE, normalized) }
        incrementNotificationChannelVersion()
    }

    fun getNotificationSoundUri(): String? {
        return prefs.getString(KEY_NOTIFICATION_SOUND_URI, null)?.takeIf { it.isNotBlank() }
    }

    fun getNotificationSoundTitle(): String? {
        return prefs.getString(KEY_NOTIFICATION_SOUND_TITLE, null)?.takeIf { it.isNotBlank() }
    }

    fun setCustomNotificationSound(uri: String, title: String) {
        prefs.edit {
            putString(KEY_NOTIFICATION_SOUND_MODE, NOTIFICATION_SOUND_CUSTOM)
            putString(KEY_NOTIFICATION_SOUND_URI, uri)
            putString(KEY_NOTIFICATION_SOUND_TITLE, title.ifBlank { "Custom tone" })
        }
        incrementNotificationChannelVersion()
    }

    fun getNotificationSoundDisplayName(): String {
        return when (getNotificationSoundMode()) {
            NOTIFICATION_SOUND_SYSTEM_DEFAULT -> "System default"
            NOTIFICATION_SOUND_SILENT -> "Silent"
            NOTIFICATION_SOUND_CUSTOM -> getNotificationSoundTitle() ?: "Custom tone"
            else -> "Payables default"
        }
    }

    fun setDueNotificationStyle(style: String) {
        val normalized = when (style) {
            DUE_STYLE_URGENT, DUE_STYLE_SILENT -> style
            else -> DUE_STYLE_STANDARD
        }
        prefs.edit { putString(KEY_DUE_NOTIFICATION_STYLE, normalized) }
    }

    fun getDueNotificationStyle(): String {
        return when (prefs.getString(KEY_DUE_NOTIFICATION_STYLE, DUE_STYLE_STANDARD)) {
            DUE_STYLE_URGENT -> DUE_STYLE_URGENT
            DUE_STYLE_SILENT -> DUE_STYLE_SILENT
            else -> DUE_STYLE_STANDARD
        }
    }

    fun setDueNotificationShowAmount(show: Boolean) {
        prefs.edit { putBoolean(KEY_DUE_NOTIFICATION_SHOW_AMOUNT, show) }
    }

    fun isDueNotificationShowAmount(): Boolean {
        return prefs.getBoolean(KEY_DUE_NOTIFICATION_SHOW_AMOUNT, DEFAULT_DUE_NOTIFICATION_SHOW_AMOUNT)
    }

    fun setDueNotificationQuickActions(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_DUE_NOTIFICATION_QUICK_ACTIONS, enabled) }
    }

    fun isDueNotificationQuickActions(): Boolean {
        return prefs.getBoolean(KEY_DUE_NOTIFICATION_QUICK_ACTIONS, DEFAULT_DUE_NOTIFICATION_QUICK_ACTIONS)
    }

    fun setAiWeeklySummaryEnabled(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_AI_WEEKLY_SUMMARY_ENABLED, enabled) }
    }

    fun isAiWeeklySummaryEnabled(): Boolean {
        return prefs.getBoolean(KEY_AI_WEEKLY_SUMMARY_ENABLED, false)
    }

    fun setAiMonthlySummaryEnabled(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_AI_MONTHLY_SUMMARY_ENABLED, enabled) }
    }

    fun isAiMonthlySummaryEnabled(): Boolean {
        return prefs.getBoolean(KEY_AI_MONTHLY_SUMMARY_ENABLED, false)
    }

    fun setLastWeeklySummaryKey(periodKey: String) {
        prefs.edit { putString(KEY_LAST_WEEKLY_SUMMARY_KEY, periodKey) }
    }

    fun getLastWeeklySummaryKey(): String? {
        return prefs.getString(KEY_LAST_WEEKLY_SUMMARY_KEY, null)
    }

    fun setLastMonthlySummaryKey(periodKey: String) {
        prefs.edit { putString(KEY_LAST_MONTHLY_SUMMARY_KEY, periodKey) }
    }

    fun getLastMonthlySummaryKey(): String? {
        return prefs.getString(KEY_LAST_MONTHLY_SUMMARY_KEY, null)
    }

    fun isAiEngineConfigured(): Boolean {
        return when (getEmailScannerAiEngine()) {
            AI_ENGINE_ON_DEVICE -> true
            AI_ENGINE_LOCAL_MODEL -> hasReadyLocalAiModel()
            else -> hasGeminiApiKey()
        }
    }

    private fun notificationCyclePrefs(): SharedPreferences {
        return appContext.getSharedPreferences(PREFS_NOTIFICATION_CYCLE_STATE, Context.MODE_PRIVATE)
    }

    /**
     * Records the epoch-day of the cycle due date for which the due-date notification was already delivered.
     */
    fun markCycleNotified(payableId: String, dueEpochDay: Long) {
        notificationCyclePrefs().edit {
            putLong(payableId, dueEpochDay)
        }
    }

    /**
     * Returns the last notified due-date epoch-day for [payableId], or null if none recorded.
     */
    fun getLastNotifiedDueEpochDay(payableId: String): Long? {
        val cyclePrefs = notificationCyclePrefs()
        return if (cyclePrefs.contains(payableId)) cyclePrefs.getLong(payableId, Long.MIN_VALUE) else null
    }

    /**
     * Records the epoch-day of the cycle due date for which an advance reminder was already delivered.
     */
    fun markAdvanceReminderNotified(payableId: String, dueEpochDay: Long) {
        notificationCyclePrefs().edit {
            putLong("$PREFIX_ADVANCE_CYCLE$payableId", dueEpochDay)
        }
    }

    /**
     * Returns the last advance-reminder notified due-date epoch-day for [payableId], or null if none recorded.
     */
    fun getLastAdvanceReminderNotifiedEpochDay(payableId: String): Long? {
        val key = "$PREFIX_ADVANCE_CYCLE$payableId"
        val cyclePrefs = notificationCyclePrefs()
        return if (cyclePrefs.contains(key)) cyclePrefs.getLong(key, Long.MIN_VALUE) else null
    }

    /**
     * Clears stored notification cycle state (both due-date and advance-reminder) for [payableId].
     */
    fun clearNotifiedState(payableId: String) {
        notificationCyclePrefs().edit {
            remove(payableId)
            remove("$PREFIX_ADVANCE_CYCLE$payableId")
        }
    }

    /**
     * Clears all stored notification cycle states (e.g. when deleting all payables).
     */
    fun clearAllNotifiedStates() {
        notificationCyclePrefs().edit {
            clear()
        }
    }

    // Cloud Backup Settings
    
    fun setCloudBackupEnabled(enabled: Boolean) {
        prefs.edit {
            putBoolean(KEY_CLOUD_BACKUP_ENABLED, enabled)
        }
    }

    fun isCloudBackupEnabled(): Boolean {
        return prefs.getBoolean(KEY_CLOUD_BACKUP_ENABLED, false) // Default to disabled
    }

    fun setCloudBackupFrequency(frequency: String) {
        prefs.edit {
            putString(KEY_CLOUD_BACKUP_FREQUENCY, frequency)
        }
    }

    fun getCloudBackupFrequency(): String {
        return prefs.getString(KEY_CLOUD_BACKUP_FREQUENCY, BACKUP_FREQUENCY_NEVER) ?: BACKUP_FREQUENCY_NEVER
    }

    fun setLastCloudBackup(timestamp: Long) {
        prefs.edit {
            putLong(KEY_LAST_CLOUD_BACKUP, timestamp)
        }
    }

    fun getLastCloudBackup(): Long {
        return prefs.getLong(KEY_LAST_CLOUD_BACKUP, 0L)
    }

    // Custom API Keys
    fun setCustomBrandfetchKey(key: String) {
        val sanitized = key.replace(Regex("\\s+"), "")
        prefs.edit {
            if (sanitized.isEmpty()) remove(KEY_CUSTOM_BRANDFETCH_KEY)
            else putString(KEY_CUSTOM_BRANDFETCH_KEY, sanitized)
        }
    }

    fun getCustomBrandfetchKey(): String {
        return (prefs.getString(KEY_CUSTOM_BRANDFETCH_KEY, "") ?: "").replace(Regex("\\s+"), "")
    }

    fun hasCustomBrandfetchKey(): Boolean = getCustomBrandfetchKey().isNotEmpty()

    // Brand Logo Provider & Offline theSVG Catalog Metadata
    fun getBrandLogoProvider(): BrandLogoProvider {
        return BrandLogoProvider.fromStoredValue(
            prefs.getString(KEY_BRAND_LOGO_PROVIDER, BrandLogoProvider.THE_SVG.storageKey),
        )
    }

    fun setBrandLogoProvider(provider: BrandLogoProvider) {
        prefs.edit { putString(KEY_BRAND_LOGO_PROVIDER, provider.storageKey) }
    }

    fun resetBrandLogoProvider() {
        prefs.edit { remove(KEY_BRAND_LOGO_PROVIDER) }
    }

    fun getTheSvgLastCheckedMs(): Long = prefs.getLong(KEY_THESVG_LAST_CHECKED_MS, 0L)

    fun setTheSvgLastCheckedMs(timestampMs: Long) {
        prefs.edit { putLong(KEY_THESVG_LAST_CHECKED_MS, timestampMs) }
    }

    fun getTheSvgLastUpdatedMs(): Long = prefs.getLong(KEY_THESVG_LAST_UPDATED_MS, 0L)

    fun setTheSvgLastUpdatedMs(timestampMs: Long) {
        prefs.edit { putLong(KEY_THESVG_LAST_UPDATED_MS, timestampMs) }
    }

    fun clearTheSvgLastUpdatedMs() {
        prefs.edit { remove(KEY_THESVG_LAST_UPDATED_MS) }
    }

    fun setCustomFreecurrencyKey(key: String) {
        val sanitized = key.replace(Regex("\\s+"), "")
        prefs.edit {
            if (sanitized.isEmpty()) remove(KEY_CUSTOM_FREECURRENCY_KEY)
            else putString(KEY_CUSTOM_FREECURRENCY_KEY, sanitized)
        }
    }

    fun getCustomFreecurrencyKey(): String {
        return (prefs.getString(KEY_CUSTOM_FREECURRENCY_KEY, "") ?: "").replace(Regex("\\s+"), "")
    }

    fun hasCustomFreecurrencyKey(): Boolean = getCustomFreecurrencyKey().isNotEmpty()

    fun setLastCurrencyRateSource(
        source: com.app.payables.data.CurrencyRateSource,
        updatedAtMs: Long = System.currentTimeMillis(),
    ) {
        prefs.edit {
            putString(KEY_LAST_CURRENCY_RATE_SOURCE, source.storageKey)
            putLong(KEY_LAST_CURRENCY_RATE_AT_MS, updatedAtMs)
        }
    }

    fun getLastCurrencyRateSource(): com.app.payables.data.CurrencyRateSource? {
        return com.app.payables.data.CurrencyRateSource.fromStorageKey(
            prefs.getString(KEY_LAST_CURRENCY_RATE_SOURCE, null),
        )
    }

    fun getLastCurrencyRateUpdatedAtMs(): Long = prefs.getLong(KEY_LAST_CURRENCY_RATE_AT_MS, 0L)

    fun hasExplicitAiEngineSelection(): Boolean = prefs.contains(KEY_EMAIL_SCANNER_AI_ENGINE)

    // AI Email Scanner Settings (BYOK Gemini, On-Device Gemini Nano & Local LiteRT-LM Model, stored in EncryptedSharedPreferences)
    fun setEmailScannerAiEngine(engine: String) {
        val normalized = when (engine) {
            AI_ENGINE_ON_DEVICE -> AI_ENGINE_ON_DEVICE
            AI_ENGINE_LOCAL_MODEL -> AI_ENGINE_LOCAL_MODEL
            else -> AI_ENGINE_CLOUD
        }
        prefs.edit { putString(KEY_EMAIL_SCANNER_AI_ENGINE, normalized) }
    }

    fun getEmailScannerAiEngine(): String {
        return when (prefs.getString(KEY_EMAIL_SCANNER_AI_ENGINE, AI_ENGINE_CLOUD)) {
            AI_ENGINE_ON_DEVICE -> AI_ENGINE_ON_DEVICE
            AI_ENGINE_LOCAL_MODEL -> AI_ENGINE_LOCAL_MODEL
            else -> AI_ENGINE_CLOUD
        }
    }

    fun setLocalAiModel(path: String, displayName: String, sizeBytes: Long) {
        prefs.edit {
            putString(KEY_LOCAL_AI_MODEL_PATH, path)
            putString(KEY_LOCAL_AI_MODEL_NAME, displayName)
            putLong(KEY_LOCAL_AI_MODEL_SIZE_BYTES, sizeBytes.coerceAtLeast(0L))
        }
    }

    fun clearLocalAiModel() {
        prefs.edit {
            remove(KEY_LOCAL_AI_MODEL_PATH)
            remove(KEY_LOCAL_AI_MODEL_NAME)
            remove(KEY_LOCAL_AI_MODEL_SIZE_BYTES)
        }
    }

    fun getLocalAiModelPath(): String = prefs.getString(KEY_LOCAL_AI_MODEL_PATH, "") ?: ""

    fun getLocalAiModelName(): String = prefs.getString(KEY_LOCAL_AI_MODEL_NAME, "") ?: ""

    fun getLocalAiModelSizeBytes(): Long = prefs.getLong(KEY_LOCAL_AI_MODEL_SIZE_BYTES, 0L)

    fun hasReadyLocalAiModel(): Boolean {
        val path = getLocalAiModelPath()
        if (path.isBlank()) return false
        val file = java.io.File(path)
        return file.isFile && file.length() > 0L
    }

    fun setLocalAiModelBackend(backend: String) {
        val normalized = if (backend == LOCAL_AI_BACKEND_GPU) LOCAL_AI_BACKEND_GPU else LOCAL_AI_BACKEND_CPU
        prefs.edit { putString(KEY_LOCAL_AI_MODEL_BACKEND, normalized) }
    }

    fun getLocalAiModelBackend(): String {
        val stored = prefs.getString(KEY_LOCAL_AI_MODEL_BACKEND, LOCAL_AI_BACKEND_CPU)
        return if (stored == LOCAL_AI_BACKEND_GPU) LOCAL_AI_BACKEND_GPU else LOCAL_AI_BACKEND_CPU
    }

    fun setGeminiApiKey(key: String) {
        val sanitized = key.replace(Regex("\\s+"), "")
        prefs.edit {
            if (sanitized.isEmpty()) remove(KEY_GEMINI_API_KEY)
            else putString(KEY_GEMINI_API_KEY, sanitized)
        }
    }

    fun getGeminiApiKey(): String {
        return (prefs.getString(KEY_GEMINI_API_KEY, "") ?: "").replace(Regex("\\s+"), "")
    }

    fun hasGeminiApiKey(): Boolean = getGeminiApiKey().isNotEmpty()

    fun setGeminiModel(model: String) {
        val normalized = model.trim().ifEmpty { DEFAULT_GEMINI_MODEL }
        prefs.edit { putString(KEY_GEMINI_MODEL, normalized) }
    }

    fun getGeminiModel(): String {
        val stored = prefs.getString(KEY_GEMINI_MODEL, DEFAULT_GEMINI_MODEL)?.trim().orEmpty()
        return when {
            stored.isEmpty() -> DEFAULT_GEMINI_MODEL
            stored.startsWith("gemini-1.") ||
                stored.startsWith("gemini-2.") -> {
                setGeminiModel(DEFAULT_GEMINI_MODEL)
                DEFAULT_GEMINI_MODEL
            }
            else -> stored
        }
    }

    fun setEmailAccountsJson(json: String) {
        prefs.edit {
            if (json.isBlank()) remove(KEY_EMAIL_ACCOUNTS_JSON)
            else putString(KEY_EMAIL_ACCOUNTS_JSON, json)
        }
    }

    fun getEmailAccountsJson(): String {
        return prefs.getString(KEY_EMAIL_ACCOUNTS_JSON, "") ?: ""
    }

    fun setEmailScanWindowMonths(months: Int) {
        val clamped = when (months) {
            3, 6, 12 -> months
            else -> DEFAULT_EMAIL_SCAN_WINDOW_MONTHS
        }
        prefs.edit { putInt(KEY_EMAIL_SCAN_WINDOW_MONTHS, clamped) }
    }

    fun getEmailScanWindowMonths(): Int {
        return prefs.getInt(KEY_EMAIL_SCAN_WINDOW_MONTHS, DEFAULT_EMAIL_SCAN_WINDOW_MONTHS)
    }

    fun isOnDeviceAiEnabled(): Boolean = getEmailScannerAiEngine() == AI_ENGINE_ON_DEVICE

    fun isLocalModelAiEnabled(): Boolean = getEmailScannerAiEngine() == AI_ENGINE_LOCAL_MODEL

    fun isAnyOnDeviceAiEnabled(): Boolean = isOnDeviceAiEnabled() || isLocalModelAiEnabled()

    fun getActiveAiEngineDisplayName(): String {
        return when (getEmailScannerAiEngine()) {
            AI_ENGINE_ON_DEVICE -> "On-Device · Gemini Nano"
            AI_ENGINE_LOCAL_MODEL -> {
                val modelName = getLocalAiModelName()
                    .removeSuffix(".litertlm")
                    .ifBlank { "Local Model" }
                "On-Device · $modelName"
            }
            else -> {
                val model = getGeminiModel()
                val label = SUPPORTED_GEMINI_MODELS.firstOrNull { it.first == model }?.second ?: model
                "Cloud · Gemini $label"
            }
        }
    }

    // AI Advisor Report Cache
    fun setAiAdvisorCache(json: String, fingerprint: String) {
        prefs.edit {
            putString(KEY_AI_ADVISOR_CACHE_JSON, json)
            putString(KEY_AI_ADVISOR_CACHE_FINGERPRINT, fingerprint)
        }
    }

    fun getAiAdvisorCacheJson(): String = prefs.getString(KEY_AI_ADVISOR_CACHE_JSON, "") ?: ""

    fun getAiAdvisorCacheFingerprint(): String = prefs.getString(KEY_AI_ADVISOR_CACHE_FINGERPRINT, "") ?: ""

    fun clearAiAdvisorCache() {
        prefs.edit {
            remove(KEY_AI_ADVISOR_CACHE_JSON)
            remove(KEY_AI_ADVISOR_CACHE_FINGERPRINT)
        }
    }

    fun hasCloudAiDisclosureConsent(): Boolean =
        prefs.getBoolean(KEY_CLOUD_AI_CONSENT_ACCEPTED, false)

    fun setCloudAiDisclosureConsent(accepted: Boolean) {
        prefs.edit { putBoolean(KEY_CLOUD_AI_CONSENT_ACCEPTED, accepted) }
    }

    fun hasGmailOAuthDisclosureConsent(): Boolean =
        prefs.getBoolean(KEY_GMAIL_OAUTH_CONSENT_ACCEPTED, false)

    fun setGmailOAuthDisclosureConsent(accepted: Boolean) {
        prefs.edit { putBoolean(KEY_GMAIL_OAUTH_CONSENT_ACCEPTED, accepted) }
    }

    // External API & On-Device AI Agent Access Controls (Opt-in, OFF by default)
    fun setExternalApiEnabled(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_EXTERNAL_API_ENABLED, enabled) }
    }

    fun isExternalApiEnabled(): Boolean = prefs.getBoolean(KEY_EXTERNAL_API_ENABLED, false)

    fun setExternalApiShareDetails(shareDetails: Boolean) {
        prefs.edit { putBoolean(KEY_EXTERNAL_API_SHARE_DETAILS, shareDetails) }
    }

    fun isExternalApiShareDetails(): Boolean = prefs.getBoolean(KEY_EXTERNAL_API_SHARE_DETAILS, false)

    fun setExternalApiAllowWrites(allowWrites: Boolean) {
        prefs.edit { putBoolean(KEY_EXTERNAL_API_ALLOW_WRITES, allowWrites) }
    }

    fun isExternalApiAllowWrites(): Boolean = prefs.getBoolean(KEY_EXTERNAL_API_ALLOW_WRITES, false)

    fun getPendingAgentPayableDraftsJson(): String =
        prefs.getString(KEY_PENDING_AGENT_PAYABLE_DRAFTS_JSON, "") ?: ""

    fun setPendingAgentPayableDraftsJson(json: String) {
        prefs.edit {
            if (json.isBlank()) {
                remove(KEY_PENDING_AGENT_PAYABLE_DRAFTS_JSON)
            } else {
                putString(KEY_PENDING_AGENT_PAYABLE_DRAFTS_JSON, json)
            }
        }
    }

    // Subscription Price Increase Tracker Settings
    fun getPriceIncreaseAlertsJson(): String =
        prefs.getString(KEY_PRICE_INCREASE_ALERTS_JSON, "") ?: ""

    fun setPriceIncreaseAlertsJson(json: String) {
        prefs.edit {
            if (json.isBlank()) {
                remove(KEY_PRICE_INCREASE_ALERTS_JSON)
            } else {
                putString(KEY_PRICE_INCREASE_ALERTS_JSON, json)
            }
        }
    }

    fun isPriceIncreaseNotificationsEnabled(): Boolean =
        prefs.getBoolean(KEY_PRICE_INCREASE_NOTIFS_ENABLED, false)

    fun setPriceIncreaseNotificationsEnabled(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_PRICE_INCREASE_NOTIFS_ENABLED, enabled) }
    }

    fun getPriceIncreaseLastScanMillis(): Long =
        prefs.getLong(KEY_PRICE_INCREASE_LAST_SCAN_MILLIS, 0L)

    fun setPriceIncreaseLastScanMillis(millis: Long) {
        prefs.edit { putLong(KEY_PRICE_INCREASE_LAST_SCAN_MILLIS, millis) }
    }

    fun getPriceIncreaseLastScanMode(): String =
        prefs.getString(KEY_PRICE_INCREASE_LAST_SCAN_MODE, "") ?: ""

    fun setPriceIncreaseLastScanMode(mode: String) {
        prefs.edit { putString(KEY_PRICE_INCREASE_LAST_SCAN_MODE, mode) }
    }

    fun clearPriceIncreaseTrackerData() {
        prefs.edit {
            remove(KEY_PRICE_INCREASE_ALERTS_JSON)
            remove(KEY_PRICE_INCREASE_LAST_SCAN_MILLIS)
            remove(KEY_PRICE_INCREASE_LAST_SCAN_MODE)
            remove(KEY_LAST_CURRENCY_RATE_SOURCE)
            remove(KEY_LAST_CURRENCY_RATE_AT_MS)
        }
    }

    // Device Calendar Sync Settings (Opt-in, OFF by default)
    fun isCalendarSyncEnabled(): Boolean =
        prefs.getBoolean(KEY_CALENDAR_SYNC_ENABLED, false)

    fun setCalendarSyncEnabled(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_CALENDAR_SYNC_ENABLED, enabled) }
    }

    fun getCalendarSyncLastMillis(): Long =
        prefs.getLong(KEY_CALENDAR_SYNC_LAST_MILLIS, 0L)

    fun getCalendarSyncLastCount(): Int =
        prefs.getInt(KEY_CALENDAR_SYNC_LAST_COUNT, 0)

    fun setCalendarSyncStatus(timestampMillis: Long, syncedCount: Int) {
        prefs.edit {
            putLong(KEY_CALENDAR_SYNC_LAST_MILLIS, timestampMillis)
            putInt(KEY_CALENDAR_SYNC_LAST_COUNT, syncedCount.coerceAtLeast(0))
        }
    }

    fun getCalendarSyncDedicatedId(): Long =
        prefs.getLong(KEY_CALENDAR_SYNC_DEDICATED_ID, -1L)

    fun setCalendarSyncDedicatedId(calendarId: Long) {
        prefs.edit {
            if (calendarId <= 0L) remove(KEY_CALENDAR_SYNC_DEDICATED_ID)
            else putLong(KEY_CALENDAR_SYNC_DEDICATED_ID, calendarId)
        }
    }

    fun clearCalendarSyncData() {
        prefs.edit {
            remove(KEY_CALENDAR_SYNC_ENABLED)
            remove(KEY_CALENDAR_SYNC_LAST_MILLIS)
            remove(KEY_CALENDAR_SYNC_LAST_COUNT)
            remove(KEY_CALENDAR_SYNC_DEDICATED_ID)
        }
    }

    fun clearEmailScannerData() {
        prefs.edit {
            remove(KEY_EMAIL_SCANNER_AI_ENGINE)
            remove(KEY_GEMINI_API_KEY)
            remove(KEY_GEMINI_MODEL)
            remove(KEY_LOCAL_AI_MODEL_PATH)
            remove(KEY_LOCAL_AI_MODEL_NAME)
            remove(KEY_LOCAL_AI_MODEL_SIZE_BYTES)
            remove(KEY_LOCAL_AI_MODEL_BACKEND)
            remove(KEY_EMAIL_ACCOUNTS_JSON)
            remove(KEY_EMAIL_SCAN_WINDOW_MONTHS)
            remove(KEY_AI_ADVISOR_CACHE_JSON)
            remove(KEY_AI_ADVISOR_CACHE_FINGERPRINT)
            remove(KEY_CLOUD_AI_CONSENT_ACCEPTED)
            remove(KEY_GMAIL_OAUTH_CONSENT_ACCEPTED)
            remove(KEY_EXTERNAL_API_ENABLED)
            remove(KEY_EXTERNAL_API_SHARE_DETAILS)
            remove(KEY_EXTERNAL_API_ALLOW_WRITES)
            remove(KEY_PRICE_INCREASE_ALERTS_JSON)
            remove(KEY_PRICE_INCREASE_LAST_SCAN_MILLIS)
            remove(KEY_PRICE_INCREASE_LAST_SCAN_MODE)
            remove(KEY_LAST_CURRENCY_RATE_SOURCE)
            remove(KEY_LAST_CURRENCY_RATE_AT_MS)
        }
    }

    // App Security & Lock Settings
    fun getAppLockMethod(): AppLockMethod =
        AppLockMethod.fromStorageKey(prefs.getString(KEY_SECURITY_LOCK_METHOD, null))

    fun setAppLockMethod(method: AppLockMethod) {
        prefs.edit { putString(KEY_SECURITY_LOCK_METHOD, method.storageKey) }
    }

    fun isAppLockEnabled(): Boolean = getAppLockMethod() != AppLockMethod.None

    fun saveSecurityCredential(method: AppLockMethod, rawCredential: String) {
        require(method.isCustomCredential) { "Only custom credential methods store a credential hash." }
        val (hash, salt) = SecurityCredentialHasher.hashCredential(rawCredential)
        prefs.edit {
            putString(KEY_SECURITY_LOCK_METHOD, method.storageKey)
            putString(KEY_SECURITY_CREDENTIAL_HASH, hash)
            putString(KEY_SECURITY_CREDENTIAL_SALT, salt)
        }
    }

    fun verifySecurityCredential(rawCredential: String): Boolean {
        val hash = prefs.getString(KEY_SECURITY_CREDENTIAL_HASH, "") ?: ""
        val salt = prefs.getString(KEY_SECURITY_CREDENTIAL_SALT, "") ?: ""
        return SecurityCredentialHasher.verifyCredential(rawCredential, hash, salt)
    }

    fun hasStoredSecurityCredential(): Boolean =
        !prefs.getString(KEY_SECURITY_CREDENTIAL_HASH, null).isNullOrBlank() &&
            !prefs.getString(KEY_SECURITY_CREDENTIAL_SALT, null).isNullOrBlank()

    fun isBiometricQuickUnlockEnabled(): Boolean =
        prefs.getBoolean(KEY_SECURITY_BIOMETRIC_QUICK_UNLOCK, false)

    fun setBiometricQuickUnlockEnabled(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_SECURITY_BIOMETRIC_QUICK_UNLOCK, enabled) }
    }

    fun getAppLockTimeout(): AppLockTimeout =
        AppLockTimeout.fromStorageKey(prefs.getString(KEY_SECURITY_LOCK_TIMEOUT, null))

    fun setAppLockTimeout(timeout: AppLockTimeout) {
        prefs.edit { putString(KEY_SECURITY_LOCK_TIMEOUT, timeout.storageKey) }
    }

    fun isHideInRecentsEnabled(): Boolean =
        prefs.getBoolean(KEY_SECURITY_HIDE_IN_RECENTS, false)

    fun setHideInRecentsEnabled(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_SECURITY_HIDE_IN_RECENTS, enabled) }
    }

    fun clearSecurityLock() {
        prefs.edit {
            putString(KEY_SECURITY_LOCK_METHOD, AppLockMethod.None.storageKey)
            putBoolean(KEY_SECURITY_BIOMETRIC_QUICK_UNLOCK, false)
            remove(KEY_SECURITY_CREDENTIAL_HASH)
            remove(KEY_SECURITY_CREDENTIAL_SALT)
        }
    }
}
