package pw.janyo.whatanime.model

import pw.janyo.whatanime.utils.formatEpisode

enum class PlaybackPhase { Closed, Loading, Playing, Paused, Ended, Error }

data class PlaybackPreviewMetadata(
    val title: String,
    val episode: String? = null,
    val from: Double? = null,
    val to: Double? = null,
    val similarity: Double = 0.0,
)

fun SearchAnimeResultItem.toPreviewMetadata() = PlaybackPreviewMetadata(
    title = aniList.title.native?.takeIf { it.isNotBlank() } ?: fileName,
    episode = formatEpisode(episode),
    from = from,
    to = to,
    similarity = similarity,
)

data class PlaybackState(
    val sessionId: Long = 0,
    val phase: PlaybackPhase = PlaybackPhase.Closed,
    val metadata: PlaybackPreviewMetadata? = null,
    val currentSeconds: Float = 0f,
    val totalSeconds: Float = 0f,
    val isBuffering: Boolean = false,
    val isMuted: Boolean = false,
    val isLooping: Boolean = false,
)
