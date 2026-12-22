package com.pieceofsheit.watchremote.wear

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import com.pieceofsheit.watchremote.shared.WatchActionRequest
import com.pieceofsheit.watchremote.shared.WatchActionResponse
import org.json.JSONObject

/**
 * Watch-side RAM cleanup for the approved CLEAN_RAM action.
 * Kills background processes of user-installed apps, clears Orbit temp cache
 * and reports available RAM before and after.
 */
object WatchMemoryCleaner {
    suspend fun execute(context: Context, request: WatchActionRequest): WatchActionResponse {
        val app = context.applicationContext
        val am = app.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return WatchActionResponse(request.id, request.action, false, "Memory service unavailable")
        val before = availableMb(am)
        var targeted = 0
        val own = app.packageName
        val launch = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val packages = runCatching {
            app.packageManager.queryIntentActivities(launch, 0)
                .mapNotNull { info ->
                    val appInfo = info.activityInfo?.applicationInfo ?: return@mapNotNull null
                    val system = appInfo.flags and (
                        ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP
                        ) != 0
                    if (system) null else appInfo.packageName
                }
                .filter { it.isNotBlank() && it != own }
                .distinct()
        }.getOrDefault(emptyList())
        for (pkg in packages) {
            runCatching {
                am.killBackgroundProcesses(pkg)
                targeted++
            }
        }
        runCatching {
            app.cacheDir?.listFiles()?.forEach { it.deleteRecursively() }
        }
        Runtime.getRuntime().gc()
        val after = availableMb(am)
        val freed = (after - before).coerceAtLeast(0L)
        val message = if (freed > 0L) {
            "RAM cleaned · $freed MB freed"
        } else {
            "RAM cleaned · $after MB free"
        }
        val data = JSONObject().apply {
            put("beforeMb", before)
            put("afterMb", after)
            put("freedMb", freed)
            put("packages", targeted)
        }.toString()
        return WatchActionResponse(request.id, request.action, true, message, data = data)
    }

    fun availableMb(am: ActivityManager): Long {
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        return (info.availMem / (1024L * 1024L)).coerceAtLeast(0L)
    }

    fun availableMb(context: Context): Long {
        val am = context.applicationContext
            .getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return 0L
        return availableMb(am)
    }
}
