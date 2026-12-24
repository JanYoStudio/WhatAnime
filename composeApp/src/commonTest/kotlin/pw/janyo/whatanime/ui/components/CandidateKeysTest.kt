package pw.janyo.whatanime.ui.components

import pw.janyo.whatanime.model.AniListTitleResult
import pw.janyo.whatanime.model.SearchAniListResult
import pw.janyo.whatanime.model.SearchAnimeResultItem
import kotlin.test.*
import pw.janyo.whatanime.model.resolveFocusedCandidateKey

class CandidateKeysTest {
    private val hex = "0123456789abcdef".repeat(2)

    @Test fun missingAndBlankOriginalNamesAreHidden() {
        assertNull(visibleOriginalFileName(null))
        assertNull(visibleOriginalFileName(""))
        assertNull(visibleOriginalFileName(" \t\n "))
    }

    @Test fun cacheNamesAreHiddenRegardlessOfCaseOrSurroundingWhitespace() {
        val mixed = "0123456789aBcDeF".repeat(2)
        for (name in listOf(hex, hex.uppercase(), mixed, " \t$mixed\n ")) {
            assertNull(visibleOriginalFileName(name), "应隐藏缓存名 [$name]")
        }
    }

    @Test fun similarAndOrdinaryFileNamesRemainVisibleAfterTrimming() {
        val shorter = hex.dropLast(1)
        for (name in listOf(shorter, hex + "0", shorter + "g", "$hex.png", "动画 截图 01.jpg")) {
            assertEquals(name, visibleOriginalFileName(name))
        }
        assertEquals("动画 截图 01.jpg", visibleOriginalFileName("  动画 截图 01.jpg\t"))
    }

    private val item = SearchAnimeResultItem(
        SearchAniListResult(id = null, title = AniListTitleResult()), "a", from = null, to = null,
        video = "video", image = "https://example.invalid/a",
    )

    @Test fun uniqueCandidatesKeepKeysAcrossFilteringAndReordering() {
        val b = item.copy(fileName = "b")
        val c = item.copy(fileName = "c")
        val keys = candidateKeys(listOf(item, b, c))
        assertEquals(listOf(keys[2], keys[1]), candidateKeys(listOf(c.copy(similarity = 0.85), b)))
    }

    @Test fun duplicateCandidatesHaveDistinctRepeatableKeys() {
        assertTrue(candidateKeys(emptyList()).isEmpty())
        val rows = listOf(item, item.copy(fileName = "b"), item, item)
        val keys = candidateKeys(rows)
        assertEquals(keys, candidateKeys(rows))
        assertEquals(rows.size, keys.toSet().size)
        assertEquals(listOf("0", "0", "1", "2"), keys.map { it.substringAfterLast('#') })
    }

    @Test fun distinctCandidateFieldsPreventIdentityReuse() {
        val variants = listOf(
            item, item.copy(aniList = item.aniList.copy(id = 1)), item.copy(fileName = "b"),
            item.copy(from = 0.0), item.copy(to = 1.0), item.copy(image = "https://example.invalid/b"),
        )
        // 单独生成，避免重复序号掩盖缺失字段。
        assertEquals(variants.size, variants.map { candidateKeys(listOf(it)).single() }.distinct().size)
    }

    @Test fun focusDefaultsToFirstVisibleCandidate() {
        val rows = listOf(item, item.copy(fileName = "b"))
        assertEquals(candidateKeys(rows).first(), resolveFocusedCandidateKey(rows, null))
    }

    @Test fun focusSurvivesFilteringAndReordering() {
        val b = item.copy(fileName = "b")
        val c = item.copy(fileName = "c")
        val key = candidateKeys(listOf(item, b, c)).last()
        assertEquals(key, resolveFocusedCandidateKey(listOf(c, b), key))
        assertEquals(key, resolveFocusedCandidateKey(listOf(b, c), key))
    }

    @Test fun focusFallsBackWhenCandidateDisappears() {
        val rows = listOf(item, item.copy(fileName = "b"), item.copy(fileName = "c"))
        val keys = candidateKeys(rows)
        assertEquals(keys[1], resolveFocusedCandidateKey(rows.drop(1), keys[0]))
        assertEquals(keys[0], resolveFocusedCandidateKey(rows, "missing"))
    }

    @Test fun focusClearsWhenNoCandidatesRemain() {
        assertNull(resolveFocusedCandidateKey(emptyList(), null))
        assertNull(resolveFocusedCandidateKey(emptyList(), candidateKeys(listOf(item)).single()))
    }

    @Test fun focusDistinguishesRepeatedCandidates() {
        val rows = listOf(item, item)
        val keys = candidateKeys(rows)
        assertNotEquals(keys.first(), keys.last())
        assertEquals(keys.last(), resolveFocusedCandidateKey(rows, keys.last()))
        assertEquals(keys.first(), resolveFocusedCandidateKey(rows.take(1), keys.last()))
    }
}
