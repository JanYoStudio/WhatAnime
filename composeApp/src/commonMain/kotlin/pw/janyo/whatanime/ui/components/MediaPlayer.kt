package pw.janyo.whatanime.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import chaintech.videoplayer.host.MediaPlayerHost
import chaintech.videoplayer.model.VideoPlayerConfig
import chaintech.videoplayer.ui.video.VideoPlayerComposable

@Composable
fun PlatformMediaPlayerView(modifier: Modifier = Modifier, mediaPlayerHost: MediaPlayerHost) {
    VideoPlayerComposable(
        modifier = modifier,
        playerHost = mediaPlayerHost,
        playerConfig = VideoPlayerConfig(
            showControls = false,
            isPauseResumeEnabled = false,
            enableResumePlayback = false,
            isSeekBarVisible = false,
            isDurationVisible = false,
            isMuteControlEnabled = false,
            isFullScreenEnabled = false,
            isScreenLockEnabled = false,
            isSpeedControlEnabled = false,
            isZoomEnabled = false,
            isScreenResizeEnabled = false,
            isGestureVolumeControlEnabled = false,
            isFastForwardBackwardEnabled = false,
            enableLongPressFastForward = false,
            enablePIPControl = false,
            enableBackButton = false,
            // 空内容覆盖播放器自带的居中加载动画。
            loaderView = {},
        ),
    )
}
