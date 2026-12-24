package pw.janyo.whatanime.ui.screen

import androidx.compose.animation.*
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.vinceglb.filekit.PlatformFile
import kotlin.time.Clock
import kotlinx.coroutines.launch
import multiplatform.network.cmptoast.showToast
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import pw.janyo.whatanime.model.ReadOnlyAnimationHistory
import pw.janyo.whatanime.ui.components.HistoryEmptyState
import pw.janyo.whatanime.ui.components.SwipeToDeleteContainer
import pw.janyo.whatanime.ui.components.WorkspaceMessage
import pw.janyo.whatanime.ui.navigation.LocalNavController
import pw.janyo.whatanime.ui.navigation.RouteDetail
import pw.janyo.whatanime.ui.theme.appBarColors
import pw.janyo.whatanime.ui.theme.tabularNumbers
import pw.janyo.whatanime.utils.RelativeTimeKind
import pw.janyo.whatanime.utils.formatDecimal
import pw.janyo.whatanime.utils.relativeTimeParts
import pw.janyo.whatanime.viewmodel.HistoryViewModel
import pw.janyo.whatanime.ui.theme.Motion
import whatanime.composeapp.generated.resources.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(vm: HistoryViewModel = koinViewModel(), active: Boolean = true) {
    val navController = LocalNavController.current!!
    val state by vm.historyListState.collectAsState()
    val listState = rememberLazyListState()
    var confirmation by remember { mutableStateOf<HistoryDeleteConfirmation?>(null) }
    val busy = state.deletingIds.isNotEmpty()
    var displayedSelectedCount by remember { mutableIntStateOf(0) }
    SideEffect {
        if (state.selectionMode) displayedSelectedCount = state.selectedIds.size
    }
    BackHandler(active && state.selectionMode && confirmation == null) { vm.exitSelection() }
    DisposableEffect(vm) { onDispose { vm.exitSelection() } }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { vm.refreshIfNeeded() }
    LaunchedEffect(state.errorMessage, state.cleanupFailed, state.failedDeleteCount, busy) {
        if (busy) return@LaunchedEffect
        val message = listOfNotNull(
            if (state.failedDeleteCount > 0) getString(Res.string.ui_batch_delete_failed, state.failedDeleteCount)
            else state.errorMessage.takeIf { it.isNotBlank() },
            if (state.cleanupFailed) getString(Res.string.ui_cleanup_failed) else null,
        ).joinToString("\n")
        if (message.isNotBlank()) {
            snackbar.showSnackbar(message)
            vm.acknowledgeError()
        }
    }
    Scaffold(
        topBar = {
            Column {
                AnimatedContent(targetState = state.selectionMode, transitionSpec = { Motion.fadeTransform() }) { selecting ->
                    if (selecting) {
                        val count = if (state.selectionMode) state.selectedIds.size else displayedSelectedCount
                        TopAppBar(
                            colors = appBarColors(),
                            title = { Text(stringResource(Res.string.ui_selected_count, count)) },
                            navigationIcon = { IconButton(onClick = vm::exitSelection) {
                                Icon(Icons.Outlined.Close, stringResource(Res.string.ui_exit_selection))
                            } },
                            actions = { IconButton(enabled = state.selectedIds.isNotEmpty() && !busy, onClick = {
                                confirmation = HistoryDeleteConfirmation(state.selectedIds.toSet(), batch = true)
                            }) { Icon(Icons.Outlined.Delete, stringResource(Res.string.ui_delete_selected)) } },
                        )
                    } else {
                        TopAppBar(colors = appBarColors(), title = { Text(stringResource(Res.string.title_activity_history)) }, actions = {
                            IconButton(onClick = vm::refresh, enabled = !state.loading && !busy) {
                                Icon(Icons.Outlined.Refresh, stringResource(Res.string.ui_refresh_history))
                            }
                        })
                    }
                }
                // 全选操作独立成行并允许换行，避免窄屏大字挤压顶栏操作。
                AnimatedVisibility(
                    visible = state.selectionMode, enter = Motion.expandVerticalEnter(), exit = Motion.shrinkVerticalExit(),
                ) {
                    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = vm::selectAll, enabled = !busy && state.selectedIds.size < state.list.size) {
                            Text(stringResource(Res.string.ui_select_all))
                        }
                        TextButton(onClick = vm::clearSelection, enabled = !busy && state.selectedIds.isNotEmpty()) {
                            Text(stringResource(Res.string.ui_deselect_all))
                        }
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.loading && state.loaded,
            onRefresh = { if (!state.selectionMode && !busy) vm.refresh() },
            modifier = Modifier.padding(padding).fillMaxSize(),
        ) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val emptyMinHeight = (maxHeight - 32.dp).coerceAtLeast(0.dp)
                LazyColumn(
                    state = listState, modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    if (state.list.isEmpty()) item {
                        val phase = when {
                            state.loading && !state.loaded -> HistoryPlaceholder.Loading
                            state.errorMessage.isNotBlank() -> HistoryPlaceholder.Error
                            state.loaded -> HistoryPlaceholder.Empty
                            else -> HistoryPlaceholder.Idle
                        }
                        AnimatedContent(targetState = phase, transitionSpec = { Motion.fadeTransform() }) { placeholder ->
                            when (placeholder) {
                                HistoryPlaceholder.Loading -> Box(
                                    Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center,
                                ) { CircularProgressIndicator() }
                                HistoryPlaceholder.Error -> WorkspaceMessage(
                                    state.errorMessage, stringResource(Res.string.ui_retry), vm::refresh,
                                )
                                HistoryPlaceholder.Empty -> Box(
                                    Modifier.fillMaxWidth().heightIn(min = emptyMinHeight), contentAlignment = Alignment.Center,
                                ) { HistoryEmptyState() }
                                HistoryPlaceholder.Idle -> Unit
                            }
                        }
                    }
                    items(state.list, key = { it.id }) { item ->
                        Column(Modifier.animateItem(
                            fadeInSpec = Motion.quickTween(), placementSpec = Motion.listPlacementSpec(),
                            fadeOutSpec = Motion.quickTween(),
                        )) {
                            SwipeToDeleteContainer(item = item, enabled = !state.selectionMode && !state.loading && confirmation == null && !busy, onDelete = {
                                if (confirmation == null && !busy) confirmation = HistoryDeleteConfirmation(setOf(it.id), title = it.title)
                            }) {
                                HistoryRow(
                                    item, enabled = item.id !in state.deletingIds,
                                    selectionMode = state.selectionMode, selected = item.id in state.selectedIds,
                                    onLongClick = { if (state.selectionMode) vm.toggleSelection(item.id) else vm.beginSelection(item.id) },
                                    onClick = {
                                        if (state.selectionMode) vm.toggleSelection(item.id)
                                        else if (item.isOldData) scope.launch { showToast(getString(Res.string.hint_data_convert_no_detail_in_history)) }
                                        else navController.navigate(RouteDetail(item.id)) { launchSingleTop = true }
                                    },
                                )
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }
        }
    }
    confirmation?.let { request ->
        AlertDialog(
            onDismissRequest = { confirmation = null },
            title = { Text(if (request.batch) stringResource(Res.string.ui_delete_selected_title, request.ids.size)
                else stringResource(Res.string.hint_delete, request.title)) },
            text = { Text(stringResource(Res.string.hint_delete_desc)) },
            confirmButton = { TextButton(onClick = {
                if (request.batch) vm.deleteSelected(request.ids) else vm.deleteHistory(request.ids.single())
                confirmation = null
            }) { Text(stringResource(Res.string.action_ok)) } },
            dismissButton = { TextButton(onClick = { confirmation = null }) { Text(stringResource(Res.string.action_cancel)) } },
        )
    }
}

private enum class HistoryPlaceholder { Idle, Loading, Error, Empty }

private data class HistoryDeleteConfirmation(val ids: Set<Int>, val title: String = "", val batch: Boolean = false)

@Composable
private fun HistoryRow(
    history: ReadOnlyAnimationHistory, enabled: Boolean,
    selectionMode: Boolean, selected: Boolean, onLongClick: () -> Unit, onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val background by animateColorAsState(
        if (selected) colors.primaryContainer.copy(alpha = 0.60f).compositeOver(colors.surface) else colors.surface,
        Motion.quickTween(),
    )
    val startPadding by animateDpAsState(if (selectionMode) 0.dp else 10.dp, Motion.standardTween())
    Column(
        Modifier.fillMaxWidth().background(background).combinedClickable(
            enabled = enabled, role = if (selectionMode) Role.Checkbox else Role.Button,
            onLongClickLabel = stringResource(Res.string.ui_select_history),
            onLongClick = onLongClick, onClick = onClick,
        ).semantics { if (selectionMode) toggleableState = ToggleableState(selected) },
    ) {
        if (!enabled) LinearProgressIndicator(Modifier.fillMaxWidth())
        Row(
            Modifier.fillMaxWidth().padding(
                start = startPadding, end = 10.dp, top = 12.dp, bottom = 12.dp,
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AnimatedVisibility(
                visible = selectionMode,
                enter = expandHorizontally(Motion.standardTween(), expandFrom = Alignment.End) + fadeIn(Motion.quickTween()),
                exit = shrinkHorizontally(Motion.quickTween(), shrinkTowards = Alignment.End) + fadeOut(Motion.quickTween()),
            ) {
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    SelectionIndicator(selected)
                }
            }
            BoxWithConstraints(Modifier.weight(1f)) {
                val thumbnailWidth = if (maxWidth < 296.dp) 96.dp else 112.dp
                val vertical = maxWidth < 240.dp || (LocalDensity.current.fontScale >= 1.5f && maxWidth < 340.dp)
                val image: @Composable () -> Unit = {
                    Box(Modifier.width(thumbnailWidth).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp))) {
                        AsyncImage(
                            PlatformFile(history.cachePath), null,
                            modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
                            error = painterResource(Res.drawable.ic_load_failed),
                        )
                    }
                }
                val info: @Composable (Modifier) -> Unit = { modifier ->
                    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(history.title, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Text(relativeTime(history.time), style = MaterialTheme.typography.bodySmall.tabularNumbers, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (!history.isOldData) Text(
                            stringResource(Res.string.ui_similarity, "${formatDecimal(history.similarity * 100, 1)}%"),
                            style = MaterialTheme.typography.labelLarge.tabularNumbers, color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                if (vertical) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    image()
                    info(Modifier.fillMaxWidth())
                } else Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    image()
                    info(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun SelectionIndicator(selected: Boolean) {
    val colors = MaterialTheme.colorScheme
    val fill by animateColorAsState(colors.primary.copy(alpha = if (selected) 1f else 0f), Motion.quickTween())
    val border by animateColorAsState(if (selected) colors.primary else colors.outline, Motion.quickTween())
    Box(
        Modifier.size(24.dp).background(fill, CircleShape).border(2.dp, border, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedVisibility(
            visible = selected,
            enter = scaleIn(spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium), initialScale = 0.5f) +
                fadeIn(Motion.quickTween()),
            exit = scaleOut(Motion.quickTween(), targetScale = 0.6f) + fadeOut(Motion.quickTween()),
        ) {
            Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp), tint = colors.onPrimary)
        }
    }
}

@Composable
private fun relativeTime(time: Long): String {
    val parts = relativeTimeParts(time, Clock.System.now().toEpochMilliseconds())
    return when (parts.kind) {
        RelativeTimeKind.JustNow -> stringResource(Res.string.ui_just_now)
        RelativeTimeKind.Minutes -> stringResource(Res.string.ui_minutes_ago, parts.count)
        RelativeTimeKind.Hours -> stringResource(Res.string.ui_hours_ago, parts.count)
        RelativeTimeKind.Days -> stringResource(Res.string.ui_days_ago, parts.count)
    }
}
