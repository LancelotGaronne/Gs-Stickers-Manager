package person.lancelotgaronne.gstickers.ui.common

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text as MaterialText
import person.lancelotgaronne.gstickers.GStickersApp
import person.lancelotgaronne.gstickers.R
import person.lancelotgaronne.gstickers.data.Sticker
import person.lancelotgaronne.gstickers.data.StickerPack
import java.util.Locale

private val avatarColors = listOf(
    Color(0xFF6C5CE7),
    Color(0xFF00A8A8),
    Color(0xFFE17055),
    Color(0xFFD63031),
    Color(0xFF0984E3),
    Color(0xFF6D4C41),
    Color(0xFF8E44AD),
    Color(0xFF2E7D32),
    Color(0xFFC2185B),
    Color(0xFF455A64),
)

private fun colorForId(id: String): Color =
    avatarColors[(id.hashCode() and Int.MAX_VALUE) % avatarColors.size]

private fun initialOf(name: String): String {
    val trimmed = name.trim()
    if (trimmed.isEmpty()) return "?"
    return String(Character.toChars(trimmed.codePointAt(0))).uppercase(Locale.getDefault())
}

/** 表情包头像：有封面显示封面，否则显示首字符 + 稳定色。 */
@Composable
fun PackAvatar(
    pack: StickerPack,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
) {
    val app = LocalContext.current.applicationContext as GStickersApp
    val cover = pack.stickerByHash(pack.coverHash)
    val bitmap by produceState<Bitmap?>(
        initialValue = null,
        key1 = pack.id,
        key2 = cover?.hash,
    ) {
        value = if (cover == null) null else app.caches.staticBitmap(pack.id, cover)
    }

    val shape = RoundedCornerShape(size * 0.22f)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        val image = bitmap
        if (image != null) {
            Image(
                bitmap = remember(image) { image.asImageBitmap() },
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            AvatarInitials(pack.name, pack.id, size)
        }
    }
}

@Composable
fun LetterAvatar(
    name: String,
    id: String,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.22f))
            .background(colorForId(id)),
        contentAlignment = Alignment.Center,
    ) {
        AvatarInitials(name, id, size, drawBackground = false)
    }
}

@Composable
private fun AvatarInitials(
    name: String,
    id: String,
    size: Dp,
    drawBackground: Boolean = true,
) {
    Box(
        modifier = if (drawBackground) {
            Modifier.fillMaxSize().background(colorForId(id))
        } else {
            Modifier.fillMaxSize()
        },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = initialOf(name),
            color = Color.White,
            fontSize = (size.value * 0.38f).sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Clip,
        )
    }
}

/** 表情静态预览（webp 缓存，缺失时自动生成）。 */
@Composable
fun StickerThumb(
    packId: String,
    sticker: Sticker,
    modifier: Modifier = Modifier,
    corner: Dp = 10.dp,
    contentDescription: String? = null,
) {
    val app = LocalContext.current.applicationContext as GStickersApp
    val bitmap by produceState<Bitmap?>(
        initialValue = null,
        key1 = packId,
        key2 = sticker.hash,
    ) {
        value = app.caches.staticBitmap(packId, sticker)
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(corner))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        val image = bitmap
        if (image != null) {
            Image(
                bitmap = remember(image) { image.asImageBitmap() },
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
    }
}

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirmText: String = stringResource(R.string.action_confirm),
    destructive: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = confirmText,
                    color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

fun formatFileSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.getDefault(), "%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.getDefault(), "%.1f MB", mb)
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    MaterialText(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier,
    )
}
