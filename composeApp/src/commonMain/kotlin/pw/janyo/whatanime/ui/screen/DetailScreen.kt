package pw.janyo.whatanime.ui.screen

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import pw.janyo.whatanime.ui.theme.appBarColors
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import pw.janyo.whatanime.model.DetailPhase
import pw.janyo.whatanime.ui.components.*
import pw.janyo.whatanime.ui.navigation.*
import pw.janyo.whatanime.viewmodel.DetailViewModel
import whatanime.composeapp.generated.resources.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(historyId: Int) {
    val vm = koinViewModel<DetailViewModel>()
    val state by vm.detailState.collectAsState()
    val preferWebp by vm.preferWebp.collectAsState()
    val notice by vm.notice.collectAsState()
    val navController = LocalNavController.current!!
    val listState = rememberLazyListState()
    val snackbar = remember { SnackbarHostState() }
    ObservePreviewExpiry(state.savedAt, state.previewExpired) { vm.refreshPreviewExpiry() }
    LaunchedEffect(historyId) {
        if (vm.detailState.value.historyId != historyId) vm.loadHistoryDetail(historyId)
    }
    LaunchedEffect(notice) {
        if (notice.isNotBlank()) { snackbar.showSnackbar(notice); vm.acknowledgeNotice() }
    }
    Scaffold(
        topBar = { TopAppBar(
            colors = appBarColors(),
            title = { Text(stringResource(Res.string.ui_detail_title)) },
            navigationIcon = { IconButton(onClick = { navController.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(Res.string.ui_back)) } },
        ) }, snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        SearchWorkspace(
            preferWebp = preferWebp, image = state.image, results = state.results,
            listState = listState, modifier = Modifier.padding(padding).fillMaxSize(),
            savedAt = state.savedAt, previewExpired = state.previewExpired,
            focusedCandidateKey = state.focusedCandidateKey, onSelect = vm::selectCandidate, onPlay = vm::playVideo,
            status = {
                when (state.phase) {
                    DetailPhase.Loading -> Text(stringResource(Res.string.ui_loading))
                    DetailPhase.Ready -> Unit
                    DetailPhase.Empty -> WorkspaceMessage(stringResource(Res.string.hint_no_result))
                    DetailPhase.FilteredEmpty -> WorkspaceMessage(stringResource(Res.string.ui_filtered_empty), stringResource(Res.string.action_settings)) {
                        navController.selectTopLevel(TopLevelDestination.Settings)
                    }
                    DetailPhase.NotFound -> WorkspaceMessage(stringResource(Res.string.ui_history_missing), stringResource(Res.string.action_history)) { navController.popBackStack() }
                    DetailPhase.Error -> WorkspaceMessage(stringResource(Res.string.hint_unknown_error), stringResource(Res.string.ui_retry)) { vm.loadHistoryDetail(historyId) }
                    DetailPhase.Legacy -> WorkspaceMessage(stringResource(Res.string.hint_data_convert_no_detail_in_history))
                }
            },
        )
    }
}
