package pw.janyo.whatanime.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.LocalPlatformContext
import coil3.compose.SubcomposeAsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.path
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import pw.janyo.whatanime.LocalLayoutSpec
import pw.janyo.whatanime.model.SearchAnimeResultItem
import pw.janyo.whatanime.utils.nameOrNull
import whatanime.composeapp.generated.resources.*

private val cacheFileNamePattern = Regex("[0-9a-fA-F]{32}")

internal fun visibleOriginalFileName(fileName: String?): String? =
    fileName?.trim()?.takeIf { it.isNotEmpty() && !cacheFileNamePattern.matches(it) }

@Composable
fun OriginalImageCard(
    image: PlatformFile,
    loading: Boolean,
    imageCacheSalt: Long = 0L,
    displayName: String? = null,
) {
    var unavailable by remember(image, imageCacheSalt) { mutableStateOf(false) }
    val context = LocalPlatformContext.current
    val request = remember(context, image, imageCacheSalt) {
        ImageRequest.Builder(context).data(image).diskCachePolicy(CachePolicy.DISABLED).apply {
            if (imageCacheSalt != 0L) memoryCacheKey("${image.path}#$imageCacheSalt")
        }.build()
    }
    val fileName = displayName ?: key(image, imageCacheSalt) {
        produceState<String?>(null) {
            value = withContext(Dispatchers.IO) { image.nameOrNull() }
        }.value
    }
    ElevatedCard(Modifier.fillMaxWidth()) {
        BoxWithConstraints(Modifier.padding(12.dp)) {
            val preview: @Composable () -> Unit = {
                SubcomposeAsyncImage(
                    model = request, contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(112.dp, 63.dp).clip(MaterialTheme.shapes.small),
                    error = { Icon(Icons.Outlined.BrokenImage, null) },
                    onError = { unavailable = true }, onSuccess = { unavailable = false },
                )
            }
            val caption: @Composable () -> Unit = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(Res.string.ui_current_image), style = MaterialTheme.typography.labelMedium)
                    visibleOriginalFileName(fileName)?.let { name ->
                        Text(name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (unavailable) Text(stringResource(Res.string.ui_image_unavailable), style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (maxWidth < 336.dp) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                preview(); caption()
            } else Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                preview()
                Box(Modifier.weight(1f)) { caption() }
            }
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}

internal fun candidateKeys(results: List<SearchAnimeResultItem>): List<String> {
    val occurrences = mutableMapOf<String, Int>()
    return results.map { item ->
        val base = "${item.aniList.id ?: 0}|${item.fileName}|${item.from}|${item.to}|${item.image}"
        val occurrence = occurrences[base] ?: 0
        occurrences[base] = occurrence + 1
        "$base#$occurrence"
    }
}

@Composable
fun SearchWorkspace(
    preferWebp: Boolean, imageCacheSalt: Long = 0L, displayName: String? = null,
    image: PlatformFile?, results: List<SearchAnimeResultItem>, loading: Boolean,
    listState: LazyListState, modifier: Modifier = Modifier, bottomSpace: androidx.compose.ui.unit.Dp = 16.dp,
    status: @Composable () -> Unit, onPlay: (SearchAnimeResultItem) -> Unit,
    onMenu: (SearchAnimeResultItem) -> Unit, overlay: @Composable BoxScope.() -> Unit = {},
) {
    val layout = LocalLayoutSpec.current
    val keys = remember(results) { candidateKeys(results) }
    val list: @Composable (Modifier, Boolean) -> Unit = { childModifier, dual ->
        LazyColumn(
            childModifier, state = listState,
            contentPadding = PaddingValues(top = 8.dp, bottom = bottomSpace),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (image != null && !dual && layout.stickyImage) {
                stickyHeader(key = "original") {
                    Box(Modifier.background(MaterialTheme.colorScheme.surface).padding(bottom = 8.dp)) {
                        OriginalImageCard(image, loading, imageCacheSalt, displayName)
                    }
                }
            } else item(key = "original") {
                if (image != null && !dual) OriginalImageCard(image, loading, imageCacheSalt, displayName)
            }
            item(key = "status") { if (!dual) status() }
            if (loading) items(3) {
                ElevatedCard(Modifier.fillMaxWidth().height(112.dp)) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHighest))
                }
            }
            itemsIndexed(results, key = { index, _ -> keys[index] }) { _, result ->
                SearchResultItem(result, preferWebp, onPlay = { onPlay(result) }, onClick = { onMenu(result) })
            }
        }
    }
    if (layout.dualPane) {
        Row(modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Box(Modifier.weight(1f).fillMaxHeight()) {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = bottomSpace),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    if (image != null) OriginalImageCard(image, loading, imageCacheSalt, displayName)
                    status()
                }
                overlay()
            }
            list(Modifier.weight(1f).fillMaxHeight(), true)
        }
    } else Box(modifier.padding(horizontal = 16.dp)) {
        list(Modifier.fillMaxSize(), false)
        overlay()
    }
}

@Composable
fun WorkspaceMessage(message: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(message, style = MaterialTheme.typography.bodyLarge)
        if (action != null) OutlinedButton(onClick = onAction) { Text(action) }
    }
}
