package person.lancelotgaronne.gstickers.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.BreakIterator

enum class EmojiRotationMode {
    ALL,
    WHITELIST,
    BLACKLIST,
}

enum class OverlayShareTarget(val packageName: String?) {
    AUTO(null),
    SYSTEM(null),
    WECHAT("com.tencent.mm"),
    QQ("com.tencent.mobileqq"),
    TIM("com.tencent.tim"),
}

/** 悬浮窗的全部可配置项。颜色均为 ARGB。 */
data class OverlaySettings(
    val lightBubbleColor: Int = 0xFF000000.toInt(),
    val lightBorderColor: Int = 0x00000000,
    val darkBubbleColor: Int = 0xFFFFFFFF.toInt(),
    val darkBorderColor: Int = 0x00000000,
    val bubbleOpacity: Float = 1f,
    val hiddenOpacity: Float = 0.5f,
    val popupFollowsBubble: Boolean = true,
    val popupBackgroundColor: Int = 0xFF202124.toInt(),
    val gridColumns: Int = 2,
    val emojiMode: EmojiRotationMode = EmojiRotationMode.ALL,
    val emojiInput: String = "",
    val shareTarget: OverlayShareTarget = OverlayShareTarget.AUTO,
) {
    fun bubbleColor(darkMode: Boolean): Int = if (darkMode) darkBubbleColor else lightBubbleColor

    fun borderColor(darkMode: Boolean): Int = if (darkMode) darkBorderColor else lightBorderColor

    fun popupColor(darkMode: Boolean): Int =
        if (popupFollowsBubble) bubbleColor(darkMode) else popupBackgroundColor

    fun resolvedEmojis(): List<String> = EmojiCatalog.resolve(emojiMode, emojiInput)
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

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<OverlaySettings> = _settings.asStateFlow()

    fun update(transform: (OverlaySettings) -> OverlaySettings) {
        val next = transform(_settings.value).normalized()
        _settings.value = next
        prefs.edit()
            .putInt(KEY_LIGHT_BUBBLE, next.lightBubbleColor)
            .putInt(KEY_LIGHT_BORDER, next.lightBorderColor)
            .putInt(KEY_DARK_BUBBLE, next.darkBubbleColor)
            .putInt(KEY_DARK_BORDER, next.darkBorderColor)
            .putFloat(KEY_BUBBLE_OPACITY, next.bubbleOpacity)
            .putFloat(KEY_HIDDEN_OPACITY, next.hiddenOpacity)
            .putBoolean(KEY_POPUP_FOLLOWS, next.popupFollowsBubble)
            .putInt(KEY_POPUP_COLOR, next.popupBackgroundColor)
            .putInt(KEY_GRID_COLUMNS, next.gridColumns)
            .putString(KEY_EMOJI_MODE, next.emojiMode.name)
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

        return OverlaySettings(
            lightBubbleColor = prefs.getInt(KEY_LIGHT_BUBBLE, defaults.lightBubbleColor),
            lightBorderColor = prefs.getInt(KEY_LIGHT_BORDER, defaults.lightBorderColor),
            darkBubbleColor = prefs.getInt(KEY_DARK_BUBBLE, defaults.darkBubbleColor),
            darkBorderColor = prefs.getInt(KEY_DARK_BORDER, defaults.darkBorderColor),
            bubbleOpacity = prefs.getFloat(KEY_BUBBLE_OPACITY, defaults.bubbleOpacity),
            hiddenOpacity = prefs.getFloat(KEY_HIDDEN_OPACITY, defaults.hiddenOpacity),
            popupFollowsBubble = prefs.getBoolean(KEY_POPUP_FOLLOWS, defaults.popupFollowsBubble),
            popupBackgroundColor = prefs.getInt(KEY_POPUP_COLOR, defaults.popupBackgroundColor),
            gridColumns = prefs.getInt(KEY_GRID_COLUMNS, defaults.gridColumns),
            emojiMode = prefs.getString(KEY_EMOJI_MODE, null)
                ?.let { runCatching { EmojiRotationMode.valueOf(it) }.getOrNull() }
                ?: defaults.emojiMode,
            emojiInput = prefs.getString(KEY_EMOJI_INPUT, defaults.emojiInput).orEmpty(),
            shareTarget = shareTarget,
        ).normalized()
    }

    private fun OverlaySettings.normalized(): OverlaySettings = copy(
        bubbleOpacity = bubbleOpacity.coerceIn(0.05f, 1f),
        hiddenOpacity = hiddenOpacity.coerceIn(0f, 1f),
        gridColumns = gridColumns.coerceIn(2, 6),
    )

    private companion object {
        const val PREFS_NAME = "overlay_settings"
        const val KEY_LIGHT_BUBBLE = "light_bubble_color"
        const val KEY_LIGHT_BORDER = "light_border_color"
        const val KEY_DARK_BUBBLE = "dark_bubble_color"
        const val KEY_DARK_BORDER = "dark_border_color"
        const val KEY_BUBBLE_OPACITY = "bubble_opacity"
        const val KEY_HIDDEN_OPACITY = "hidden_opacity"
        const val KEY_POPUP_FOLLOWS = "popup_follows_bubble"
        const val KEY_POPUP_COLOR = "popup_background_color"
        const val KEY_GRID_COLUMNS = "grid_columns"
        const val KEY_EMOJI_MODE = "emoji_mode"
        const val KEY_EMOJI_INPUT = "emoji_input"
        const val KEY_SHARE_TARGET = "share_target"
        const val KEY_SHARE_MODE_VERSION = "share_mode_version"
    }
}
