package person.lancelotgaronne.gstickers.ui.detail

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import person.lancelotgaronne.gstickers.R
import person.lancelotgaronne.gstickers.data.Sticker
import person.lancelotgaronne.gstickers.ui.common.ConfirmDialog
import person.lancelotgaronne.gstickers.ui.common.StickerThumb
import person.lancelotgaronne.gstickers.viewmodel.DetailMode
import person.lancelotgaronne.gstickers.viewmodel.PackDetailViewModel
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/**
 * 表情包主区域内容（不含 action bar）：
 * 顶部返回/模式栏 + 表情列表 + 保存 FAB + 批量操作，切换时整体滑动。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PackDetailContent(
    vm: PackDetailViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val pack by vm.pack.collectAsStateWithLifecycle()
    val stickers by vm.working.collectAsStateWithLifecycle()
    val dirty by vm.dirty.collectAsStateWithLifecycle()
    val mode by vm.mode.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val sortOrder by vm.sortOrder.collectAsStateWithLifecycle()
    val renameDrafts by vm.renameDrafts.collectAsStateWithLifecycle()
    val orderRevision by vm.orderRevision.collectAsStateWithLifecycle()
    val allPacks by vm.packs.collectAsStateWithLifecycle()
    val lazyListState = rememberLazyListState()

    var previewSticker by remember { mutableStateOf<Sticker?>(null) }
    var showDeleteStickers by remember { mutableStateOf(false) }
    var showMove by remember { mutableStateOf(false) }
    var showUnsaved by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        vm.events.collect { message ->
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(orderRevision) {
        if (orderRevision > 0) {
            lazyListState.scrollToItem(0)
        }
    }

    val currentPack = pack
    val sortNumbers = remember(sortOrder) {
        sortOrder.withIndex().associate { (index, hash) -> hash to index + 1 }
    }

    val handleBack: () -> Unit = {
        when (mode) {
            DetailMode.SELECT -> vm.exitSelection()
            DetailMode.BATCH_SORT -> vm.cancelBatchSort()
            DetailMode.BATCH_RENAME -> {
                focusManager.clearFocus()
                vm.cancelBatchRename()
            }

            DetailMode.BROWSE -> {
                if (dirty) showUnsaved = true else onBack()
            }
        }
    }

    BackHandler { handleBack() }

    Column(modifier.fillMaxSize().imePadding()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when (mode) {
                DetailMode.SELECT -> {
                    IconButton(onClick = vm::exitSelection) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close))
                    }
                    Text(
                        text = stringResource(R.string.label_selected_count, selected.size),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = vm::selectAll) {
                        Text(stringResource(R.string.action_select_all))
                    }
                }

                DetailMode.BATCH_SORT -> {
                    IconButton(onClick = {
                        focusManager.clearFocus()
                        vm.cancelBatchSort()
                    }) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.title_batch_sort),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = stringResource(R.string.batch_sort_hint, sortOrder.size),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                }

                DetailMode.BATCH_RENAME -> {
                    IconButton(onClick = {
                        focusManager.clearFocus()
                        vm.cancelBatchRename()
                    }) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.title_batch_rename),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = stringResource(R.string.batch_rename_hint, stickers.size),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                }

                DetailMode.BROWSE -> {
                    IconButton(onClick = handleBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = currentPack?.name.orEmpty(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            text = stringResource(
                                R.string.label_sticker_count,
                                currentPack?.stickers?.size ?: stickers.size,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            when {
                currentPack == null || stickers.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.empty_pack),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                else -> {
                    val reorderState = rememberReorderableLazyListState(lazyListState) { from, to ->
                        vm.moveSticker(from.index, to.index)
                    }

                    LazyColumn(
                        state = lazyListState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            top = 4.dp,
                            end = 16.dp,
                            bottom = 96.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(stickers, key = { it.hash }) { sticker ->
                            ReorderableItem(state = reorderState, key = sticker.hash) { isDragging ->
                                val sortNumber = sortNumbers[sticker.hash]
                                StickerRow(
                                    packId = currentPack.id,
                                    sticker = sticker,
                                    mode = mode,
                                    selected = when (mode) {
                                        DetailMode.SELECT -> sticker.hash in selected
                                        DetailMode.BATCH_SORT -> sortNumber != null
                                        else -> false
                                    },
                                    sortNumber = sortNumber,
                                    dragging = isDragging && mode == DetailMode.BROWSE,
                                    dragHandleModifier = Modifier.longPressDraggableHandle(
                                        enabled = mode == DetailMode.BROWSE,
                                    ),
                                    renameValue = if (mode == DetailMode.BATCH_RENAME) {
                                        renameDrafts[sticker.hash].orEmpty()
                                    } else {
                                        null
                                    },
                                    onRenameValueChange = { value ->
                                        vm.updateRenameDraft(sticker.hash, value)
                                    },
                                    onClick = {
                                        when (mode) {
                                            DetailMode.BROWSE -> previewSticker = sticker
                                            DetailMode.SELECT -> vm.toggleSelection(sticker.hash)
                                            DetailMode.BATCH_SORT -> vm.toggleSortSelection(sticker.hash)
                                            DetailMode.BATCH_RENAME -> Unit
                                        }
                                    },
                                    onLongClick = {
                                        if (mode == DetailMode.BROWSE) vm.enterSelection(sticker.hash)
                                    },
                                )
                            }
                        }
                    }
                }
            }

            if (mode == DetailMode.BROWSE) {
                FloatingActionButton(
                    onClick = {
                        if (dirty) {
                            vm.save {
                                Toast.makeText(context, R.string.message_saved, Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp),
                    containerColor = if (dirty) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    },
                ) {
                    Icon(
                        Icons.Filled.Save,
                        contentDescription = stringResource(R.string.action_save),
                        tint = if (dirty) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                        },
                    )
                }
            }
        }

        when (mode) {
            DetailMode.SELECT -> {
                Surface(tonalElevation = 3.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp),
                        horizontalArrangement = Arrangement.SpaceAround,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(
                            onClick = { showMove = true },
                            enabled = selected.isNotEmpty(),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.action_move_to))
                        }
                        TextButton(
                            onClick = { showDeleteStickers = true },
                            enabled = selected.isNotEmpty(),
                        ) {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.action_delete),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }

            DetailMode.BATCH_SORT -> {
                Surface(tonalElevation = 3.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(
                            onClick = {
                                focusManager.clearFocus()
                                vm.confirmBatchSort()
                            },
                        ) {
                            Icon(Icons.Filled.Check, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.action_confirm))
                        }
                    }
                }
            }

            DetailMode.BATCH_RENAME -> {
                Surface(tonalElevation = 3.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(
                            onClick = {
                                focusManager.clearFocus()
                                vm.confirmBatchRename()
                            },
                        ) {
                            Icon(Icons.Filled.Check, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.action_confirm))
                        }
                    }
                }
            }

            DetailMode.BROWSE -> Unit
        }
    }

    previewSticker?.let { sticker ->
        StickerPreviewDialog(
            packId = currentPack?.id.orEmpty(),
            sticker = sticker,
            onDismiss = { previewSticker = null },
        )
    }

    if (showDeleteStickers) {
        ConfirmDialog(
            title = stringResource(R.string.action_delete),
            text = stringResource(R.string.confirm_delete_stickers, selected.size),
            confirmText = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = {
                showDeleteStickers = false
                vm.deleteSelected()
            },
            onDismiss = { showDeleteStickers = false },
        )
    }

    if (showMove && currentPack != null) {
        MoveToPackDialog(
            packs = allPacks,
            currentPackId = currentPack.id,
            isNameAvailable = { name -> vm.isNewPackNameAvailable(name) },
            onCreatePack = { name, author -> vm.createPack(name, author) },
            onSelect = { target ->
                showMove = false
                vm.moveSelected(target.id)
            },
            onDismiss = { showMove = false },
        )
    }

    if (showUnsaved) {
        AlertDialog(
            onDismissRequest = { showUnsaved = false },
            title = { Text(stringResource(R.string.title_unsaved)) },
            text = { Text(stringResource(R.string.message_unsaved)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showUnsaved = false
                        vm.save { onBack() }
                    },
                ) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            showUnsaved = false
                            vm.discardChanges()
                            onBack()
                        },
                    ) {
                        Text(stringResource(R.string.action_discard))
                    }
                    TextButton(onClick = { showUnsaved = false }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StickerRow(
    packId: String,
    sticker: Sticker,
    mode: DetailMode,
    selected: Boolean,
    sortNumber: Int?,
    dragging: Boolean,
    dragHandleModifier: Modifier,
    renameValue: String?,
    onRenameValueChange: (String) -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Surface(
        shape = shape,
        color = when {
            selected -> MaterialTheme.colorScheme.secondaryContainer
            dragging -> MaterialTheme.colorScheme.surfaceContainerHigh
            else -> MaterialTheme.colorScheme.surfaceContainerLow
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .widthIn(min = 44.dp)
                    .height(44.dp)
                    .then(
                        if (mode == DetailMode.BROWSE || mode == DetailMode.SELECT) {
                            Modifier.width(44.dp)
                        } else {
                            Modifier
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                when (mode) {
                    DetailMode.BATCH_SORT -> {
                        Text(
                            text = sortNumber?.toString().orEmpty(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (sortNumber != null) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                            },
                            maxLines = 1,
                            softWrap = false,
                        )
                    }

                    DetailMode.BATCH_RENAME -> {
                        // 批量改名期间禁用长按拖拽，仅保留置灰的拖拽柄提示。
                        Icon(
                            imageVector = Icons.Filled.DragHandle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f),
                            modifier = Modifier.size(24.dp),
                        )
                    }

                    else -> {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .then(
                                    if (mode == DetailMode.BROWSE) {
                                        dragHandleModifier
                                    } else {
                                        Modifier
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DragHandle,
                                contentDescription = stringResource(R.string.drag_to_sort),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                }
            }

            if (mode == DetailMode.BATCH_RENAME) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 2.dp),
                ) {
                    StickerThumb(
                        packId = packId,
                        sticker = sticker,
                        modifier = Modifier.size(64.dp),
                        contentDescription = sticker.name,
                    )
                    Spacer(Modifier.width(12.dp))
                    OutlinedTextField(
                        value = renameValue.orEmpty(),
                        onValueChange = onRenameValueChange,
                        placeholder = {
                            Text(
                                text = sticker.name,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f),
                    )
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                        .padding(vertical = 2.dp),
                ) {
                    StickerThumb(
                        packId = packId,
                        sticker = sticker,
                        modifier = Modifier.size(64.dp),
                        contentDescription = sticker.name,
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = sticker.name,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (mode == DetailMode.SELECT || mode == DetailMode.BATCH_SORT) {
                        Checkbox(checked = selected, onCheckedChange = { onClick() })
                    }
                }
            }
        }
    }
}
