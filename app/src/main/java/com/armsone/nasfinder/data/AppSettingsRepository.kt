package com.armsone.nasfinder.data

import android.content.Context
import com.armsone.nasfinder.model.AppTheme
import com.armsone.nasfinder.model.InterfaceIconPack
import com.armsone.nasfinder.platform.AppIconChangeResult
import com.armsone.nasfinder.platform.AppIconController
import com.armsone.nasfinder.platform.AppIconSwitchPolicy
import com.armsone.nasfinder.platform.LauncherIconVariant

enum class ScreenAwakeMode { AUTOMATIC, ALWAYS, OFF }

class AppSettingsRepository(context: Context) {
    private val preferences = context.getSharedPreferences("app-settings.v1", Context.MODE_PRIVATE)
    private val appIconController = AppIconController(context)

    init {
        activatePorcelainThemeOnce()
    }

    /**
     * 2.17.0 one-time activation: the first launch selects the realistic interface icon pack and pins the effective
     * launcher icon. The marker is written in the same commit, so any later manual pack choice is never overridden.
     * The theme is not written: the stored raw value (old or new) is only interpreted by [theme].
     */
    private fun activatePorcelainThemeOnce() {
        if (preferences.getBoolean(KEY_PORCELAIN_ACTIVATED, false)) return
        val editor = preferences.edit()
        editor.putString(KEY_ICON, icon().name)
        editor.putString(KEY_ICON_PACK, InterfaceIconPack.REALISTIC.name)
        editor.putBoolean(KEY_PORCELAIN_ACTIVATED, true)
        editor.commit()
    }

    /**
     * The selected theme (automatic when nothing is stored). An older raw value is rewritten to its current id, pinning
     * the effective launcher icon in the same edit because that icon may still be derived from the old raw theme.
     */
    fun theme(): AppTheme {
        val raw = preferences.getString(KEY_THEME, null)
        val theme = AppTheme.fromStored(raw)
        if (raw != null && raw != theme.id) {
            preferences.edit().putString(KEY_ICON, icon().name).putString(KEY_THEME, theme.id).apply()
        }
        return theme
    }

    fun iconPack(): InterfaceIconPack = preferences.getString(KEY_ICON_PACK, null)
        ?.let { stored -> InterfaceIconPack.entries.firstOrNull { it.name == stored } }
        ?: InterfaceIconPack.REALISTIC

    fun setIconPack(pack: InterfaceIconPack) {
        preferences.edit().putString(KEY_ICON_PACK, pack.name).apply()
    }

    /**
     * Colour only: the launcher alias is never derived from or changed by the theme. The current effective icon is
     * pinned in the same commit, so leaving a legacy raw theme (which may have implied an icon) cannot swap the OS icon.
     */
    fun setTheme(theme: AppTheme): AppIconChangeResult {
        val currentIcon = icon()
        if (!preferences.edit().putString(KEY_THEME, theme.id).putString(KEY_ICON, currentIcon.name).commit()) {
            return AppIconChangeResult.PreferenceWriteFailed(
                previousIcon = currentIcon,
                iconRollbackSucceeded = true,
            )
        }
        return AppIconChangeResult.AlreadyApplied(currentIcon)
    }

    /**
     * The effective launcher icon. A legacy BK Style raw theme always forced Enamel and still does until the user picks
     * a theme or icon; otherwise the explicit choice, else the icon an older version derived from its raw theme.
     */
    fun icon(): LauncherIconVariant {
        val rawTheme = preferences.getString(KEY_THEME, null)
        if (rawTheme == LEGACY_ENAMEL_THEME) return LauncherIconVariant.ENAMEL
        return preferences.getString(KEY_ICON, null)
            ?.let { name -> LauncherIconVariant.entries.firstOrNull { it.name == name } }
            ?: AppIconSwitchPolicy.legacyThemeIcon(rawTheme)
    }

    fun setIcon(icon: LauncherIconVariant): AppIconChangeResult {
        val previousIcon = icon()
        val editor = preferences.edit().putString(KEY_ICON, icon.name)
        // A legacy BK Style raw value would keep forcing Enamel; store the theme it reads as.
        if (preferences.getString(KEY_THEME, null) == LEGACY_ENAMEL_THEME) {
            editor.putString(KEY_THEME, AppTheme.fromStored(LEGACY_ENAMEL_THEME).id)
        }
        if (!editor.commit()) {
            return AppIconChangeResult.PreferenceWriteFailed(
                previousIcon = previousIcon,
                iconRollbackSucceeded = true,
            )
        }
        return AppIconChangeResult.Applied(icon)
    }

    fun restoreAppIcon(): AppIconChangeResult = appIconController.applyIcon(icon())

    fun screenAwakeMode(): ScreenAwakeMode = preferences.getString(KEY_SCREEN_AWAKE, null)
        ?.let { stored -> ScreenAwakeMode.entries.firstOrNull { it.name == stored } }
        ?: ScreenAwakeMode.AUTOMATIC

    fun setScreenAwakeMode(mode: ScreenAwakeMode) {
        preferences.edit().putString(KEY_SCREEN_AWAKE, mode.name).apply()
    }

    /** Saved drag order of one sidebar group (ids only); empty = the default order. Groups never share ids. */
    fun menuOrder(group: String): List<String> =
        preferences.getString(KEY_MENU_ORDER_PREFIX + group, null)?.split('\n')?.filter { it.isNotBlank() }.orEmpty()

    fun setMenuOrder(group: String, ids: List<String>) {
        preferences.edit().putString(KEY_MENU_ORDER_PREFIX + group, ids.joinToString("\n")).apply()
    }

    private companion object {
        const val KEY_MENU_ORDER_PREFIX = "menu_order."
        const val KEY_THEME = "theme"
        const val KEY_ICON_PACK = "interface_icon_pack"
        const val KEY_PORCELAIN_ACTIVATED = "porcelain_theme_2_17_0_activated"
        const val KEY_ICON = "launcher_icon"
        const val KEY_SCREEN_AWAKE = "screen_awake_mode"
        /** Raw value of the former BK Style theme, which forced the Enamel launcher alias. */
        const val LEGACY_ENAMEL_THEME = "SKEUOMORPHIC"
    }
}
