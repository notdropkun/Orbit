package com.pieceofsheit.watchremote.tv

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.pieceofsheit.watchremote.shared.TvAppInfo
import java.util.Locale

/**
 * Discovers launchable Android TV applications (Leanback + standard launcher
 * apps) so the paired Watch can pin shortcuts and open TV apps directly.
 */
object TvAppRegistry {
    @Volatile
    private var cachedPackages: Set<String> = emptySet()

    fun discover(context: Context): List<TvAppInfo> {
        val pm = context.packageManager
        val selfPkg = context.packageName
        val seen = LinkedHashMap<String, TvAppInfo>()

        val categories = listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)
        for (cat in categories) {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(cat)
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, 0)
            }
            for (info in resolved) {
                val pkg = info.activityInfo?.packageName ?: continue
                if (pkg == selfPkg || seen.containsKey(pkg)) continue
                val label = info.loadLabel(pm).toString().trim()
                if (label.isNotEmpty()) {
                    seen[pkg] = TvAppInfo(packageName = pkg, label = label)
                }
            }
        }

        val sorted = seen.values.sortedBy { it.label.lowercase(Locale.getDefault()) }
        cachedPackages = sorted.map { it.packageName }.toSet()
        return sorted
    }

    fun launch(context: Context, packageName: String): Boolean {
        if (cachedPackages.isEmpty()) discover(context)
        if (packageName !in cachedPackages) return false
        val pm = context.packageManager
        val launchIntent = pm.getLeanbackLaunchIntentForPackage(packageName)
            ?: pm.getLaunchIntentForPackage(packageName)
            ?: return false
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(launchIntent)
            true
        }.getOrDefault(false)
    }
}
