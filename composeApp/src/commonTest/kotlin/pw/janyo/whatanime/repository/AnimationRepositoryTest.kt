package pw.janyo.whatanime.repository

import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.absolutePath
import io.github.vinceglb.filekit.exists
import io.github.vinceglb.filekit.path
import kotlinx.io.IOException
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import pw.janyo.whatanime.model.SearchAnimeResult
import kotlin.test.*
import pw.janyo.whatanime.utils.isPreviewExpired
import pw.janyo.whatanime.utils.searchDedupKey

class AnimationRepositoryTest {
    @Test fun missingOrOversizeInputStopsBeforeCacheAndNetwork() = repositoryTest { f ->
        f.cache.resolveFile = { fail("不应解析缓存") }
        val missing = f.cache.file("missing")
        assertEquals(SearchFailure.FileUnavailable, assertFailsWith<SearchInputException> {
            f.gateway.search(missing, false)
        }.failure)
        SystemFileSystem.sink(Path(f.input.path)).buffered().use { sink ->
            val chunk = ByteArray(64 * 1024)
            repeat(25 * 16) { sink.write(chunk) }
            sink.writeByte(1)
        }
        assertEquals(SearchFailure.TooLarge, assertFailsWith<SearchInputException> {
            f.gateway.search(f.input, false)
        }.failure)
        assertEquals(0, f.networkChecks)
        assertTrue(f.api.modes.isEmpty())
        assertTrue(f.db.queryAllHistory().isEmpty())
    }

    @Test fun unavailableCacheAndCopyFailureAreRecoverable() = repositoryTest { f ->
        suspend fun checkUnavailable() {
            val error = assertFailsWith<SearchInputException> { f.gateway.search(f.input, false) }
            assertEquals(SearchFailure.CacheUnavailable, error.failure)
            assertTrue(f.input.exists())
            assertFalse(f.target.exists())
        }
        f.cache.resolveFile = { null }; checkUnavailable()
        f.cache.resolveFile = { throw IOException() }; checkUnavailable()
        f.cache.resolveFile = { f.target }
        f.cache.beforeCopy = { throw IOException() }; checkUnavailable()
        assertTrue(f.api.modes.isEmpty())
        assertEquals(0L, f.version)
        f.cache.beforeCopy = {}
        assertTrue(f.gateway.search(f.input, false).consumedQuota)
    }

    @Test fun renamedContentHitsHistoryEvenOffline() = repositoryTest { f ->
        val first = f.gateway.search(f.input, false)
        assertTrue(first.consumedQuota)
        assertEquals(f.target.absolutePath(), first.image.absolutePath())
        assertEquals("photo; sample.HEIF", first.displayName)
        val renamed = PlatformFile(Path(f.cache.root.parent!!, "renamed.jpg")).apply { put(byteArrayOf(0, -1, 2)) }
        f.connected = false
        val hit = f.gateway.search(renamed, false)
        assertFalse(hit.consumedQuota)
        assertEquals("renamed.jpg", hit.displayName)
        assertEquals(first.results, hit.results)
        assertEquals(f.target.absolutePath(), hit.image.absolutePath())
        assertEquals(1, f.cache.copyCount)
        assertEquals(1, f.networkChecks)
        assertEquals(listOf(false), f.api.modes)
        assertEquals(1L, f.version)
        assertEquals("md5:${f.digest}:cut=0", f.db.queryAllHistory().single().originPath)
    }

    @Test fun replacedContentAtSamePathMissesHistory() = repositoryTest { f ->
        val first = f.gateway.search(f.input, false)
        f.input.put(byteArrayOf(3, 2, 1))
        f.api.respond = { _, _ -> resultFor("replacement") }
        val second = f.gateway.search(f.input, false)
        assertTrue(second.consumedQuota)
        assertEquals(resultFor("replacement").result, second.results)
        assertNotEquals(first.image.absolutePath(), second.image.absolutePath())
        assertEquals(2, f.db.queryAllHistory().map { it.originPath }.distinct().size)
        assertEquals(2, f.cache.copyCount)
        assertEquals(listOf(false, false), f.api.modes)
    }

    @Test fun cutModesUseDifferentRowsAndOneImage() = repositoryTest { f ->
        val full = f.gateway.search(f.input, false)
        val cut = f.gateway.search(f.input, true)
        val again = f.gateway.search(f.input, false)
        assertNotEquals(full.results, cut.results)
        assertEquals(full.results, again.results)
        assertFalse(again.consumedQuota)
        assertEquals(listOf(false, true), f.api.modes)
        val rows = f.db.queryAllHistory()
        assertEquals(setOf("md5:${f.digest}:cut=0", "md5:${f.digest}:cut=1"), rows.map { it.originPath }.toSet())
        assertEquals(listOf(f.target.absolutePath()), rows.map { it.cachePath }.distinct())
        assertEquals(1, f.cache.copyCount)
        assertEquals(2L, f.version)
    }

    @Test fun uploadUsesCachedBytesWithSourceHeaders() = repositoryTest { f ->
        f.cache.afterCopy = { f.input.put(byteArrayOf(42)) }
        f.detect = { file ->
            assertEquals(f.input.absolutePath(), file.absolutePath())
            "image/png"
        }
        f.api.respond = { _, body ->
            val part = body.readPart()
            assertContentEquals(byteArrayOf(0, -1, 2), part.bytes)
            assertTrue(part.headers.any { it.equals("Content-Type: image/png", ignoreCase = true) })
            val disposition = part.headers.single { it.startsWith("Content-Disposition:", ignoreCase = true) }
            assertTrue(disposition.contains("name=image") || disposition.contains("name=\"image\""))
            assertTrue(disposition.endsWith("filename=\"photo sample.HEIF\""))
            resultFor("uploaded")
        }
        assertEquals(resultFor("uploaded").result, f.gateway.search(f.input, false).results)
    }

    @Test fun uploadFallsBackToSourceExtensionWithoutDetection() = repositoryTest { f ->
        f.api.respond = { _, body ->
            val headers = body.readPart().headers
            assertTrue(headers.any { it.equals("Content-Type: image/heif", ignoreCase = true) })
            resultFor("heif")
        }
        assertTrue(f.gateway.search(f.input, false).consumedQuota)
    }

    @Test fun legacyRowsRemainReadableButDoNotDeduplicate() = repositoryTest { f ->
        val pathId = f.seed("/old/cache/one", f.input.absolutePath(), old = true)
        val digestId = f.seed("/old/cache/two", f.digest)
        f.cache.restoreFile = { if (it.startsWith("/old/")) f.cache.file(it.substringAfterLast('/')).absolutePath() else it }
        val detail = assertNotNull(f.repository.getHistoryDetails(pathId))
        assertTrue(detail.legacy)
        assertEquals(resultFor("saved"), detail.result)
        assertEquals(f.cache.file("one").absolutePath(), detail.cachePath)
        assertFalse(assertNotNull(f.repository.getHistoryDetails(digestId)).legacy)
        assertTrue(f.gateway.search(f.input, false).consumedQuota)
        assertEquals(listOf("md5:${f.digest}:cut=0"), f.db.keys)
        assertEquals(3, f.repository.queryAllHistory().size)
        for (id in listOf(pathId, digestId)) {
            assertEquals(DeleteHistoryResult.Deleted, f.repository.deleteHistory(id))
            assertNull(f.repository.getHistoryDetails(id))
        }
        assertTrue(f.target.exists())
    }

    @Test fun serverErrorDoesNotPersistOrExposeResponseText() = repositoryTest { f ->
        f.api.respond = { _, _ -> SearchAnimeResult(error = "sensitive-marker", result = emptyList()) }
        val failure = assertFailsWith<IllegalStateException> { f.gateway.search(f.input, true) }
        assertFalse(failure.message.orEmpty().contains("sensitive-marker"))
        assertTrue(f.db.queryAllHistory().isEmpty())
        assertEquals(0L, f.version)
    }

    @Test fun historyVersionTracksCommittedChangesOnly() = repositoryTest { f ->
        assertEquals(0L, f.version)
        f.db.beforeSave = { throw IOException() }
        assertFailsWith<IOException> { f.gateway.search(f.input, false) }
        assertEquals(0L, f.version)
        f.db.beforeSave = {}
        f.gateway.search(f.input, false)
        assertEquals(1L, f.version)
        val id = f.db.queryAllHistory().single().id
        f.repository.deleteHistory(id + 1)
        val delete = f.db.deleteAction
        f.db.deleteAction = { 0 }
        f.repository.deleteHistory(id)
        f.db.deleteAction = { throw IOException() }
        assertFailsWith<IOException> { f.repository.deleteHistory(id) }
        assertEquals(1L, f.version)
        f.db.deleteAction = delete
        val remove = f.cache.removeFile
        f.cache.removeFile = { false }
        assertEquals(DeleteHistoryResult.CacheCleanupFailed, f.repository.deleteHistory(id))
        assertEquals(2L, f.version)
        f.cache.removeFile = remove
        f.gateway.search(f.input, true)
        assertEquals(DeleteHistoryResult.Deleted, f.repository.deleteHistory(f.db.queryAllHistory().single().id))
        assertEquals(4L, f.version)
    }

    @Test fun showQuotaChecksNetworkAndForwardsApiKey() = repositoryTest { f ->
        val key = "  synthetic-credential  "
        f.connected = false
        assertFailsWith<IllegalStateException> { f.repository.showQuota(key) }
        assertTrue(f.api.quotaKeys.isEmpty())
        f.connected = true
        assertEquals(f.api.quota, f.repository.showQuota(key))
        assertEquals(listOf(key), f.api.quotaKeys)
        assertEquals(2, f.networkChecks)
    }

    @Test fun networkSearchPersistsAndReturnsSameTimestamp() {
        var time = 12_345L
        repositoryTest(now = { time++ }) { f ->
            val response = f.gateway.search(f.input, false)
            assertTrue(response.consumedQuota)
            assertEquals(12_345L, response.savedAt)
            assertEquals(response.savedAt, f.db.queryAllHistory().single().time)
        }
    }

    @Test fun historyHitPreservesOriginalTimestampWithoutUpload() = repositoryTest(now = { 900_000L }) { f ->
        val id = f.seed(key = searchDedupKey(f.digest, false))
        f.connected = false
        val response = f.gateway.search(f.input, false)
        assertEquals(1_000L, response.savedAt)
        assertEquals(resultFor("saved").result, response.results)
        assertFalse(response.consumedQuota)
        assertEquals(0, f.networkChecks)
        assertTrue(f.api.modes.isEmpty())
        val row = f.db.queryAllHistory().single()
        assertEquals(id, row.id)
        assertEquals(1_000L, row.time)
    }

    @Test fun repeatedSearchDoesNotExtendPreviewLifetime() {
        var time = 7_000L
        repositoryTest(now = { time }) { f ->
            val first = f.gateway.search(f.input, false)
            time += 600_001L
            val hit = f.gateway.search(f.input, false)
            assertEquals(7_000L, first.savedAt)
            assertEquals(first.savedAt, hit.savedAt)
            assertTrue(isPreviewExpired(hit.savedAt, time))
            assertFalse(hit.consumedQuota)
            assertEquals(7_000L, f.db.queryAllHistory().single().time)
            assertEquals(listOf(false), f.api.modes)
        }
    }

    @Test fun differentCropModesKeepIndependentSaveTimes() {
        var time = 1_000L
        repositoryTest(now = { time }) { f ->
            assertEquals(1_000L, f.gateway.search(f.input, false).savedAt)
            time = 601_000L
            assertEquals(601_000L, f.gateway.search(f.input, true).savedAt)
            time++
            val full = f.gateway.search(f.input, false)
            val cut = f.gateway.search(f.input, true)
            assertEquals(1_000L, full.savedAt)
            assertEquals(601_000L, cut.savedAt)
            assertTrue(isPreviewExpired(full.savedAt, time))
            assertFalse(isPreviewExpired(cut.savedAt, time))
            assertEquals(listOf(false, true), f.api.modes)
        }
    }
}
