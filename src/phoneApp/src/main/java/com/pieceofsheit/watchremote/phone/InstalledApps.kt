package com.pieceofsheit.watchremote.phone

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.Drawable
import com.pieceofsheit.watchremote.shared.InstalledApp
import java.io.File

data class LaunchableApp(
    val packageName: String,
    val label: String,
    val icon: Drawable?,
)

data class InstalledApkEntry(
    val packageName: String,
    val label: String,
    val versionName: String?,
    val sourcePath: String,
    val sizeBytes: Long,
    val isSplit: Boolean,
)

sealed interface AppLookup {
    data class Available(val label: String) : AppLookup
    data class Unavailable(val displayName: String) : AppLookup
}

/**
 * Discovers launchable applications installed on the Android phone using the
 * declared launcher <queries> intent filter (no QUERY_ALL_PACKAGES needed).
 */
object InstalledApps {
    fun load(context: Context): List<LaunchableApp> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = runCatching { pm.queryIntentActivities(intent, 0) }.getOrDefault(emptyList())
        val byPackage = LinkedHashMap<String, LaunchableApp>(resolved.size)
        for (info in resolved) {
            val activityInfo = info.activityInfo ?: continue
            val pkg = activityInfo.packageName ?: continue
            if (pkg.isBlank() || pkg == context.packageName) continue
            if (byPackage.containsKey(pkg)) continue
            val label = runCatching { info.loadLabel(pm).toString().trim() }
                .getOrNull()
                ?.takeIf { it.isNotEmpty() }
                ?: pkg
            val icon = runCatching { info.loadIcon(pm) }.getOrNull()
            byPackage[pkg] = LaunchableApp(packageName = pkg, label = label, icon = icon)
        }
        return byPackage.values.sortedWith(
            compareBy<LaunchableApp> { it.label.lowercase() }.thenBy { it.packageName },
        )
    }

    fun filter(apps: List<LaunchableApp>, query: String): List<LaunchableApp> {
        val trimmed = query.trim().lowercase()
        if (trimmed.isEmpty()) return apps
        return apps.filter { app ->
            app.label.lowercase().contains(trimmed) ||
                app.packageName.lowercase().contains(trimmed)
        }
    }

    fun toSharedList(context: Context): List<InstalledApp> =
        load(context).map { InstalledApp(packageName = it.packageName, label = it.label) }

    fun loadApkEntries(context: Context): List<InstalledApkEntry> {
        val pm = context.packageManager
        return load(context).mapNotNull { app ->
            val pkgInfo = runCatching { pm.getPackageInfo(app.packageName, 0) }.getOrNull()
                ?: return@mapNotNull null
            val appInfo = pkgInfo.applicationInfo ?: return@mapNotNull null
            val sourcePath = (appInfo.publicSourceDir ?: appInfo.sourceDir)?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            val file = File(sourcePath)
            val size = runCatching { if (file.isFile) file.length() else 0L }.getOrDefault(0L)
            if (size <= 0L) return@mapNotNull null
            val isSplit = !appInfo.splitPublicSourceDirs.isNullOrEmpty() ||
                !appInfo.splitSourceDirs.isNullOrEmpty()
            InstalledApkEntry(
                packageName = app.packageName,
                label = app.label,
                versionName = pkgInfo.versionName?.trim()?.takeIf { it.isNotEmpty() },
                sourcePath = sourcePath,
                sizeBytes = size,
                isSplit = isSplit,
            )
        }.sortedWith(
            compareBy<InstalledApkEntry> { it.isSplit }
                .thenBy { it.label.lowercase() }
                .thenBy { it.packageName },
        )
    }

    fun filterApks(entries: List<InstalledApkEntry>, query: String): List<InstalledApkEntry> {
        val trimmed = query.trim().lowercase()
        if (trimmed.isEmpty()) return entries
        return entries.filter { entry ->
            entry.label.lowercase().contains(trimmed) ||
                entry.packageName.lowercase().contains(trimmed)
        }
    }

    fun resolve(context: Context, packageName: String?, fallbackLabel: String? = null): AppLookup {
        val pkg = packageName?.trim().orEmpty()
        if (pkg.isEmpty()) return AppLookup.Unavailable("app")
        val pm = context.packageManager
        val launchable = runCatching { pm.getLaunchIntentForPackage(pkg) != null }.getOrDefault(false)
        if (!launchable) {
            return AppLookup.Unavailable(fallbackLabel?.takeIf { it.isNotBlank() } ?: pkg)
        }
        val label = runCatching {
            val info = pm.getApplicationInfo(pkg, 0)
            pm.getApplicationLabel(info).toString().trim()
        }.getOrNull()?.takeIf { it.isNotEmpty() }
            ?: fallbackLabel?.takeIf { it.isNotBlank() }
            ?: pkg
        return AppLookup.Available(label)
    }

    fun packageChangeFilter(): IntentFilter = IntentFilter().apply {
        addAction(Intent.ACTION_PACKAGE_ADDED)
        addAction(Intent.ACTION_PACKAGE_REMOVED)
        addAction(Intent.ACTION_PACKAGE_CHANGED)
        addAction(Intent.ACTION_PACKAGE_REPLACED)
        addDataScheme("package")
    }

    fun registerPackageReceiver(context: Context, onChanged: () -> Unit): BroadcastReceiver {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                onChanged()
            }
        }
        context.registerReceiver(receiver, packageChangeFilter())
        return receiver
    }
}
