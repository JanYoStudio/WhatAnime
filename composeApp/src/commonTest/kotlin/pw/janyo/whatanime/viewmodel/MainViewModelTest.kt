package pw.janyo.whatanime.viewmodel

import androidx.lifecycle.viewModelScope
import io.github.vinceglb.filekit.PlatformFile
import kotlin.test.assertNull
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.test.resetMain
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFalse
import pw.janyo.whatanime.model.PlaybackPhase
import pw.janyo.whatanime.model.PlaybackPreviewMetadata
import pw.janyo.whatanime.model.QuotaRefreshTracker
import pw.janyo.whatanime.model.AniListTitleResult
import pw.janyo.whatanime.model.SearchAniListResult
import pw.janyo.whatanime.model.SearchAnimeResultItem
import pw.janyo.whatanime.model.SearchPhase
import pw.janyo.whatanime.model.SearchPreferences
import pw.janyo.whatanime.model.candidateKeys
import pw.janyo.whatanime.repository.ImageSearchGateway
import pw.janyo.whatanime.repository.ImageSearchOutput
import pw.janyo.whatanime.repository.SearchInputException
import pw.janyo.whatanime.repository.SearchFailure

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelTest {
    private val driver = RecordingPlaybackDriver()
    private val playback = PlaybackCoordinator(factory = { driver })
    private val tracker = QuotaRefreshTracker()
    private val image = PlatformFile("input.png")
    private fun candidate(adult: Boolean = false) = SearchAnimeResultItem(
        SearchAniListResult(title = AniListTitleResult("test"), adult = adult),
        "test", video = "https://example.invalid/video", image = "https://example.invalid/image",
    )

    @Test
    fun repeatedInputBeforeCoroutineRunsStartsOnlyOneSearch() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val reply = CompletableDeferred<ImageSearchOutput>()
        var calls = 0
        val vm = MainViewModel(ImageSearchGateway { _, _ -> calls++; reply.await() }, SearchPreferences(), playback, tracker) { it.name }
        try {
            vm.searchImageFile(image)
            vm.searchImageFile(PlatformFile("other.png"))
            assertEquals(SearchPhase.Loading, vm.searchState.value.phase)
            runCurrent()
            assertEquals(1, calls)
            reply.complete(ImageSearchOutput(image, listOf(candidate())))
            runCurrent()
            assertEquals(SearchPhase.Success, vm.searchState.value.phase)
        } finally {
            vm.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun displayNameFollowsGatewayOutputWhenCacheImageIsReused() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val cached = PlatformFile("0123456789abcdef0123456789abcdef")
        val responses = ArrayDeque(listOf(
            ImageSearchOutput(cached, listOf(candidate()), displayName = "原图.png"),
            ImageSearchOutput(cached, listOf(candidate()), consumedQuota = false, displayName = "renamed.jpg"),
        ))
        val vm = MainViewModel(ImageSearchGateway { _, _ -> responses.removeFirst() }, SearchPreferences(), playback, tracker)
        try {
            vm.searchImageFile(image)
            runCurrent()
            assertEquals(cached, vm.searchState.value.image)
            assertEquals("原图.png", vm.searchState.value.displayName)

            vm.searchImageFile(PlatformFile("other-input.jpg"))
            runCurrent()
            assertEquals(cached, vm.searchState.value.image)
            assertEquals("renamed.jpg", vm.searchState.value.displayName)
        } finally {
            vm.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun fileFailureReturnsToIdleWithoutLeakingExceptionText() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val vm = MainViewModel(
            ImageSearchGateway { _, _ -> throw SearchInputException(SearchFailure.TooLarge) },
            SearchPreferences(), playback, tracker,
        ) { "safe:${it.name}" }
        try {
            vm.searchImageFile(image)
            runCurrent()
            assertEquals(SearchPhase.Idle, vm.searchState.value.phase)
            assertEquals("safe:TooLarge", vm.searchState.value.errorMessage)
            assertFalse(tracker.dirty.value)
        } finally {
            vm.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun networkFailureClearsCandidatesAndUsesSafeMessage() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        var calls = 0
        val vm = MainViewModel(ImageSearchGateway { file, _ ->
            if (++calls == 1) ImageSearchOutput(file, listOf(candidate()))
            else throw IllegalStateException("secret-key-in-url")
        }, SearchPreferences(), playback, tracker) { "safe error" }
        try {
            vm.searchImageFile(image)
            runCurrent()
            tracker.clear()
            vm.searchImageFile(PlatformFile("replacement.png"))
            runCurrent()
            assertEquals(SearchPhase.Error, vm.searchState.value.phase)
            assertTrue(vm.searchState.value.results.isEmpty())
            assertEquals("safe error", vm.searchState.value.errorMessage)
            assertFalse(tracker.dirty.value)
        } finally {
            vm.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun cancellationLeavesNoPermanentLoadingOrError() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val vm = MainViewModel(
            ImageSearchGateway { _, _ -> throw kotlinx.coroutines.CancellationException() }, SearchPreferences(), playback, tracker,
        ) { "must not surface cancellation" }
        try {
            vm.searchImageFile(image)
            runCurrent()
            assertEquals(SearchPhase.Idle, vm.searchState.value.phase)
            assertEquals(null, vm.searchState.value.errorMessage)
            assertFalse(tracker.dirty.value)
        } finally { vm.viewModelScope.cancel(); Dispatchers.resetMain() }
    }

    @Test
    fun cacheCopyFailureReturnsToSelectionAndRetryUsesSameInput() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        var calls = 0
        val vm = MainViewModel(ImageSearchGateway { file, _ ->
            when (++calls) {
                1 -> throw SearchInputException(SearchFailure.CacheUnavailable)
                2 -> throw IllegalStateException("network")
                else -> ImageSearchOutput(file, listOf(candidate()))
            }
        }, SearchPreferences(), playback, tracker) { it.name }
        try {
            vm.searchImageFile(image); runCurrent()
            assertEquals(SearchPhase.Idle, vm.searchState.value.phase)
            vm.searchImageFile(image); runCurrent()
            assertEquals(SearchPhase.Error, vm.searchState.value.phase)
            vm.retry(); runCurrent()
            assertEquals(SearchPhase.Success, vm.searchState.value.phase)
            assertEquals(image, vm.searchState.value.image)
            assertEquals(3, calls)
        } finally { vm.viewModelScope.cancel(); Dispatchers.resetMain() }
    }

    @Test
    fun restoredWorkspaceNeverAutomaticallyResubmits() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        var calls = 0
        val vm = MainViewModel(
            ImageSearchGateway { file, _ -> calls++; ImageSearchOutput(file, emptyList()) },
            SearchPreferences(), playback, tracker,
            savedStateHandle = androidx.lifecycle.SavedStateHandle(mapOf("has_search" to true)),
        ) { it.name }
        try {
            runCurrent()
            assertEquals(0, calls)
            assertEquals(SearchPhase.Idle, vm.searchState.value.phase)
            assertTrue(vm.restorationNeedsSelection.value)
            assertFalse(tracker.dirty.value)
        } finally {
            vm.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun sharedFilterUpdatesAlreadyDisplayedResultsWithoutNetwork() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val preferences = SearchPreferences()
        var calls = 0
        val vm = MainViewModel(ImageSearchGateway { file, _ ->
            calls++
            ImageSearchOutput(file, listOf(candidate(true)))
        }, preferences, playback, tracker) { it.name }
        try {
            vm.searchImageFile(image)
            runCurrent()
            assertEquals(SearchPhase.Success, vm.searchState.value.phase)
            preferences.setHideAdult(true)
            runCurrent()
            assertEquals(SearchPhase.FilteredEmpty, vm.searchState.value.phase)
            assertEquals(1, calls)
        } finally {
            vm.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test fun onlyConsumedSearchMarksQuotaDirty() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val responses = ArrayDeque(listOf(
            ImageSearchOutput(image, listOf(candidate()), false),
            ImageSearchOutput(image, listOf(candidate())),
            ImageSearchOutput(image, listOf(candidate()), false),
            ImageSearchOutput(image, emptyList()),
        ))
        val vm = MainViewModel(ImageSearchGateway { _, _ -> responses.removeFirst() }, SearchPreferences(), playback, tracker)
        try {
            vm.searchImageFile(image); runCurrent()
            assertFalse(tracker.dirty.value)
            vm.searchImageFile(image); runCurrent()
            assertTrue(tracker.dirty.value)
            vm.searchImageFile(image); runCurrent()
            assertTrue(tracker.dirty.value)
            tracker.clear()
            vm.searchImageFile(image); runCurrent()
            assertEquals(SearchPhase.Empty, vm.searchState.value.phase)
            assertTrue(tracker.dirty.value)
            assertTrue(responses.isEmpty())
        } finally { vm.viewModelScope.cancel(); Dispatchers.resetMain() }
    }

    @Test fun webpChangesDoNotResubmitOrChangeCapturedCutMode() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val preferences = SearchPreferences()
        val modes = mutableListOf<Boolean>()
        val release = CompletableDeferred<Unit>()
        val vm = MainViewModel(ImageSearchGateway { file, cut ->
            modes += cut
            release.await()
            ImageSearchOutput(file, emptyList())
        }, preferences, playback, tracker)
        try {
            vm.searchImageFile(image)
            preferences.setCutBorders(true)
            runCurrent()
            preferences.setPreferWebp(true)
            assertTrue(vm.preferWebp.value)
            release.complete(Unit); runCurrent()
            assertEquals(listOf(false), modes)
            vm.searchImageFile(image); runCurrent()
            assertEquals(listOf(false, true), modes)
        } finally { vm.viewModelScope.cancel(); Dispatchers.resetMain() }
    }

    @Test fun playVideoForwardsUrlToInjectedCoordinator() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val vm = MainViewModel(ImageSearchGateway { _, _ -> error("不应搜索") }, SearchPreferences(), playback, tracker)
        try {
            vm.playVideo(candidate().copy(video = "https://example.invalid/video?size=s&lang=ja#p"))
            assertEquals(listOf("https://example.invalid/video?lang=ja&size=l#p"), driver.urls)
            assertEquals(1, driver.plays)
        } finally { playback.dispose(); vm.viewModelScope.cancel(); Dispatchers.resetMain() }
    }

    private class PreviewScenario {
        var time = 601_000L
        var calls = 0
        val preferences = SearchPreferences()
        val driver = RecordingPlaybackDriver()
        val playback = PlaybackCoordinator({ driver }, { time })
        val tracker = QuotaRefreshTracker()
        var respond: suspend (PlatformFile) -> ImageSearchOutput = { error("未设置搜索响应") }
        val vm = MainViewModel(
            ImageSearchGateway { file, _ ->
                calls++
                respond(file)
            },
            preferences, playback, tracker,
            now = { time }, expiredMessage = { "已过期" }, failureMessage = { it.name },
        )
    }

    private fun previewTest(block: PreviewScenario.(() -> Unit) -> Unit) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val scenario = PreviewScenario()
            try {
                scenario.block { runCurrent() }
            } finally {
                scenario.vm.viewModelScope.cancel()
                scenario.playback.dispose()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test fun expiredHistoryHitImmediatelyPublishesExpiredWorkspace() = previewTest { drain ->
        time = 601_001L
        val rows = listOf(candidate())
        respond = { ImageSearchOutput(it, rows, consumedQuota = false, savedAt = 1_000L) }
        vm.searchImageFile(image)
        drain()
        val state = vm.searchState.value
        assertEquals(SearchPhase.Success, state.phase)
        assertEquals(1_000L, state.savedAt)
        assertTrue(state.previewExpired)
        assertEquals(image, state.image)
        assertEquals(rows, state.results)
        assertEquals(candidateKeys(rows).single(), state.focusedCandidateKey)
        assertFalse(tracker.dirty.value)
        assertEquals("", vm.notice.value)
    }

    @Test fun playVideoForwardsCompletePreviewMetadata() = previewTest { drain ->
        val target = candidate().copy(
            aniList = SearchAniListResult(title = AniListTitleResult("晴窗")),
            fileName = "day.mp4", episode = JsonPrimitive(11),
            from = 438.5, to = 439.25, similarity = 0.637,
            video = "https://example.invalid/day",
        )
        respond = { ImageSearchOutput(it, listOf(candidate(), target), savedAt = 1_000L) }
        vm.searchImageFile(image)
        drain()
        vm.playVideo(vm.searchState.value.results[1])
        assertEquals(PlaybackPreviewMetadata("晴窗", "11", 438.5, 439.25, 0.637), playback.state.value.metadata)
        assertEquals(listOf("https://example.invalid/day?size=l"), driver.urls)
        assertEquals(1, driver.plays)
    }

    @Test fun playVideoFallsBackToFileNameAndFormatsEpisodeArray() = previewTest { drain ->
        val blank = candidate().copy(
            aniList = SearchAniListResult(title = AniListTitleResult("  ")),
            fileName = "double.mp4", episode = JsonArray(listOf(JsonPrimitive(3), JsonPrimitive(4))),
            from = null, to = null,
        )
        val missing = blank.copy(
            aniList = SearchAniListResult(title = AniListTitleResult(null)),
            fileName = "special.mp4", episode = null, video = "https://example.invalid/special",
        )
        respond = { ImageSearchOutput(it, listOf(blank, missing), savedAt = 1_000L) }
        vm.searchImageFile(image)
        drain()
        val rows = vm.searchState.value.results
        vm.playVideo(rows.first())
        assertEquals(PlaybackPreviewMetadata("double.mp4", "3, 4"), playback.state.value.metadata)
        vm.playVideo(rows.last())
        assertEquals(PlaybackPreviewMetadata("special.mp4"), playback.state.value.metadata)
        assertEquals(2, driver.plays)
    }

    @Test fun freshSearchPassesSaveTimeToPlayback() = previewTest { drain ->
        val row = candidate()
        respond = { ImageSearchOutput(it, listOf(row), savedAt = 1_000L) }
        vm.searchImageFile(image)
        drain()
        assertFalse(vm.searchState.value.previewExpired)
        vm.playVideo(row)
        assertEquals(1, driver.plays)
        assertFalse(playback.expiredNotice.value)
        // 只有协调器收到首次保存时间，跨过边界后独立重试才会被拒绝。
        time++
        assertFalse(playback.retry())
        assertTrue(playback.expiredNotice.value)
        assertEquals(1, driver.plays)
    }

    @Test fun playAfterDeadlineShowsNoticeWithoutStartingPlayer() = previewTest { drain ->
        val row = candidate()
        respond = { ImageSearchOutput(it, listOf(row), savedAt = 1_000L) }
        vm.searchImageFile(image)
        drain()
        assertFalse(vm.searchState.value.previewExpired)
        time++
        vm.playVideo(row)
        drain()
        assertTrue(vm.searchState.value.previewExpired)
        assertEquals(0, driver.plays)
        assertTrue(driver.urls.isEmpty())
        assertEquals(PlaybackPhase.Closed, playback.state.value.phase)
        assertFalse(playback.expiredNotice.value)
        assertEquals("已过期", vm.notice.value)
        vm.acknowledgeNotice()
        assertEquals("", vm.notice.value)
    }

    @Test fun manualExpiryRefreshKeepsSearchResultsAndFocus() = previewTest { drain ->
        val rows = listOf(candidate(), candidate().copy(fileName = "B"))
        respond = { ImageSearchOutput(it, rows, consumedQuota = false, savedAt = 1_000L) }
        vm.searchImageFile(image)
        drain()
        vm.selectCandidate(candidateKeys(rows).last())
        val before = vm.searchState.value
        vm.refreshPreviewExpiry()
        assertFalse(vm.searchState.value.previewExpired)
        time++
        vm.refreshPreviewExpiry()
        drain()
        assertEquals(before.copy(previewExpired = true), vm.searchState.value)
        assertEquals(1, calls)
        assertFalse(tracker.dirty.value)
        assertEquals("", vm.notice.value)
    }

    @Test fun selectionAndPreferenceChangesDoNotRepeatSearch() = previewTest { drain ->
        val rows = listOf(candidate(), candidate(true).copy(fileName = "B"), candidate().copy(fileName = "C"))
        val keys = candidateKeys(rows)
        respond = { ImageSearchOutput(it, rows, consumedQuota = false, savedAt = 1_000L) }
        vm.searchImageFile(image)
        drain()
        vm.selectCandidate(keys[2])
        preferences.setHideAdult(true)
        drain()
        assertEquals(listOf(rows[0], rows[2]), vm.searchState.value.results)
        assertEquals(keys[2], vm.searchState.value.focusedCandidateKey)
        preferences.setHideAdult(false)
        drain()
        vm.selectCandidate(keys[1])
        assertEquals(keys[1], vm.searchState.value.focusedCandidateKey)
        preferences.setHideAdult(true)
        drain()
        assertEquals(keys[0], vm.searchState.value.focusedCandidateKey)
        assertEquals(1, calls)
        assertEquals(0, driver.plays)
        assertFalse(tracker.dirty.value)
    }

    @Test fun replacementSearchClearsPreviousExpiryAndNotice() = previewTest { drain ->
        val replacement = PlatformFile("replacement.png")
        val row = candidate()
        time = 601_001L
        fun assertCleared(phase: SearchPhase) {
            val state = vm.searchState.value
            assertEquals(phase, state.phase)
            assertFalse(state.previewExpired)
            assertNull(state.savedAt)
            assertNull(state.focusedCandidateKey)
            assertEquals("", vm.notice.value)
        }

        for (outcome in listOf(SearchPhase.Success, SearchPhase.Error, SearchPhase.Idle)) {
            respond = { ImageSearchOutput(it, listOf(row), consumedQuota = false, savedAt = 1_000L) }
            vm.searchImageFile(image)
            drain()
            vm.playVideo(row)
            drain()
            assertTrue(vm.searchState.value.previewExpired)
            assertEquals("已过期", vm.notice.value)
            assertEquals(candidateKeys(listOf(row)).single(), vm.searchState.value.focusedCandidateKey)

            val pending = CompletableDeferred<ImageSearchOutput>()
            respond = { pending.await() }
            vm.searchImageFile(replacement)
            assertCleared(SearchPhase.Loading)
            drain()
            assertCleared(SearchPhase.Loading)
            val fresh = row.copy(fileName = "fresh")
            when (outcome) {
                SearchPhase.Success -> pending.complete(ImageSearchOutput(replacement, listOf(fresh), savedAt = time))
                SearchPhase.Error -> pending.completeExceptionally(IllegalStateException("offline"))
                SearchPhase.Idle -> pending.completeExceptionally(SearchInputException(SearchFailure.TooLarge))
                else -> error("未预期的换图结果")
            }
            drain()
            if (outcome == SearchPhase.Success) {
                val state = vm.searchState.value
                assertEquals(SearchPhase.Success, state.phase)
                assertEquals(time, state.savedAt)
                assertEquals(candidateKeys(listOf(fresh)).single(), state.focusedCandidateKey)
                assertFalse(state.previewExpired)
                assertEquals("", vm.notice.value)
            } else {
                assertCleared(outcome)
                val failure = if (outcome == SearchPhase.Error) SearchFailure.SearchFailed else SearchFailure.TooLarge
                assertEquals(failure.name, vm.searchState.value.errorMessage)
            }
        }
    }
}

internal class RecordingPlaybackDriver : PlaybackDriver {
    val urls = mutableListOf<String>()
    var plays = 0
    var closes = 0
    override fun load(url: String) { urls += url }
    override fun play() { plays++ }
    override fun close() { closes++ }
}
