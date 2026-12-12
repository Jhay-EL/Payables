package com.app.payables.util

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.app.payables.R
import com.app.payables.widget.WidgetUtils
import java.util.Locale

enum class AppLanguage(
    val tag: String,
    val nativeName: String,
    @param:StringRes val localizedNameRes: Int,
) {
    SystemDefault("", "", R.string.language_system_default),
    English("en", "English", R.string.language_name_en),
    Spanish("es", "Español", R.string.language_name_es),
    French("fr", "Français", R.string.language_name_fr),
    German("de", "Deutsch", R.string.language_name_de),
    Portuguese("pt", "Português", R.string.language_name_pt),
    Italian("it", "Italiano", R.string.language_name_it),
    Japanese("ja", "日本語", R.string.language_name_ja),
    ChineseSimplified("zh-CN", "简体中文", R.string.language_name_zh_cn),
    Filipino("fil", "Filipino", R.string.language_name_fil),
    ;

    companion object {
        val selectableLanguages: List<AppLanguage> = entries.filter { it != SystemDefault }

        fun fromLanguageTag(tag: String?): AppLanguage {
            if (tag.isNullOrBlank()) return SystemDefault
            val normalized = tag.replace('_', '-')
            entries.firstOrNull { it.tag.equals(normalized, ignoreCase = true) }?.let { return it }
            return when (normalized.substringBefore('-').lowercase(Locale.ROOT)) {
                "en" -> English
                "es" -> Spanish
                "fr" -> French
                "de" -> German
                "pt" -> Portuguese
                "it" -> Italian
                "ja" -> Japanese
                "zh" -> ChineseSimplified
                "fil", "tl" -> Filipino
                else -> SystemDefault
            }
        }
    }
}

object AppLanguageManager {

    fun getSelectedLanguage(): AppLanguage {
        val locales = AppCompatDelegate.getApplicationLocales()
        if (locales.isEmpty) return AppLanguage.SystemDefault
        return AppLanguage.fromLanguageTag(locales.toLanguageTags().substringBefore(','))
    }

    fun getDeviceSystemLocale(): Locale {
        val systemLocales = android.content.res.Resources.getSystem().configuration.locales
        return if (!systemLocales.isEmpty) systemLocales[0] else Locale.getDefault()
    }

    fun getEffectiveLocale(context: Context? = null): Locale {
        val appLocales = AppCompatDelegate.getApplicationLocales()
        if (!appLocales.isEmpty) {
            appLocales[0]?.let { return it }
        }
        val contextLocales = context?.resources?.configuration?.locales
        if ((contextLocales != null) && !contextLocales.isEmpty) {
            return contextLocales[0]
        }
        return getDeviceSystemLocale()
    }

    fun getEffectiveLanguageTag(context: Context? = null): String {
        return getEffectiveLocale(context).toLanguageTag()
    }

    /**
     * Returns a Context configured with the user's active app language.
     * Essential for non-Activity contexts (AppWidgetProviders, BroadcastReceivers, WorkManager workers)
     * so resources resolve in the chosen per-app language on Android 8–12 as well as Android 13+.
     */
    fun localizedContext(context: Context): Context {
        val locale = getEffectiveLocale(context)
        val config = Configuration(context.resources.configuration)
        @Suppress("UsePropertyAccessSyntax")
        config.setLocales(LocaleList(locale))
        return context.createConfigurationContext(config)
    }

    fun setAppLanguage(context: Context, language: AppLanguage) {
        val localeList = if (language == AppLanguage.SystemDefault) {
            LocaleListCompat.getEmptyLocaleList()
        } else {
            LocaleListCompat.forLanguageTags(language.tag)
        }
        AppCompatDelegate.setApplicationLocales(localeList)

        val localized = localizedContext(context)
        runCatching { AppNotificationManager(localized).createNotificationChannel() }
        runCatching { WidgetUtils.notifyAllWidgetsUpdated(context) }
        runCatching { AppShortcutManager.syncShortcutsAsync(context) }
    }

    fun getDisplayLabelForCurrentSelection(context: Context): String {
        val selected = getSelectedLanguage()
        return if (selected == AppLanguage.SystemDefault) {
            context.getString(R.string.language_system_default)
        } else {
            selected.nativeName
        }
    }

    fun getDeviceLanguageDisplayName(context: Context): String {
        val deviceLocale = getDeviceSystemLocale()
        val displayLocale = getEffectiveLocale(context)
        val raw = deviceLocale.getDisplayLanguage(displayLocale)
        return raw.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase(displayLocale) else ch.toString()
        }
    }

    /**
     * Instruction appended to AI Advisor and AI Summary prompts so generated prose
     * matches the user's active app language while preserving English JSON keys.
     */
    fun getAiOutputLanguageInstruction(context: Context? = null): String {
        val locale = getEffectiveLocale(context)
        val englishName = locale.getDisplayName(Locale.ENGLISH).ifBlank { locale.toLanguageTag() }
        val tag = locale.toLanguageTag()
        return "Write all user-facing prose, titles, summaries, tips, and replies in $englishName ($tag). Keep JSON property keys and enum values in English."
    }
}
