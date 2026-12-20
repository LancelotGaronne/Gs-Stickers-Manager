package person.lancelotgaronne.gstickers.data

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Process
import android.provider.Settings

/**
 * 通过「使用情况访问」（PACKAGE_USAGE_STATS）识别当前前台应用，用于悬浮窗自动选择分享目标。
 *
 * Android 不提供普通权限读取前台应用；该权限需要用户在系统设置中手动授予。
 * 未授权、查询失败或前台不是 QQ / TIM / 微信时返回 null，由调用方回退系统分享。
 */
object ForegroundAppDetector {

    private const val SYSTEM_UI_PACKAGE = "com.android.systemui"
    private val TARGETS = mapOf(
        "com.tencent.mobileqq" to OverlayShareTarget.QQ,
        "com.tencent.tim" to OverlayShareTarget.TIM,
        "com.tencent.mm" to OverlayShareTarget.WECHAT,
    )

    fun targetForPackage(packageName: String?): OverlayShareTarget? =
        if (packageName == null || packageName == SYSTEM_UI_PACKAGE) null else TARGETS[packageName]

    fun hasUsageAccess(context: Context): Boolean {
        return try {
            val appOps = context.getSystemService(AppOpsManager::class.java)
            val mode = appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName,
            )
            mode == AppOpsManager.MODE_ALLOWED
        } catch (e: Exception) {
            false
        }
    }

    fun usageAccessSettingsIntent(): Intent =
        Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /**
     * 查询最近 24 小时的使用事件，取最近一次进入前台的包名；
     * 忽略自身与 SystemUI，并映射到 QQ / TIM / 微信。
     */
    @Suppress("DEPRECATION")
    fun detectTarget(context: Context): OverlayShareTarget? {
        if (!hasUsageAccess(context)) return null
        return try {
            val manager = context.getSystemService(UsageStatsManager::class.java) ?: return null
            val end = System.currentTimeMillis()
            val start = end - LOOKBACK_MS
            val events = manager.queryEvents(start, end) ?: return null

            val event = UsageEvents.Event()
            var latestTime = 0L
            var latestPackage: String? = null
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                // MOVE_TO_FOREGROUND 在 API 29 起对应 ACTIVITY_RESUMED，取值相同。
                if (event.eventType != UsageEvents.Event.MOVE_TO_FOREGROUND) continue
                val packageName = event.packageName ?: continue
                if (packageName == context.packageName || packageName == SYSTEM_UI_PACKAGE) continue
                if (event.timeStamp >= latestTime) {
                    latestTime = event.timeStamp
                    latestPackage = packageName
                }
            }
            targetForPackage(latestPackage)
        } catch (e: Exception) {
            null
        }
    }

    private const val LOOKBACK_MS = 24L * 60 * 60 * 1000
}
