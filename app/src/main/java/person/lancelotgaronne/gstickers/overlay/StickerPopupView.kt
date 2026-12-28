package person.lancelotgaronne.gstickers.overlay

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.util.LruCache
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.FrameLayout.LayoutParams as FrameParams
import android.widget.GridView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import android.widget.TextView
import person.lancelotgaronne.gstickers.R
import person.lancelotgaronne.gstickers.data.OverlaySettings
import person.lancelotgaronne.gstickers.data.Sticker
import person.lancelotgaronne.gstickers.data.StickerCaches
import person.lancelotgaronne.gstickers.data.StickerPack
import java.io.File
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.max

/**
 * 悬浮窗点击后显示的正常窗口：表情包网格 → 表情包内表情网格。
 * 不使用遮罩、不改变背景亮度；窗口背景色来自设置。
 */
class StickerPopupView(
    context: Context,
    private val packs: List<StickerPack>,
    private val caches: StickerCaches,
    private val settings: OverlaySettings,
    popupWidthPx: Int,
    private val onHeaderDrag: (dx: Float, dy: Float, finished: Boolean) -> Unit,
    private val onDismiss: () -> Unit,
    private val onStickerSelected: (packId: String, sticker: Sticker) -> Unit,
) : LinearLayout(context) {

    private val density = resources.displayMetrics.density
    private val paddingPx = dp(12)
    private val spacingPx = dp(8)
    private val gridWidthPx = (popupWidthPx - paddingPx * 2).coerceAtLeast(dp(120))

    private val popupColor = settings.resolvedPopupColor()
    private val darkBackground = Color.luminance(popupColor) < 0.5f
    private val contentColor = if (darkBackground) Color.WHITE else Color.BLACK
    private val itemBackground = if (darkBackground) 0x33FFFFFF else 0x14000000

    private val adapter = PopupAdapter()
    private val grid = GridView(context)
    private val backButton: ImageButton
    private val closeButton: ImageButton
    private val titleView: TextView
    private val header: LinearLayout

    private var inPack = false
    private var headerDragging = false
    private var headerDownX = 0f
    private var headerDownY = 0f
    private var headerLastX = 0f
    private var headerLastY = 0f
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val longPressRunnable = Runnable {
        headerDragging = true
        header.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }

    init {
        orientation = VERTICAL
        background = rounded(popupColor, dp(20).toFloat())
        setPadding(paddingPx, dp(6), paddingPx, paddingPx)

        header = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(48))
        }

        // 长按顶部标题区域后拖动整个悬浮窗口；默认打开位置仍由服务计算。
        header.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    headerDragging = false
                    headerDownX = event.rawX
                    headerDownY = event.rawY
                    headerLastX = event.rawX
                    headerLastY = event.rawY
                    header.removeCallbacks(longPressRunnable)
                    header.postDelayed(
                        longPressRunnable,
                        ViewConfiguration.getLongPressTimeout().toLong(),
                    )
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    if (headerDragging) {
                        val dx = event.rawX - headerLastX
                        val dy = event.rawY - headerLastY
                        headerLastX = event.rawX
                        headerLastY = event.rawY
                        onHeaderDrag(dx, dy, false)
                    } else {
                        if (hypot(event.rawX - headerDownX, event.rawY - headerDownY) > touchSlop) {
                            header.removeCallbacks(longPressRunnable)
                        }
                        headerLastX = event.rawX
                        headerLastY = event.rawY
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    header.removeCallbacks(longPressRunnable)
                    if (headerDragging) {
                        headerDragging = false
                        onHeaderDrag(0f, 0f, true)
                    }
                    true
                }

                MotionEvent.ACTION_CANCEL -> {
                    header.removeCallbacks(longPressRunnable)
                    if (headerDragging) {
                        headerDragging = false
                        onHeaderDrag(0f, 0f, true)
                    }
                    true
                }

                else -> true
            }
        }

        backButton = iconButton(R.drawable.ic_overlay_back, context.getString(R.string.action_back))
        backButton.visibility = View.GONE
        backButton.setOnClickListener {
            if (inPack) showPacks() else onDismiss()
        }

        titleView = TextView(context).apply {
            setTextColor(contentColor)
            textSize = 17f
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(dp(4), 0, dp(4), 0)
        }

        closeButton = iconButton(R.drawable.ic_overlay_close, context.getString(R.string.action_close))
        closeButton.setOnClickListener { onDismiss() }

        header.addView(backButton)
        header.addView(titleView)
        header.addView(closeButton)
        addView(header)

        addView(
            View(context).apply {
                setBackgroundColor((contentColor and 0x00FFFFFF) or (0x22 shl 24))
                layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(1))
            },
        )

        grid.apply {
            numColumns = PACK_COLUMNS
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            horizontalSpacing = spacingPx
            verticalSpacing = spacingPx
            clipToPadding = false
            setPadding(0, dp(10), 0, 0)
            setSelector(ColorDrawable(Color.TRANSPARENT))
            adapter = this@StickerPopupView.adapter
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
        }
        grid.setOnItemClickListener { _, _, position, _ ->
            when (val item = adapter.items.getOrNull(position)) {
                is PopupItem.PackItem -> showPack(item.pack)
                is PopupItem.StickerItem -> onStickerSelected(item.packId, item.sticker)
                null -> Unit
            }
        }
        addView(grid)

        showPacks()
    }

    fun showPacks() {
        inPack = false
        backButton.visibility = View.GONE
        titleView.text = context.getString(R.string.overlay_choose_pack)
        updateColumns(PACK_COLUMNS)
        adapter.setItems(packs.map { PopupItem.PackItem(it) })
    }

    fun showPack(pack: StickerPack) {
        if (pack.stickers.isEmpty()) return
        inPack = true
        backButton.visibility = View.VISIBLE
        titleView.text = pack.name
        updateColumns(settings.gridColumns)
        adapter.setItems(pack.stickers.map { PopupItem.StickerItem(pack.id, it) })
    }

    private fun updateColumns(columns: Int) {
        val count = columns.coerceIn(2, 6)
        val gaps = spacingPx * (count - 1)
        val itemSize = ((gridWidthPx - gaps) / count).coerceAtLeast(dp(56))
        grid.numColumns = count
        grid.horizontalSpacing = spacingPx
        adapter.setItemSize(itemSize)
        adapter.notifyDataSetChanged()
    }

    private fun iconButton(drawableRes: Int, description: String): ImageButton =
        ImageButton(context).apply {
            setBackgroundColor(Color.TRANSPARENT)
            setImageResource(drawableRes)
            setColorFilter(contentColor)
            scaleType = ImageView.ScaleType.CENTER
            contentDescription = description
            layoutParams = LayoutParams(dp(40), dp(40))
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }

    private fun rounded(color: Int, radius: Float): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius
        }

    private fun dp(value: Int): Int = (value * density).toInt()

    private sealed interface PopupItem {
        data class PackItem(val pack: StickerPack) : PopupItem
        data class StickerItem(val packId: String, val sticker: Sticker) : PopupItem
    }

    private inner class PopupAdapter : BaseAdapter() {

        var items: List<PopupItem> = emptyList()
            private set
        private var itemSize = dp(96)
        private val bitmapCache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
        }

        fun setItems(value: List<PopupItem>) {
            items = value
            notifyDataSetChanged()
        }

        fun setItemSize(value: Int) {
            itemSize = value
        }

        override fun getCount(): Int = items.size

        override fun getItem(position: Int): PopupItem = items[position]

        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val holder = (convertView?.tag as? Holder) ?: createHolder()
            val view = holder.root
            view.tag = holder

            val item = items[position]
            holder.imageContainer.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, itemSize)
            holder.image.layoutParams = FrameParams(
                FrameParams.MATCH_PARENT,
                FrameParams.MATCH_PARENT,
            )

            when (item) {
                is PopupItem.PackItem -> bindPack(holder, item.pack)
                is PopupItem.StickerItem -> bindSticker(holder, item.sticker)
            }

            holder.name.text = when (item) {
                is PopupItem.PackItem -> item.pack.name
                is PopupItem.StickerItem -> item.sticker.name
            }
            return view
        }

        private fun createHolder(): Holder {
            val root = LinearLayout(context).apply {
                orientation = VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                layoutParams = AbsListView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
            }
            val imageContainer = FrameLayout(context).apply {
                layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, itemSize)
            }
            val image = ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                layoutParams = FrameParams(
                    FrameParams.MATCH_PARENT,
                    FrameParams.MATCH_PARENT,
                )
                clipToOutline = true
                background = rounded(itemBackground, dp(12).toFloat())
            }
            val letter = TextView(context).apply {
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                textSize = 24f
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                layoutParams = FrameParams(
                    FrameParams.MATCH_PARENT,
                    FrameParams.MATCH_PARENT,
                )
                visibility = View.GONE
            }
            imageContainer.addView(image)
            imageContainer.addView(letter)

            val name = TextView(context).apply {
                gravity = Gravity.CENTER
                setTextColor(contentColor)
                textSize = 11f
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(0, dp(4), 0, 0)
                layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }

            root.addView(imageContainer)
            root.addView(name)
            return Holder(root, imageContainer, image, letter, name)
        }

        private fun bindPack(holder: Holder, pack: StickerPack) {
            val cover = pack.stickerByHash(pack.coverHash)
            val bitmap = cover?.let { loadBitmap(caches.staticFile(it.hash)) }
            if (bitmap != null) {
                holder.image.visibility = View.VISIBLE
                holder.image.setImageBitmap(bitmap)
                holder.letter.visibility = View.GONE
            } else {
                holder.image.visibility = View.GONE
                holder.image.setImageDrawable(null)
                holder.letter.visibility = View.VISIBLE
                holder.letter.text = initialOf(pack.name)
                holder.letter.background = rounded(colorForSeed(pack.id), dp(12).toFloat())
            }
        }

        private fun bindSticker(holder: Holder, sticker: Sticker) {
            val bitmap = loadBitmap(caches.staticFile(sticker.hash))
            if (bitmap != null) {
                holder.image.visibility = View.VISIBLE
                holder.image.setImageBitmap(bitmap)
                holder.letter.visibility = View.GONE
            } else {
                holder.image.visibility = View.GONE
                holder.image.setImageDrawable(null)
                holder.letter.visibility = View.VISIBLE
                holder.letter.text = "…"
                holder.letter.background = rounded(itemBackground, dp(12).toFloat())
            }
        }

        private fun loadBitmap(file: File?): Bitmap? {
            if (file == null || !file.isFile || file.length() <= 0L) return null
            val key = "${file.absolutePath}@$itemSize"
            bitmapCache.get(key)?.let { return it }

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= itemSize) {
                sample *= 2
            }
            val options = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bitmap = BitmapFactory.decodeFile(file.absolutePath, options) ?: return null
            bitmapCache.put(key, bitmap)
            return bitmap
        }

        private fun initialOf(name: String): String {
            val trimmed = name.trim()
            if (trimmed.isEmpty()) return "?"
            return String(Character.toChars(trimmed.codePointAt(0))).uppercase()
        }

        private fun colorForSeed(seed: String): Int =
            COLORS[(seed.hashCode() and Int.MAX_VALUE) % COLORS.size]
    }

    private data class Holder(
        val root: LinearLayout,
        val imageContainer: FrameLayout,
        val image: ImageView,
        val letter: TextView,
        val name: TextView,
    )

    private companion object {
        const val PACK_COLUMNS = 3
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
