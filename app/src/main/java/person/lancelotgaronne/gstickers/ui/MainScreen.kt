package person.lancelotgaronne.gstickers.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import person.lancelotgaronne.gstickers.GStickersApp
import person.lancelotgaronne.gstickers.R
import person.lancelotgaronne.gstickers.data.StickerPack
import person.lancelotgaronne.gstickers.ui.about.AboutScreen
import person.lancelotgaronne.gstickers.ui.common.ConfirmDialog
import person.lancelotgaronne.gstickers.ui.detail.CoverPickerDialog
import person.lancelotgaronne.gstickers.ui.detail.PackDetailScreen
import person.lancelotgaronne.gstickers.ui.packs.AddStickersDialog
import person.lancelotgaronne.gstickers.ui.packs.ExportPacksDialog
import person.lancelotgaronne.gstickers.ui.packs.PackActionsSheet
import person.lancelotgaronne.gstickers.ui.packs.PackListScreen
import person.lancelotgaronne.gstickers.ui.packs.PackNameDialog
import person.lancelotgaronne.gstickers.viewmodel.AppViewModelFactories
import person.lancelotgaronne.gstickers.viewmodel.PackDetailViewModel
import person.lancelotgaronne.gstickers.viewmodel.PacksViewModel

@Composable
fun GStickersRoot(app: GStickersApp) {
    val navController = rememberNavController()
    NavHost(
        navController = navController,
        startDestination = "home",
    ) {
        composable("home") {
            HomeScreen(
                app = app,
                onOpenPack = { pack -> navController.navigate("pack/${pack.id}") },
            )
        }
        composable(
            route = "pack/{packId}",
            arguments = listOf(navArgument("packId") { type = NavType.StringType }),
        ) { entry ->
            val packId = entry.arguments?.getString("packId").orEmpty()
            val vm: PackDetailViewModel = viewModel(
                factory = AppViewModelFactories.detail(app, packId),
            )
            PackDetailScreen(
                vm = vm,
                onBack = { navController.popBackStack() },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeScreen(
    app: GStickersApp,
    onOpenPack: (StickerPack) -> Unit,
) {
    val context = LocalContext.current
    val vm: PacksViewModel = viewModel(factory = AppViewModelFactories.packs(app))

    val packs by vm.packs.collectAsStateWithLifecycle()
    val loading by vm.loading.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()

    var tabIndex by rememberSaveable { mutableIntStateOf(0) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showNewPackDialog by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var exportPreselected by remember { mutableStateOf(emptySet<String>()) }
    var pendingExportIds by remember { mutableStateOf(emptySet<String>()) }
    var showAddMenu by remember { mutableStateOf(false) }
    var actionPack by remember { mutableStateOf<StickerPack?>(null) }
    var renamePack by remember { mutableStateOf<StickerPack?>(null) }
    var coverPack by remember { mutableStateOf<StickerPack?>(null) }
    var deletePack by remember { mutableStateOf<StickerPack?>(null) }
    var pendingDeletePacks by remember { mutableStateOf(emptySet<String>()) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedPackIds by remember { mutableStateOf(emptySet<String>()) }

    LaunchedEffect(Unit) {
        vm.events.collect { message ->
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(packs) {
        if (selectionMode) {
            val valid = packs.mapTo(HashSet()) { it.id }
            val filtered = selectedPackIds.filterTo(HashSet()) { it in valid }
            if (filtered != selectedPackIds) selectedPackIds = filtered
            if (selectedPackIds.isEmpty()) selectionMode = false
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

    Scaffold(
        topBar = {
            if (selectionMode) {
                TopAppBar(
                    title = { Text(stringResource(R.string.label_selected_count, selectedPackIds.size)) },
                    navigationIcon = {
                        IconButton(
                            onClick = {
                                selectionMode = false
                                selectedPackIds = emptySet()
                            },
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close))
                        }
                    },
                    actions = {
                        TextButton(
                            onClick = {
                                selectedPackIds = if (selectedPackIds.size == packs.size) {
                                    emptySet()
                                } else {
                                    packs.mapTo(mutableSetOf()) { it.id }
                                }
                            },
                        ) {
                            Text(stringResource(R.string.action_select_all))
                        }
                    },
                )
            } else {
                TopAppBar(
                    title = { Text(stringResource(R.string.app_name)) },
                    actions = {
                        Box {
                            IconButton(onClick = { showAddMenu = true }) {
                                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.menu_add_stickers))
                            }
                            DropdownMenu(
                                expanded = showAddMenu,
                                onDismissRequest = { showAddMenu = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.menu_add_stickers)) },
                                    onClick = {
                                        showAddMenu = false
                                        showAddDialog = true
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.menu_new_pack)) },
                                    onClick = {
                                        showAddMenu = false
                                        showNewPackDialog = true
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.menu_export)) },
                                    onClick = {
                                        showAddMenu = false
                                        exportPreselected = emptySet()
                                        showExportDialog = true
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.menu_import)) },
                                    onClick = {
                                        showAddMenu = false
                                        importLauncher.launch(
                                            arrayOf(
                                                "application/zip",
                                                "application/x-zip-compressed",
                                                "application/octet-stream",
                                            ),
                                        )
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
                            enabled = selectedPackIds.isNotEmpty(),
                            onClick = {
                                exportPreselected = selectedPackIds
                                showExportDialog = true
                            },
                        ) {
                            Text(stringResource(R.string.action_export))
                        }
                        TextButton(
                            enabled = selectedPackIds.isNotEmpty(),
                            onClick = { pendingDeletePacks = selectedPackIds },
                        ) {
                            Text(
                                text = stringResource(R.string.action_delete),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            } else {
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
            }
        },
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
        ) {
            if (tabIndex == 0) {
                PackListScreen(
                    packs = packs,
                    loading = loading,
                    selectionMode = selectionMode,
                    selectedIds = selectedPackIds,
                    onOpenPack = onOpenPack,
                    onLongPressPack = { actionPack = it },
                    onToggleSelect = { pack ->
                        val next = selectedPackIds.toMutableSet().apply {
                            if (!add(pack.id)) remove(pack.id)
                        }
                        selectedPackIds = next
                        if (next.isEmpty()) selectionMode = false
                    },
                )
            } else {
                AboutScreen()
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
            onSetCover = {
                actionPack = null
                coverPack = pack
            },
            onMultiSelect = {
                actionPack = null
                selectionMode = true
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
            isNameAvailable = { name -> vm.isNameAvailable(name) },
            onCreatePack = { name, onCreated -> vm.createPack(name, onCreated) },
            onConfirm = { packId, uris -> vm.addStickers(packId, uris) },
            onDismiss = { showAddDialog = false },
        )
    }

    if (showNewPackDialog) {
        PackNameDialog(
            title = stringResource(R.string.title_new_pack),
            isNameAvailable = { name -> vm.isNameAvailable(name) },
            onConfirm = { name ->
                showNewPackDialog = false
                vm.createPack(name)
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
                selectionMode = false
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
