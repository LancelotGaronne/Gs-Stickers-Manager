package person.lancelotgaronne.gstickers.overlay

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import java.io.File
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/** 径向菜单中的一个条目：表情包或表情。 */
data class RadialEntry(
    val id: String,
    val label: String,
    val staticFile: File? = null,
    val animatedFile: File? = null,
    val fallbackFile: File? = null,
    val colorSeed: String = id,
    val packId: String? = null,
    val sticker: person.lancelotgaronne.gstickers.data.Sticker? = null,
)

/**
 * 以气泡为圆心的径向菜单：
 * - 拖动旋转（角度跟随手指）；
 * - 距屏幕边缘越近越透明，完全出屏不绘制；
 * - 表情包/表情图标按需解码，只缓存可见项（LRU）。
 */
class RadialMenuView(
    context: Context,
    private val centerX: Float,
    private val centerY: Float,
    entries: List<RadialEntry>,
    private var title: String? = null,
    private val onDismiss: () -> Unit,
    private val onEntryClick: (RadialEntry) -> Unit,
) : View(context) {

    private var entries: List<RadialEntry> = entries
    private var rotationDeg = 0f
    private var fullRing = true
    private var radiusPx = 0f
    private var stepDeg = 0f
    private var hasAnimated = false

    private val density = resources.displayMetrics.density
    private val itemSizePx = 62f * density
    private val fadePx = 56f * density
    private val minRadiusPx = 148f * density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private val scrimPaint = Paint().apply { color = 0x66101014 }
    private val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xF2FFFFFF.toInt() }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        color = 0x40FFFFFF
    }
    private val letterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        textAlign = Paint.Align.CENTER
        textSize = 16f * density
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        setShadowLayer(4f * density, 0f, 1f * density, 0x99000000.toInt())
    }

    private val circlePath = Path()
    private val drawableCache = object : LruCache<String, Drawable>(16) {
        override fun entryRemoved(evicted: Boolean, key: String, oldValue: Drawable, newValue: Drawable?) {
            if (oldValue is AnimatedImageDrawable) {
                oldValue.stop()
            }
        }
    }

    private var lastAngle = 0f
    private var downX = 0f
    private var downY = 0f
    private var dragging = false
    private var placed: List<Placed> = emptyList()

    private data class Placed(
        val entry: RadialEntry,
        val x: Float,
        val y: Float,
        val alpha: Float,
    )

    init {
        isClickable = true
        setLayerType(LAYER_TYPE_HARDWARE, null)
    }

    fun setEntries(newEntries: List<RadialEntry>, newTitle: String?) {
        entries = newEntries
        title = newTitle
        rotationDeg = 0f
        drawableCache.evictAll()
        hasAnimated = false
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(scrimPaint.color)

        val n = entries.size
        if (n == 0) {
            drawTitle(canvas)
            return
        }

        val spacing = itemSizePx * 1.12f
        val neededRadius = n * spacing / (2f * Math.PI.toFloat())
        val maxRadius = min(width, height) * 0.44f
        radiusPx = neededRadius.coerceIn(minRadiusPx, maxRadius)
        fullRing = neededRadius <= maxRadius
        stepDeg = if (fullRing) {
            360f / n
        } else {
            Math.toDegrees((spacing / radiusPx).toDouble()).toFloat()
        }

        val items = layoutItems()
        placed = items
        items.forEach { drawItem(canvas, it) }

        drawTitle(canvas)

        if (hasAnimated) {
            postInvalidateOnAnimation()
        }
    }

    private fun drawTitle(canvas: Canvas) {
        val text = title ?: return
        canvas.drawText(text, width / 2f, 42f * density, titlePaint)
    }

    private fun layoutItems(): List<Placed> {
        val result = ArrayList<Placed>(entries.size)
        val n = entries.size
        if (n == 0 || width == 0 || height == 0) return result

        entries.forEachIndexed { index, entry ->
            val angleDeg = rotationDeg + index * (if (fullRing) 360f / n else stepDeg)
            if (!fullRing) {
                // 大表情包只绘制前方可见弧段，旋转时像转盘一样进出。
                val delta = normalizeDelta(angleDeg - FRONT_DEG)
                if (abs(delta) > WINDOW_HALF_DEG) return@forEachIndexed
            }

            val angle = Math.toRadians(angleDeg.toDouble())
            val x = centerX + radiusPx * cos(angle).toFloat()
            val y = centerY + radiusPx * sin(angle).toFloat()

            val edgeDistance = minOf(x, y, width - x, height - y)
            if (edgeDistance <= itemSizePx * 0.15f) return@forEachIndexed
            val alpha = (edgeDistance / fadePx).coerceIn(0f, 1f)
            if (alpha <= 0.02f) return@forEachIndexed

            result += Placed(entry, x, y, alpha)
        }
        return result
    }

    private fun drawItem(canvas: Canvas, item: Placed) {
        val half = itemSizePx / 2f
        val left = item.x - half
        val top = item.y - half
        val right = item.x + half
        val bottom = item.y + half

        val save = canvas.saveLayerAlpha(
            RectF(left, top, right, bottom),
            (item.alpha * 255).toInt().coerceIn(0, 255),
        )

        circlePath.reset()
        circlePath.addCircle(item.x, item.y, half, Path.Direction.CW)

        val drawable = drawableFor(item.entry)
        if (drawable != null) {
            canvas.save()
            canvas.clipPath(circlePath)
            circlePaint.color = 0xFF1F1F26.toInt()
            canvas.drawCircle(item.x, item.y, half, circlePaint)
            drawable.setBounds(
                (item.x - half).toInt(),
                (item.y - half).toInt(),
                (item.x + half).toInt(),
                (item.y + half).toInt(),
            )
            drawable.draw(canvas)
            canvas.restore()
        } else {
            val color = colorForSeed(item.entry.colorSeed)
            circlePaint.color = color
            canvas.drawCircle(item.x, item.y, half, circlePaint)
            letterPaint.textSize = half * 1.05f
            val letter = initialOf(item.entry.label)
            val metrics = letterPaint.fontMetrics
            val baseline = item.y - (metrics.ascent + metrics.descent) / 2f
            canvas.drawText(letter, item.x, baseline, letterPaint)
        }

        canvas.drawCircle(item.x, item.y, half, borderPaint)
        canvas.restoreToCount(save)
    }

    private fun drawableFor(entry: RadialEntry): Drawable? {
        drawableCache.get(entry.id)?.let { return it }

        val drawable: Drawable? = try {
            val animated = entry.animatedFile
            if (animated != null && animated.isFile && animated.length() > 0L) {
                val decoded = ImageDecoder.decodeDrawable(ImageDecoder.createSource(animated))
                if (decoded is AnimatedImageDrawable) {
                    decoded.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                    decoded.start()
                    hasAnimated = true
                }
                decoded
            } else {
                val file = sequenceOf(entry.staticFile, entry.fallbackFile)
                    .filterNotNull()
                    .firstOrNull { it.isFile && it.length() > 0L }
                if (file == null) {
                    null
                } else {
                    val bitmap = decodeSampled(file, itemSizePx.toInt())
                    if (bitmap == null) null else BitmapDrawable(resources, bitmap)
                }
            }
        } catch (e: Exception) {
            null
        }

        if (drawable != null) {
            drawableCache.put(entry.id, drawable)
        }
        return drawable
    }

    private fun decodeSampled(file: File, targetPx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= targetPx) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(file.absolutePath, options)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                lastAngle = angleOf(event.x, event.y)
                dragging = false
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (!dragging && hypot(event.x - downX, event.y - downY) > touchSlop) {
                    dragging = true
                }
                if (dragging) {
                    val current = angleOf(event.x, event.y)
                    rotationDeg += normalizeDelta(current - lastAngle)
                    lastAngle = current
                    invalidate()
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                if (!dragging) {
                    val hit = hitTest(event.x, event.y)
                    if (hit != null) onEntryClick(hit.entry) else onDismiss()
                }
                dragging = false
                performClick()
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                dragging = false
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun hitTest(x: Float, y: Float): Placed? {
        val items = if (placed.isEmpty()) layoutItems() else placed
        return items
            .filter { it.alpha > 0.25f }
            .minByOrNull { hypot(it.x - x, it.y - y) }
            ?.takeIf { hypot(it.x - x, it.y - y) <= itemSizePx * 0.62f }
    }

    private fun angleOf(x: Float, y: Float): Float =
        Math.toDegrees(atan2((y - centerY).toDouble(), (x - centerX).toDouble())).toFloat()

    private fun normalizeDelta(value: Float): Float {
        var result = value
        while (result > 180f) result -= 360f
        while (result < -180f) result += 360f
        return result
    }

    private fun initialOf(name: String): String {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return "?"
        return String(Character.toChars(trimmed.codePointAt(0))).uppercase()
    }

    private fun colorForSeed(seed: String): Int =
        COLORS[(seed.hashCode() and Int.MAX_VALUE) % COLORS.size]

    override fun onDetachedFromWindow() {
        drawableCache.evictAll()
        hasAnimated = false
        super.onDetachedFromWindow()
    }

    private companion object {
        const val FRONT_DEG = 90f
        const val WINDOW_HALF_DEG = 78f

        val COLORS = intArrayOf(
            0xFF6C5CE7.toInt(),
            0xFF00A8A8.toInt(),
            0xFFE17055.toInt(),
            0xFFD63031.toInt(),
            0xFF0984E3.toInt(),
            0xFF6D4C41.toInt(),
            0xFF8E44AD.toInt(),
            0xFF2E7D32.toInt(),
            0xFFC2185B.toInt(),
            0xFF455A64.toInt(),
        )
    }
}
