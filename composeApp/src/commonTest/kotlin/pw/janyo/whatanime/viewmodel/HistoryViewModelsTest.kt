package pw.janyo.whatanime.viewmodel

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.test.resetMain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import pw.janyo.whatanime.model.AnimationHistory
import pw.janyo.whatanime.model.AniListTitleResult
import pw.janyo.whatanime.model.SearchAniListResult
import pw.janyo.whatanime.model.SearchAnimeResult
import pw.janyo.whatanime.model.SearchAnimeResultItem
import pw.janyo.whatanime.model.DetailPhase
import pw.janyo.whatanime.model.SearchPreferences
import pw.janyo.whatanime.repository.DeleteHistoryResult
import pw.janyo.whatanime.repository.HistoryGateway
import pw.janyo.whatanime.repository.HistoryLookup

@OptIn(ExperimentalCoroutinesApi::class)
class HistoryViewModelsTest {
    private class Gateway : HistoryGateway {
        override val historyVersion = MutableStateFlow(0L)
        var reads = 0
        var detailReads = 0
        var detail: HistoryLookup? = null
        var afterSnapshot: suspend () -> Unit = {}
        var afterDelete: () -> Unit = {}

        fun insert(id: Int) {
            rows = rows + AnimationHistory().apply { this.id = id }
            historyVersion.value++
        }

        var rows = listOf(AnimationHistory().apply { id = 1; title = "A" })
        var failRead = false
        var failDelete = false
        var cleanupFailure = false
        override suspend fun queryAllHistory(): List<AnimationHistory> {
            if (failRead) error("private-token")
            reads++
            val snapshot = rows
            afterSnapshot()
            return snapshot
        }
        override suspend fun getHistoryDetails(historyId: Int): HistoryLookup? {
            if (failRead) error("broken JSON including private-token")
            detailReads++
            return detail?.takeIf { it.historyId == historyId }
        }
        override suspend fun deleteHistory(historyId: Int): DeleteHistoryResult {
            if (failDelete) error("private-token")
            if (rows.any { it.id == historyId }) {
                rows = rows.filterNot { it.id == historyId }
                historyVersion.value++
                afterDelete()
            }
            return if (cleanupFailure) DeleteHistoryResult.CacheCleanupFailed else DeleteHistoryResult.Deleted
        }
    }

    @Test fun refreshFailureKeepsPreviouslyLoadedRows() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val gateway = Gateway()
        val vm = HistoryViewModel(gateway) { "safe error" }
        try {
            vm.refresh(); runCurrent()
            gateway.failRead = true
            vm.refresh(); runCurrent()
            assertEquals(listOf(1), vm.historyListState.value.list.map { it.id })
            assertFalse(vm.historyListState.value.loading)
            assertEquals("safe error", vm.historyListState.value.errorMessage)
        } finally { vm.viewModelScope.cancel(); Dispatchers.resetMain() }
    }

    @Test fun databaseFailureKeepsRowButCleanupFailureDoesNotRestoreDeletedRow() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val gateway = Gateway()
        val vm = HistoryViewModel(gateway) { "safe error" }
        try {
            vm.refresh(); runCurrent()
            gateway.failDelete = true
            vm.deleteHistory(1); runCurrent()
            assertEquals(1, vm.historyListState.value.list.size)
            assertEquals(0L, gateway.historyVersion.value)
            gateway.failDelete = false
            gateway.cleanupFailure = true
            vm.deleteHistory(1); runCurrent()
            assertTrue(vm.historyListState.value.list.isEmpty())
            assertTrue(vm.historyListState.value.cleanupFailed)
            assertEquals(1L, gateway.historyVersion.value)
            assertTrue(vm.historyListState.value.deletingIds.isEmpty())
        } finally { vm.viewModelScope.cancel(); Dispatchers.resetMain() }
    }

    @Test fun missingDetailAndBrokenJsonAreDistinctStates() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val gateway = Gateway()
        val vm = DetailViewModel(gateway, SearchPreferences(), PlaybackCoordinator(factory = { error("不应播放") }))
        try {
            vm.loadHistoryDetail(1); runCurrent()
            assertEquals(DetailPhase.NotFound, vm.detailState.value.phase)
            gateway.failRead = true
            vm.loadHistoryDetail(1); runCurrent()
            assertEquals(DetailPhase.Error, vm.detailState.value.phase)
            assertTrue(vm.detailState.value.results.isEmpty())
        } finally { vm.viewModelScope.cancel(); Dispatchers.resetMain() }
    }

    private fun historyTest(block: (HistoryViewModel, Gateway, () -> Unit) -> Unit) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val gateway = Gateway()
        val vm = HistoryViewModel(gateway) { "读取失败" }
        try { block(vm, gateway) { runCurrent() } }
        finally { vm.viewModelScope.cancel(); Dispatchers.resetMain() }
    }

    @Test fun firstVisibilityLoadsOnceAndUnchangedVersionSkipsRead() = historyTest { vm, gateway, drain ->
        gateway.rows = emptyList()
        vm.refreshIfNeeded()
        assertTrue(vm.historyListState.value.loading)
        vm.refreshIfNeeded(); drain()
        assertTrue(vm.historyListState.value.loaded)
        assertFalse(vm.historyListState.value.loading)
        vm.refreshIfNeeded(); drain()
        assertEquals(1, gateway.reads)
    }

    @Test fun changedVersionRefreshesSilentlyAndCoalescesQueuedReads() = historyTest { vm, gateway, drain ->
        vm.refreshIfNeeded(); drain()
        gateway.insert(2)
        val release = CompletableDeferred<Unit>()
        gateway.afterSnapshot = { release.await() }
        vm.refreshIfNeeded(); vm.refreshIfNeeded(); drain()
        assertEquals(2, gateway.reads)
        assertFalse(vm.historyListState.value.loading)
        assertEquals(listOf(1), vm.historyListState.value.list.map { it.id })
        release.complete(Unit); drain()
        assertEquals(listOf(1, 2), vm.historyListState.value.list.map { it.id })
        assertEquals(2, gateway.reads)
    }

    @Test fun silentFailureRetainsRowsAndRetriesSameVersion() = historyTest { vm, gateway, drain ->
        vm.refreshIfNeeded(); drain()
        gateway.insert(2)
        gateway.failRead = true
        vm.refreshIfNeeded(); drain()
        assertEquals("读取失败", vm.historyListState.value.errorMessage)
        assertEquals(listOf(1), vm.historyListState.value.list.map { it.id })
        assertFalse(vm.historyListState.value.loading)
        gateway.failRead = false
        vm.refreshIfNeeded(); drain()
        assertEquals(listOf(1, 2), vm.historyListState.value.list.map { it.id })
        assertEquals("", vm.historyListState.value.errorMessage)
    }

    @Test fun manualRefreshForcesLoadingAtCurrentVersion() = historyTest { vm, gateway, drain ->
        vm.refreshIfNeeded(); drain()
        gateway.afterSnapshot = { throw CancellationException() }
        vm.refresh()
        assertTrue(vm.historyListState.value.loading)
        drain()
        assertFalse(vm.historyListState.value.loading)
        assertEquals("", vm.historyListState.value.errorMessage)
        gateway.afterSnapshot = {}
        vm.refresh(); drain()
        assertEquals(3, gateway.reads)
    }

    @Test fun writeDuringReadIsNotAcknowledgedByOldSnapshot() = historyTest { vm, gateway, drain ->
        gateway.afterSnapshot = { gateway.insert(2); gateway.afterSnapshot = {} }
        vm.refresh(); drain()
        assertEquals(listOf(1), vm.historyListState.value.list.map { it.id })
        vm.refreshIfNeeded(); drain()
        assertEquals(listOf(1, 2), vm.historyListState.value.list.map { it.id })
    }

    @Test fun deleteSyncsOnlyItsOwnVersion() = historyTest { vm, gateway, drain ->
        gateway.insert(2)
        vm.refresh(); drain()
        vm.deleteHistory(1); drain()
        vm.refreshIfNeeded(); drain()
        assertEquals(1, gateway.reads)
        gateway.afterDelete = { gateway.insert(3) }
        vm.deleteHistory(2); drain()
        vm.refreshIfNeeded(); drain()
        assertEquals(listOf(3), vm.historyListState.value.list.map { it.id })
        assertEquals(2, gateway.reads)
    }

    private val candidate = SearchAnimeResultItem(
        SearchAniListResult(title = AniListTitleResult("A")), "ep", video = "https://example.invalid/v", image = "img",
    )
    private fun detailGateway() = Gateway().apply {
        detail = HistoryLookup(1, "image.png", 1000L, SearchAnimeResult(result = listOf(candidate)))
    }

    @Test fun detailObservesWebpWithoutReloadingHistory() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val gateway = detailGateway()
        val preferences = SearchPreferences()
        val vm = DetailViewModel(gateway, preferences, PlaybackCoordinator(factory = { error("不应播放") }))
        try {
            vm.loadHistoryDetail(1); runCurrent()
            assertFalse(vm.preferWebp.value)
            preferences.setPreferWebp(true); runCurrent()
            assertTrue(vm.preferWebp.value)
            assertEquals(1, gateway.detailReads)
            assertEquals(listOf(candidate), vm.detailState.value.results)
        } finally { vm.viewModelScope.cancel(); Dispatchers.resetMain() }
    }

    @Test fun detailPlayVideoChecksExpirationBeforePlaying() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        var time = 601000L
        val driver = RecordingPlaybackDriver()
        val playback = PlaybackCoordinator({ driver }, { time })
        val vm = DetailViewModel(detailGateway(), SearchPreferences(), playback, now = { time }, expiredMessage = { "已过期" })
        try {
            vm.loadHistoryDetail(1); runCurrent()
            vm.playVideo(candidate)
            assertEquals(listOf("https://example.invalid/v?size=l"), driver.urls)
            assertEquals(1, driver.plays)
            assertEquals("", vm.notice.value)
            time++
            val session = playback.state.value
            vm.playVideo(candidate); runCurrent()
            assertEquals(session, playback.state.value)
            assertFalse(playback.expiredNotice.value)
            assertEquals(0, driver.closes)
            assertEquals(1, driver.plays)
            assertEquals("已过期", vm.notice.value)
            vm.acknowledgeNotice()
            assertEquals("", vm.notice.value)
            // 协调器重试会重新检查首次转发的 savedAt，遗漏该参数会错误地再次播放。
            assertFalse(playback.retry())
            assertTrue(playback.expiredNotice.value)
            assertEquals(1, driver.plays)
        } finally { playback.dispose(); vm.viewModelScope.cancel(); Dispatchers.resetMain() }
    }
}
