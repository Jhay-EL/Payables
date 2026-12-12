package com.app.payables.util

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.DrawableRes
import com.app.payables.R

/**
 * Available launcher app icon variants backed by `<activity-alias>` entries in `AndroidManifest.xml`.
 */
enum class AppIconOption(
    val displayName: String,
    val aliasClassName: String,
    @param:DrawableRes val previewRes: Int,
) {
    Default(
        displayName = "Default",
        aliasClassName = "com.app.payables.MainActivityDefault",
        previewRes = R.drawable.ic_app_icon_preview_default,
    ),
    Dark(
        displayName = "Dark",
        aliasClassName = "com.app.payables.MainActivityDark",
        previewRes = R.drawable.ic_app_icon_preview_dark,
    ),
    Glass(
        displayName = "Glass",
        aliasClassName = "com.app.payables.MainActivityGlass",
        previewRes = R.drawable.ic_app_icon_preview_glass,
    ),
    GlassDark(
        displayName = "Glass Dark",
        aliasClassName = "com.app.payables.MainActivityGlassDark",
        previewRes = R.drawable.ic_app_icon_preview_glass_dark,
    ),
    Pride(
        displayName = "Pride",
        aliasClassName = "com.app.payables.MainActivityPride",
        previewRes = R.drawable.ic_app_icon_preview_pride,
    ),
    PrideDark(
        displayName = "Pride Dark",
        aliasClassName = "com.app.payables.MainActivityPrideDark",
        previewRes = R.drawable.ic_app_icon_preview_pride_dark,
    ),
    ProductRed(
        displayName = "Red",
        aliasClassName = "com.app.payables.MainActivityProductRed",
        previewRes = R.drawable.ic_app_icon_preview_product_red,
    ),
    ProductRedDark(
        displayName = "Red Dark",
        aliasClassName = "com.app.payables.MainActivityProductRedDark",
        previewRes = R.drawable.ic_app_icon_preview_product_red_dark,
    ),
}

object AppIconManager {

    /**
     * Returns the currently active launcher icon alias by inspecting [PackageManager].
     */
    fun getActiveIcon(context: Context): AppIconOption {
        val pm = context.packageManager
        val pkg = context.packageName
        for (option in AppIconOption.entries) {
            val state = pm.getComponentEnabledSetting(ComponentName(pkg, option.aliasClassName))
            if (state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
                return option
            }
        }
        return AppIconOption.Default
    }

    /**
     * Switches the launcher icon to [target] by enabling its activity-alias first
     * and disabling all other aliases with `DONT_KILL_APP`.
     */
    fun applyIcon(context: Context, target: AppIconOption): Boolean {
        return try {
            val pm = context.packageManager
            val pkg = context.packageName

            // Enable target alias first so the app always has an active launcher entry
            pm.setComponentEnabledSetting(
                ComponentName(pkg, target.aliasClassName),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP,
            )

            // Disable all other aliases
            for (option in AppIconOption.entries) {
                if (option != target) {
                    pm.setComponentEnabledSetting(
                        ComponentName(pkg, option.aliasClassName),
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP,
                    )
                }
            }
            AppShortcutManager.syncShortcutsAsync(context)
            true
        } catch (_: Exception) {
            false
        }
    }
}
