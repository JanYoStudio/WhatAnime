package pw.janyo.whatanime.viewmodel

import chaintech.videoplayer.host.MediaPlayerEvent
import chaintech.videoplayer.host.MediaPlayerHost
import chaintech.videoplayer.model.ScreenResize
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import pw.janyo.whatanime.model.PlaybackPhase
import pw.janyo.whatanime.model.PlaybackPreviewMetadata
import pw.janyo.whatanime.model.PlaybackState
import pw.janyo.whatanime.utils.isPreviewExpired
import pw.janyo.whatanime.utils.previewUrl
import kotlin.time.Clock

sealed interface PlaybackEvent {
    data object Buffering : PlaybackEvent
    data object Ready : PlaybackEvent
    data object Paused : PlaybackEvent
    data object Resumed : PlaybackEvent
    data object Ended : PlaybackEvent
    data object Failed : PlaybackEvent
    data class PositionChanged(val seconds: Float) : PlaybackEvent
    data class DurationChanged(val seconds: Float) : PlaybackEvent
    data class MuteChanged(val muted: Boolean) : PlaybackEvent
}

private data class PlaybackRequest(
    val url: String,
    val savedAt: Long?,
    val metadata: PlaybackPreviewMetadata?,
)

interface PlaybackDriver {
    fun load(url: String)
    fun play()
    fun pause() {}
    fun seekTo(seconds: Float) {}
    fun setMuted(muted: Boolean) {}
    fun setLooping(looping: Boolean) {}
    fun close()
}

/** App 根部为唯一生命周期所有者。每次播放有独立回调身份，旧 host 无权修改新会话。 */
class PlaybackCoordinator(
    private val factory: ((PlaybackEvent) -> Unit) -> PlaybackDriver = { HostPlaybackDriver(it) },
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private val mutableState = MutableStateFlow(PlaybackState())
    val state = mutableState.asStateFlow()
    private val mutableExpiredNotice = MutableStateFlow(false)
    val expiredNotice = mutableExpiredNotice.asStateFlow()
    private var driver: PlaybackDriver? = null
    private var sequence = 0L
    private var lastRequest: PlaybackRequest? = null
    private var desiredPlaying = false
    val host: MediaPlayerHost? get() = (driver as? HostPlaybackDriver)?.host

    fun play(url: String, savedAt: Long? = null, metadata: PlaybackPreviewMetadata? = null): Boolean {
        close()
        mutableExpiredNotice.value = false
        if (isPreviewExpired(savedAt, now())) {
            mutableExpiredNotice.value = true
            return false
        }
        lastRequest = PlaybackRequest(url, savedAt, metadata)
        val sessionId = ++sequence
        desiredPlaying = true
        mutableState.value = PlaybackState(
            sessionId = sessionId, phase = PlaybackPhase.Loading, metadata = metadata, isBuffering = true,
        )
        try {
            driver = factory { event -> accept(sessionId, event) }
            driver?.load(previewUrl(url))
            if (desiredPlaying) driver?.play()
        } catch (e: CancellationException) {
            close()
            throw e
        } catch (_: Exception) {
            accept(sessionId, PlaybackEvent.Failed)
        }
        return true
    }

    fun retry(): Boolean {
        val request = lastRequest ?: return false
        return play(request.url, request.savedAt, request.metadata)
    }

    fun togglePlayPause() {
        val current = state.value
        when (current.phase) {
            PlaybackPhase.Playing -> {
                desiredPlaying = false
                mutableState.value = current.copy(phase = PlaybackPhase.Paused)
                driver?.pause()
            }
            PlaybackPhase.Paused -> {
                desiredPlaying = true
                mutableState.value = current.copy(phase = PlaybackPhase.Playing)
                driver?.play()
            }
            PlaybackPhase.Ended -> replay()
            else -> Unit
        }
    }

    fun replay(): Boolean {
        val request = lastRequest ?: return false
        val current = state.value
        if (current.phase == PlaybackPhase.Closed || current.phase == PlaybackPhase.Error || current.phase == PlaybackPhase.Loading) return false
        if (isPreviewExpired(request.savedAt, now())) {
            close()
            mutableExpiredNotice.value = true
            return false
        }
        desiredPlaying = true
        mutableState.value = current.copy(phase = PlaybackPhase.Playing, currentSeconds = 0f, isBuffering = false)
        driver?.seekTo(0f)
        driver?.play()
        return true
    }

    fun seekTo(seconds: Float) {
        val current = state.value
        if (!seconds.isFinite()) return
        when (current.phase) {
            PlaybackPhase.Playing, PlaybackPhase.Paused -> Unit
            PlaybackPhase.Ended -> desiredPlaying = false
            else -> return
        }
        val target = seconds.coerceIn(0f, current.totalSeconds.coerceAtLeast(0f))
        mutableState.value = current.copy(
            phase = if (current.phase == PlaybackPhase.Ended) PlaybackPhase.Paused else current.phase,
            currentSeconds = target,
        )
        driver?.seekTo(target)
    }

    fun toggleMute() {
        val current = state.value
        if (current.phase == PlaybackPhase.Closed || current.phase == PlaybackPhase.Error) return
        mutableState.value = current.copy(isMuted = !current.isMuted)
        driver?.setMuted(!current.isMuted)
    }

    fun toggleLoop() {
        val current = state.value
        if (current.phase == PlaybackPhase.Closed || current.phase == PlaybackPhase.Error) return
        mutableState.value = current.copy(isLooping = !current.isLooping)
        driver?.setLooping(!current.isLooping)
    }

    fun close() {
        ++sequence
        val previous = driver
        driver = null
        lastRequest = null
        desiredPlaying = false
        mutableState.value = PlaybackState(sequence, PlaybackPhase.Closed)
        try {
            previous?.close()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // 原生视图仍通过移出组合释放。
        }
    }

    fun onBackground() = close()
    fun dispose() = close()
    fun acknowledgeExpired() { mutableExpiredNotice.value = false }

    private fun accept(sessionId: Long, event: PlaybackEvent) {
        val current = state.value
        val phase = current.phase
        if (sessionId != current.sessionId || phase == PlaybackPhase.Closed || phase == PlaybackPhase.Error) return
        mutableState.value = when (event) {
            PlaybackEvent.Buffering -> current.copy(isBuffering = true)
            PlaybackEvent.Ready -> current.copy(
                isBuffering = false,
                phase = when {
                    phase != PlaybackPhase.Loading -> phase
                    desiredPlaying -> PlaybackPhase.Playing
                    else -> PlaybackPhase.Paused
                },
            )
            PlaybackEvent.Paused -> {
                // 播放器在结束后会同步补发暂停，保留片尾的重播入口。
                if (phase == PlaybackPhase.Ended) return
                desiredPlaying = false
                current.copy(phase = PlaybackPhase.Paused)
            }
            PlaybackEvent.Resumed -> {
                if (phase == PlaybackPhase.Ended) return
                desiredPlaying = true
                if (phase == PlaybackPhase.Loading) return
                current.copy(phase = PlaybackPhase.Playing)
            }
            PlaybackEvent.Ended -> {
                if (current.isLooping) {
                    // 部分平台的结束监听器捕获了初始循环值，主动续播并复查时效。
                    replay()
                    return
                }
                desiredPlaying = false
                current.copy(
                    phase = PlaybackPhase.Ended, isBuffering = false,
                    currentSeconds = current.totalSeconds.coerceAtLeast(current.currentSeconds),
                )
            }
            PlaybackEvent.Failed -> {
                desiredPlaying = false
                current.copy(phase = PlaybackPhase.Error, isBuffering = false)
            }
            is PlaybackEvent.PositionChanged -> {
                if (!event.seconds.isFinite() || phase == PlaybackPhase.Ended) return
                current.copy(currentSeconds = event.seconds.coerceAtLeast(0f))
            }
            is PlaybackEvent.DurationChanged -> {
                if (!event.seconds.isFinite()) return
                current.copy(totalSeconds = event.seconds.coerceAtLeast(0f))
            }
            is PlaybackEvent.MuteChanged -> current.copy(isMuted = event.muted)
        }
    }
}

private class HostPlaybackDriver(callback: (PlaybackEvent) -> Unit) : PlaybackDriver {
    val host = MediaPlayerHost(isLooping = false, isFullScreen = false, initialVideoFitMode = ScreenResize.FIT)

    init {
        host.onEvent = { event ->
            when (event) {
                is MediaPlayerEvent.BufferChange -> callback(if (event.isBuffering) PlaybackEvent.Buffering else PlaybackEvent.Ready)
                is MediaPlayerEvent.PauseChange -> callback(if (event.isPaused) PlaybackEvent.Paused else PlaybackEvent.Resumed)
                is MediaPlayerEvent.CurrentTimeChange -> callback(PlaybackEvent.PositionChanged(event.currentTime))
                is MediaPlayerEvent.TotalTimeChange -> callback(PlaybackEvent.DurationChanged(event.totalTime))
                is MediaPlayerEvent.MuteChange -> callback(PlaybackEvent.MuteChanged(event.isMuted))
                MediaPlayerEvent.MediaEnd -> callback(PlaybackEvent.Ended)
                else -> Unit
            }
        }
        // 当前库只暴露字符串错误，不解析可能携带 Token 的 details 猜测 HTTP 码。
        host.onError = { callback(PlaybackEvent.Failed) }
    }

    override fun load(url: String) = host.loadUrl(url)
    override fun play() = host.play()
    override fun pause() = host.pause()
    override fun seekTo(seconds: Float) = host.seekTo(seconds)
    override fun setMuted(muted: Boolean) = if (muted) host.mute() else host.unmute()
    override fun setLooping(looping: Boolean) = host.setLooping(looping)

    override fun close() {
        host.onEvent = null
        host.onError = null
        host.pause()
        host.resetMetadata()
        // CMPPlayer 的原生资源由移出组合后的 onDispose 释放，不存在 host.release() API。
    }
}
