package pw.janyo.whatanime.ui.screen

import androidx.compose.animation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ImageSearch
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.foundation.lazy.rememberLazyListState
import pw.janyo.whatanime.ui.theme.appBarColors
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher
import org.jetbrains.compose.resources.stringResource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import pw.janyo.whatanime.model.SearchPhase
import pw.janyo.whatanime.ui.components.*
import pw.janyo.whatanime.ui.navigation.*
import pw.janyo.whatanime.viewmodel.MainViewModel
import pw.janyo.whatanime.ui.theme.Motion
import whatanime.composeapp.generated.resources.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(vm: MainViewModel = koinViewModel()) {
    val state by vm.searchState.collectAsState()
    val preferWebp by vm.preferWebp.collectAsState()
    val restorationNeedsSelection by vm.restorationNeedsSelection.collectAsState()
    val selectTopLevel = LocalTopLevelNavigator.current
    val notice by vm.notice.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    ObservePreviewExpiry(state.savedAt, state.previewExpired, vm::refreshPreviewExpiry)
    LaunchedEffect(notice) {
        if (notice.isNotBlank()) {
            snackbar.showSnackbar(notice)
            vm.acknowledgeNotice()
        }
    }
    val loading = state.phase == SearchPhase.Loading
    var pickerOpen by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val pickerFailure = stringResource(Res.string.hint_unknown_error)
    val picker = rememberFilePickerLauncher(FileKitType.Image) { file ->
        pickerOpen = false
        file?.let(vm::searchImageFile)
    }
    val busy = loading || pickerOpen
    val home = loading || state.phase == SearchPhase.Idle
    fun choose() {
        if (busy) return
        pickerOpen = true
        try {
            picker.launch()
        } catch (e: CancellationException) {
            pickerOpen = false
            throw e
        } catch (_: Exception) {
            pickerOpen = false
            scope.launch { snackbar.showSnackbar(pickerFailure) }
        }
    }
    LaunchedEffect(state.requestId, state.errorMessage) {
        if (!state.errorAcknowledged && state.errorMessage != null) {
            vm.acknowledgeError(state.requestId)
            snackbar.showSnackbar(state.errorMessage!!)
        }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                colors = appBarColors(),
                title = { Text(stringResource(Res.string.app_name), style = MaterialTheme.typography.titleLarge) },
                actions = {
                    AnimatedVisibility(
                        visible = !home,
                        enter = fadeIn(Motion.standardTween()) + scaleIn(Motion.standardTween(), initialScale = 0.92f),
                        exit = fadeOut(Motion.quickTween()) + scaleOut(Motion.quickTween(), targetScale = 0.92f),
                    ) {
                        val label = stringResource(Res.string.ui_change_image_a11y)
                        TextButton(onClick = ::choose, enabled = !busy,
                            modifier = Modifier.semantics { contentDescription = label }) {
                            Icon(Icons.Outlined.ImageSearch, null)
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(Res.string.ui_change_image))
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val content = Modifier.padding(padding).fillMaxSize()
        AnimatedContent(targetState = home, transitionSpec = { Motion.subtleVerticalTransform() }) { showHome ->
            // 淡出的页面保留自己的最后一帧，避免在换图时套用新请求的图片和空列表。
            var previous by remember { mutableStateOf(state) }
            val displayed = if (showHome == home) state else previous
            SideEffect { previous = displayed }
            if (showHome) {
                SearchHome(displayed.image, displayed.requestId, busy, restorationNeedsSelection, ::choose, content)
            } else key(displayed.requestId) {
                SearchWorkspace(
                    preferWebp = preferWebp, imageCacheSalt = displayed.requestId, image = displayed.image,
                    results = displayed.results, listState = rememberLazyListState(), modifier = content,
                    savedAt = displayed.savedAt, previewExpired = displayed.previewExpired,
                    focusedCandidateKey = displayed.focusedCandidateKey, onSelect = vm::selectCandidate, onPlay = vm::playVideo,
                ) {
                    AnimatedContent(targetState = displayed.phase, transitionSpec = { Motion.fadeTransform() }) { phase ->
                        when (phase) {
                            SearchPhase.Empty -> WorkspaceMessage(
                                message = stringResource(Res.string.hint_no_result),
                                action = stringResource(Res.string.action_start_search),
                                onAction = ::choose,
                            )
                            SearchPhase.FilteredEmpty -> WorkspaceMessage(
                                stringResource(Res.string.ui_filtered_empty), stringResource(Res.string.action_settings),
                            ) { selectTopLevel(TopLevelDestination.Settings) }
                            SearchPhase.Error -> Surface(
                                Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.errorContainer,
                            ) {
                                Column(Modifier.padding(16.dp)) {
                                    Text(displayed.errorMessage ?: stringResource(Res.string.hint_search_error))
                                    FlowRow {
                                        val colors = ButtonDefaults.textButtonColors(
                                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                        )
                                        TextButton(onClick = vm::retry, enabled = !busy, colors = colors) {
                                            Text(stringResource(Res.string.ui_retry))
                                        }
                                        TextButton(onClick = ::choose, enabled = !busy, colors = colors) {
                                            Text(stringResource(Res.string.ui_change_image))
                                        }
                                    }
                                }
                            }
                            else -> Unit
                        }
                    }
                }
            }
        }
    }
}

@Composable
expect fun BackHandler(enabled: Boolean = true, onBack: () -> Unit)
