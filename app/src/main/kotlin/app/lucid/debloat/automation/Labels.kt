package app.lucid.debloat.automation

import android.content.Context

/**
 * The words Settings uses for its buttons. Read from the Settings app's own string resources so they
 * match the phone's language, with English as a fallback for ROMs that rename resources.
 */
class Labels(
    val disable: Set<String>,
    val enable: Set<String>,
    val confirm: Set<String>,
    val uninstallUpdates: Set<String>,
) {
    companion object {
        private const val SETTINGS = "com.android.settings"

        fun load(ctx: Context): Labels {
            fun settingsString(name: String): String? = runCatching {
                val res = ctx.packageManager.getResourcesForApplication(SETTINGS)
                val id = res.getIdentifier(name, "string", SETTINGS)
                if (id != 0) res.getString(id) else null
            }.getOrNull()

            return Labels(
                disable = TextMatcher.normalizedSet(listOf(settingsString("disable_text"), "Disable", "Turn off")),
                enable = TextMatcher.normalizedSet(listOf(settingsString("enable_text"), "Enable", "Turn on")),
                confirm = TextMatcher.normalizedSet(
                    listOf(
                        settingsString("app_disable_dlg_positive"),
                        settingsString("app_special_disable_dlg_positive"),
                        runCatching { ctx.getString(android.R.string.ok) }.getOrNull(),
                        runCatching { ctx.getString(android.R.string.yes) }.getOrNull(),
                        "Disable app", "OK", "Yes", "Disable", "Turn off", "Continue",
                    ),
                ),
                uninstallUpdates = TextMatcher.normalizedSet(
                    listOf(settingsString("app_factory_reset"), settingsString("uninstall_text"), "Uninstall updates", "Uninstall"),
                ),
            )
        }
    }
}
