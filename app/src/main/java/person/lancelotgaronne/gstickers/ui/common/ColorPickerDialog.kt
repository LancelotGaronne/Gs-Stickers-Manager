package person.lancelotgaronne.gstickers.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import person.lancelotgaronne.gstickers.R
import java.util.Locale
import kotlin.math.roundToInt

/**
 * RGB 拾色器：实时预览、预设配色、R/G/B 滑条与十六进制输入。
 * 透明度由设置页中的独立滑条控制，这里只返回 RGB（alpha 固定为 FF）。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorPickerDialog(
    initialColor: Int,
    onColorPicked: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var selected by remember(initialColor) { mutableStateOf(rgbOnly(initialColor)) }
    var hex by remember(initialColor) { mutableStateOf(formatHex(initialColor)) }
    var error by remember { mutableStateOf(false) }

    fun selectColor(color: Int) {
        selected = rgbOnly(color)
        hex = formatHex(selected)
        error = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_color_picker_title)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(selected))
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant,
                            shape = RoundedCornerShape(14.dp),
                        ),
                )

                Spacer(Modifier.height(12.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PRESET_COLORS.forEach { color ->
                        val isSelected = rgbOnly(color) == selected
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color(color))
                                .border(
                                    width = if (isSelected) 3.dp else 1.dp,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant
                                    },
                                    shape = CircleShape,
                                )
                                .clickable { selectColor(color) },
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                RgbSliderRow(
                    label = "R",
                    value = (selected ushr 16) and 0xFF,
                    onChange = { value ->
                        selectColor((selected and 0xFF00FFFF.toInt()) or (value shl 16))
                    },
                )
                RgbSliderRow(
                    label = "G",
                    value = (selected ushr 8) and 0xFF,
                    onChange = { value ->
                        selectColor((selected and 0xFFFF00FF.toInt()) or (value shl 8))
                    },
                )
                RgbSliderRow(
                    label = "B",
                    value = selected and 0xFF,
                    onChange = { value ->
                        selectColor((selected and 0xFFFFFF00.toInt()) or value)
                    },
                )

                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = hex,
                    onValueChange = { input ->
                        hex = input
                        error = false
                        parseColor(input)?.let { selected = it }
                    },
                    label = { Text(stringResource(R.string.settings_color_hex)) },
                    singleLine = true,
                    isError = error,
                    supportingText = if (error) {
                        { Text(stringResource(R.string.settings_color_invalid)) }
                    } else {
                        null
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val parsed = parseColor(hex)
                    if (parsed == null) {
                        error = true
                    } else {
                        onColorPicked(parsed)
                    }
                },
            ) {
                Text(stringResource(R.string.action_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
private fun RgbSliderRow(
    label: String,
    value: Int,
    onChange: (Int) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.width(20.dp),
        )
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.roundToInt().coerceIn(0, 255)) },
            valueRange = 0f..255f,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value.toString(),
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.End,
            modifier = Modifier.width(36.dp),
        )
    }
}

private fun rgbOnly(color: Int): Int = 0xFF000000.toInt() or (color and 0xFFFFFF)

private fun formatHex(color: Int): String =
    String.format(Locale.US, "#%06X", color and 0xFFFFFF)

/** 接受 #RRGGBB 与旧的 #AARRGGBB 输入；透明度由设置页单独控制，这里忽略 alpha。 */
private fun parseColor(text: String): Int? {
    val raw = text.trim().removePrefix("#")
    if (raw.length != 6 && raw.length != 8) return null
    val value = raw.toLongOrNull(16) ?: return null
    return rgbOnly(value.toInt())
}

private val PRESET_COLORS = listOf(
    0xFF000000.toInt(),
    0xFFFFFFFF.toInt(),
    0xFF9E9E9E.toInt(),
    0xFFF44336.toInt(),
    0xFFFF9800.toInt(),
    0xFFFFEB3B.toInt(),
    0xFF4CAF50.toInt(),
    0xFF009688.toInt(),
    0xFF2196F3.toInt(),
    0xFF3F51B5.toInt(),
    0xFF9C27B0.toInt(),
    0xFFE91E63.toInt(),
    0xFF00BCD4.toInt(),
    0xFF795548.toInt(),
)
