package app.lucid.debloat.data

import android.content.pm.ApplicationInfo

enum class Rating(val label: String) {
    SAFE("Safe"),
    CAUTION("Caution"),
    RISKY("Risky"),
    ESSENTIAL("Essential"),
    UNKNOWN("Unrated"),
}

enum class Act { REMOVE, DISABLE, RESTORE, ENABLE }

data class AppItem(
    val pkg: String,
    val label: String,
    val info: ApplicationInfo,
    val isSystem: Boolean,
    /** Present for the current user (false after `pm uninstall --user 0`). */
    val installed: Boolean,
    val enabled: Boolean,
    /** Switched off by a person or tool (not just disabled by default in its manifest). Only these belong in Restore. */
    val userDisabled: Boolean,
    val rating: Rating,
    val note: String?,
    /** True when the rating comes from Lucid's own list (not a vendor-wide default). */
    val curated: Boolean,
    /** Locked apps can't be selected: essential system parts and your current default apps. */
    val locked: Boolean,
    val lockReason: String?,
)
