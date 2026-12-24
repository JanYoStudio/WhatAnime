package pw.janyo.whatanime.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import pw.janyo.whatanime.base.ComposeViewModel
import pw.janyo.whatanime.model.QuotaRefreshTracker
import pw.janyo.whatanime.model.SearchAnimeResultItem
import pw.janyo.whatanime.model.SearchPhase
import pw.janyo.whatanime.model.SearchPreferences
import pw.janyo.whatanime.model.toPreviewMetadata
import pw.janyo.whatanime.repository.ImageSearchGateway
import pw.janyo.whatanime.repository.SearchFailure
import pw.janyo.whatanime.repository.SearchInputException
import pw.janyo.whatanime.utils.isPreviewExpired
import whatanime.composeapp.generated.resources.*
import kotlin.time.Clock

class MainViewModel(
    private val gateway: ImageSearchGateway,
    private val preferences: SearchPreferences,
    private val playback: PlaybackCoordinator,
    private val quotaRefreshTracker: QuotaRefreshTracker,
    private val savedStateHandle: SavedStateHandle = SavedStateHandle(),
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val expiredMessage: suspend () -> String = { getString(Res.string.video_play_hint_410) },
    // failureMessage 保留在最后，兼容调用方的尾随 lambda。
    private val failureMessage: suspend (SearchFailure) -> String = { failure ->
        getString(when (failure) {
            SearchFailure.TooLarge -> Res.string.hint_file_too_large
            SearchFailure.FileUnavailable -> Res.string.hint_select_file_not_exist
            SearchFailure.CacheUnavailable -> Res.string.hint_cache_make_dir_error
            SearchFailure.SearchFailed -> Res.string.hint_search_error
        })
    },
) : ComposeViewModel() {
    // 兼容原先按位置传入第六个参数的调用。
    constructor(
        gateway: ImageSearchGateway,
        preferences: SearchPreferences,
        playback: PlaybackCoordinator,
        quotaRefreshTracker: QuotaRefreshTracker,
        savedStateHandle: SavedStateHandle,
        message: suspend (SearchFailure) -> String,
    ) : this(gateway, preferences, playback, quotaRefreshTracker, savedStateHandle, failureMessage = message)

    private val mutableNotice = MutableStateFlow("")
    val notice: StateFlow<String> = mutableNotice.asStateFlow()
    val preferWebp: StateFlow<Boolean> = preferences.preferWebp
    private val session = SearchSession(preferences.hideAdult.value)
    val searchState = session.state
    private val mutableRestoration = MutableStateFlow(savedStateHandle.get<Boolean>("has_search") == true)
    val restorationNeedsSelection = mutableRestoration.asStateFlow()

    init {
        viewModelScope.launch { preferences.hideAdult.collect { session.setHideAdult(it) } }
    }

    fun searchImageFile(imageFile: PlatformFile) {
        val requestId = session.begin(imageFile) ?: return
        // 恢复只保留工作区曾存在的标记；不保存凭据、响应、带 Token 的地址或悬空 Loading。
        savedStateHandle["has_search"] = true
        mutableRestoration.value = false
        mutableNotice.value = ""
        val cutBorders = preferences.cutBorders.value
        viewModelScope.launch {
            try {
                val response = gateway.search(imageFile, cutBorders)
                if (response.consumedQuota) quotaRefreshTracker.markDirty()
                session.complete(
                    requestId, response.image, response.results, response.displayName,
                    savedAt = response.savedAt, previewExpired = isPreviewExpired(response.savedAt, now()),
                )
            } catch (e: CancellationException) {
                session.cancel(requestId)
                throw e
            } catch (e: SearchInputException) {
                session.reject(requestId, failureMessage(e.failure))
            } catch (_: Exception) {
                session.fail(requestId, failureMessage(SearchFailure.SearchFailed))
            }
        }
    }

    fun retry() {
        if (searchState.value.phase != SearchPhase.Error) return
        searchState.value.image?.let(::searchImageFile)
    }

    fun acknowledgeError(requestId: Long) = session.acknowledgeError(requestId)

    fun acknowledgeNotice() { mutableNotice.value = "" }

    fun selectCandidate(key: String) = session.selectCandidate(key)

    fun refreshPreviewExpiry() { session.refreshPreviewExpiry(now()) }

    fun playVideo(result: SearchAnimeResultItem) {
        if (session.refreshPreviewExpiry(now())) {
            viewModelScope.launch { mutableNotice.value = expiredMessage() }
            return
        }
        playback.play(result.video, searchState.value.savedAt, result.toPreviewMetadata())
    }
}
