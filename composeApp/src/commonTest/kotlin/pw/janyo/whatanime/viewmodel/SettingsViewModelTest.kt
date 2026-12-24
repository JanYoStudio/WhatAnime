package pw.janyo.whatanime.viewmodel

import androidx.lifecycle.viewModelScope
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.*
import pw.janyo.whatanime.SettingsStorage
import pw.janyo.whatanime.model.*
import pw.janyo.whatanime.repository.ImageSearchGateway
import pw.janyo.whatanime.repository.ImageSearchOutput
import pw.janyo.whatanime.repository.QuotaGateway
import pw.janyo.whatanime.ui.theme.NightMode
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    private class Storage : SettingsStorage {
        var writeFailure: Exception? = null
        override var apiKey = "first"
            set(value) {
                writeFailure?.let { throw it }
                field = value
            }
        override var cutBorders = false
        override var hideSex = false
        override var preferWebp = false
        override var nightMode = NightMode.ON
        override var debugMode = false
    }

    private class Fixture {
        val storage = Storage()
        val preferences = SearchPreferences()
        val tracker = QuotaRefreshTracker()
        val responses = MutableStateFlow(emptyList<DebugHttpInfo>())
        val themes = mutableListOf<NightMode>()
        val keys = mutableListOf<String>()
        val replies = mutableListOf<CompletableDeferred<SearchQuota>>()
        val quota = SearchQuota(quota = 100, quotaUsed = 7)
        val vm = SettingsViewModel(
            quotaGateway = QuotaGateway { key ->
                keys += key
                val reply = CompletableDeferred<SearchQuota>()
                replies += reply
                reply.await()
            },
            searchPreferences = preferences,
            quotaRefreshTracker = tracker,
            storage = storage,
            nightModeSink = { themes += it },
            debugResponsesFlow = responses,
            failureMessage = { "保存失败" },
        )
    }

    private fun settingsTest(block: suspend Fixture.(() -> Unit) -> Unit) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val fixture = Fixture()
        try { fixture.block { runCurrent() } }
        finally { fixture.vm.viewModelScope.cancel(); Dispatchers.resetMain() }
    }

    @Test fun firstVisibilityInitializesOnceAndCleanReentrySkipsQuota() = settingsTest { drain ->
        assertEquals(QuotaPhase.NotLoaded, vm.quotaState.value.phase)
        assertTrue(vm.hasApiKey.value)
        vm.onScreenVisible(); drain()
        assertEquals(QuotaPhase.Loading, vm.quotaState.value.phase)
        replies.single().complete(quota); drain()
        vm.onScreenVisible(); drain()
        assertEquals(listOf(NightMode.ON), themes)
        assertEquals(listOf("first"), keys)
        assertEquals(quota, vm.quotaState.value.value)
        assertEquals(QuotaPhase.Ready, vm.quotaState.value.phase)
    }

    @Test fun dirtyReentryRefreshesOnceAndManualRefreshStillWorks() = settingsTest { drain ->
        vm.onScreenVisible(); drain()
        replies.single().complete(quota); drain()
        tracker.markDirty(); tracker.markDirty()
        vm.onScreenVisible()
        assertFalse(tracker.dirty.value)
        drain()
        assertEquals(2, replies.size)
        replies.last().complete(quota); drain()
        vm.onScreenVisible(); drain()
        assertEquals(2, replies.size)
        vm.refreshQuota(); drain()
        assertEquals(3, replies.size)
    }

    @Test fun rejectedRefreshDoesNotLoseNewDirtyMark() = settingsTest { drain ->
        vm.onScreenVisible(); drain()
        tracker.markDirty()
        vm.onScreenVisible(); drain()
        assertTrue(tracker.dirty.value)
        assertEquals(1, replies.size)
        replies.single().complete(quota); drain()
        assertEquals(QuotaPhase.Ready, vm.quotaState.value.phase)
        assertTrue(tracker.dirty.value)
        vm.onScreenVisible(); drain()
        assertFalse(tracker.dirty.value)
        assertEquals(2, replies.size)
        assertEquals(QuotaPhase.Loading, vm.quotaState.value.phase)
        val latest = quota.copy(quotaUsed = 8)
        replies.last().complete(latest); drain()
        vm.onScreenVisible(); drain()
        assertEquals(latest, vm.quotaState.value.value)
        assertEquals(2, replies.size)
    }

    @Test fun savedOrClearedKeyInvalidatesOlderQuotaReplies() = settingsTest { drain ->
        vm.onScreenVisible(); drain()
        replies.single().complete(quota); drain()
        assertTrue(vm.saveApiKey("second")); drain()
        assertEquals("second", storage.apiKey)
        assertEquals("second", vm.customApiKey.value)
        assertTrue(vm.hasApiKey.value)
        assertNull(vm.quotaState.value.value)
        assertTrue(vm.saveApiKey("")); drain()
        assertFalse(vm.hasApiKey.value)
        assertEquals("", storage.apiKey)
        assertEquals("", vm.customApiKey.value)
        assertEquals(listOf("first", "second", ""), keys)
        val defaultQuota = SearchQuota(quota = 10)
        replies[2].complete(defaultQuota); drain()
        replies[1].complete(quota); drain()
        assertEquals(defaultQuota, vm.quotaState.value.value)
        assertEquals(QuotaPhase.Ready, vm.quotaState.value.phase)
    }

    @Test fun failedKeyWriteKeepsPreviousCredentialAndSafeMessage() = settingsTest { drain ->
        vm.onScreenVisible(); drain()
        replies.single().complete(quota); drain()
        tracker.markDirty()
        storage.writeFailure = IllegalStateException("sensitive-marker")
        assertFalse(vm.saveApiKey("")); drain()
        assertEquals("first", storage.apiKey)
        assertEquals("first", vm.customApiKey.value)
        assertTrue(vm.hasApiKey.value)
        assertEquals("保存失败", vm.errorMessage.value)
        assertEquals(quota, vm.quotaState.value.value)
        assertTrue(tracker.dirty.value)
        assertEquals(1, replies.size)
        vm.acknowledgeError()
        assertEquals("", vm.errorMessage.value)
    }

    @Test fun keyWriteCancellationIsPropagated() = settingsTest { drain ->
        storage.writeFailure = CancellationException()
        assertFailsWith<CancellationException> { vm.saveApiKey("second") }
        drain()
        assertEquals("first", storage.apiKey)
        assertEquals("", vm.errorMessage.value)
        assertTrue(replies.isEmpty())
    }

    @Test fun quotaFailureKeepsOnlySameCredentialStaleValue() = settingsTest { drain ->
        fun failRequest() {
            replies.last().completeExceptionally(IllegalStateException("sensitive-marker")); drain()
            assertEquals(QuotaPhase.Error, vm.quotaState.value.phase)
        }
        vm.onScreenVisible(); drain(); failRequest()
        assertNull(vm.quotaState.value.value)
        vm.refreshQuota(); drain()
        replies.last().complete(quota); drain()
        vm.refreshQuota(); drain(); failRequest()
        assertEquals(quota, vm.quotaState.value.value)
        assertTrue(vm.quotaState.value.stale)
        assertTrue(vm.saveApiKey("second")); drain(); failRequest()
        assertNull(vm.quotaState.value.value)
        assertFalse(vm.quotaState.value.stale)
        vm.refreshQuota(); drain()
        replies.last().complete(quota); drain()
        assertEquals(QuotaPhase.Ready, vm.quotaState.value.phase)
        assertFalse(vm.quotaState.value.stale)
    }

    @Test fun preferenceWritesReachSharedStateAndThemeSink() = settingsTest { drain ->
        vm.setCutBorders(true); vm.setHideSex(true); vm.setPreferWebp(true); vm.setNightMode(NightMode.OFF)
        drain()
        assertTrue(storage.cutBorders && preferences.cutBorders.value && vm.cutBorders.value)
        assertTrue(storage.hideSex && preferences.hideAdult.value && vm.hideSex.value)
        assertTrue(storage.preferWebp && preferences.preferWebp.value && vm.preferWebp.value)
        assertEquals(NightMode.OFF, storage.nightMode)
        assertEquals(NightMode.OFF, vm.nightMode.value)
        assertEquals(listOf(NightMode.OFF), themes)
        assertTrue(replies.isEmpty())
    }

    @Test fun debugFlowIsHiddenWhenDisabled() = settingsTest { drain ->
        val entry = DebugHttpInfo("search", "12:00", "{}")
        responses.value = listOf(entry); drain()
        assertTrue(vm.httpResponsesFlow.value.isEmpty())
        vm.setDebugMode(true); drain()
        assertTrue(storage.debugMode)
        assertEquals(listOf(entry), vm.httpResponsesFlow.value)
        responses.value = listOf(entry.copy(title = "quota")); drain()
        assertEquals("quota", vm.httpResponsesFlow.value.single().title)
        vm.setDebugMode(false); drain()
        assertFalse(storage.debugMode)
        assertTrue(vm.httpResponsesFlow.value.isEmpty())
        responses.value = listOf(entry); drain()
        assertTrue(vm.httpResponsesFlow.value.isEmpty())
    }

    @Test fun onlineSearchInvalidatesSettingsButHistoryHitDoesNot() = settingsTest { drain ->
        var calls = 0
        val main = MainViewModel(
            ImageSearchGateway { file, _ -> ImageSearchOutput(file, emptyList(), consumedQuota = ++calls == 1) },
            preferences, PlaybackCoordinator(factory = { error("不应播放") }), tracker,
        )
        try {
            vm.onScreenVisible(); drain()
            replies.single().complete(quota); drain()
            main.searchImageFile(PlatformFile("online.png")); drain()
            vm.onScreenVisible(); drain()
            assertEquals(2, replies.size)
            replies.last().complete(quota); drain()
            main.searchImageFile(PlatformFile("local.png")); drain()
            vm.onScreenVisible(); drain()
            assertEquals(2, calls)
            assertEquals(2, replies.size)
            assertFalse(tracker.dirty.value)
        } finally { main.viewModelScope.cancel() }
    }
}
