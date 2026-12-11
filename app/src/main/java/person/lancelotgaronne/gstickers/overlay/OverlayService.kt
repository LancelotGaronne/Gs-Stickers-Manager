package person.lancelotgaronne.gstickers.overlay

import android.animation.ValueAnimator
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
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import person.lancelotgaronne.gstickers.GStickersApp
import person.lancelotgaronne.gstickers.MainActivity
import person.lancelotgaronne.gstickers.R
import person.lancelotgaronne.gstickers.data.EmojiCatalog
import person.lancelotgaronne.gstickers.data.OverlaySettings
import person.lancelotgaronne.gstickers.data.ShareResult
import person.lancelotgaronne.gstickers.data.StickerSharing
import kotlin.math.max

/**
 * 悬浮窗前台服务：可配置气泡 + 普通网格窗口。
 */
class OverlayService : Service() {

    private lateinit var app: GStickersApp
    private lateinit var windowManager: WindowManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var settings: OverlaySettings = OverlaySettings()
    private var currentEmojis: List<String> = EmojiCatalog.DEFAULT
    private var emojiIndex = 0

    private var bubbleView: BubbleView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var bubbleSizePx = 0
    private var hiddenAtEdge = false

    private var popupView: StickerPopupView? = null
    private var popupParams: WindowManager.LayoutParams? = null
    private var scrimView: View? = null
    private var scrimParams: WindowManager.LayoutParams? = null

    private var idleJob: Job? = null
    private var emojiJob: Job? = null
    private var bubbleAnimator: ValueAnimator? = null

    override fun onCreate() {
        super.onCreate()
        app = application as GStickersApp
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        settings = app.overlaySettings.settings.value
        currentEmojis = settings.resolvedEmojis().ifEmpty { EmojiCatalog.DEFAULT }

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
        startEmojiCycle()

        scope.launch {
            app.overlaySettings.settings.collect { updated ->
                val popupWasOpen = popupView != null
                settings = updated
                applySettings(updated)
                if (popupWasOpen) {
                    hidePopup()
                }
            }
        }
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
        idleJob?.cancel()
        emojiJob?.cancel()
        bubbleAnimator?.cancel()
        hidePopup()
        removeBubble()
        isRunning = false
        updateTile(this)
        scope.cancel()
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        hidePopup()
        bubbleAnimator?.cancel()
        val params = bubbleParams ?: return
        val view = bubbleView ?: return
        val dm = resources.displayMetrics
        params.x = params.x.coerceIn(-(bubbleSizePx * 4) / 5, dm.widthPixels - bubbleSizePx / 5)
        params.y = params.y.coerceIn(0, dm.heightPixels - bubbleSizePx)
        runCatching { windowManager.updateViewLayout(view, params) }
        applySettings(settings)
    }

    // ---- 气泡 ----

    private fun addBubble(): Boolean {
        val dm = resources.displayMetrics
        bubbleSizePx = (64 * dm.density).toInt()
        val dark = isNightMode()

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
            setAppearance(settings.bubbleColor(dark), settings.borderColor(dark))
            setEmoji(currentEmojis.firstOrNull() ?: "😀")
            alpha = settings.bubbleOpacity
            onTouchDown = {
                idleJob?.cancel()
                bubbleAnimator?.cancel()
            }
            onTap = { onBubbleTap() }
            onDrag = { dx, dy, finished -> onBubbleDrag(dx, dy, finished) }
        }

        return try {
            windowManager.addView(view, params)
            bubbleView = view
            bubbleParams = params
            scheduleIdleHide()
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

    private fun onBubbleTap() {
        if (hiddenAtEdge) {
            animateShow()
        } else {
            showPopup()
        }
    }

    private fun onBubbleDrag(dx: Float, dy: Float, finished: Boolean) {
        val view = bubbleView ?: return
        val params = bubbleParams ?: return
        val dm = resources.displayMetrics

        if (hiddenAtEdge) {
            hiddenAtEdge = false
            view.alpha = settings.bubbleOpacity
        }

        params.x = (params.x + dx).toInt()
            .coerceIn(-(bubbleSizePx * 4) / 5, dm.widthPixels - bubbleSizePx / 5)
        params.y = (params.y + dy).toInt()
            .coerceIn(0, dm.heightPixels - bubbleSizePx)
        runCatching { windowManager.updateViewLayout(view, params) }

        if (finished) {
            snapToEdge()
        }
    }

    private fun snapToEdge() {
        val params = bubbleParams ?: return
        val dm = resources.displayMetrics
        val targetX = if (params.x + bubbleSizePx / 2 < dm.widthPixels / 2) {
            0
        } else {
            dm.widthPixels - bubbleSizePx
        }
        hiddenAtEdge = false
        animateTo(targetX, settings.bubbleOpacity, 180)
        scheduleIdleHide()
    }

    private fun scheduleIdleHide() {
        idleJob?.cancel()
        if (hiddenAtEdge || popupView != null) return
        idleJob = scope.launch {
            delay(IDLE_HIDE_DELAY_MS)
            if (!hiddenAtEdge && popupView == null) {
                animateHide()
            }
        }
    }

    private fun animateHide() {
        idleJob?.cancel()
        val dm = resources.displayMetrics
        val params = bubbleParams ?: return
        val onRight = params.x + bubbleSizePx / 2 >= dm.widthPixels / 2
        val targetX = if (onRight) {
            dm.widthPixels - (bubbleSizePx / 5)
        } else {
            -(bubbleSizePx * 4) / 5
        }
        hiddenAtEdge = true
        animateTo(targetX, settings.hiddenOpacity, 260)
    }

    private fun animateShow() {
        val dm = resources.displayMetrics
        val params = bubbleParams ?: return
        val onRight = params.x + bubbleSizePx / 2 >= dm.widthPixels / 2
        val targetX = if (onRight) dm.widthPixels - bubbleSizePx else 0
        hiddenAtEdge = false
        animateTo(targetX, settings.bubbleOpacity, 220)
        scheduleIdleHide()
    }

    private fun animateTo(targetX: Int, targetAlpha: Float, durationMs: Long) {
        val view = bubbleView ?: return
        val params = bubbleParams ?: return
        bubbleAnimator?.cancel()

        val startX = params.x
        val startAlpha = view.alpha
        val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = durationMs
            interpolator = DecelerateInterpolator()
            addUpdateListener { animation ->
                val fraction = animation.animatedFraction
                params.x = (startX + (targetX - startX) * fraction).toInt()
                view.alpha = startAlpha + (targetAlpha - startAlpha) * fraction
                runCatching { windowManager.updateViewLayout(view, params) }
            }
        }
        bubbleAnimator = animator
        animator.start()
    }

    private fun applySettings(updated: OverlaySettings) {
        val dark = isNightMode()
        bubbleView?.setAppearance(updated.bubbleColor(dark), updated.borderColor(dark))
        bubbleView?.alpha = if (hiddenAtEdge) updated.hiddenOpacity else updated.bubbleOpacity

        val emojis = updated.resolvedEmojis().ifEmpty { EmojiCatalog.DEFAULT }
        if (emojis != currentEmojis) {
            currentEmojis = emojis
            emojiIndex = 0
            bubbleView?.setEmoji(currentEmojis.first())
        }
    }

    private fun startEmojiCycle() {
        emojiJob?.cancel()
        emojiJob = scope.launch {
            while (isActive) {
                delay(EMOJI_INTERVAL_MS)
                if (popupView != null || hiddenAtEdge) continue
                if (currentEmojis.isEmpty()) continue
                emojiIndex = (emojiIndex + 1) % currentEmojis.size
                bubbleView?.setEmoji(currentEmojis[emojiIndex])
            }
        }
    }

    private fun isNightMode(): Boolean {
        val mode = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return mode == Configuration.UI_MODE_NIGHT_YES
    }

    // ---- 弹出窗口 ----

    private fun showPopup() {
        if (popupView != null) return
        val params = bubbleParams ?: return
        val packs = app.repository.packs.value
        if (packs.isEmpty()) {
            Toast.makeText(this, R.string.empty_packs, Toast.LENGTH_SHORT).show()
            return
        }

        idleJob?.cancel()
        bubbleAnimator?.cancel()

        val dm = resources.displayMetrics
        val density = dm.density
        val popupWidth = minOf((dm.widthPixels - 32 * density).toInt(), (380 * density).toInt())
            .coerceAtLeast((240 * density).toInt())
        val popupHeight = minOf((dm.heightPixels * 0.78f).toInt(), (560 * density).toInt())
            .coerceAtLeast((260 * density).toInt())

        val margin = (12 * density).toInt()
        val popupX = if (params.x + bubbleSizePx / 2 < dm.widthPixels / 2) {
            params.x + bubbleSizePx + margin
        } else {
            params.x - popupWidth - margin
        }.coerceIn(margin, max(margin, dm.widthPixels - popupWidth - margin))

        val popupY = (params.y + bubbleSizePx / 2 - popupHeight / 2)
            .coerceIn(margin, max(margin, dm.heightPixels - popupHeight - margin))

        val view = StickerPopupView(
            context = this,
            packs = packs,
            caches = app.caches,
            settings = settings,
            darkMode = isNightMode(),
            popupWidthPx = popupWidth,
            onDismiss = { hidePopup() },
            onStickerSelected = { packId, sticker -> shareSticker(packId, sticker) },
        )

        val popupLayoutParams = WindowManager.LayoutParams(
            popupWidth,
            popupHeight,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = popupX
            y = popupY
        }

        val catcher = View(this).apply {
            setBackgroundColor(0x00000000)
            isClickable = true
            setOnClickListener { hidePopup() }
        }
        val catcherLayoutParams = WindowManager.LayoutParams(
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
            windowManager.addView(catcher, catcherLayoutParams)
            scrimView = catcher
            scrimParams = catcherLayoutParams
            windowManager.addView(view, popupLayoutParams)
            popupView = view
            popupParams = popupLayoutParams
        } catch (e: Exception) {
            Log.e(TAG, "显示表情窗口失败", e)
            hidePopup()
        }
    }

    private fun hidePopup() {
        popupView?.let { runCatching { windowManager.removeView(it) } }
        popupView = null
        popupParams = null
        scrimView?.let { runCatching { windowManager.removeView(it) } }
        scrimView = null
        scrimParams = null
        scheduleIdleHide()
    }

    private fun shareSticker(packId: String, sticker: person.lancelotgaronne.gstickers.data.Sticker) {
        hidePopup()
        val target = settings.shareTarget
        scope.launch {
            when (StickerSharing.share(this@OverlayService, packId, sticker, target)) {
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
        private const val IDLE_HIDE_DELAY_MS = 5_000L
        private const val EMOJI_INTERVAL_MS = 2_500L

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
