package person.lancelotgaronne.gstickers.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.hypot
import kotlin.math.min

/**
 * 贴边悬浮气泡：圆形、半透明、随机 emoji。
 * 拖动与点击由 [OverlayService] 处理窗口位置与菜单。
 */
class BubbleView(context: Context) : View(context) {

    var onTap: (() -> Unit)? = null
    var onDrag: ((dx: Float, dy: Float, finished: Boolean) -> Unit)? = null

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val emojiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT
    }

    private var emoji = EMOJIS.random()
    private var downRawX = 0f
    private var downRawY = 0f
    private var lastRawX = 0f
    private var lastRawY = 0f
    private var dragging = false

    init {
        isClickable = true
        contentDescription = "悬浮窗按钮，点击打开表情菜单"
    }

    fun refreshEmoji() {
        emoji = EMOJIS.random()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val centerX = width / 2f
        val centerY = height / 2f
        val radius = min(width, height) / 2f - 2f * density

        canvas.drawCircle(centerX, centerY, radius, circlePaint)

        emojiPaint.textSize = radius * 1.18f
        val metrics = emojiPaint.fontMetrics
        val baseline = centerY - (metrics.ascent + metrics.descent) / 2f
        canvas.drawText(emoji, centerX, baseline, emojiPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = event.rawX
                downRawY = event.rawY
                lastRawX = event.rawX
                lastRawY = event.rawY
                dragging = false
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (!dragging && hypot(event.rawX - downRawX, event.rawY - downRawY) > touchSlop) {
                    dragging = true
                }
                if (dragging) {
                    val dx = event.rawX - lastRawX
                    val dy = event.rawY - lastRawY
                    lastRawX = event.rawX
                    lastRawY = event.rawY
                    onDrag?.invoke(dx, dy, false)
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                if (dragging) {
                    onDrag?.invoke(0f, 0f, true)
                } else {
                    performClick()
                }
                dragging = false
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                if (dragging) onDrag?.invoke(0f, 0f, true)
                dragging = false
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        onTap?.invoke()
        return true
    }

    private companion object {
        val EMOJIS = listOf(
            "😀", "😎", "🥳", "🤩", "😺", "🐶", "🐼", "🦊",
            "🌸", "🍀", "⭐", "🌈", "🍡", "🎈", "✨", "🍭",
            "🍥", "🐣", "🦄", "🍓", "🧸", "🎀", "💫", "🎵",
        )
    }
}
