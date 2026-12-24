package pw.janyo.whatanime.viewmodel

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import pw.janyo.whatanime.SettingsStorage
import pw.janyo.whatanime.base.ComposeViewModel
import pw.janyo.whatanime.httpResponses
import pw.janyo.whatanime.model.DebugHttpInfo
import pw.janyo.whatanime.model.QuotaRefreshTracker
import pw.janyo.whatanime.model.SearchPreferences
import pw.janyo.whatanime.repository.QuotaGateway
import pw.janyo.whatanime.ui.theme.NightMode
import pw.janyo.whatanime.ui.theme.Theme
import whatanime.composeapp.generated.resources.Res
import whatanime.composeapp.generated.resources.hint_unknown_error

class SettingsViewModel(
    private val quotaGateway: QuotaGateway,
    private val searchPreferences: SearchPreferences,
    private val quotaRefreshTracker: QuotaRefreshTracker,
    private val storage: SettingsStorage,
    private val nightModeSink: (NightMode) -> Unit = { Theme.nightMode.value = it },
    debugResponsesFlow: StateFlow<List<DebugHttpInfo>> = httpResponses.entries,
    private val failureMessage: suspend () -> String = { getString(Res.string.hint_unknown_error) },
) : ComposeViewModel() {
    private val mutableErrorMessage = MutableStateFlow("")
    val errorMessage = mutableErrorMessage.asStateFlow()
    val cutBorders = searchPreferences.cutBorders
    val hideSex = searchPreferences.hideAdult
    val preferWebp = searchPreferences.preferWebp
    private val mutableDebugMode = MutableStateFlow(storage.debugMode)
    val debugMode = mutableDebugMode.asStateFlow()
    private val mutableNightMode = MutableStateFlow(storage.nightMode)
    val nightMode = mutableNightMode.asStateFlow()
    private val mutableApiKey = MutableStateFlow(storage.apiKey)
    val customApiKey = mutableApiKey.asStateFlow()
    private val mutableHasApiKey = MutableStateFlow(customApiKey.value.isNotBlank())
    val hasApiKey = mutableHasApiKey.asStateFlow()
    private val quotaSession = QuotaSession()
    val quotaState = quotaSession.state
    private var initialized = false

    val httpResponsesFlow = combine(debugResponsesFlow, debugMode) { entries, enabled ->
        if (enabled) entries else emptyList()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun acknowledgeError() { mutableErrorMessage.value = "" }

    fun onScreenVisible() {
        if (!initialized) {
            initialized = true
            nightModeSink(nightMode.value)
        } else if (!quotaRefreshTracker.dirty.value) return
        refreshQuota()
    }

    fun setCutBorders(value: Boolean) {
        storage.cutBorders = value
        searchPreferences.setCutBorders(value)
    }

    fun setHideSex(hideSex: Boolean) {
        storage.hideSex = hideSex
        searchPreferences.setHideAdult(hideSex)
    }

    fun setDebugMode(debugMode: Boolean) {
        storage.debugMode = debugMode
        mutableDebugMode.value = debugMode
    }

    fun setPreferWebp(preferWebp: Boolean) {
        storage.preferWebp = preferWebp
        searchPreferences.setPreferWebp(preferWebp)
    }

    fun setNightMode(nightMode: NightMode) {
        storage.nightMode = nightMode
        mutableNightMode.value = nightMode
        nightModeSink(nightMode)
    }

    suspend fun saveApiKey(customApiKey: String): Boolean {
        return try {
            storage.apiKey = customApiKey
            mutableApiKey.value = customApiKey
            mutableHasApiKey.value = customApiKey.isNotBlank()
            acknowledgeError()
            refreshQuota(credentialChanged = true)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            mutableErrorMessage.value = failureMessage()
            false
        }
    }

    fun refreshQuota(credentialChanged: Boolean = false) {
        val requestId = quotaSession.begin(credentialChanged) ?: return
        quotaRefreshTracker.clear()
        val apiKey = customApiKey.value
        viewModelScope.launch {
            try {
                quotaSession.complete(requestId, quotaGateway.showQuota(apiKey))
            } catch (e: CancellationException) {
                quotaSession.fail(requestId)
                throw e
            } catch (_: Exception) {
                quotaSession.fail(requestId)
            }
        }
    }
}
