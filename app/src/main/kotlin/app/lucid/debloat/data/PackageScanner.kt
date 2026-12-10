package app.lucid.debloat.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager

object PackageScanner {

    fun scan(ctx: Context): List<AppItem> {
        val pm = ctx.packageManager
        val flags = PackageManager.MATCH_UNINSTALLED_PACKAGES or PackageManager.MATCH_DISABLED_COMPONENTS
        @Suppress("DEPRECATION")
        val infos = pm.getInstalledApplications(flags)
        val guarded = guardedPackages(ctx)
        val out = ArrayList<AppItem>(infos.size)

        for (ai in infos) {
            val pkg = ai.packageName
            val installed = (ai.flags and ApplicationInfo.FLAG_INSTALLED) != 0
            val isSystem = (ai.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0
            val known = KnownApps.lookup(pkg)
            val setting = runCatching { pm.getApplicationEnabledSetting(pkg) }.getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
            val userDisabled = setting == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER ||
                setting == PackageManager.COMPONENT_ENABLED_STATE_DISABLED

            var locked = false
            var reason: String? = null
            if (pkg == ctx.packageName) {
                locked = true; reason = "That's Lucid itself"
            } else if (guarded.containsKey(pkg)) {
                locked = true; reason = guarded[pkg]
            } else if (known?.rating == Rating.ESSENTIAL) {
                locked = true; reason = known.note
            }

            val label = runCatching { pm.getApplicationLabel(ai).toString() }.getOrNull()
                ?.takeIf { it.isNotBlank() } ?: pkg

            out += AppItem(
                pkg = pkg,
                label = label,
                info = ai,
                isSystem = isSystem,
                installed = installed,
                enabled = ai.enabled,
                userDisabled = userDisabled,
                rating = if (isSystem) (known?.rating ?: Rating.UNKNOWN) else Rating.UNKNOWN,
                note = if (isSystem) known?.note else null,
                curated = isSystem && known?.curated == true,
                locked = locked,
                lockReason = reason,
            )
        }
        return out
    }

    fun isStillInstalled(ctx: Context, pkg: String): Boolean = runCatching {
        val ai = ctx.packageManager.getApplicationInfo(pkg, PackageManager.MATCH_UNINSTALLED_PACKAGES)
        (ai.flags and ApplicationInfo.FLAG_INSTALLED) != 0
    }.getOrDefault(false)

    /** (installed for this user, enabled) straight from PackageManager. This is the source of truth after any change. */
    fun stateOf(ctx: Context, pkg: String): Pair<Boolean, Boolean> = runCatching {
        val ai = ctx.packageManager.getApplicationInfo(pkg, PackageManager.MATCH_UNINSTALLED_PACKAGES or PackageManager.MATCH_DISABLED_COMPONENTS)
        Pair((ai.flags and ApplicationInfo.FLAG_INSTALLED) != 0, ai.enabled)
    }.getOrDefault(Pair(false, false))

    fun versionOf(ctx: Context, pkg: String): String? = runCatching {
        ctx.packageManager.getPackageInfo(pkg, PackageManager.MATCH_UNINSTALLED_PACKAGES).versionName
    }.getOrNull()

    /** The apps the phone needs right now: removing any of these leaves you without a home screen, keyboard, dialer or SMS. */
    private fun guardedPackages(ctx: Context): Map<String, String> {
        val pm = ctx.packageManager
        val map = HashMap<String, String>()

        runCatching {
            val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val def = pm.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
            if (def != null && def != "android") {
                map[def] = "Your current home screen"
            } else {
                // No default chosen yet: protect every launcher so you can't strand yourself.
                pm.queryIntentActivities(home, 0).forEach {
                    map[it.activityInfo.packageName] = "A home screen app (no default is set)"
                }
            }
        }
        runCatching {
            Settings.Secure.getString(ctx.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
                ?.substringBefore('/')?.takeIf { it.isNotBlank() }
                ?.let { map[it] = "Your current keyboard" }
        }
        runCatching {
            (ctx.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager)?.defaultDialerPackage
                ?.let { map[it] = "Your phone app" }
        }
        runCatching {
            Telephony.Sms.getDefaultSmsPackage(ctx)?.let { map[it] = "Your messages app" }
        }
        return map
    }
}
