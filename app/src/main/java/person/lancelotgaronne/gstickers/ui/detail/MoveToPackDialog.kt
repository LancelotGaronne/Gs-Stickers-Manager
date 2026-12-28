package person.lancelotgaronne.gstickers.ui.detail

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import person.lancelotgaronne.gstickers.R
import person.lancelotgaronne.gstickers.data.StickerPack
import person.lancelotgaronne.gstickers.ui.common.PackAvatar
import person.lancelotgaronne.gstickers.ui.packs.PackEditorDialog

@Composable
fun MoveToPackDialog(
    packs: List<StickerPack>,
    currentPackId: String,
    isNameAvailable: (String) -> Boolean,
    onCreatePack: (name: String, author: String) -> Unit,
    onSelect: (StickerPack) -> Unit,
    onDismiss: () -> Unit,
) {
    val targets = packs.filter { it.id != currentPackId }
    var showNewPackDialog by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.title_move_to_pack)) },
        text = {
            if (targets.isEmpty()) {
                Text(stringResource(R.string.empty_other_packs))
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 240.dp)) {
                    items(targets, key = { it.id }) { pack ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(pack) }
                                .padding(vertical = 8.dp),
                        ) {
                            PackAvatar(pack = pack, size = 40.dp)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = pack.name,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = stringResource(R.string.label_sticker_count, pack.stickers.size),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { showNewPackDialog = true }) {
                    Text(stringResource(R.string.title_new_pack))
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        },
    )

    if (showNewPackDialog) {
        PackEditorDialog(
            title = stringResource(R.string.title_new_pack),
            isNameAvailable = isNameAvailable,
            onConfirm = { name, author ->
                showNewPackDialog = false
                onCreatePack(name, author)
            },
            onDismiss = { showNewPackDialog = false },
        )
    }
}
