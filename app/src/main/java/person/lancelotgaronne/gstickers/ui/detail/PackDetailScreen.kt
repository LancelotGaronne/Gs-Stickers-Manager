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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import person.lancelotgaronne.gstickers.R
import person.lancelotgaronne.gstickers.data.Sticker
import person.lancelotgaronne.gstickers.ui.common.ConfirmDialog
import person.lancelotgaronne.gstickers.ui.common.StickerThumb
import person.lancelotgaronne.gstickers.ui.packs.PackNameDialog
import person.lancelotgaronne.gstickers.viewmodel.PackDetailViewModel
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun PackDetailScreen(
    vm: PackDetailViewModel,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val pack by vm.pack.collectAsStateWithLifecycle()
    val stickers by vm.working.collectAsStateWithLifecycle()
    val dirty by vm.dirty.collectAsStateWithLifecycle()
    val selectionMode by vm.selectionMode.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val allPacks by vm.packs.collectAsStateWithLifecycle()

    var previewSticker by remember { mutableStateOf<Sticker?>(null) }
    var showRename by remember { mutableStateOf(false) }
    var showCover by remember { mutableStateOf(false) }
    var showDeletePack by remember { mutableStateOf(false) }
    var showDeleteStickers by remember { mutableStateOf(false) }
    var showMove by remember { mutableStateOf(false) }
    var showUnsaved by remember { mutableStateOf(false) }
    var showOverflow by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        vm.events.collect { message ->
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    val currentPack = pack
    val handleBack: () -> Unit = {
        if (dirty) showUnsaved = true else onBack()
    }

    BackHandler(enabled = dirty) { showUnsaved = true }

    Scaffold(
        topBar = {
            if (selectionMode) {
                TopAppBar(
                    title = { Text(stringResource(R.string.label_selected_count, selected.size)) },
                    navigationIcon = {
                        IconButton(onClick = vm::exitSelection) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close))
                        }
                    },
                    actions = {
                        TextButton(onClick = vm::selectAll) {
                            Text(stringResource(R.string.action_select_all))
                        }
                    },
                )
            } else {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = currentPack?.name.orEmpty(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.titleLarge,
                            )
                            Text(
                                text = stringResource(R.string.label_sticker_count, currentPack?.stickers?.size ?: stickers.size),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = handleBack) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.action_back),
                            )
                        }
                    },
                    actions = {
                        Box {
                            IconButton(onClick = { showOverflow = true }) {
                                Icon(
                                    Icons.Filled.MoreVert,
                                    contentDescription = stringResource(R.string.action_more),
                                )
                            }
                            DropdownMenu(
                                expanded = showOverflow,
                                onDismissRequest = { showOverflow = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.action_rename)) },
                                    leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                                    onClick = {
                                        showOverflow = false
                                        showRename = true
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.action_set_cover)) },
                                    leadingIcon = { Icon(Icons.Filled.Image, contentDescription = null) },
                                    enabled = currentPack?.stickers?.isNotEmpty() == true,
                                    onClick = {
                                        showOverflow = false
                                        showCover = true
                                    },
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = stringResource(R.string.action_delete),
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Filled.Delete,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error,
                                        )
                                    },
                                    onClick = {
                                        showOverflow = false
                                        showDeletePack = true
                                    },
                                )
                            }
                        }
                    },
                )
            }
        },
        bottomBar = {
            if (selectionMode) {
                BottomAppBar {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceAround,
                    ) {
                        TextButton(
                            onClick = { showMove = true },
                            enabled = selected.isNotEmpty(),
                        ) {
                            Icon(Icons.Filled.DriveFileMove, contentDescription = null)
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
        },
        floatingActionButton = {
            if (!selectionMode) {
                FloatingActionButton(
                    onClick = {
                        if (dirty) {
                            vm.save {
                                Toast.makeText(context, R.string.message_saved, Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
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
        },
    ) { paddingValues ->
        when {
            currentPack == null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(paddingValues),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(stringResource(R.string.empty_pack), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            stickers.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(paddingValues),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(stringResource(R.string.empty_pack), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            else -> {
                val lazyListState = rememberLazyListState()
                val reorderState = rememberReorderableLazyListState(lazyListState) { from, to ->
                    vm.moveSticker(from.index, to.index)
                }

                LazyColumn(
                    state = lazyListState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(paddingValues),
                    contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(stickers, key = { it.hash }) { sticker ->
                        ReorderableItem(state = reorderState, key = sticker.hash) { isDragging ->
                            StickerRow(
                                packId = currentPack.id,
                                sticker = sticker,
                                selectionMode = selectionMode,
                                selected = sticker.hash in selected,
                                dragging = isDragging,
                                dragHandleModifier = Modifier.longPressDraggableHandle(
                                    enabled = !selectionMode,
                                ),
                                onClick = {
                                    if (selectionMode) {
                                        vm.toggleSelection(sticker.hash)
                                    } else {
                                        previewSticker = sticker
                                    }
                                },
                                onLongClick = {
                                    if (!selectionMode) vm.enterSelection(sticker.hash)
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    previewSticker?.let { sticker ->
        StickerPreviewDialog(
            packId = currentPack?.id.orEmpty(),
            sticker = sticker,
            onDismiss = { previewSticker = null },
        )
    }

    if (showRename && currentPack != null) {
        PackNameDialog(
            title = stringResource(R.string.title_rename_pack),
            initialName = currentPack.name,
            isNameAvailable = vm::isNameAvailable,
            onConfirm = { name ->
                vm.rename(name) { showRename = false }
            },
            onDismiss = { showRename = false },
        )
    }

    if (showCover && currentPack != null) {
        CoverPickerDialog(
            pack = currentPack,
            onSelect = { hash ->
                vm.setCover(hash)
                showCover = false
            },
            onDismiss = { showCover = false },
        )
    }

    if (showDeletePack && currentPack != null) {
        ConfirmDialog(
            title = stringResource(R.string.action_delete),
            text = stringResource(
                R.string.confirm_delete_pack,
                currentPack.name,
                currentPack.stickers.size,
            ),
            confirmText = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = {
                showDeletePack = false
                vm.deletePack(onDeleted = onBack)
            },
            onDismiss = { showDeletePack = false },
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
    selectionMode: Boolean,
    selected: Boolean,
    dragging: Boolean,
    dragHandleModifier: Modifier,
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
            // 拖拽柄与行点击区域分离，长按拖拽不会误触发多选。
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .then(dragHandleModifier),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.DragHandle,
                    contentDescription = stringResource(R.string.drag_to_sort),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp),
                )
            }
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
                if (selectionMode) {
                    Checkbox(checked = selected, onCheckedChange = { onClick() })
                }
            }
        }
    }
}
