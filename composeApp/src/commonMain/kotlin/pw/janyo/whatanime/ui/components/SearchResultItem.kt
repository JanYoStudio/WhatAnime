package pw.janyo.whatanime.ui.components

import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.PlatformContext
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import pw.janyo.whatanime.model.SearchAnimeResultItem
import pw.janyo.whatanime.ui.theme.tabularNumbers
import pw.janyo.whatanime.utils.*
import pw.janyo.whatanime.ui.theme.Motion
import whatanime.composeapp.generated.resources.*

internal val SearchAnimeResultItem.displayTitle: String
    get() = aniList.title.native?.takeIf { it.isNotBlank() } ?: fileName

internal val SearchAnimeResultItem.percentage: String
    get() = "${formatDecimal(similarity * 100, 1)}%"

@Composable
internal fun SearchAnimeResultItem.subtitle(): String = listOfNotNull(
    formatEpisode(episode)?.let { stringResource(Res.string.ui_episode, it) },
    formatCompactTimeRange(from, to)?.inlineText(),
).joinToString(" · ")

@Composable
internal fun Modifier.focusBackground(focused: Boolean): Modifier {
    val colors = MaterialTheme.colorScheme
    val background by animateColorAsState(
        colors.primaryContainer.copy(alpha = if (focused) 0.60f else 0f), Motion.quickTween(),
    )
    val emphasis by animateFloatAsState(if (focused) 1f else 0f, Motion.standardTween())
    return drawBehind {
        drawRect(background)
        val height = size.height * emphasis
        drawRect(colors.primary, topLeft = Offset(0f, (size.height - height) / 2f),
            size = Size(3.dp.toPx(), height), alpha = emphasis)
    }
}

@Composable
internal fun CandidateImage(
    result: SearchAnimeResultItem, preferWebp: Boolean, onPlay: () -> Unit, modifier: Modifier,
) {
    val context = LocalPlatformContext.current
    val request = remember(context, result.image, preferWebp) {
        ImageRequest.Builder(context).data(result.image).apply {
            val key = "${result.image}#webp=$preferWebp"
            memoryCacheKey(key)
            diskCacheKey(key)
            if (preferWebp) httpHeaders(NetworkHeaders.Builder().set("Accept", "image/webp").build())
        }.build()
    }
    val play = stringResource(Res.string.ui_play)
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh)
        .clickable(role = Role.Button, onClickLabel = play, onClick = onPlay)) {
        AsyncImage(
            model = request, error = painterResource(Res.drawable.ic_load_failed),
            contentDescription = result.displayTitle, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
        )
        Icon(
            Icons.Filled.PlayArrow, null,
            Modifier.align(Alignment.BottomStart).padding(4.dp).background(Color.Black.copy(alpha = 0.56f), CircleShape)
                .padding(3.dp).size(20.dp),
            tint = Color.White,
        )
    }
}

@Composable
internal fun SearchResultItem(
    result: SearchAnimeResultItem, preferWebp: Boolean, focused: Boolean,
    onPlay: () -> Unit, onFocus: () -> Unit, onMenu: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().focusBackground(focused).padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CandidateImage(result, preferWebp, onPlay, Modifier.size(96.dp, 54.dp).clip(MaterialTheme.shapes.extraSmall))
        Column(
            Modifier.weight(1f).clickable(
                role = Role.Button, onClickLabel = stringResource(Res.string.ui_focus_candidate), onClick = onFocus,
            ).semantics { selected = focused }.padding(horizontal = 10.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            ResultTitle(result)
            val subtitle = result.subtitle()
            if (subtitle.isNotEmpty()) Text(subtitle, style = MaterialTheme.typography.bodySmall.tabularNumbers,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            val prefix = stringResource(Res.string.ui_comparing) + " · "
            val similarityA11y = (if (focused) prefix else "") + stringResource(Res.string.ui_similarity, result.percentage)
            val style = MaterialTheme.typography.labelLarge.tabularNumbers.copy(
                fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary,
            )
            Row(Modifier.clearAndSetSemantics { contentDescription = similarityA11y }) {
                AnimatedVisibility(
                    visible = focused,
                    enter = expandHorizontally(Motion.standardTween()) + fadeIn(Motion.quickTween()),
                    exit = shrinkHorizontally(Motion.quickTween()) + fadeOut(Motion.quickTween()),
                ) {
                    Text(prefix, style = style)
                }
                Text(result.percentage, style = style)
            }
        }
        MoreButton(onMenu)
    }
}

@Composable
private fun MoreButton(onMenu: () -> Unit) {
    IconButton(onClick = onMenu, modifier = Modifier.size(48.dp)) {
        Icon(Icons.Default.MoreVert, stringResource(Res.string.ui_more))
    }
}

@Composable
internal fun ResultTitle(result: SearchAnimeResultItem) {
    Text(result.displayTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
        maxLines = 2, overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun ExpiredResultItem(
    result: SearchAnimeResultItem,
    onMenu: () -> Unit,
    timeColumnMinWidth: Dp = 56.dp,
) {
    val colors = MaterialTheme.colorScheme
    val range = formatCompactTimeRange(result.from, result.to)
    val description = when {
        range == null -> ""
        range.endText == null -> stringResource(Res.string.ui_a11y_time_point, range.startText)
        else -> stringResource(Res.string.ui_a11y_time_range, range.startText, range.endText)
    }
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.widthIn(min = timeColumnMinWidth).padding(end = 6.dp).clearAndSetSemantics {
            contentDescription = description
        }) {
            Text(range?.startText ?: "—", style = MaterialTheme.typography.titleSmall.tabularNumbers,
                fontWeight = FontWeight.Bold, color = colors.primary)
            range?.secondLineText?.let {
                Text(it, style = MaterialTheme.typography.bodySmall.tabularNumbers, color = colors.onSurfaceVariant)
            }
        }
        VerticalDivider(Modifier.fillMaxHeight().padding(vertical = 4.dp), thickness = 1.dp, color = colors.outlineVariant)
        Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            ResultTitle(result)
            formatEpisode(result.episode)?.let {
                Text(stringResource(Res.string.ui_episode, it), style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant)
            }
        }
        val similarityA11y = stringResource(Res.string.ui_similarity, result.percentage)
        Text(result.percentage, modifier = Modifier.semantics { contentDescription = similarityA11y },
            style = MaterialTheme.typography.titleSmall.tabularNumbers,
            fontWeight = FontWeight.Bold, color = colors.primary)
        MoreButton(onMenu)
    }
}

@Composable
fun BuildBottomSheet(
    uriHandler: UriHandler,
    context: PlatformContext,
    openBottomSheet: MutableState<Boolean>,
    item: SearchAnimeResultItem?,
    onPlayVideo: (SearchAnimeResultItem) -> Unit,
    allowPlayVideo: Boolean = true,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    if (openBottomSheet.value && item != null) {
        ModalBottomSheet(onDismissRequest = { openBottomSheet.value = false }, sheetState = sheetState) {
            val title = item.aniList.title.native ?: item.fileName
            Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                Text(title, Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                MenuAction(stringResource(Res.string.action_copy_title)) {
                    openBottomSheet.value = false
                    scope.launch { copyToClipboardThenToast(context, title) }
                }
                item.aniList.id?.takeIf { it > 0 }?.let { id ->
                    MenuAction(stringResource(Res.string.action_copy_anilist_id), id.toString()) {
                        openBottomSheet.value = false
                        scope.launch { copyToClipboardThenToast(context, id.toString()) }
                    }
                }
                item.aniList.idMal?.takeIf { it > 0 }?.let { id ->
                    MenuAction(stringResource(Res.string.action_copy_my_anime_list_id), id.toString()) {
                        openBottomSheet.value = false
                        scope.launch { copyToClipboardThenToast(context, id.toString()) }
                    }
                }
                MenuAction(stringResource(Res.string.action_share_title)) {
                    openBottomSheet.value = false
                    scope.launch { showSharePanel(context, title) }
                }
                item.aniList.id?.takeIf { it > 0 }?.let { id ->
                    MenuAction(stringResource(Res.string.action_view_anilist)) {
                        openBottomSheet.value = false
                        uriHandler.openUri("https://anilist.co/anime/$id")
                    }
                }
                if (allowPlayVideo) MenuAction(stringResource(Res.string.action_play_preview_video)) {
                    openBottomSheet.value = false
                    onPlayVideo(item)
                }
            }
        }
    }
}

@Composable
private fun MenuAction(label: String, detail: String? = null, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick).padding(16.dp)) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium)
    }
}
