package com.chargewatch.app.data

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.provider.Settings

data class AppUsageItem(
    val packageName: String,
    val label: String,
    val foregroundMs: Long,
)

data class UsageSummary(
    val available: Boolean,
    val screenOnMs: Long = 0L,
    val unlockCount: Int = 0,
    val topApps: List<AppUsageItem> = emptyList(),
    val error: String? = null,
)

/**
 * 基于 UsageStatsManager 的“使用情况”读取。
 * 需要用户在系统里授予“使用情况访问”权限；本应用可通过 ADB appops 授权。
 */
class UsageStatsReader(private val context: Context) {

    private val usageStatsManager: UsageStatsManager?
        get() = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager

    fun hasUsageAccess(): Boolean {
        return try {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName,
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName,
                )
            }
            mode == AppOpsManager.MODE_ALLOWED
        } catch (_: Exception) {
            false
        }
    }

    fun openUsageAccessSettings(context: Context) {
        val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun readLast24h(): UsageSummary {
        if (!hasUsageAccess()) {
            return UsageSummary(available = false, error = "未授予使用情况访问权限")
        }
        val manager = usageStatsManager ?: return UsageSummary(available = false, error = "系统不支持使用情况统计")
        val end = System.currentTimeMillis()
        val start = end - 24 * 60 * 60_000L
        return try {
            val events = manager.queryEvents(start, end)
            val event = UsageEvents.Event()
            var screenStart = -1L
            var screenOnMs = 0L
            var unlocks = 0
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                when (event.eventType) {
                    UsageEvents.Event.SCREEN_INTERACTIVE -> {
                        if (screenStart < 0) screenStart = event.timeStamp
                    }
                    UsageEvents.Event.SCREEN_NON_INTERACTIVE -> {
                        if (screenStart >= 0) {
                            screenOnMs += (event.timeStamp - screenStart).coerceAtLeast(0)
                            screenStart = -1
                        }
                    }
                    UsageEvents.Event.KEYGUARD_HIDDEN -> unlocks++
                }
            }
            if (screenStart >= 0) screenOnMs += (end - screenStart).coerceAtLeast(0)

            val aggregated = manager.queryAndAggregateUsageStats(start, end)
            val top = aggregated.values
                .filter { it.totalTimeInForeground > 60_000L }
                .sortedByDescending { it.totalTimeInForeground }
                .take(8)
                .map { stat ->
                    AppUsageItem(
                        packageName = stat.packageName,
                        label = resolveLabel(stat.packageName),
                        foregroundMs = stat.totalTimeInForeground,
                    )
                }
            UsageSummary(
                available = true,
                screenOnMs = screenOnMs,
                unlockCount = unlocks,
                topApps = top,
            )
        } catch (e: Exception) {
            UsageSummary(available = false, error = e.message ?: "读取失败")
        }
    }

    private fun resolveLabel(packageName: String): String {
        return try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getApplicationInfo(
                    packageName,
                    PackageManager.ApplicationInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getApplicationInfo(packageName, 0)
            }
            context.packageManager.getApplicationLabel(info).toString()
        } catch (_: Exception) {
            packageName
        }
    }
}
