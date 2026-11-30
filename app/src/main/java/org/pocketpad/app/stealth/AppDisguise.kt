package org.pocketpad.app.stealth

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * Changes the launcher name and icon by switching between two `activity-alias` entries
 * declared in the manifest. The system itself stores which alias is enabled.
 *
 * Limits: the package name stays visible in system settings, and some launchers need a few
 * seconds (or a restart) to show the new name and icon.
 */
object AppDisguise {

    enum class Option(val aliasClass: String) {
        NOTES("org.pocketpad.app.LauncherNotes"),
        CALCULATOR("org.pocketpad.app.LauncherCalc"),
    }

    /** Returns the disguise that is currently active. */
    fun current(context: Context): Option {
        val state = context.packageManager.getComponentEnabledSetting(component(context, Option.CALCULATOR))
        return if (state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) Option.CALCULATOR else Option.NOTES
    }

    /** Enables [option] first and then disables the others, so a launcher entry always exists. */
    fun apply(context: Context, option: Option) {
        val pm = context.packageManager
        pm.setComponentEnabledSetting(
            component(context, option),
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP,
        )
        Option.entries.filter { it != option }.forEach { other ->
            pm.setComponentEnabledSetting(
                component(context, other),
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
    }

    private fun component(context: Context, option: Option) =
        ComponentName(context.packageName, option.aliasClass)
}
