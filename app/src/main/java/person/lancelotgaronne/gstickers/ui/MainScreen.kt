package person.lancelotgaronne.gstickers.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import person.lancelotgaronne.gstickers.GStickersApp
import person.lancelotgaronne.gstickers.R
import person.lancelotgaronne.gstickers.data.StickerPack
import person.lancelotgaronne.gstickers.ui.about.AboutScreen
import person.lancelotgaronne.gstickers.ui.common.ConfirmDialog
import person.lancelotgaronne.gstickers.ui.detail.CoverPickerDialog
import person.lancelotgaronne.gstickers.ui.detail.PackDetailContent
import person.lancelotgaronne.gstickers.ui.packs.AddStickersDialog
import person.lancelotgaronne.gstickers.ui.packs.AuthorDialog
import person.lancelotgaronne.gstickers.ui.packs.ExportPacksDialog
import person.lancelotgaronne.gstickers.ui.packs.PackActionsSheet
import person.lancelotgaronne.gstickers.ui.packs.PackEditorDialog
import person.lancelotgaronne.gstickers.ui.packs.PackListScreen
import person.lancelotgaronne.gstickers.ui.packs.PackNameDialog
import person.lancelotgaronne.gstickers.viewmodel.AppViewModelFactories
import person.lancelotgaronne.gstickers.viewmodel.PackDetailViewModel
import person.lancelotgaronne.gstickers.viewmodel.PacksViewModel

@Composable
fun GStickersRoot(app: GStickersApp) {
    var tabIndex by rememberSaveable { mutableIntStateOf(0) }
    var selectedPackId by rememberSaveable { mutableStateOf<String?>(null) }

    Scaffold(
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tabIndex == 0,
                    onClick = { tabIndex = 0 },
                    icon = { Icon(Icons.Filled.Face, contentDescription = null) },
                    label = { Text(stringResource(R.string.tab_packs)) },
                )
                NavigationBarItem(
                    selected = tabIndex == 1,
                    onClick = { tabIndex = 1 },
                    icon = { Icon(Icons.Filled.Info, contentDescription = null) },
                    label = { Text(stringResource(R.string.tab_about)) },
                )
            }
        },
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
        ) {
            when (tabIndex) {
                0 -> PacksTab(
                    app = app,
                    selectedPackId = selectedPackId,
                    onSelectPack = { selectedPackId = it },
                )

                else -> AboutScreen(app = app)
            }
        }
    }
}

@Composable
private fun PacksTab(
    app: GStickersApp,
    selectedPackId: String?,
    onSelectPack: (String?) -> Unit,
) {
    val context = LocalContext.current
    val vm: PacksViewModel = viewModel(factory = AppViewModelFactories.packs(app))

    val packs by vm.packs.collectAsStateWithLifecycle()
    val loading by vm.loading.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()

    var listSelectionMode by remember { mutableStateOf(false) }
    var selectedPackIds by remember { mutableStateOf(emptySet<String>()) }

    var showAddDialog by remember { mutableStateOf(false) }
    var showNewPackDialog by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var exportPreselected by remember { mutableStateOf(emptySet<String>()) }
    var pendingExportIds by remember { mutableStateOf(emptySet<String>()) }

    var actionPack by remember { mutableStateOf<StickerPack?>(null) }
    var renamePack by remember { mutableStateOf<StickerPack?>(null) }
    var authorPack by remember { mutableStateOf<StickerPack?>(null) }
    var coverPack by remember { mutableStateOf<StickerPack?>(null) }
    var deletePack by remember { mutableStateOf<StickerPack?>(null) }
    var pendingDeletePacks by remember { mutableStateOf(emptySet<String>()) }

    val currentDetailPack = packs.firstOrNull { it.id == selectedPackId }
    val currentDetailVm: PackDetailViewModel? = selectedPackId?.let { id ->
        viewModel(key = "detail-$id", factory = AppViewModelFactories.detail(app, id))
    }

    LaunchedEffect(Unit) {
        vm.events.collect { message ->
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(packs) {
        if (listSelectionMode) {
            val valid = packs.mapTo(HashSet()) { it.id }
            val filtered = selectedPackIds.filterTo(HashSet()) { it in valid }
            if (filtered != selectedPackIds) selectedPackIds = filtered
            if (selectedPackIds.isEmpty()) listSelectionMode = false
        }
    }

    LaunchedEffect(packs, loading, selectedPackId) {
        if (!loading && selectedPackId != null && packs.none { it.id == selectedPackId }) {
            onSelectPack(null)
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) vm.importArchive(uri)
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri ->
        if (uri != null) vm.exportPacks(pendingExportIds, uri)
        pendingExportIds = emptySet()
    }

    Column(Modifier.fillMaxSize()) {
        PacksActionBar(
            inPack = selectedPackId != null,
            canSetCover = currentDetailPack?.stickers?.isNotEmpty() == true,
            onAddStickers = { showAddDialog = true },
            onNewPack = { showNewPackDialog = true },
            onExport = {
                exportPreselected = emptySet()
                showExportDialog = true
            },
            onImport = {
                importLauncher.launch(
                    arrayOf(
                        "application/zip",
                        "application/x-zip-compressed",
                        "application/octet-stream",
                    ),
                )
            },
            onRename = { currentDetailPack?.let { renamePack = it } },
            onEditAuthor = { currentDetailPack?.let { authorPack = it } },
            onSetCover = { currentDetailPack?.let { coverPack = it } },
            onDelete = { currentDetailPack?.let { deletePack = it } },
            onBatchSort = { currentDetailVm?.enterBatchSort() },
            onBatchRename = { currentDetailVm?.enterBatchRename() },
            onExportCurrent = {
                currentDetailPack?.let { pack ->
                    pendingExportIds = setOf(pack.id)
                    exportLauncher.launch(exportPackFileName(pack.name))
                }
            },
        )

        AnimatedContent(
            targetState = selectedPackId,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            transitionSpec = {
                if (targetState != null) {
                    (
                        slideInHorizontally(tween(280)) { it } +
                            fadeIn(tween(200))
                        ) togetherWith (
                        slideOutHorizontally(tween(280)) { -it / 4 } +
                            fadeOut(tween(200))
                        )
                } else {
                    (
                        slideInHorizontally(tween(280)) { -it / 4 } +
                            fadeIn(tween(200))
                        ) togetherWith (
                        slideOutHorizontally(tween(280)) { it } +
                            fadeOut(tween(200))
                        )
                }
            },
            label = "pack-content",
        ) { packId ->
            if (packId == null) {
                PackListTab(
                    packs = packs,
                    loading = loading,
                    selectionMode = listSelectionMode,
                    selectedIds = selectedPackIds,
                    onOpenPack = { pack ->
                        listSelectionMode = false
                        selectedPackIds = emptySet()
                        onSelectPack(pack.id)
                    },
                    onLongPressPack = { actionPack = it },
                    onToggleSelect = { pack ->
                        val next = selectedPackIds.toMutableSet().apply {
                            if (!add(pack.id)) remove(pack.id)
                        }
                        selectedPackIds = next
                        if (next.isEmpty()) listSelectionMode = false
                    },
                    onExitSelection = {
                        listSelectionMode = false
                        selectedPackIds = emptySet()
                    },
                    onSelectAll = {
                        selectedPackIds = if (selectedPackIds.size == packs.size) {
                            emptySet()
                        } else {
                            packs.mapTo(mutableSetOf()) { it.id }
                        }
                    },
                    onExportSelected = {
                        exportPreselected = selectedPackIds
                        showExportDialog = true
                    },
                    onDeleteSelected = { pendingDeletePacks = selectedPackIds },
                )
            } else {
                val detailVm: PackDetailViewModel = viewModel(
                    key = "detail-$packId",
                    factory = AppViewModelFactories.detail(app, packId),
                )
                PackDetailContent(
                    vm = detailVm,
                    onBack = { onSelectPack(null) },
                )
            }
        }
    }

    actionPack?.let { pack ->
        PackActionsSheet(
            pack = pack,
            onDismiss = { actionPack = null },
            onRename = {
                actionPack = null
                renamePack = pack
            },
            onEditAuthor = {
                actionPack = null
                authorPack = pack
            },
            onSetCover = {
                actionPack = null
                coverPack = pack
            },
            onMultiSelect = {
                actionPack = null
                listSelectionMode = true
                selectedPackIds = setOf(pack.id)
            },
            onDelete = {
                actionPack = null
                deletePack = pack
            },
        )
    }

    if (showAddDialog) {
        AddStickersDialog(
            packs = packs,
            initialPackId = selectedPackId,
            isNameAvailable = { name -> vm.isNameAvailable(name) },
            onCreatePack = { name, author, onCreated ->
                vm.createPack(name, author, onCreated)
            },
            onConfirm = { packId, uris -> vm.addStickers(packId, uris) },
            onDismiss = { showAddDialog = false },
        )
    }

    if (showNewPackDialog) {
        PackEditorDialog(
            title = stringResource(R.string.title_new_pack),
            isNameAvailable = { name -> vm.isNameAvailable(name) },
            onConfirm = { name, author ->
                showNewPackDialog = false
                vm.createPack(name, author)
            },
            onDismiss = { showNewPackDialog = false },
        )
    }

    renamePack?.let { pack ->
        PackNameDialog(
            title = stringResource(R.string.title_rename_pack),
            initialName = pack.name,
            isNameAvailable = { name -> vm.isNameAvailable(name, exceptId = pack.id) },
            onConfirm = { name ->
                renamePack = null
                vm.renamePack(pack.id, name)
            },
            onDismiss = { renamePack = null },
        )
    }

    authorPack?.let { pack ->
        AuthorDialog(
            packName = pack.name,
            initialAuthor = pack.author,
            onConfirm = { author ->
                authorPack = null
                vm.setAuthor(pack.id, author)
            },
            onDismiss = { authorPack = null },
        )
    }

    coverPack?.let { pack ->
        CoverPickerDialog(
            pack = pack,
            onSelect = { hash ->
                coverPack = null
                vm.setCover(pack.id, hash)
            },
            onDismiss = { coverPack = null },
        )
    }

    deletePack?.let { pack ->
        ConfirmDialog(
            title = stringResource(R.string.action_delete),
            text = stringResource(R.string.confirm_delete_pack, pack.name, pack.stickers.size),
            confirmText = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = {
                deletePack = null
                vm.deletePacks(listOf(pack.id))
                if (selectedPackId == pack.id) onSelectPack(null)
            },
            onDismiss = { deletePack = null },
        )
    }

    if (pendingDeletePacks.isNotEmpty()) {
        val count = pendingDeletePacks.size
        ConfirmDialog(
            title = stringResource(R.string.action_delete),
            text = stringResource(R.string.confirm_delete_packs, count),
            confirmText = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = {
                val ids = pendingDeletePacks
                pendingDeletePacks = emptySet()
                listSelectionMode = false
                selectedPackIds = emptySet()
                vm.deletePacks(ids)
            },
            onDismiss = { pendingDeletePacks = emptySet() },
        )
    }

    if (showExportDialog) {
        ExportPacksDialog(
            packs = packs,
            preselected = exportPreselected,
            onConfirm = { ids ->
                showExportDialog = false
                exportPreselected = emptySet()
                pendingExportIds = ids
                exportLauncher.launch(context.getString(R.string.export_filename))
            },
            onDismiss = {
                showExportDialog = false
                exportPreselected = emptySet()
            },
        )
    }

    busy?.let { message ->
        Dialog(
            onDismissRequest = {},
            properties = DialogProperties(
                dismissOnBackPress = false,
                dismissOnClickOutside = false,
            ),
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                tonalElevation = 6.dp,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(16.dp))
                    Text(message)
                }
            }
        }
    }
}

@Composable
private fun PacksActionBar(
    inPack: Boolean,
    canSetCover: Boolean,
    onAddStickers: () -> Unit,
    onNewPack: () -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
    onRename: () -> Unit,
    onEditAuthor: () -> Unit,
    onSetCover: () -> Unit,
    onDelete: () -> Unit,
    onBatchSort: () -> Unit,
    onBatchRename: () -> Unit,
    onExportCurrent: () -> Unit,
) {
    var showAddMenu by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    LaunchedEffect(inPack) {
        if (inPack) showAddMenu = false else showMoreMenu = false
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.weight(1f))

        Box {
            IconButton(
                onClick = {
                    if (inPack) {
                        onAddStickers()
                    } else {
                        showAddMenu = true
                    }
                },
            ) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.menu_add_stickers))
            }
            if (!inPack) {
                DropdownMenu(
                    expanded = showAddMenu,
                    onDismissRequest = { showAddMenu = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_add_stickers)) },
                        onClick = {
                            showAddMenu = false
                            onAddStickers()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_new_pack)) },
                        onClick = {
                            showAddMenu = false
                            onNewPack()
                        },
                    )
                }
            }
        }

        Box {
            IconButton(onClick = { showMoreMenu = true }) {
                Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.action_more))
            }
            DropdownMenu(
                expanded = showMoreMenu,
                onDismissRequest = { showMoreMenu = false },
            ) {
                if (inPack) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_rename)) },
                        leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                        onClick = {
                            showMoreMenu = false
                            onRename()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_edit_author)) },
                        leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null) },
                        onClick = {
                            showMoreMenu = false
                            onEditAuthor()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_set_cover)) },
                        leadingIcon = { Icon(Icons.Filled.Image, contentDescription = null) },
                        enabled = canSetCover,
                        onClick = {
                            showMoreMenu = false
                            onSetCover()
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
                            showMoreMenu = false
                            onDelete()
                        },
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_batch_sort)) },
                        leadingIcon = {
                            Icon(Icons.Filled.FormatListNumbered, contentDescription = null)
                        },
                        enabled = canSetCover,
                        onClick = {
                            showMoreMenu = false
                            onBatchSort()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_batch_rename)) },
                        leadingIcon = {
                            Icon(Icons.Filled.DriveFileRenameOutline, contentDescription = null)
                        },
                        enabled = canSetCover,
                        onClick = {
                            showMoreMenu = false
                            onBatchRename()
                        },
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_export)) },
                        leadingIcon = {
                            Icon(Icons.Filled.FileDownload, contentDescription = null)
                        },
                        onClick = {
                            showMoreMenu = false
                            onExportCurrent()
                        },
                    )
                } else {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_export)) },
                        leadingIcon = {
                            Icon(Icons.Filled.FileDownload, contentDescription = null)
                        },
                        onClick = {
                            showMoreMenu = false
                            onExport()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_import)) },
                        leadingIcon = {
                            Icon(Icons.Filled.FileUpload, contentDescription = null)
                        },
                        onClick = {
                            showMoreMenu = false
                            onImport()
                        },
                    )
                }
            }
        }
    }
}

private fun exportPackFileName(packName: String): String {
    val safe = packName
        .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")
        .trim()
        .trimEnd('.')
        .take(80)
        .ifBlank { "表情包" }
    return "$safe.zip"
}

@Composable
private fun PackListTab(
    packs: List<StickerPack>,
    loading: Boolean,
    selectionMode: Boolean,
    selectedIds: Set<String>,
    onOpenPack: (StickerPack) -> Unit,
    onLongPressPack: (StickerPack) -> Unit,
    onToggleSelect: (StickerPack) -> Unit,
    onExitSelection: () -> Unit,
    onSelectAll: () -> Unit,
    onExportSelected: () -> Unit,
    onDeleteSelected: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        if (selectionMode) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onExitSelection) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close))
                }
                Text(
                    text = stringResource(R.string.label_selected_count, selectedIds.size),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onSelectAll) {
                    Text(stringResource(R.string.action_select_all))
                }
            }
        }

        Box(Modifier.weight(1f)) {
            PackListScreen(
                packs = packs,
                loading = loading,
                selectionMode = selectionMode,
                selectedIds = selectedIds,
                onOpenPack = onOpenPack,
                onLongPressPack = onLongPressPack,
                onToggleSelect = onToggleSelect,
            )
        }

        if (selectionMode) {
            Surface(tonalElevation = 3.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp),
                    horizontalArrangement = Arrangement.SpaceAround,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        enabled = selectedIds.isNotEmpty(),
                        onClick = onExportSelected,
                    ) {
                        Text(stringResource(R.string.action_export))
                    }
                    TextButton(
                        enabled = selectedIds.isNotEmpty(),
                        onClick = onDeleteSelected,
                    ) {
                        Text(
                            text = stringResource(R.string.action_delete),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }
}
