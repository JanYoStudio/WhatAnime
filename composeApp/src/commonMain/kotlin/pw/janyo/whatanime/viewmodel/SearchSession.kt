package pw.janyo.whatanime.viewmodel

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import pw.janyo.whatanime.model.candidateKeys
import pw.janyo.whatanime.model.resolveFocusedCandidateKey
import pw.janyo.whatanime.utils.isPreviewExpired
import pw.janyo.whatanime.model.SearchAnimeResultItem
import pw.janyo.whatanime.model.SearchPhase
import pw.janyo.whatanime.model.SearchState

/** 在所属 ViewModel 的主线程上调用；同步接纳操作先于启动异步 Job。 */
class SearchSession(hideAdult: Boolean = false) {
    private val mutableState = MutableStateFlow(SearchState())
    val state: StateFlow<SearchState> = mutableState.asStateFlow()
    private var sequence = 0L
    private var hideAdult = hideAdult
    private var rawResults: List<SearchAnimeResultItem> = emptyList()

    fun begin(image: PlatformFile): Long? {
        if (mutableState.value.phase == SearchPhase.Loading) return null
        val requestId = ++sequence
        rawResults = emptyList()
        mutableState.value = SearchState(requestId, SearchPhase.Loading, image)
        return requestId
    }

    fun complete(
        requestId: Long,
        image: PlatformFile,
        results: List<SearchAnimeResultItem>,
        displayName: String? = null,
        savedAt: Long? = null,
        previewExpired: Boolean = false,
    ) {
        if (!isActive(requestId)) return
        rawResults = results.toList()
        publishResults(mutableState.value.copy(
            image = image, displayName = displayName, savedAt = savedAt, previewExpired = previewExpired,
        ))
    }

    fun fail(requestId: Long, message: String) {
        if (!isActive(requestId)) return
        rawResults = emptyList()
        mutableState.value = mutableState.value.copy(
            phase = SearchPhase.Error,
            savedAt = null,
            focusedCandidateKey = null,
            previewExpired = false,
            results = emptyList(),
            errorMessage = message,
            errorAcknowledged = false,
        )
    }

    fun reject(requestId: Long, message: String) {
        if (!isActive(requestId)) return
        rawResults = emptyList()
        mutableState.value = SearchState(requestId = requestId, errorMessage = message)
    }

    fun cancel(requestId: Long) {
        if (!isActive(requestId)) return
        rawResults = emptyList()
        mutableState.value = SearchState(requestId = requestId)
    }

    fun setHideAdult(value: Boolean) {
        hideAdult = value
        when (mutableState.value.phase) {
            SearchPhase.Success, SearchPhase.Empty, SearchPhase.FilteredEmpty ->
                publishResults(mutableState.value)
            else -> Unit
        }
    }

    fun selectCandidate(key: String) {
        mutableState.update { current ->
            if (key in candidateKeys(current.results)) current.copy(focusedCandidateKey = key) else current
        }
    }

    fun refreshPreviewExpiry(nowMs: Long): Boolean {
        mutableState.update { current ->
            if (!current.previewExpired && isPreviewExpired(current.savedAt, nowMs)) {
                current.copy(previewExpired = true)
            } else current
        }
        return mutableState.value.previewExpired
    }

    fun acknowledgeError(requestId: Long) {
        val current = mutableState.value
        if (current.requestId == requestId && current.errorMessage != null) {
            mutableState.value = current.copy(errorAcknowledged = true)
        }
    }

    private fun isActive(requestId: Long): Boolean =
        mutableState.value.let { it.requestId == requestId && it.phase == SearchPhase.Loading }

    private fun publishResults(current: SearchState) {
        val visible = if (hideAdult) rawResults.filterNot { it.aniList.adult } else rawResults
        mutableState.value = current.copy(
            phase = when {
                rawResults.isEmpty() -> SearchPhase.Empty
                visible.isEmpty() -> SearchPhase.FilteredEmpty
                else -> SearchPhase.Success
            },
            results = visible,
            focusedCandidateKey = resolveFocusedCandidateKey(visible, current.focusedCandidateKey),
            errorMessage = null,
            errorAcknowledged = false,
        )
    }
}
