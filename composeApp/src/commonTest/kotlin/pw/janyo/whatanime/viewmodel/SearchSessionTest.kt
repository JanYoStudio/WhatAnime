package pw.janyo.whatanime.viewmodel

import io.github.vinceglb.filekit.PlatformFile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import pw.janyo.whatanime.model.AniListTitleResult
import pw.janyo.whatanime.model.SearchAniListResult
import pw.janyo.whatanime.model.SearchAnimeResultItem
import pw.janyo.whatanime.model.SearchPhase
import pw.janyo.whatanime.model.candidateKeys

class SearchSessionTest {
    private val imageA = PlatformFile("a.png")
    private val imageB = PlatformFile("b.png")

    private fun result(title: String, adult: Boolean = false) = SearchAnimeResultItem(
        aniList = SearchAniListResult(title = AniListTitleResult(title), adult = adult),
        fileName = title,
        video = "https://example.invalid/preview",
        image = "https://example.invalid/image",
    )

    @Test
    fun displayNameSurvivesFilteringAndEmptyResults() {
        val session = SearchSession()
        val first = assertNotNull(session.begin(imageA))
        session.complete(first, imageA, listOf(result("adult", true)), displayName = "截图 A.png")
        assertEquals(SearchPhase.Success, session.state.value.phase)
        assertEquals("截图 A.png", session.state.value.displayName)

        session.setHideAdult(true)
        assertEquals(SearchPhase.FilteredEmpty, session.state.value.phase)
        assertEquals("截图 A.png", session.state.value.displayName)
        session.setHideAdult(false)
        assertEquals(SearchPhase.Success, session.state.value.phase)
        assertEquals("截图 A.png", session.state.value.displayName)

        val next = assertNotNull(session.begin(imageB))
        session.complete(next, imageB, emptyList(), displayName = "截图 B.png")
        assertEquals(SearchPhase.Empty, session.state.value.phase)
        assertEquals("截图 B.png", session.state.value.displayName)
    }

    @Test
    fun cancellingReplacementLeavesNoPreviousDisplayName() {
        val session = SearchSession()
        session.complete(assertNotNull(session.begin(imageA)), imageA, listOf(result("A")), displayName = "a.png")
        assertEquals("a.png", session.state.value.displayName)
        val next = assertNotNull(session.begin(imageB))
        assertNull(session.state.value.displayName)
        session.cancel(next)
        assertEquals(SearchPhase.Idle, session.state.value.phase)
        assertNull(session.state.value.image)
        assertNull(session.state.value.displayName)
    }

    @Test
    fun newImageNeverShowsPreviousCandidates() {
        val session = SearchSession()
        val a = assertNotNull(session.begin(imageA))
        session.complete(a, imageA, listOf(result("A")))
        val b = assertNotNull(session.begin(imageB))
        assertTrue(b > a)
        assertEquals(imageB, session.state.value.image)
        assertEquals(SearchPhase.Loading, session.state.value.phase)
        assertTrue(session.state.value.results.isEmpty())
        assertNull(session.state.value.errorMessage)
    }

    @Test
    fun emptyAndFilteredEmptyAreDifferentFromIdle() {
        val session = SearchSession(hideAdult = true)
        session.complete(assertNotNull(session.begin(imageA)), imageA, emptyList())
        assertEquals(SearchPhase.Empty, session.state.value.phase)
        session.complete(assertNotNull(session.begin(imageB)), imageB, listOf(result("adult", true)))
        assertEquals(SearchPhase.FilteredEmpty, session.state.value.phase)
        assertTrue(session.state.value.results.isEmpty())
    }

    @Test
    fun failedReplacementDoesNotRestorePreviousResults() {
        val session = SearchSession()
        session.complete(assertNotNull(session.begin(imageA)), imageA, listOf(result("A")))
        session.fail(assertNotNull(session.begin(imageB)), "network unavailable")
        assertEquals(SearchPhase.Error, session.state.value.phase)
        assertEquals(imageB, session.state.value.image)
        assertEquals("network unavailable", session.state.value.errorMessage)
        assertTrue(session.state.value.results.isEmpty())
    }

    @Test
    fun duplicateSubmissionIsRejectedWhileRequestIsActive() {
        val session = SearchSession()
        val request = assertNotNull(session.begin(imageA))
        assertNull(session.begin(imageB))
        assertEquals(imageA, session.state.value.image)
        session.complete(request, imageA, listOf(result("A")))
        assertNotNull(session.begin(imageB))
    }

    @Test
    fun lateCompletionAndFailureCannotReplaceCurrentImage() {
        val session = SearchSession()
        val a = assertNotNull(session.begin(imageA))
        session.complete(a, imageA, listOf(result("A")))
        val b = assertNotNull(session.begin(imageB))
        session.complete(a, imageA, listOf(result("late A")), displayName = "late")
        session.fail(a, "late failure")
        assertEquals(SearchPhase.Loading, session.state.value.phase)
        assertNull(session.state.value.displayName)
        session.complete(b, imageB, listOf(result("B")), displayName = "current.png")
        session.complete(a, imageA, listOf(result("late A")), displayName = "late")
        assertEquals("current.png", session.state.value.displayName)
        // 同一轮终态不能被重复回调覆盖。
        session.fail(b, "duplicate failure")
        assertEquals("B", session.state.value.results.single().fileName)
        assertEquals(SearchPhase.Success, session.state.value.phase)
    }

    @Test
    fun filteringImmediatelyRecomputesCurrentResultsWithoutSearching() {
        val session = SearchSession()
        session.complete(assertNotNull(session.begin(imageA)), imageA, listOf(result("adult", true)))
        session.setHideAdult(true)
        assertEquals(SearchPhase.FilteredEmpty, session.state.value.phase)
        assertTrue(session.state.value.results.isEmpty())
        session.setHideAdult(false)
        assertEquals(SearchPhase.Success, session.state.value.phase)
        assertEquals("adult", session.state.value.results.single().fileName)
    }

    @Test
    fun filterChangedDuringLoadingIsAppliedToReturnedCandidates() {
        val session = SearchSession()
        val request = assertNotNull(session.begin(imageA))
        session.setHideAdult(true)
        session.complete(request, imageA, listOf(result("safe"), result("adult", true)))
        assertEquals(listOf("safe"), session.state.value.results.map { it.fileName })
        assertFalse(session.state.value.results.any { it.aniList.adult })
    }

    @Test
    fun invalidInputResetsSafelyAndCannotBeResurrectedByLateResult() {
        val session = SearchSession()
        session.complete(assertNotNull(session.begin(imageB)), imageB, listOf(result("B")), displayName = "b.png")
        assertEquals("b.png", session.state.value.displayName)
        val request = assertNotNull(session.begin(imageA))
        session.reject(request, "too large")
        assertEquals(SearchPhase.Idle, session.state.value.phase)
        assertNull(session.state.value.image)
        assertNull(session.state.value.displayName)
        assertEquals("too large", session.state.value.errorMessage)
        session.complete(request, imageA, listOf(result("late")), displayName = "late")
        assertTrue(session.state.value.results.isEmpty())
        assertNull(session.state.value.displayName)
    }

    @Test
    fun errorAcknowledgementDoesNotTurnFailedSearchIntoEmptySuccess() {
        val session = SearchSession()
        session.fail(assertNotNull(session.begin(imageA)), "offline")
        val errorId = session.state.value.requestId
        session.acknowledgeError(errorId)
        assertEquals(SearchPhase.Error, session.state.value.phase)
        assertEquals("offline", session.state.value.errorMessage)
        assertTrue(session.state.value.errorAcknowledged)
        session.begin(imageB)
        session.acknowledgeError(errorId)
        assertFalse(session.state.value.errorAcknowledged)
    }

    @Test fun completionPublishesTimestampAndFirstVisibleFocus() {
        val session = SearchSession(hideAdult = true)
        val visible = listOf(result("A"), result("B"))
        session.complete(
            assertNotNull(session.begin(imageA)), imageA, listOf(result("hidden", true)) + visible,
            savedAt = 1_234L, previewExpired = true,
        )
        val state = session.state.value
        assertEquals(visible, state.results)
        assertEquals(candidateKeys(visible).first(), state.focusedCandidateKey)
        assertEquals(1_234L, state.savedAt)
        assertTrue(state.previewExpired)
    }

    @Test fun selectionChangesFocusWithoutReplacingResults() {
        val session = SearchSession()
        val rows = listOf(result("A"), result("B"))
        session.complete(assertNotNull(session.begin(imageA)), imageA, rows, savedAt = 5_000L)
        val initial = session.state.value
        val key = candidateKeys(rows).last()
        session.selectCandidate(key)
        val selected = initial.copy(focusedCandidateKey = key)
        assertEquals(selected, session.state.value)
        session.selectCandidate("missing")
        assertEquals(selected, session.state.value)
    }

    @Test fun adultFilteringPreservesOrRepairsFocus() {
        val session = SearchSession()
        val hidden = result("hidden", true)
        val rows = listOf(result("A"), hidden, result("B"))
        val keys = candidateKeys(rows)
        session.complete(assertNotNull(session.begin(imageA)), imageA, rows, savedAt = 123L)
        session.selectCandidate(keys.last())
        session.setHideAdult(true)
        assertEquals(keys.last(), session.state.value.focusedCandidateKey)
        session.setHideAdult(false)
        session.selectCandidate(keys[1])
        assertEquals(keys[1], session.state.value.focusedCandidateKey)
        session.setHideAdult(true)
        assertEquals(keys.first(), session.state.value.focusedCandidateKey)
        assertEquals(123L, session.state.value.savedAt)

        session.complete(assertNotNull(session.begin(imageB)), imageB, listOf(hidden))
        assertEquals(SearchPhase.FilteredEmpty, session.state.value.phase)
        assertNull(session.state.value.focusedCandidateKey)
        session.setHideAdult(false)
        assertEquals(keys[1], session.state.value.focusedCandidateKey)
    }

    @Test fun expiryUsesStrictTenMinuteBoundary() {
        val session = SearchSession()
        val rows = listOf(result("A"))
        session.complete(assertNotNull(session.begin(imageA)), imageA, rows)
        assertFalse(session.refreshPreviewExpiry(Long.MAX_VALUE))
        session.complete(assertNotNull(session.begin(imageB)), imageB, rows, savedAt = 1_000L)
        assertFalse(session.refreshPreviewExpiry(600_999L))
        assertFalse(session.refreshPreviewExpiry(601_000L))
        assertFalse(session.state.value.previewExpired)
        assertTrue(session.refreshPreviewExpiry(601_001L))
        assertTrue(session.state.value.previewExpired)
    }

    @Test fun expiryIsStickyAndPreservesWorkspace() {
        val session = SearchSession()
        val rows = listOf(result("A"), result("B"))
        session.complete(assertNotNull(session.begin(imageA)), imageA, rows, "示例.png", savedAt = 7L)
        session.selectCandidate(candidateKeys(rows).last())
        val before = session.state.value
        assertFalse(before.previewExpired)
        for (now in listOf(600_008L, 600_009L, 7L)) {
            assertTrue(session.refreshPreviewExpiry(now))
            assertEquals(before.copy(previewExpired = true), session.state.value)
        }
    }

    @Test fun newRequestAndTerminalFailuresResetPreviewState() {
        val session = SearchSession()
        fun checkReset(phase: SearchPhase) {
            val state = session.state.value
            assertEquals(phase, state.phase)
            assertNull(state.savedAt)
            assertNull(state.focusedCandidateKey)
            assertFalse(state.previewExpired)
            assertTrue(state.results.isEmpty())
        }
        for (action in listOf("cancel", "reject", "fail")) {
            val old = assertNotNull(session.begin(imageA))
            session.complete(old, imageA, listOf(result("A")), savedAt = 100L, previewExpired = true)
            assertTrue(session.state.value.previewExpired)
            assertNotNull(session.state.value.focusedCandidateKey)
            val current = assertNotNull(session.begin(imageB))
            checkReset(SearchPhase.Loading)
            session.complete(old, imageA, listOf(result("late")), savedAt = 100L, previewExpired = true)
            checkReset(SearchPhase.Loading)
            when (action) {
                "cancel" -> session.cancel(current)
                "reject" -> session.reject(current, "invalid")
                "fail" -> session.fail(current, "offline")
            }
            checkReset(if (action == "fail") SearchPhase.Error else SearchPhase.Idle)
        }
    }
}
