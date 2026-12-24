package pw.janyo.whatanime.ui.components

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.compose.LocalPlatformContext
import coil3.compose.SubcomposeAsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.path
import org.jetbrains.compose.resources.stringResource
import pw.janyo.whatanime.ui.theme.Motion
import whatanime.composeapp.generated.resources.*

@Composable
internal fun originalRequest(image: PlatformFile, imageCacheSalt: Long): ImageRequest {
    val context = LocalPlatformContext.current
    return remember(context, image, imageCacheSalt) {
        ImageRequest.Builder(context).data(image).diskCachePolicy(CachePolicy.DISABLED).apply {
            if (imageCacheSalt != 0L) memoryCacheKey("${image.path}#$imageCacheSalt")
        }.build()
    }
}

@Composable
private fun OriginalUnavailable() {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(4.dp)) {
        Icon(Icons.Outlined.BrokenImage, null)
        Text(stringResource(Res.string.ui_original_unavailable), style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center)
    }
}

@Composable
internal fun OriginalImage(
    image: PlatformFile?, imageCacheSalt: Long, hero: Boolean, onOpen: () -> Unit, modifier: Modifier,
) {
    var available by remember(image, imageCacheSalt) { mutableStateOf(false) }
    val label = stringResource(Res.string.ui_view_original_fullscreen)
    Box(
        modifier.clip(if (hero) MaterialTheme.shapes.large else MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .then(if (available) Modifier.clickable(role = Role.Button, onClickLabel = label, onClick = onOpen) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        if (image == null) OriginalUnavailable()
        else SubcomposeAsyncImage(
            model = originalRequest(image, imageCacheSalt),
            contentDescription = stringResource(Res.string.ui_original_image),
            contentScale = if (hero) ContentScale.Inside else ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
            error = { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { OriginalUnavailable() } },
            onSuccess = { available = true }, onError = { available = false },
        )
        if (available) Icon(
            Icons.Outlined.Fullscreen, label,
            Modifier.align(Alignment.BottomEnd).padding(6.dp).background(Color.Black.copy(alpha = 0.56f), CircleShape)
                .padding(horizontal = 7.dp, vertical = 4.dp).size(22.dp),
            tint = Color.White,
        )
    }
}

@Composable
internal expect fun FullscreenDialog(onDismissRequest: () -> Unit, content: @Composable () -> Unit)

@Composable
internal fun OriginalImageDialog(image: PlatformFile, imageCacheSalt: Long, onDismiss: () -> Unit) {
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    FullscreenDialog(onDismissRequest = onDismiss) {
        var entered by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { entered = true }
        val enterAlpha by animateFloatAsState(if (entered) 1f else 0f, Motion.standardTween())
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = enterAlpha)).windowInsetsPadding(WindowInsets.safeDrawing),
            contentAlignment = Alignment.Center,
        ) {
            var viewport by remember { mutableStateOf(IntSize.Zero) }
            var source by remember { mutableStateOf(Size.Zero) }
            var scale by remember { mutableFloatStateOf(1f) }
            var offset by remember { mutableStateOf(Offset.Zero) }
            val scope = rememberCoroutineScope()
            var zoomJob by remember { mutableStateOf<Job?>(null) }

            fun anchoredOffset(point: Offset, next: Float, pan: Offset = Offset.Zero): Offset {
                val fit = minOf(viewport.width / source.width, viewport.height / source.height)
                val x = ((source.width * fit * next - viewport.width) / 2f).coerceAtLeast(0f)
                val y = ((source.height * fit * next - viewport.height) / 2f).coerceAtLeast(0f)
                val center = Offset(viewport.width / 2f, viewport.height / 2f)
                val anchor = if (point.isSpecified) point - center else Offset.Zero
                val moved = anchor + (offset - anchor) * (next / scale) + pan
                return Offset(moved.x.coerceIn(-x, x), moved.y.coerceIn(-y, y))
            }

            val transform = rememberTransformableState { centroid, zoom, pan, _ ->
                zoomJob?.cancel()
                zoomJob = null
                if (source.width > 0 && source.height > 0) {
                    val next = (scale * zoom).coerceIn(1f, 4f)
                    offset = anchoredOffset(centroid, next, pan)
                    scale = next
                }
            }
            Box(
                Modifier.fillMaxSize().clipToBounds().onSizeChanged {
                    zoomJob?.cancel()
                    zoomJob = null
                    viewport = it
                    scale = 1f
                    offset = Offset.Zero
                }.transformable(transform)
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = { tapOffset ->
                                zoomJob?.cancel()
                                if (source.width > 0 && source.height > 0) {
                                    val startScale = scale
                                    val startOffset = offset
                                    val targetScale = if (scale <= 1.01f) 2.2f else 1f
                                    val targetOffset = if (targetScale == 1f) Offset.Zero else anchoredOffset(tapOffset, targetScale)
                                    zoomJob = scope.launch {
                                        animate(0f, 1f, animationSpec = Motion.emphasizedTween()) { progress, _ ->
                                            scale = lerp(startScale, targetScale, progress)
                                            offset = lerp(startOffset, targetOffset, progress)
                                        }
                                    }
                                }
                            },
                            onTap = { if (scale <= 1.01f) currentOnDismiss() },
                        )
                    },
            ) {
                SubcomposeAsyncImage(
                    model = originalRequest(image, imageCacheSalt),
                    contentDescription = stringResource(Res.string.ui_original_image),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        alpha = enterAlpha
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
                    onSuccess = {
                        val bitmap = it.result.image
                        source = Size(bitmap.width.toFloat(), bitmap.height.toFloat())
                    },
                    error = {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Surface(shape = MaterialTheme.shapes.medium) { OriginalUnavailable() }
                        }
                    },
                )
            }
            IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(48.dp)
                .graphicsLayer { alpha = enterAlpha }.background(Color.Black.copy(alpha = 0.56f), CircleShape)) {
                Icon(Icons.Outlined.Close, stringResource(Res.string.ui_close), tint = Color.White)
            }
        }
    }
}
