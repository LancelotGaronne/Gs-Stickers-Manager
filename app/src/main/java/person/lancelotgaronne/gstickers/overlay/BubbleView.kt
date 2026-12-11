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
 * 贴边悬浮气泡：圆形、可配置背景/边框颜色，emoji 由服务轮播。
 */
class BubbleView(context: Context) : View(context) {

    var onTap: (() -> Unit)? = null
    var onDrag: ((dx: Float, dy: Float, finished: Boolean) -> Unit)? = null
    var onTouchDown: (() -> Unit)? = null

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
        color = Color.TRANSPARENT
    }
    private val emojiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT
    }

    private var emoji = "😀"
    private var downRawX = 0f
    private var downRawY = 0f
    private var lastRawX = 0f
    private var lastRawY = 0f
    private var dragging = false

    init {
        isClickable = true
        contentDescription = "悬浮窗按钮，点击打开表情窗口"
    }

    fun setAppearance(backgroundColor: Int, borderColor: Int) {
        backgroundPaint.color = backgroundColor
        borderPaint.color = borderColor
        invalidate()
    }

    fun setEmoji(value: String) {
        if (value.isBlank() || value == emoji) return
        emoji = value
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val centerX = width / 2f
        val centerY = height / 2f
        val radius = min(width, height) / 2f - borderPaint.strokeWidth

        canvas.drawCircle(centerX, centerY, radius, backgroundPaint)
        if (Color.alpha(borderPaint.color) > 0) {
            canvas.drawCircle(centerX, centerY, radius, borderPaint)
        }

        emojiPaint.textSize = radius * 1.15f
        val metrics = emojiPaint.fontMetrics
        val baseline = centerY - (metrics.ascent + metrics.descent) / 2f
        canvas.drawText(emoji, centerX, baseline, emojiPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                onTouchDown?.invoke()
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
}
