package pw.janyo.whatanime.ui.components

import androidx.compose.animation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.LocalPlatformContext
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import pw.janyo.whatanime.LocalLayoutSpec
import pw.janyo.whatanime.model.SearchAnimeResultItem
import pw.janyo.whatanime.ui.theme.tabularNumbers
import pw.janyo.whatanime.utils.SavedTimeKind
import pw.janyo.whatanime.utils.formatCompactTimeRange
import pw.janyo.whatanime.utils.savedTimeParts
import pw.janyo.whatanime.ui.theme.Motion
import whatanime.composeapp.generated.resources.*
import kotlin.time.Clock

internal fun candidateKeys(results: List<SearchAnimeResultItem>): List<String> =
    pw.janyo.whatanime.model.candidateKeys(results)

@Composable
internal fun SearchWorkspace(
    preferWebp: Boolean,
    image: PlatformFile?,
    results: List<SearchAnimeResultItem>,
    listState: LazyListState,
    modifier: Modifier = Modifier,
    imageCacheSalt: Long = 0L,
    savedAt: Long? = null,
    focusedCandidateKey: String? = null,
    previewExpired: Boolean = false,
    onSelect: (String) -> Unit,
    onPlay: (SearchAnimeResultItem) -> Unit,
    status: @Composable () -> Unit,
) {
    val layout = LocalLayoutSpec.current
    // 双栏列表没有顶部对照项，独立记录滚动位置，避免旋转后按候选键把单栏首项挤出屏幕。
    val dualListState = rememberLazyListState()
    val keys = remember(results) { candidateKeys(results) }
    val hasHourTimestamp = previewExpired && remember(results) {
        results.any { item ->
            formatCompactTimeRange(item.from, item.to)?.let { range ->
                range.startText.length > 5 || (range.endText?.length ?: 0) > 5
            } == true
        }
    }
    val timeColumnMinWidth = if (hasHourTimestamp) 72.dp else 56.dp
    val focused = focusedCandidateKey?.takeIf { it in keys } ?: keys.firstOrNull()
    val menuOpen = remember(image, imageCacheSalt) { mutableStateOf(false) }
    var menuItem by remember(image, imageCacheSalt) { mutableStateOf<SearchAnimeResultItem?>(null) }
    var originalOpen by remember(image, imageCacheSalt) { mutableStateOf(false) }
    val openOriginal = {
        menuOpen.value = false
        originalOpen = true
    }
    val scope = rememberCoroutineScope()
    BoxWithConstraints(modifier) {
        val isShort = !layout.stickyImage
        val shortDual = isShort && maxWidth >= 520.dp
        val dual = shortDual || layout.dualPane
        val maxImageHeight = when {
            shortDual -> 140.dp
            isShort -> 128.dp
            else -> Dp.Infinity
        }
        val maxHeroHeight = when {
            shortDual -> 160.dp
            isShort -> 136.dp
            else -> 240.dp
        }
        val header: @Composable () -> Unit = {
            AnimatedContent(
                targetState = previewExpired || focused == null,
                transitionSpec = { Motion.fadeTransform() },
            ) { showHero ->
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (!showHero && focused != null) {
                        Comparison(image, imageCacheSalt, openOriginal, focused, keys, results, preferWebp, maxImageHeight) {
                            if (!previewExpired) onPlay(it)
                        }
                    } else {
                        if (image != null) {
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                OriginalImage(image, imageCacheSalt, hero = true, openOriginal,
                                    Modifier.heightIn(max = maxHeroHeight).aspectRatio(16f / 9f))
                            }
                        }
                        if (previewExpired && savedAt != null && results.isNotEmpty()) {
                            ExpirySummary(savedAt, results.size)
                        }
                        status()
                    }
                }
            }
        }
        val list: @Composable (Modifier) -> Unit = { listModifier ->
            LazyColumn(
                listModifier, state = if (dual) dualListState else listState,
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                if (!dual) item(key = "header") {
                    header()
                    if (results.isNotEmpty()) ResultDivider()
                }
                itemsIndexed(results, key = { index, _ -> keys[index] }) { index, result ->
                    val openMenu = {
                        originalOpen = false
                        menuItem = result
                        menuOpen.value = true
                    }
                    AnimatedContent(targetState = previewExpired, transitionSpec = { Motion.fadeTransform() }) { expired ->
                        if (expired) {
                            ExpiredResultItem(result, openMenu, timeColumnMinWidth)
                        } else {
                            SearchResultItem(
                                result, preferWebp, keys[index] == focusedCandidateKey,
                                onPlay = { if (!previewExpired) onPlay(result) },
                                onFocus = {
                                    onSelect(keys[index])
                                    if (!dual && listState.firstVisibleItemIndex > 0) {
                                        scope.launch { listState.animateScrollToItem(0) }
                                    }
                                },
                                onMenu = openMenu,
                            )
                        }
                    }
                    ResultDivider()
                }
            }
        }
        if (dual) {
            val left = if (shortDual) maxWidth * 0.42f else minOf(maxWidth * 0.45f, 440.dp)
            Row(Modifier.fillMaxSize()) {
                Column(Modifier.width(left).fillMaxHeight().verticalScroll(rememberScrollState())) { header() }
                list(Modifier.weight(1f).fillMaxHeight())
            }
        } else list(Modifier.fillMaxSize())
    }
    BuildBottomSheet(
        LocalUriHandler.current, LocalPlatformContext.current, menuOpen,
        menuItem?.takeIf { it in results }, allowPlayVideo = !previewExpired, onPlayVideo = onPlay,
    )
    if (originalOpen && image != null) OriginalImageDialog(image, imageCacheSalt) { originalOpen = false }
}

@Composable
private fun ResultDivider() {
    HorizontalDivider(Modifier.padding(horizontal = 12.dp), color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun Comparison(
    image: PlatformFile?, imageCacheSalt: Long, onOpen: () -> Unit,
    focusedCandidateKey: String, keys: List<String>, results: List<SearchAnimeResultItem>,
    preferWebp: Boolean, maxImageHeight: Dp, onPlay: (SearchAnimeResultItem) -> Unit,
) {
    val tile = Modifier.heightIn(max = maxImageHeight).aspectRatio(16f / 9f)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            OriginalImage(image, imageCacheSalt, hero = false, onOpen, tile)
            Text(stringResource(Res.string.ui_original_image), style = MaterialTheme.typography.labelMedium)
        }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            AnimatedContent(
                targetState = focusedCandidateKey, transitionSpec = { Motion.fadeTransform() },
                modifier = tile.clip(MaterialTheme.shapes.small),
            ) { key ->
                results.getOrNull(keys.indexOf(key))?.let { result ->
                    CandidateImage(result, preferWebp, { onPlay(result) }, Modifier.fillMaxSize())
                }
            }
            Text(stringResource(Res.string.ui_candidate_image), style = MaterialTheme.typography.labelMedium)
        }
    }
    AnimatedContent(targetState = focusedCandidateKey, transitionSpec = { Motion.fadeTransform() }) { key ->
        val result = results.getOrNull(keys.indexOf(key)) ?: return@AnimatedContent
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                ResultTitle(result)
                val subtitle = result.subtitle()
                if (subtitle.isNotEmpty()) Text(subtitle, style = MaterialTheme.typography.bodyMedium.tabularNumbers,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val similarityA11y = stringResource(Res.string.ui_similarity, result.percentage)
            Text(result.percentage, modifier = Modifier.semantics { contentDescription = similarityA11y },
                style = MaterialTheme.typography.headlineSmall.tabularNumbers,
                fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun ExpirySummary(savedAt: Long, count: Int) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = colors.primaryContainer) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Outlined.Schedule, null, Modifier.size(28.dp), tint = colors.primary)
            Column {
                Text(stringResource(Res.string.ui_preview_expired_title), style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold, color = colors.onPrimaryContainer)
                Text(stringResource(Res.string.ui_preview_expired_desc), style = MaterialTheme.typography.bodySmall,
                    color = colors.onPrimaryContainer.copy(alpha = 0.80f))
            }
        }
    }
    val parts = savedTimeParts(savedAt, Clock.System.now().toEpochMilliseconds())
    val time = with(parts) {
        when (kind) {
            SavedTimeKind.Today -> stringResource(Res.string.ui_saved_today, timeText)
            SavedTimeKind.Yesterday -> stringResource(Res.string.ui_saved_yesterday, timeText)
            SavedTimeKind.SameYear -> stringResource(Res.string.ui_saved_same_year, monthText, dayText, timeText)
            SavedTimeKind.OtherYear -> stringResource(Res.string.ui_saved_other_year, year.toString(), monthPadded, dayPadded, timeText)
        }
    }
    val matches = if (count == 1) stringResource(Res.string.ui_candidate_count_one)
        else stringResource(Res.string.ui_candidate_count_other, count)
    Text("$time · $matches", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium.tabularNumbers)
}

@Composable
fun WorkspaceMessage(message: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(message, style = MaterialTheme.typography.bodyLarge)
        if (action != null) OutlinedButton(onClick = onAction) { Text(action) }
    }
}
