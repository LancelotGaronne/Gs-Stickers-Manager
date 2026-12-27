package person.lancelotgaronne.gstickers.ui.licenses

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import person.lancelotgaronne.gstickers.R
import person.lancelotgaronne.gstickers.ui.theme.GStickersTheme

class LicenseDetailActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val projectId = intent.getStringExtra(EXTRA_PROJECT_ID).orEmpty()
        setContent {
            GStickersTheme {
                LicenseDetailScreen(
                    projectId = projectId,
                    onBack = { finish() },
                )
            }
        }
    }

    companion object {
        const val EXTRA_PROJECT_ID = "person.lancelotgaronne.gstickers.extra.PROJECT_ID"
    }
}

private data class LoadedDocument(
    val title: String,
    val text: String?,
)

private sealed interface LicenseDetailState {
    data object Loading : LicenseDetailState
    data object Missing : LicenseDetailState
    data class Ready(
        val project: OpenSourceProject,
        val documents: List<LoadedDocument>,
    ) : LicenseDetailState
}

@Composable
private fun LicenseDetailScreen(projectId: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val state by produceState<LicenseDetailState>(
        initialValue = LicenseDetailState.Loading,
        key1 = projectId,
    ) {
        value = withContext(Dispatchers.IO) {
            val project = LicenseCatalog.load(context).firstOrNull { it.id == projectId }
            if (project == null) {
                LicenseDetailState.Missing
            } else {
                LicenseDetailState.Ready(
                    project = project,
                    documents = project.documents.map { document ->
                        LoadedDocument(
                            title = document.title,
                            text = LicenseCatalog.readDocument(context, document.asset),
                        )
                    },
                )
            }
        }
    }

    val title = (state as? LicenseDetailState.Ready)?.project?.name
        ?: stringResource(R.string.references_license_title)
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(Modifier.fillMaxSize()) {
            LicenseTopBar(title = title, onBack = onBack)
            when (val current = state) {
                LicenseDetailState.Loading -> Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }

                LicenseDetailState.Missing -> Text(
                    text = stringResource(R.string.references_not_found),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(20.dp),
                )

                is LicenseDetailState.Ready -> LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .navigationBarsPadding(),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item(key = "header") {
                        Column(Modifier.padding(bottom = 4.dp)) {
                            Text(
                                text = stringResource(
                                    R.string.references_author,
                                    current.project.author,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = stringResource(
                                    R.string.references_license_name,
                                    current.project.licenseName,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    items(current.documents, key = { it.title }) { document ->
                        Column(Modifier.padding(top = 8.dp)) {
                            Text(
                                text = document.title,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(bottom = 6.dp),
                            )
                            SelectionContainer {
                                Text(
                                    text = document.text
                                        ?: stringResource(R.string.references_document_missing),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
