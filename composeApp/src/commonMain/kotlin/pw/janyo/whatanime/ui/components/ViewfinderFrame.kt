package pw.janyo.whatanime.ui.components

import androidx.compose.animation.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.SubcomposeAsyncImage
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import pw.janyo.whatanime.LocalLayoutSpec
import pw.janyo.whatanime.utils.nameOrNull
import pw.janyo.whatanime.ui.theme.Motion
import whatanime.composeapp.generated.resources.*

private val cacheFileNamePattern = Regex("[0-9a-fA-F]{32}")

internal fun visibleOriginalFileName(fileName: String?): String? =
    fileName?.trim()?.takeIf { it.isNotEmpty() && !cacheFileNamePattern.matches(it) }

@Composable
internal fun SearchHome(
    image: PlatformFile?, imageCacheSalt: Long, busy: Boolean, interrupted: Boolean,
    onChoose: () -> Unit, modifier: Modifier = Modifier,
) {
    val layout = LocalLayoutSpec.current
    val fileName by produceState<String?>(null, image, imageCacheSalt) {
        value = withContext(Dispatchers.IO) { visibleOriginalFileName(image?.nameOrNull()) }
    }
    val controls: @Composable () -> Unit = {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AnimatedContent(targetState = image == null, transitionSpec = { Motion.fadeTransform() }) { idle ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        stringResource(if (idle) Res.string.hint_select_to_search else Res.string.hint_searching),
                        style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                    )
                    Text(
                        if (idle) stringResource(Res.string.ui_image_limit)
                        else fileName ?: stringResource(Res.string.ui_current_image),
                        textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            AnimatedVisibility(visible = interrupted, enter = Motion.expandVerticalEnter(), exit = Motion.shrinkVerticalExit()) {
                Text(stringResource(Res.string.ui_interrupted), textAlign = TextAlign.Center)
            }
            Button(
                onClick = onChoose, enabled = !busy, shape = MaterialTheme.shapes.large,
                modifier = Modifier.padding(top = 12.dp).fillMaxWidth().heightIn(min = 56.dp),
            ) {
                Text(stringResource(Res.string.action_start_search), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val ratio = 398f / 367f
        val scroll = Modifier.verticalScroll(rememberScrollState()).padding(vertical = 12.dp)
        if (layout.dualPane || !layout.stickyImage) {
            val frameHeight = if (layout.stickyImage) 248.dp else minOf(maxHeight - 24.dp, 220.dp).coerceAtLeast(0.dp)
            Row(
                scroll.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    ViewfinderFrame(image, imageCacheSalt, busy, onChoose, Modifier.width(frameHeight * ratio).aspectRatio(ratio))
                }
                Box(Modifier.weight(1f)) { controls() }
            }
        } else {
            Column(
                scroll.widthIn(max = 480.dp).fillMaxWidth().padding(horizontal = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(32.dp),
            ) {
                val width = minOf(this@BoxWithConstraints.maxWidth - 64.dp, 268.dp).coerceAtLeast(0.dp)
                ViewfinderFrame(image, imageCacheSalt, busy, onChoose, Modifier.width(width).aspectRatio(ratio))
                controls()
            }
        }
    }
}

@Composable
private fun ViewfinderFrame(
    image: PlatformFile?, imageCacheSalt: Long, busy: Boolean, onChoose: () -> Unit, modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val label = stringResource(Res.string.action_start_search)
    val frameInset = 10.dp
    Box(modifier.clickable(enabled = !busy, role = Role.Button, onClick = onChoose)
        .semantics { contentDescription = label }) {
        Box(Modifier.fillMaxSize().padding(frameInset).clip(RoundedCornerShape(28.dp)), contentAlignment = Alignment.Center) {
            AnimatedContent(targetState = image, transitionSpec = { Motion.fadeTransform() }) { current ->
                if (current == null) {
                    val art = if (colors.surface.luminance() < 0.5f) Res.drawable.illustration_home_night
                        else Res.drawable.illustration_home_day
                    Image(painterResource(art), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                } else {
                    SubcomposeAsyncImage(
                        model = originalRequest(current, imageCacheSalt), contentDescription = null,
                        modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
                    )
                }
            }
            AnimatedVisibility(
                visible = image != null, enter = fadeIn(Motion.standardTween()), exit = fadeOut(Motion.quickTween()),
            ) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = colors.primary)
                }
            }
        }
        Canvas(Modifier.matchParentSize()) {
            val strokeWidth = 3.5.dp.toPx()
            val inset = strokeWidth / 2f
            val cornerRadius = 24.dp.toPx()
            val armStraight = 12.dp.toPx()
            val c = inset + cornerRadius
            val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
            repeat(4) { index ->
                // 以画布中心镜像，四角保持相同的圆弧半径和直臂长度。
                scale(if (index % 2 == 0) 1f else -1f, if (index < 2) 1f else -1f) {
                    val path = Path().apply {
                        moveTo(inset, c + armStraight)
                        lineTo(inset, c)
                        arcTo(Rect(Offset(c, c), cornerRadius), 180f, 90f, false)
                        lineTo(c + armStraight, inset)
                    }
                    drawPath(path, colors.primary, style = stroke)
                }
            }
        }
    }
}
