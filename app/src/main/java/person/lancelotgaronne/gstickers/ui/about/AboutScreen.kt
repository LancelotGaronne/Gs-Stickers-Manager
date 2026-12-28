package person.lancelotgaronne.gstickers.ui.about

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import person.lancelotgaronne.gstickers.BuildConfig
import person.lancelotgaronne.gstickers.GStickersApp
import person.lancelotgaronne.gstickers.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import person.lancelotgaronne.gstickers.data.EmojiPlayOrder
import person.lancelotgaronne.gstickers.data.EmojiRotationMode
import person.lancelotgaronne.gstickers.data.ForegroundAppDetector
import person.lancelotgaronne.gstickers.data.OverlayShareTarget
import person.lancelotgaronne.gstickers.data.OverlaySettings
import person.lancelotgaronne.gstickers.ui.common.ColorPickerDialog
import person.lancelotgaronne.gstickers.ui.common.ConfirmDialog
import person.lancelotgaronne.gstickers.ui.common.LetterAvatar
import person.lancelotgaronne.gstickers.ui.common.formatFileSize
import person.lancelotgaronne.gstickers.ui.licenses.ReferencesActivity
import java.util.Locale
import kotlin.math.roundToInt

private const val REPO_URL = "https://github.com/LancelotGaronne/Gs-Stickers-Manager"

private enum class ColorField {
    BUBBLE,
    BORDER,
    POPUP,
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AboutScreen(app: GStickersApp, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val settings by app.overlaySettings.settings.collectAsStateWithLifecycle()
    var editingColor by remember { mutableStateOf<ColorField?>(null) }
    var showClearCache by remember { mutableStateOf(false) }
    var cacheSize by remember { mutableStateOf<Long?>(null) }
    var cacheRefresh by remember { mutableIntStateOf(0) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) cacheRefresh++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(cacheRefresh) {
        cacheSize = withContext(Dispatchers.IO) { app.caches.cacheSizeBytes() }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // 1. 图标、名称、版本、简介
        LetterAvatar(
            name = stringResource(R.string.app_name),
            id = "about",
            size = 72.dp,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineSmall,
        )
        Text(
            text = stringResource(R.string.about_version, BuildConfig.VERSION_NAME),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.about_description),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 420.dp),
        )

        // 2. 关于
        Spacer(Modifier.height(24.dp))
        SectionHeader(stringResource(R.string.settings_about))
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(vertical = 4.dp)) {
                AboutRow(
                    icon = { Icon(Icons.Filled.Description, contentDescription = null) },
                    text = stringResource(R.string.about_license),
                )
                AboutRow(
                    icon = { Icon(Icons.Filled.Code, contentDescription = null) },
                    text = stringResource(R.string.about_repo),
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(REPO_URL)))
                        }
                    },
                )
                AboutRow(
                    icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                    text = stringResource(R.string.overlay_settings_title),
                    onClick = {
                        if (!Settings.canDrawOverlays(context)) {
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                        Uri.parse("package:${context.packageName}"),
                                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                )
                            }
                        } else {
                            Toast.makeText(
                                context,
                                R.string.overlay_tile_hint,
                                Toast.LENGTH_LONG,
                            ).show()
                        }
                    },
                )
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                AboutRow(
                    icon = { Icon(Icons.AutoMirrored.Filled.LibraryBooks, contentDescription = null) },
                    text = stringResource(R.string.about_references),
                    subtitle = stringResource(R.string.about_references_summary),
                    trailingIcon = {
                        Icon(
                            imageVector = Icons.Filled.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    onClick = {
                        context.startActivity(Intent(context, ReferencesActivity::class.java))
                    },
                )
            }
        }

        // 3. 设置（按功能分组）
        Spacer(Modifier.height(24.dp))
        SectionHeader(stringResource(R.string.settings_section_title))

        // 外观：三组「RGB 颜色 + 独立不透明度」
        GroupHeader(stringResource(R.string.settings_group_appearance))

        ColorSection(stringResource(R.string.settings_bubble_color)) {
            ColorSetting(
                label = stringResource(R.string.settings_color_rgb),
                color = settings.bubbleColor,
                opacity = settings.bubbleColorOpacity,
                onClick = { editingColor = ColorField.BUBBLE },
            )
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            OpacitySetting(
                label = stringResource(R.string.settings_color_opacity),
                value = settings.bubbleColorOpacity,
                range = 0f..1f,
                onChange = { value ->
                    app.overlaySettings.update { it.copy(bubbleColorOpacity = value) }
                },
            )
        }

        Spacer(Modifier.height(8.dp))
        ColorSection(stringResource(R.string.settings_bubble_border_color)) {
            ColorSetting(
                label = stringResource(R.string.settings_color_rgb),
                color = settings.borderColor,
                opacity = settings.borderColorOpacity,
                onClick = { editingColor = ColorField.BORDER },
            )
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            OpacitySetting(
                label = stringResource(R.string.settings_color_opacity),
                value = settings.borderColorOpacity,
                range = 0f..1f,
                onChange = { value ->
                    app.overlaySettings.update { it.copy(borderColorOpacity = value) }
                },
            )
        }

        Spacer(Modifier.height(8.dp))
        ColorSection(stringResource(R.string.settings_popup_color)) {
            val follows = settings.popupFollowsBubble
            SwitchSetting(
                label = stringResource(R.string.settings_popup_follows),
                checked = follows,
                onCheckedChange = { checked ->
                    app.overlaySettings.update { it.copy(popupFollowsBubble = checked) }
                },
            )
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            ColorSetting(
                label = stringResource(R.string.settings_color_rgb),
                color = if (follows) settings.bubbleColor else settings.popupColor,
                opacity = if (follows) settings.bubbleColorOpacity else settings.popupColorOpacity,
                enabled = !follows,
                onClick = { editingColor = ColorField.POPUP },
            )
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            OpacitySetting(
                label = stringResource(R.string.settings_color_opacity),
                value = if (follows) settings.bubbleColorOpacity else settings.popupColorOpacity,
                range = 0f..1f,
                enabled = !follows,
                onChange = { value ->
                    app.overlaySettings.update { it.copy(popupColorOpacity = value) }
                },
            )
        }

        Spacer(Modifier.height(8.dp))
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            OpacitySetting(
                label = stringResource(R.string.settings_hidden_opacity),
                value = settings.hiddenOpacity,
                range = 0f..1f,
                onChange = { value ->
                    app.overlaySettings.update { it.copy(hiddenOpacity = value) }
                },
            )
        }

        // 窗口
        Spacer(Modifier.height(16.dp))
        GroupHeader(stringResource(R.string.settings_group_window))
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            GridColumnsSetting(
                columns = settings.gridColumns,
                onDecrease = {
                    app.overlaySettings.update {
                        it.copy(gridColumns = (it.gridColumns - 1).coerceAtLeast(2))
                    }
                },
                onIncrease = {
                    app.overlaySettings.update {
                        it.copy(gridColumns = (it.gridColumns + 1).coerceAtMost(6))
                    }
                },
            )
        }

        // 分享
        Spacer(Modifier.height(16.dp))
        GroupHeader(stringResource(R.string.settings_group_share))
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    ShareTargetChip(
                        label = stringResource(R.string.settings_share_auto),
                        selected = settings.shareTarget == OverlayShareTarget.AUTO,
                    ) {
                        app.overlaySettings.update { it.copy(shareTarget = OverlayShareTarget.AUTO) }
                    }
                    ShareTargetChip(
                        label = stringResource(R.string.settings_share_system),
                        selected = settings.shareTarget == OverlayShareTarget.SYSTEM,
                    ) {
                        app.overlaySettings.update { it.copy(shareTarget = OverlayShareTarget.SYSTEM) }
                    }
                    ShareTargetChip(
                        label = stringResource(R.string.settings_share_wechat),
                        selected = settings.shareTarget == OverlayShareTarget.WECHAT,
                    ) {
                        app.overlaySettings.update { it.copy(shareTarget = OverlayShareTarget.WECHAT) }
                    }
                    ShareTargetChip(
                        label = stringResource(R.string.settings_share_qq),
                        selected = settings.shareTarget == OverlayShareTarget.QQ,
                    ) {
                        app.overlaySettings.update { it.copy(shareTarget = OverlayShareTarget.QQ) }
                    }
                    ShareTargetChip(
                        label = stringResource(R.string.settings_share_tim),
                        selected = settings.shareTarget == OverlayShareTarget.TIM,
                    ) {
                        app.overlaySettings.update { it.copy(shareTarget = OverlayShareTarget.TIM) }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.settings_share_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (settings.shareTarget == OverlayShareTarget.AUTO) {
                    HorizontalDivider(Modifier.padding(vertical = 10.dp))
                    UsageAccessSetting(context)
                }
            }
        }

        // 缓存
        Spacer(Modifier.height(16.dp))
        GroupHeader(stringResource(R.string.settings_group_cache))
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showClearCache = true }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.settings_clear_cache),
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = cacheSize?.let { formatFileSize(it) } ?: "…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Emoji 轮播
        Spacer(Modifier.height(16.dp))
        GroupHeader(stringResource(R.string.settings_group_emoji))
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    text = stringResource(R.string.settings_emoji_order),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(4.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    EmojiModeChip(
                        label = stringResource(R.string.settings_emoji_order_random),
                        selected = settings.emojiOrder == EmojiPlayOrder.RANDOM,
                    ) {
                        app.overlaySettings.update { it.copy(emojiOrder = EmojiPlayOrder.RANDOM) }
                    }
                    EmojiModeChip(
                        label = stringResource(R.string.settings_emoji_order_forward),
                        selected = settings.emojiOrder == EmojiPlayOrder.FORWARD,
                    ) {
                        app.overlaySettings.update { it.copy(emojiOrder = EmojiPlayOrder.FORWARD) }
                    }
                    EmojiModeChip(
                        label = stringResource(R.string.settings_emoji_order_reverse),
                        selected = settings.emojiOrder == EmojiPlayOrder.REVERSE,
                    ) {
                        app.overlaySettings.update { it.copy(emojiOrder = EmojiPlayOrder.REVERSE) }
                    }
                }
                Spacer(Modifier.height(12.dp))
                HorizontalDivider()
                Spacer(Modifier.height(12.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    EmojiModeChip(
                        label = stringResource(R.string.settings_emoji_mode_all),
                        selected = settings.emojiMode == EmojiRotationMode.ALL,
                    ) {
                        app.overlaySettings.update { it.copy(emojiMode = EmojiRotationMode.ALL) }
                    }
                    EmojiModeChip(
                        label = stringResource(R.string.settings_emoji_mode_whitelist),
                        selected = settings.emojiMode == EmojiRotationMode.WHITELIST,
                    ) {
                        app.overlaySettings.update { it.copy(emojiMode = EmojiRotationMode.WHITELIST) }
                    }
                    EmojiModeChip(
                        label = stringResource(R.string.settings_emoji_mode_blacklist),
                        selected = settings.emojiMode == EmojiRotationMode.BLACKLIST,
                    ) {
                        app.overlaySettings.update { it.copy(emojiMode = EmojiRotationMode.BLACKLIST) }
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = settings.emojiInput,
                    onValueChange = { value ->
                        app.overlaySettings.update { it.copy(emojiInput = value) }
                    },
                    label = { Text(stringResource(R.string.settings_emoji_input_hint)) },
                    supportingText = {
                        Text(
                            text = stringResource(R.string.settings_emoji_help),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        TextButton(
            onClick = {
                app.overlaySettings.reset()
                Toast.makeText(context, R.string.settings_reset_done, Toast.LENGTH_SHORT).show()
            },
        ) {
            Text(stringResource(R.string.settings_reset))
        }
    }

    editingColor?.let { field ->
        ColorPickerDialog(
            initialColor = colorOf(field, settings),
            onColorPicked = { color ->
                editingColor = null
                app.overlaySettings.update { current ->
                    when (field) {
                        ColorField.BUBBLE -> current.copy(bubbleColor = color)
                        ColorField.BORDER -> current.copy(borderColor = color)
                        ColorField.POPUP -> current.copy(popupColor = color)
                    }
                }
            },
            onDismiss = { editingColor = null },
        )
    }

    if (showClearCache) {
        ConfirmDialog(
            title = stringResource(R.string.settings_clear_cache),
            text = stringResource(R.string.settings_clear_cache_confirm),
            onConfirm = {
                showClearCache = false
                scope.launch {
                    app.caches.clearCaches()
                    cacheSize = withContext(Dispatchers.IO) { app.caches.cacheSizeBytes() }
                    Toast.makeText(context, R.string.settings_cache_cleared, Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { showClearCache = false },
        )
    }
}

@Composable
private fun UsageAccessSetting(context: Context) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var granted by remember { mutableStateOf(ForegroundAppDetector.hasUsageAccess(context)) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                granted = ForegroundAppDetector.hasUsageAccess(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.settings_usage_access_title),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = stringResource(
                    if (granted) {
                        R.string.settings_usage_access_granted
                    } else {
                        R.string.settings_usage_access_denied
                    },
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!granted) {
            TextButton(
                onClick = {
                    runCatching {
                        context.startActivity(ForegroundAppDetector.usageAccessSettingsIntent())
                    }
                },
            ) {
                Text(stringResource(R.string.settings_usage_access_action))
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 6.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun GroupHeader(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 2.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ColorSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(vertical = 4.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 2.dp),
            )
            content()
        }
    }
}

@Composable
private fun OpacitySetting(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    enabled: Boolean = true,
) {
    Column(
        Modifier
            .alpha(if (enabled) 1f else 0.45f)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text = label, modifier = Modifier.weight(1f))
            Text(
                text = stringResource(R.string.settings_value_percent, (value * 100).roundToInt()),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            enabled = enabled,
        )
    }
}

@Composable
private fun GridColumnsSetting(
    columns: Int,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.settings_grid_columns))
            Text(
                text = stringResource(R.string.settings_grid_columns_value, columns),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onDecrease, enabled = columns > 2) {
            Icon(Icons.Filled.Remove, contentDescription = null)
        }
        Text(text = columns.toString(), modifier = Modifier.width(20.dp), textAlign = TextAlign.Center)
        IconButton(onClick = onIncrease, enabled = columns < 6) {
            Icon(Icons.Filled.Add, contentDescription = null)
        }
    }
}

@Composable
private fun ColorSetting(
    label: String,
    color: Int,
    opacity: Float,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .alpha(if (enabled) 1f else 0.45f)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label)
            Text(
                text = String.format(Locale.US, "#%06X", color and 0xFFFFFF),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(Color(OverlaySettings.withOpacity(color, opacity)))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
        )
    }
}

@Composable
private fun SwitchSetting(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun ShareTargetChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    )
}

@Composable
private fun EmojiModeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    )
}

private fun colorOf(field: ColorField, settings: OverlaySettings): Int = when (field) {
    ColorField.BUBBLE -> settings.bubbleColor
    ColorField.BORDER -> settings.borderColor
    ColorField.POPUP -> settings.popupColor
}

@Composable
private fun AboutRow(
    icon: @Composable () -> Unit,
    text: String,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
            )
            .padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        icon()
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(text = text, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (trailingIcon != null) {
            Spacer(Modifier.width(8.dp))
            trailingIcon()
        }
    }
}
