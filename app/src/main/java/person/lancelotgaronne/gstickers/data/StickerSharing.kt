package person.lancelotgaronne.gstickers.data

import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import person.lancelotgaronne.gstickers.GStickersApp
import person.lancelotgaronne.gstickers.R

sealed interface ShareResult {
    data object Success : ShareResult
    data object FileMissing : ShareResult
    data object Unsupported : ShareResult
    data object Failed : ShareResult
    data object NoTarget : ShareResult
}

/**
 * 系统分享。微信 / QQ 只识别 GIF 表情，因此统一以 image/gif 输出：
 * GIF 原文件直达，静态图先由 [StickerCaches.prepareShareFile] 转成单帧 GIF；
 * 动画 WebP / APNG 暂不支持。
 *
 * 悬浮窗可指定目标应用：使用 ACTION_SEND + setPackage 定向到微信/QQ/TIM
 * 的图片分享入口，这正是系统分享选择器调用的同一接口；若目标未安装或
 * 不支持，自动回退到系统分享选择器。
 */
object StickerSharing {

    suspend fun share(
        context: Context,
        packId: String,
        sticker: Sticker,
        target: OverlayShareTarget = OverlayShareTarget.SYSTEM,
    ): ShareResult {
        val app = context.applicationContext as GStickersApp
        val file = when (val prepared = app.caches.prepareShareFile(packId, sticker)) {
            is ShareFileResult.Ready -> prepared.file
            ShareFileResult.Missing -> return ShareResult.FileMissing
            ShareFileResult.UnsupportedAnimation -> return ShareResult.Unsupported
            ShareFileResult.Failed -> return ShareResult.Failed
        }

        return withContext(Dispatchers.Main.immediate) {
            try {
                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file,
                )
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "image/gif"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = ClipData.newUri(context.contentResolver, sticker.name, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }

                val targetPackage = target.packageName
                if (targetPackage != null && isInstalled(context, targetPackage)) {
                    val direct = Intent(send).apply {
                        setPackage(targetPackage)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    val launched = runCatching { context.startActivity(direct) }.isSuccess
                    if (launched) return@withContext ShareResult.Success
                }

                // 系统分享只保留 QQ、TIM、微信三个目标：查询所有处理图片分享的
                // Activity，将不属于三个白名单包的全部放入 EXTRA_EXCLUDE_COMPONENTS。
                val resolveInfos = context.packageManager.queryIntentActivities(
                    send,
                    PackageManager.MATCH_DEFAULT_ONLY,
                )
                val allowed = resolveInfos.filter {
                    it.activityInfo.packageName in ALLOWED_SHARE_PACKAGES
                }
                if (allowed.isEmpty()) {
                    return@withContext ShareResult.NoTarget
                }
                val excluded = resolveInfos
                    .filter { it.activityInfo.packageName !in ALLOWED_SHARE_PACKAGES }
                    .map {
                        ComponentName(it.activityInfo.packageName, it.activityInfo.name)
                    }
                    .toTypedArray()

                val chooser = Intent.createChooser(send, context.getString(R.string.share_chooser)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    if (excluded.isNotEmpty()) {
                        putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, excluded)
                    }
                }
                context.startActivity(chooser)
                ShareResult.Success
            } catch (e: Exception) {
                ShareResult.Failed
            }
        }
    }

    private fun isInstalled(context: Context, packageName: String): Boolean =
        runCatching {
            context.packageManager.getLaunchIntentForPackage(packageName) != null
        }.getOrDefault(false)

    /** 系统分享允许出现的应用包名：QQ、TIM、微信。 */
    val ALLOWED_SHARE_PACKAGES = setOf(
        "com.tencent.mobileqq",
        "com.tencent.tim",
        "com.tencent.mm",
    )
}
