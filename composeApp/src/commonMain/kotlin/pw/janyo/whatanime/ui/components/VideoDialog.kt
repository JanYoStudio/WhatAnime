package pw.janyo.whatanime.ui.components

import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import multiplatform.network.cmptoast.showToast
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import pw.janyo.whatanime.model.PlaybackPhase
import pw.janyo.whatanime.model.PlaybackPreviewMetadata
import pw.janyo.whatanime.model.PlaybackState
import pw.janyo.whatanime.ui.theme.tabularNumbers
import pw.janyo.whatanime.utils.formatClipTime
import pw.janyo.whatanime.utils.formatCompactTimeRange
import pw.janyo.whatanime.utils.formatDecimal
import pw.janyo.whatanime.viewmodel.PlaybackCoordinator
import pw.janyo.whatanime.ui.theme.Motion
import whatanime.composeapp.generated.resources.*

private const val VideoAspectRatio = 16f / 9f

@Composable
fun BuildVideoDialog() {
    val coordinator = koinInject<PlaybackCoordinator>()
    val state by coordinator.state.collectAsState()
    val expired by coordinator.expiredNotice.collectAsState()
    LaunchedEffect(expired) {
        if (expired) {
            coordinator.acknowledgeExpired()
            showToast(getString(Res.string.video_play_hint_410))
        }
    }
    if (state.phase == PlaybackPhase.Closed) return
    // 横竖屏切换时移动同一画布，避免原生播放器被销毁并从零开始。
    val sessionId = state.sessionId
    val canvas = remember(coordinator, sessionId) {
        movableContentOf { modifier: Modifier, buffering: Boolean ->
            PlaybackCanvas(sessionId, coordinator, buffering, modifier)
        }
    }
    // 播放器可能先报告就绪，再进入尚未取得时长的首次缓冲。
    val initialLoading = state.phase == PlaybackPhase.Loading ||
        (state.phase == PlaybackPhase.Playing && state.isBuffering && state.totalSeconds <= 0f)
    val midBuffering = state.phase == PlaybackPhase.Playing && state.isBuffering && !initialLoading
    Dialog(
        onDismissRequest = coordinator::close,
        properties = DialogProperties(
            usePlatformDefaultWidth = false, dismissOnBackPress = true, dismissOnClickOutside = true,
        ),
    ) {
        // 弹窗占满窗口，卡片外的点击由透明层接收，暗幕只由系统绘制。
        Box(Modifier.fillMaxSize().pointerInput(coordinator) { detectTapGestures { coordinator.close() } })
        BoxWithConstraints(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            val colors = MaterialTheme.colorScheme
            val isDark = colors.surface.luminance() < 0.5f
            val landscape = maxHeight < 480.dp && maxWidth >= 560.dp
            val cardWidth = minOf(maxWidth, if (landscape) 680.dp else 480.dp)
            val availableHeight = maxHeight
            Surface(
                modifier = Modifier.width(cardWidth),
                shape = MaterialTheme.shapes.large,
                color = if (isDark) colors.surfaceContainer else colors.surface,
                border = BorderStroke(1.dp, colors.outlineVariant),
                shadowElevation = 6.dp,
            ) {
                when {
                    state.phase == PlaybackPhase.Error -> PlaybackError(coordinator)
                    landscape -> {
                        val videoWidth = minOf(
                            (cardWidth - 248.dp).coerceAtLeast(220.dp),
                            (availableHeight - 24.dp).coerceAtLeast(120.dp) * VideoAspectRatio,
                        )
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            canvas(Modifier.width(videoWidth), midBuffering)
                            Column(Modifier.weight(1f).widthIn(min = 224.dp)
                                .verticalScroll(rememberScrollState()).padding(start = 12.dp)) {
                                PlaybackHeader(state.metadata, coordinator::close)
                                PlaybackControls(state, coordinator, initialLoading)
                            }
                        }
                    }
                    else -> {
                        val maxVideoHeight = (availableHeight - 188.dp).coerceAtLeast(112.dp)
                        Column(
                            Modifier.verticalScroll(rememberScrollState()).padding(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            PlaybackHeader(state.metadata, coordinator::close)
                            Spacer(Modifier.height(8.dp))
                            canvas(Modifier.widthIn(max = maxVideoHeight * VideoAspectRatio), midBuffering)
                            PlaybackControls(state, coordinator, initialLoading)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaybackHeader(metadata: PlaybackPreviewMetadata?, onClose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (metadata != null) {
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    metadata.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                val subtitle = listOfNotNull(
                    metadata.episode?.takeIf { it.isNotBlank() }?.let { stringResource(Res.string.ui_episode, it) },
                    formatCompactTimeRange(metadata.from, metadata.to)?.inlineText(),
                ).joinToString(" · ")
                if (subtitle.isNotEmpty()) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall.tabularNumbers, color = colors.onSurfaceVariant)
                }
            }
            val percentage = "${formatDecimal(metadata.similarity * 100, 1)}%"
            val similarityA11y = stringResource(Res.string.ui_similarity, percentage)
            Text(
                percentage, modifier = Modifier.semantics { contentDescription = similarityA11y },
                style = MaterialTheme.typography.titleMedium.tabularNumbers, fontWeight = FontWeight.Bold,
                color = colors.primary,
            )
        } else {
            Spacer(Modifier.weight(1f))
        }
        IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Outlined.Close, stringResource(Res.string.ui_close))
        }
    }
}

@Composable
private fun PlaybackCanvas(sessionId: Long, coordinator: PlaybackCoordinator, buffering: Boolean, modifier: Modifier) {
    Column(modifier) {
        Box(Modifier.aspectRatio(VideoAspectRatio).clip(MaterialTheme.shapes.extraSmall).background(Color(0xFF0A0D0E))) {
            key(sessionId) {
                coordinator.host?.let { PlatformMediaPlayerView(Modifier.fillMaxSize(), it) }
            }
        }
        Box(Modifier.fillMaxWidth().height(2.dp)) {
            androidx.compose.animation.AnimatedVisibility(
                visible = buffering, enter = fadeIn(Motion.quickTween()), exit = fadeOut(Motion.quickTween()),
            ) {
                LinearProgressIndicator(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun PlaybackControls(state: PlaybackState, coordinator: PlaybackCoordinator, initialLoading: Boolean) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.fillMaxWidth().heightIn(min = 44.dp).minimumInteractiveComponentSize(),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = initialLoading, transitionSpec = { Motion.fadeTransform() },
            modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center,
        ) { loading ->
            if (loading) {
                LinearProgressIndicator(
                    Modifier.fillMaxWidth().height(4.dp), color = colors.primary, trackColor = colors.surfaceContainerHighest,
                )
            } else {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    ClipProgress(state, coordinator::seekTo)
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            AnimatedContent(
                targetState = initialLoading, transitionSpec = { Motion.fadeTransform() },
                contentAlignment = Alignment.CenterStart,
            ) { loading ->
                if (loading) {
                    Text(
                        stringResource(Res.string.ui_loading_clip),
                        style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                    )
                } else {
                    PlayPauseButton(state.phase, coordinator::togglePlayPause)
                }
            }
        }
        PlaybackToggle(
            active = state.isLooping, onClick = coordinator::toggleLoop, icon = Icons.Filled.Repeat,
            label = stringResource(if (state.isLooping) Res.string.ui_loop_on else Res.string.ui_loop_off),
        )
        PlaybackToggle(
            active = state.isMuted, onClick = coordinator::toggleMute,
            icon = if (state.isMuted) Icons.AutoMirrored.Outlined.VolumeOff else Icons.AutoMirrored.Outlined.VolumeUp,
            label = stringResource(if (state.isMuted) Res.string.ui_unmute else Res.string.ui_mute),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RowScope.ClipProgress(state: PlaybackState, onSeek: (Float) -> Unit) {
    var scrubbingValue by remember(state.sessionId) { mutableStateOf<Float?>(null) }
    val displaySeconds = scrubbingValue ?: state.currentSeconds
    val timeStyle = MaterialTheme.typography.labelSmall.tabularNumbers
    val seekBarLabel = stringResource(Res.string.ui_seek_bar)
    val enabled = state.totalSeconds > 0f
    val colors = MaterialTheme.colorScheme
    val activeColor = if (enabled) colors.primary else colors.onSurface.copy(alpha = 0.38f)
    val trackColor = if (enabled) colors.surfaceContainerHighest else colors.onSurface.copy(alpha = 0.12f)
    Text(formatClipTime(displaySeconds), style = timeStyle)
    Slider(
        value = displaySeconds.coerceIn(0f, state.totalSeconds),
        onValueChange = { scrubbingValue = it },
        onValueChangeFinished = {
            scrubbingValue?.let(onSeek)
            scrubbingValue = null
        },
        valueRange = 0f..(state.totalSeconds.takeIf { it > 0f } ?: 1f),
        enabled = enabled,
        thumb = {
            Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(12.dp).background(activeColor, CircleShape))
            }
        },
        track = { sliderState ->
            val range = sliderState.valueRange
            val fraction = ((sliderState.value - range.start) /
                (range.endInclusive - range.start).coerceAtLeast(1e-6f)).coerceIn(0f, 1f)
            Box(Modifier.fillMaxWidth().height(4.dp).background(trackColor, CircleShape)) {
                Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(activeColor, CircleShape))
            }
        },
        modifier = Modifier.weight(1f).padding(horizontal = 8.dp).semantics { contentDescription = seekBarLabel },
    )
    Text(formatClipTime(state.totalSeconds), style = timeStyle)
}

@Composable
private fun PlayPauseButton(phase: PlaybackPhase, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    IconButton(onClick = onClick, modifier = Modifier.size(48.dp)) {
        Box(Modifier.size(40.dp).background(colors.primary, CircleShape), contentAlignment = Alignment.Center) {
            AnimatedContent(targetState = phase, transitionSpec = { Motion.iconSwapTransform() }) { current ->
                val (icon, label) = when (current) {
                    PlaybackPhase.Playing -> Icons.Filled.Pause to Res.string.ui_pause
                    PlaybackPhase.Ended -> Icons.Filled.Replay to Res.string.ui_replay
                    else -> Icons.Filled.PlayArrow to Res.string.ui_play
                }
                Icon(icon, stringResource(label), modifier = Modifier.size(22.dp), tint = colors.onPrimary)
            }
        }
    }
}

@Composable
private fun PlaybackToggle(active: Boolean, onClick: () -> Unit, icon: ImageVector, label: String) {
    val colors = MaterialTheme.colorScheme
    val fill by animateColorAsState(if (active) colors.primaryContainer else Color.Transparent, Motion.quickTween())
    val tint by animateColorAsState(if (active) colors.primary else colors.onSurfaceVariant, Motion.quickTween())
    IconButton(onClick = onClick, modifier = Modifier.size(48.dp).semantics { selected = active }) {
        Box(
            Modifier.size(36.dp).background(fill, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, label, tint = tint)
        }
    }
}

@Composable
private fun PlaybackError(coordinator: PlaybackCoordinator) {
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val opacity by animateFloatAsState(if (entered) 1f else 0f, Motion.standardTween())
    Column(
        Modifier.graphicsLayer { alpha = opacity }.verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Icons.Outlined.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
        Text(stringResource(Res.string.ui_clip_load_failed), style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { coordinator.retry() }) { Text(stringResource(Res.string.ui_retry)) }
            TextButton(onClick = coordinator::close) { Text(stringResource(Res.string.ui_close)) }
        }
    }
}
