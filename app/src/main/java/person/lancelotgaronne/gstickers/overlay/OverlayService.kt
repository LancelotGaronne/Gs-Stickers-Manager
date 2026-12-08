package person.lancelotgaronne.gstickers.overlay

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.service.quicksettings.TileService
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import person.lancelotgaronne.gstickers.GStickersApp
import person.lancelotgaronne.gstickers.MainActivity
import person.lancelotgaronne.gstickers.R
import person.lancelotgaronne.gstickers.data.ShareResult
import person.lancelotgaronne.gstickers.data.StickerPack
import person.lancelotgaronne.gstickers.data.StickerSharing

/**
 * 悬浮窗前台服务：贴边气泡 + 径向菜单。
 */
class OverlayService : Service() {

    private lateinit var app: GStickersApp
    private lateinit var windowManager: WindowManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var bubbleView: BubbleView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var menuView: RadialMenuView? = null

    private var bubbleSizePx = 0
    private var hiddenAtEdge = false

    override fun onCreate() {
        super.onCreate()
        app = application as GStickersApp
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        startForegroundWithNotification()

        if (!Settings.canDrawOverlays(this)) {
            Log.w(TAG, "没有悬浮窗权限，服务停止")
            stopSelf()
            return
        }

        if (!addBubble()) {
            stopSelf()
            return
        }

        isRunning = true
        updateTile(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        dismissMenu()
        removeBubble()
        isRunning = false
        updateTile(this)
        scope.cancel()
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        dismissMenu()
        bubbleView?.let { view ->
            val params = bubbleParams ?: return@let
            val dm = resources.displayMetrics
            params.x = params.x.coerceIn(-(bubbleSizePx * 3) / 4, dm.widthPixels - bubbleSizePx / 4)
            params.y = params.y.coerceIn(0, dm.heightPixels - bubbleSizePx)
            runCatching { windowManager.updateViewLayout(view, params) }
        }
    }

    // ---- 气泡 ----

    private fun addBubble(): Boolean {
        val dm = resources.displayMetrics
        bubbleSizePx = (64 * dm.density).toInt()

        val params = WindowManager.LayoutParams(
            bubbleSizePx,
            bubbleSizePx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dm.widthPixels - bubbleSizePx
            y = dm.heightPixels / 2 - bubbleSizePx / 2
        }

        val view = BubbleView(this).apply {
            alpha = 0.5f
            onTap = { onBubbleTap() }
            onDrag = { dx, dy, finished -> onBubbleDrag(dx, dy, finished) }
        }

        return try {
            windowManager.addView(view, params)
            bubbleView = view
            bubbleParams = params
            true
        } catch (e: Exception) {
            Log.e(TAG, "添加气泡失败", e)
            false
        }
    }

    private fun removeBubble() {
        val view = bubbleView ?: return
        runCatching { windowManager.removeView(view) }
        bubbleView = null
        bubbleParams = null
    }

    private fun onBubbleDrag(dx: Float, dy: Float, finished: Boolean) {
        val view = bubbleView ?: return
        val params = bubbleParams ?: return
        val dm = resources.displayMetrics

        if (hiddenAtEdge) {
            hiddenAtEdge = false
            view.alpha = 0.5f
        }

        params.x = (params.x + dx).toInt()
            .coerceIn(-(bubbleSizePx * 3) / 4, dm.widthPixels - bubbleSizePx / 4)
        params.y = (params.y + dy).toInt()
            .coerceIn(0, dm.heightPixels - bubbleSizePx)
        runCatching { windowManager.updateViewLayout(view, params) }

        if (finished) {
            snapToEdge()
        }
    }

    private fun snapToEdge() {
        val view = bubbleView ?: return
        val params = bubbleParams ?: return
        val dm = resources.displayMetrics
        val centerX = params.x + bubbleSizePx / 2

        hiddenAtEdge = true
        view.alpha = 0.25f
        params.x = if (centerX < dm.widthPixels / 2) {
            -(bubbleSizePx * 3) / 4
        } else {
            dm.widthPixels - bubbleSizePx / 4
        }
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    private fun restoreBubble() {
        val view = bubbleView ?: return
        val params = bubbleParams ?: return
        val dm = resources.displayMetrics
        val leftSide = params.x + bubbleSizePx / 2 < dm.widthPixels / 2

        hiddenAtEdge = false
        view.alpha = 0.5f
        view.refreshEmoji()
        params.x = if (leftSide) 0 else dm.widthPixels - bubbleSizePx
        params.y = params.y.coerceIn(0, dm.heightPixels - bubbleSizePx)
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    private fun onBubbleTap() {
        if (hiddenAtEdge) {
            restoreBubble()
        } else {
            showMenu()
        }
    }

    // ---- 径向菜单 ----

    private fun showMenu() {
        if (menuView != null) return

        val params = bubbleParams ?: return
        val packs = app.repository.packs.value
        if (packs.isEmpty()) {
            Toast.makeText(this, R.string.empty_packs, Toast.LENGTH_SHORT).show()
            return
        }

        val centerX = params.x + bubbleSizePx / 2f
        val centerY = params.y + bubbleSizePx / 2f
        val entries = packs.map { it.toRadialEntry() }

        val view = RadialMenuView(
            context = this,
            centerX = centerX,
            centerY = centerY,
            entries = entries,
            title = null,
            onDismiss = { dismissMenu() },
            onEntryClick = { entry -> onEntryClick(entry) },
        )

        val menuLayoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
        }

        try {
            windowManager.addView(view, menuLayoutParams)
            menuView = view
        } catch (e: Exception) {
            Log.e(TAG, "添加径向菜单失败", e)
        }
    }

    private fun dismissMenu() {
        val view = menuView ?: return
        runCatching { windowManager.removeView(view) }
        menuView = null
    }

    private fun onEntryClick(entry: RadialEntry) {
        val menu = menuView ?: return

        val packId = entry.packId
        val sticker = entry.sticker
        when {
            packId != null && sticker == null -> {
                val pack = app.repository.packById(packId) ?: return
                if (pack.stickers.isEmpty()) {
                    Toast.makeText(this, R.string.empty_pack, Toast.LENGTH_SHORT).show()
                    return
                }
                val entries = pack.stickers.map { item ->
                    RadialEntry(
                        id = "sticker:${pack.id}:${item.hash}",
                        label = item.name,
                        staticFile = app.caches.staticFile(item.hash),
                        animatedFile = app.caches.animatedFile(item.hash),
                        fallbackFile = app.repository.stickerFile(pack.id, item),
                        colorSeed = item.hash,
                        packId = pack.id,
                        sticker = item,
                    )
                }
                menu.setEntries(entries, pack.name)
            }

            packId != null && sticker != null -> {
                dismissMenu()
                scope.launch {
                    when (StickerSharing.share(this@OverlayService, packId, sticker)) {
                        ShareResult.Success -> Unit
                        ShareResult.Unsupported -> Toast.makeText(
                            this@OverlayService,
                            R.string.message_share_unsupported,
                            Toast.LENGTH_SHORT,
                        ).show()

                        ShareResult.FileMissing,
                        ShareResult.Failed,
                        -> Toast.makeText(
                            this@OverlayService,
                            R.string.share_failed,
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            }

            else -> dismissMenu()
        }
    }

    private fun StickerPack.toRadialEntry(): RadialEntry {
        val cover = stickerByHash(coverHash)
        return RadialEntry(
            id = "pack:$id",
            label = name,
            staticFile = cover?.let { app.caches.staticFile(it.hash) },
            animatedFile = null,
            fallbackFile = null,
            colorSeed = id,
            packId = id,
            sticker = null,
        )
    }

    // ---- 前台通知 ----

    private fun startForegroundWithNotification() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.overlay_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.overlay_channel_description)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)

        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, OverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tile_overlay)
            .setContentTitle(getString(R.string.overlay_notification_title))
            .setContentText(getString(R.string.overlay_notification_text))
            .setContentIntent(contentIntent)
            .addAction(0, getString(R.string.overlay_notification_stop), stopIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        val foregroundType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, foregroundType)
    }

    companion object {
        private const val TAG = "OverlayService"
        private const val CHANNEL_ID = "overlay"
        private const val NOTIFICATION_ID = 1001

        const val ACTION_STOP = "person.lancelotgaronne.gstickers.action.STOP_OVERLAY"

        @Volatile
        var isRunning: Boolean = false
            private set

        fun start(context: android.content.Context) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, OverlayService::class.java),
            )
        }

        fun stop(context: android.content.Context) {
            context.stopService(Intent(context, OverlayService::class.java))
        }

        fun updateTile(context: android.content.Context) {
            runCatching {
                TileService.requestListeningState(
                    context,
                    ComponentName(context, OverlayTileService::class.java),
                )
            }
        }
    }
}
