package person.lancelotgaronne.gstickers.data

import android.content.Context
import android.content.res.Configuration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.BreakIterator
import kotlin.math.roundToInt
import kotlin.random.Random

enum class EmojiRotationMode {
    ALL,
    WHITELIST,
    BLACKLIST,
}

/** Emoji 切换顺序。 */
enum class EmojiPlayOrder {
    RANDOM,
    FORWARD,
    REVERSE,
}

enum class OverlayShareTarget(val packageName: String?) {
    AUTO(null),
    SYSTEM(null),
    WECHAT("com.tencent.mm"),
    QQ("com.tencent.mobileqq"),
    TIM("com.tencent.tim"),
}

/**
 * 悬浮窗的全部可配置项。
 *
 * 颜色仅保存 RGB（`0xRRGGBB`），透明度由独立的 opacity（0..1）控制；
 * 需要绘制时通过 [resolvedBubbleColor] / [resolvedBorderColor] /
 * [resolvedPopupColor] 合成为 ARGB。
 */
data class OverlaySettings(
    val bubbleColor: Int = 0xFF000000.toInt(),
    val bubbleColorOpacity: Float = 1f,
    val borderColor: Int = 0xFF000000.toInt(),
    val borderColorOpacity: Float = 0f,
    val hiddenOpacity: Float = 0.5f,
    val popupFollowsBubble: Boolean = true,
    val popupColor: Int = 0xFF202124.toInt(),
    val popupColorOpacity: Float = 1f,
    val gridColumns: Int = 2,
    val emojiMode: EmojiRotationMode = EmojiRotationMode.ALL,
    val emojiOrder: EmojiPlayOrder = EmojiPlayOrder.RANDOM,
    val emojiInput: String = "",
    val shareTarget: OverlayShareTarget = OverlayShareTarget.AUTO,
) {
    fun resolvedBubbleColor(): Int = withOpacity(bubbleColor, bubbleColorOpacity)

    fun resolvedBorderColor(): Int = withOpacity(borderColor, borderColorOpacity)

    fun resolvedPopupColor(): Int =
        if (popupFollowsBubble) resolvedBubbleColor() else withOpacity(popupColor, popupColorOpacity)

    fun resolvedEmojis(): List<String> = EmojiCatalog.resolve(emojiMode, emojiInput)

    companion object {
        /** 将 RGB 颜色与 0..1 不透明度合成为 ARGB。 */
        fun withOpacity(rgb: Int, opacity: Float): Int {
            val alpha = (opacity.coerceIn(0f, 1f) * 255f).roundToInt()
            return (alpha shl 24) or (rgb and 0xFFFFFF)
        }
    }
}

/** Emoji 轮播下标计算，抽成纯逻辑便于测试。 */
object EmojiRotation {

    fun initialIndex(size: Int, order: EmojiPlayOrder, random: Random = Random.Default): Int =
        when {
            size <= 0 -> 0
            order == EmojiPlayOrder.RANDOM -> random.nextInt(size)
            else -> 0
        }

    /**
     * 计算下一个 emoji 下标。随机模式会在除当前项以外的所有项中等概率选取，
     * 避免连续两次出现同一个 emoji。
     */
    fun nextIndex(
        current: Int,
        size: Int,
        order: EmojiPlayOrder,
        random: Random = Random.Default,
    ): Int {
        if (size <= 0) return 0
        if (size == 1) return 0
        val safe = current.mod(size)
        return when (order) {
            EmojiPlayOrder.FORWARD -> (safe + 1) % size
            EmojiPlayOrder.REVERSE -> (safe - 1 + size) % size
            EmojiPlayOrder.RANDOM -> (safe + 1 + random.nextInt(size - 1)) % size
        }
    }
}

object EmojiCatalog {

    val DEFAULT: List<String> = listOf(
        "😀", "😄", "😁", "😎", "😺", "🐶", "🐼", "🦊",
        "🌸", "🍀", "⭐", "🌈", "🍡", "🎈", "✨", "🍭",
        "🍥", "🐣", "🦄", "🍓", "🎀", "💫", "🎵",
    )

    /** 按字素簇拆分用户输入，支持 ZWJ 组合与变体选择符。 */
    fun parseInput(input: String): List<String> {
        if (input.isBlank()) return emptyList()

        val iterator = BreakIterator.getCharacterInstance()
        iterator.setText(input)
        val result = LinkedHashSet<String>()

        var start = iterator.first()
        var end = iterator.next()
        while (end != BreakIterator.DONE) {
            val cluster = input.substring(start, end)
            if (cluster.isNotBlank() && cluster.none { it.isWhitespace() || it.isISOControl() } &&
                containsEmoji(cluster)
            ) {
                result += cluster
            }
            start = end
            end = iterator.next()
        }
        return result.toList()
    }

    private fun containsEmoji(cluster: String): Boolean {
        var index = 0
        while (index < cluster.length) {
            val codePoint = cluster.codePointAt(index)
            val emojiLike = codePoint in 0x1F000..0x1FAFF ||
                codePoint in 0x2600..0x27BF ||
                codePoint in 0x2B00..0x2BFF ||
                codePoint in 0x1F1E6..0x1F1FF ||
                codePoint == 0xFE0F ||
                codePoint == 0x20E3 ||
                codePoint == 0x200D ||
                Character.getType(codePoint) == Character.OTHER_SYMBOL.toInt()
            if (emojiLike) return true
            index += Character.charCount(codePoint)
        }
        return false
    }

    fun resolve(mode: EmojiRotationMode, input: String): List<String> {
        val custom = parseInput(input)
        return when (mode) {
            EmojiRotationMode.ALL -> DEFAULT
            EmojiRotationMode.WHITELIST -> custom.ifEmpty { DEFAULT }
            EmojiRotationMode.BLACKLIST -> DEFAULT.filterNot { it in custom }.ifEmpty { DEFAULT }
        }
    }
}

/** 悬浮窗设置存储，供设置页与悬浮窗服务共享。 */
class OverlaySettingsStore(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<OverlaySettings> = _settings.asStateFlow()

    fun update(transform: (OverlaySettings) -> OverlaySettings) {
        val next = transform(_settings.value).normalized()
        _settings.value = next
        prefs.edit()
            .putInt(KEY_COLOR_MODEL_VERSION, 1)
            .putInt(KEY_BUBBLE_COLOR, next.bubbleColor)
            .putFloat(KEY_BUBBLE_COLOR_OPACITY, next.bubbleColorOpacity)
            .putInt(KEY_BORDER_COLOR, next.borderColor)
            .putFloat(KEY_BORDER_COLOR_OPACITY, next.borderColorOpacity)
            .putFloat(KEY_HIDDEN_OPACITY, next.hiddenOpacity)
            .putBoolean(KEY_POPUP_FOLLOWS, next.popupFollowsBubble)
            .putInt(KEY_POPUP_COLOR, next.popupColor)
            .putFloat(KEY_POPUP_COLOR_OPACITY, next.popupColorOpacity)
            .putInt(KEY_GRID_COLUMNS, next.gridColumns)
            .putString(KEY_EMOJI_MODE, next.emojiMode.name)
            .putString(KEY_EMOJI_ORDER, next.emojiOrder.name)
            .putString(KEY_EMOJI_INPUT, next.emojiInput)
            .putString(KEY_SHARE_TARGET, next.shareTarget.name)
            .putInt(KEY_SHARE_MODE_VERSION, 1)
            .apply()
    }

    fun reset() {
        _settings.value = OverlaySettings()
        prefs.edit().clear().apply()
    }

    private fun load(): OverlaySettings {
        val defaults = OverlaySettings()
        // 0.0.3 及更早版本默认存的是 SYSTEM；升级到 0.0.4 时默认切到 AUTO。
        val hasShareModeVersion = prefs.contains(KEY_SHARE_MODE_VERSION)
        val storedTarget = prefs.getString(KEY_SHARE_TARGET, null)
            ?.let { runCatching { OverlayShareTarget.valueOf(it) }.getOrNull() }
            ?: defaults.shareTarget
        val shareTarget = if (hasShareModeVersion) storedTarget else OverlayShareTarget.AUTO
        if (!hasShareModeVersion) {
            prefs.edit()
                .putString(KEY_SHARE_TARGET, OverlayShareTarget.AUTO.name)
                .putInt(KEY_SHARE_MODE_VERSION, 1)
                .apply()
        }

        // 0.0.6.1 及更早版本按浅色/深色分别保存 ARGB 颜色；升级后合并为
        // 「RGB 颜色 + 独立不透明度」模型，首次读取时按当前主题迁移一次。
        if (!prefs.contains(KEY_COLOR_MODEL_VERSION)) {
            migrateLegacyColors(defaults)
        }

        return OverlaySettings(
            bubbleColor = prefs.getInt(KEY_BUBBLE_COLOR, defaults.bubbleColor),
            bubbleColorOpacity = prefs.getFloat(KEY_BUBBLE_COLOR_OPACITY, defaults.bubbleColorOpacity),
            borderColor = prefs.getInt(KEY_BORDER_COLOR, defaults.borderColor),
            borderColorOpacity = prefs.getFloat(KEY_BORDER_COLOR_OPACITY, defaults.borderColorOpacity),
            hiddenOpacity = prefs.getFloat(KEY_HIDDEN_OPACITY, defaults.hiddenOpacity),
            popupFollowsBubble = prefs.getBoolean(KEY_POPUP_FOLLOWS, defaults.popupFollowsBubble),
            popupColor = prefs.getInt(KEY_POPUP_COLOR, defaults.popupColor),
            popupColorOpacity = prefs.getFloat(KEY_POPUP_COLOR_OPACITY, defaults.popupColorOpacity),
            gridColumns = prefs.getInt(KEY_GRID_COLUMNS, defaults.gridColumns),
            emojiMode = prefs.getString(KEY_EMOJI_MODE, null)
                ?.let { runCatching { EmojiRotationMode.valueOf(it) }.getOrNull() }
                ?: defaults.emojiMode,
            emojiOrder = prefs.getString(KEY_EMOJI_ORDER, null)
                ?.let { runCatching { EmojiPlayOrder.valueOf(it) }.getOrNull() }
                ?: defaults.emojiOrder,
            emojiInput = prefs.getString(KEY_EMOJI_INPUT, defaults.emojiInput).orEmpty(),
            shareTarget = shareTarget,
        ).normalized()
    }

    private fun migrateLegacyColors(defaults: OverlaySettings) {
        val hasLegacyColors = prefs.contains(LEGACY_LIGHT_BUBBLE) ||
            prefs.contains(LEGACY_DARK_BUBBLE) ||
            prefs.contains(LEGACY_LIGHT_BORDER) ||
            prefs.contains(LEGACY_DARK_BORDER) ||
            prefs.contains(LEGACY_POPUP_COLOR) ||
            prefs.contains(LEGACY_BUBBLE_OPACITY)
        if (!hasLegacyColors) {
            // 全新安装或恢复默认设置：直接使用新模型默认值。
            prefs.edit().putInt(KEY_COLOR_MODEL_VERSION, 1).apply()
            return
        }

        val dark = (appContext.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val legacyBubble = prefs.getInt(
            if (dark) LEGACY_DARK_BUBBLE else LEGACY_LIGHT_BUBBLE,
            if (dark) 0xFFFFFFFF.toInt() else defaults.bubbleColor,
        )
        val legacyBorder = prefs.getInt(
            if (dark) LEGACY_DARK_BORDER else LEGACY_LIGHT_BORDER,
            0,
        )
        val legacyPopup = prefs.getInt(LEGACY_POPUP_COLOR, defaults.popupColor)
        val legacyBubbleOpacity = prefs.getFloat(LEGACY_BUBBLE_OPACITY, defaults.bubbleColorOpacity)

        prefs.edit()
            .putInt(KEY_BUBBLE_COLOR, legacyBubble and 0xFFFFFF)
            .putFloat(KEY_BUBBLE_COLOR_OPACITY, legacyBubbleOpacity.coerceIn(0f, 1f))
            .putInt(KEY_BORDER_COLOR, legacyBorder and 0xFFFFFF)
            .putFloat(KEY_BORDER_COLOR_OPACITY, ((legacyBorder ushr 24) and 0xFF) / 255f)
            .putInt(KEY_POPUP_COLOR, legacyPopup and 0xFFFFFF)
            .putFloat(KEY_POPUP_COLOR_OPACITY, ((legacyPopup ushr 24) and 0xFF) / 255f)
            .putInt(KEY_COLOR_MODEL_VERSION, 1)
            .apply()
    }

    private fun OverlaySettings.normalized(): OverlaySettings = copy(
        bubbleColor = bubbleColor and 0xFFFFFF,
        bubbleColorOpacity = bubbleColorOpacity.coerceIn(0f, 1f),
        borderColor = borderColor and 0xFFFFFF,
        borderColorOpacity = borderColorOpacity.coerceIn(0f, 1f),
        hiddenOpacity = hiddenOpacity.coerceIn(0f, 1f),
        popupColor = popupColor and 0xFFFFFF,
        popupColorOpacity = popupColorOpacity.coerceIn(0f, 1f),
        gridColumns = gridColumns.coerceIn(2, 6),
    )

    private companion object {
        const val PREFS_NAME = "overlay_settings"
        const val KEY_COLOR_MODEL_VERSION = "color_model_version"
        const val KEY_BUBBLE_COLOR = "bubble_color"
        const val KEY_BUBBLE_COLOR_OPACITY = "bubble_color_opacity"
        const val KEY_BORDER_COLOR = "border_color"
        const val KEY_BORDER_COLOR_OPACITY = "border_color_opacity"
        const val KEY_HIDDEN_OPACITY = "hidden_opacity"
        const val KEY_POPUP_FOLLOWS = "popup_follows_bubble"
        const val KEY_POPUP_COLOR = "popup_color"
        const val KEY_POPUP_COLOR_OPACITY = "popup_color_opacity"
        const val KEY_GRID_COLUMNS = "grid_columns"
        const val KEY_EMOJI_MODE = "emoji_mode"
        const val KEY_EMOJI_ORDER = "emoji_play_order"
        const val KEY_EMOJI_INPUT = "emoji_input"
        const val KEY_SHARE_TARGET = "share_target"
        const val KEY_SHARE_MODE_VERSION = "share_mode_version"

        // 0.0.6.1 及更早版本使用的旧颜色键
        const val LEGACY_LIGHT_BUBBLE = "light_bubble_color"
        const val LEGACY_LIGHT_BORDER = "light_border_color"
        const val LEGACY_DARK_BUBBLE = "dark_bubble_color"
        const val LEGACY_DARK_BORDER = "dark_border_color"
        const val LEGACY_BUBBLE_OPACITY = "bubble_opacity"
        const val LEGACY_POPUP_COLOR = "popup_background_color"
    }
}
