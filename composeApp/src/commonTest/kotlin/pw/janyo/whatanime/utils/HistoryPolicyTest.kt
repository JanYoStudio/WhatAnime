package pw.janyo.whatanime.utils

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HistoryPolicyTest {
    @Test fun expiryIsStrictlyAfterTenMinutes() {
        assertFalse(isVideoExpired(1000, 601000))
        assertTrue(isVideoExpired(1000, 601001))
        assertFalse(isVideoExpired(2000, 1000))
    }
    @Test fun cacheDeletionNeverEscapesManagedDirectoryOrDeletesSharedImage() {
        assertTrue(canDeleteCache("/app/cacheImage/a", "/app/cacheImage", emptyList()))
        assertFalse(canDeleteCache("/user/photo.png", "/app/cacheImage", emptyList()))
        assertFalse(canDeleteCache("/app/cacheImage/../a", "/app/cacheImage", emptyList()))
        assertFalse(canDeleteCache("/app/cacheImage/a", "/app/cacheImage", listOf("/app/cacheImage/a")))
    }
    @Test fun videoQueryKeepsExistingTokenAndFragment() {
        assertEquals("https://example.invalid/v?size=l", previewUrl("https://example.invalid/v"))
        assertEquals("https://example.invalid/v?token=abc%2Bdef&size=l#x", previewUrl("https://example.invalid/v?token=abc%2Bdef#x"))
        assertEquals("https://example.invalid/v?token=x&size=l", previewUrl("https://example.invalid/v?token=x&size=s"))
    }

    @Test fun dedupKeySeparatesContentAndCutMode() {
        assertEquals("md5:abc:cut=0", searchDedupKey("abc", false))
        assertEquals("md5:abc:cut=1", searchDedupKey("abc", true))
        assertFalse(searchDedupKey("abc", true) == searchDedupKey("def", true))
    }

    @Test fun mixedSeparatorsCannotBypassSharedReferences() {
        val root = "/app/cache/"
        assertFalse(canDeleteCache("/app/cache/a", root, listOf("\\app\\cache\\a")))
        assertTrue(canDeleteCache("\\app\\cache\\a", root, emptyList()))
        for (path in listOf("/app/cache2/a", "/app/cache/sub/a", "/app/cache/..", "/app/cache/./a")) {
            assertFalse(canDeleteCache(path, root, emptyList()), path)
        }
    }

    @Test fun previewExpiryRequiresTimestampAndAvoidsOverflow() {
        assertEquals(600_000L, PREVIEW_TTL_MILLIS)
        for (now in listOf(Long.MIN_VALUE, 0L, Long.MAX_VALUE)) {
            assertFalse(isPreviewExpired(null, now))
        }
        val saved = 1_234L
        assertFalse(isPreviewExpired(saved, saved + PREVIEW_TTL_MILLIS))
        assertTrue(isPreviewExpired(saved, saved + PREVIEW_TTL_MILLIS + 1))
        assertFalse(isPreviewExpired(Long.MAX_VALUE - PREVIEW_TTL_MILLIS, Long.MAX_VALUE))
        assertFalse(isPreviewExpired(Long.MAX_VALUE, Long.MAX_VALUE))
    }
}
