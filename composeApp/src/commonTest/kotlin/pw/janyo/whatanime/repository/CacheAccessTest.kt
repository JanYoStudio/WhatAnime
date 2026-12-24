package pw.janyo.whatanime.repository

import io.github.vinceglb.filekit.absolutePath
import io.github.vinceglb.filekit.exists
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.io.IOException
import pw.janyo.whatanime.model.SearchAnimeResult
import pw.janyo.whatanime.utils.normalizeCachePath
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class CacheAccessTest {
    @Test fun unrelatedDeleteFinishesWhileUploadIsSuspended() = repositoryTest { f ->
        val other = f.cache.file("other").apply { put(byteArrayOf(9)) }
        val id = f.seed(other.absolutePath())
        val gate = Gate()
        f.api.respond = { _, _ -> gate.pause(); resultFor("A") }
        val search = async { f.search() }
        gate.entered.await()
        val deletion = async { f.repository.deleteHistory(id) }
        runCurrent()
        assertTrue(deletion.isCompleted)
        assertEquals(DeleteHistoryResult.Deleted, deletion.await())
        assertNull(f.db.getById(id))
        assertFalse(other.exists())
        assertTrue(f.target.exists())
        assertFalse(search.isCompleted)
        gate.open()
        assertEquals(resultFor("A").result, search.await().results)
        assertEquals(1, f.db.queryAllHistory().size)
    }

    @Test fun deleteDuringCopyProtectsThePendingTarget() = repositoryTest { f ->
        val id = f.seed(key = "md5:${f.digest}:cut=1")
        val gate = Gate()
        f.cache.beforeCopy = { gate.pause() }
        val search = async { f.search() }
        gate.entered.await()
        val deletion = async { f.repository.deleteHistory(id) }
        runCurrent()
        assertTrue(deletion.isCompleted)
        assertEquals(DeleteHistoryResult.Deleted, deletion.await())
        assertNull(f.db.getById(id))
        assertTrue(f.cache.removed.isEmpty())
        gate.open()
        assertTrue(search.await().image.exists())
        assertEquals(1, f.cache.copyCount)
    }

    @Test fun samePathUploadSurvivesDeletionOfOlderRow() = repositoryTest { f ->
        val path = f.target.absolutePath().replace('/', '\\')
        val id = f.seed(path)
        val gate = Gate()
        f.api.respond = { _, _ -> gate.pause(); resultFor("new") }
        val search = async { f.search() }
        gate.entered.await()
        assertEquals(DeleteHistoryResult.Deleted, f.repository.deleteHistory(id))
        assertTrue(f.target.exists())
        assertTrue(f.cache.removed.isEmpty())
        gate.open(); search.await()
        assertTrue(f.target.exists())
        f.repository.deleteHistory(f.db.queryAllHistory().single().id)
        assertFalse(f.target.exists())
        assertEquals(listOf(normalizeCachePath(path)), f.cache.removed)
    }

    @Test fun concurrentReadersWaitForOneCompleteCopy() = repositoryTest { f ->
        val gate = Gate()
        var attempts = 0
        f.cache.beforeCopy = { attempts++; gate.pause() }
        f.api.respond = { cut, body ->
            assertContentEquals(byteArrayOf(0, -1, 2), body.readPart().bytes)
            resultFor(cut.toString())
        }
        val first = async { f.search() }
        gate.entered.await()
        val second = async { f.search(true) }
        runCurrent()
        assertEquals(1, attempts)
        assertTrue(f.api.modes.isEmpty())
        assertFalse(second.isCompleted)
        gate.open()
        assertEquals(resultFor("false").result, first.await().results)
        assertEquals(resultFor("true").result, second.await().results)
        assertEquals(1, f.cache.copyCount)
        assertEquals(2, f.api.modes.size)
    }

    @Test fun copyCancellationUnblocksWaitersAndAllowsRetry() = repositoryTest { f ->
        val gate = Gate()
        f.cache.beforeCopy = { it.put(byteArrayOf(0)); gate.pause() }
        val owner = launch { f.search() }
        gate.entered.await()
        val waiting = async { assertFailsWith<SearchInputException> { f.search(true) } }
        runCurrent()
        assertFalse(waiting.isCompleted)
        owner.cancelAndJoin()
        assertEquals(SearchFailure.CacheUnavailable, waiting.await().failure)
        assertFalse(f.target.exists())
        assertTrue(f.api.modes.isEmpty())
        f.cache.beforeCopy = {}
        assertTrue(f.search().consumedQuota)
        assertEquals(1, f.cache.copyCount)
    }

    @Test fun lastFailedUserRemovesOrphanExactlyOnce() = repositoryTest { f ->
        val firstGate = Gate()
        val secondGate = Gate()
        f.api.respond = { cut, _ ->
            if (cut) secondGate.pause() else firstGate.pause()
            throw IOException()
        }
        val first = async { assertFailsWith<IOException> { f.search() } }
        firstGate.entered.await()
        val second = launch { f.search(true) }
        secondGate.entered.await()
        firstGate.open(); first.await()
        assertTrue(f.target.exists())
        assertTrue(f.cache.removed.isEmpty())
        second.cancelAndJoin()
        assertFalse(f.target.exists())
        assertEquals(1, f.cache.removed.size)
        assertTrue(f.db.queryAllHistory().isEmpty())
    }

    @Test fun deletedDuringLocalHitIsCleanedAfterRelease() = repositoryTest { f ->
        val id = f.seed(key = "md5:${f.digest}:cut=0")
        val gate = Gate()
        f.db.afterLookup = { gate.pause() }
        val hit = async { f.search() }
        gate.entered.await()
        f.repository.deleteHistory(id)
        assertTrue(f.target.exists())
        gate.open()
        assertFalse(hit.await().consumedQuota)
        assertFalse(f.target.exists())
        assertEquals(1, f.cache.removed.size)
    }

    @Test fun copyNetworkAndSaveFailuresCleanOnlyOrphans() = repositoryTest { f ->
        fun checkFiles() {
            assertTrue(f.input.exists())
            assertFalse(f.target.exists())
            assertEquals(0L, f.version)
        }
        f.cache.beforeCopy = { it.put(byteArrayOf(1)); throw IOException() }
        assertEquals(SearchFailure.CacheUnavailable, assertFailsWith<SearchInputException> { f.search() }.failure)
        checkFiles()
        f.cache.beforeCopy = {}
        f.connected = false
        assertFailsWith<IllegalStateException> { f.search() }
        checkFiles()
        f.connected = true
        f.api.respond = { _, _ -> throw IOException() }
        assertFailsWith<IOException> { f.search() }
        checkFiles()
        f.api.respond = { _, _ -> SearchAnimeResult(error = "rejected", result = emptyList()) }
        assertFailsWith<IllegalStateException> { f.search() }
        checkFiles()
        f.api.respond = { _, _ -> resultFor("A") }
        f.db.beforeSave = { throw IOException() }
        assertFailsWith<IOException> { f.search() }
        checkFiles()
        assertEquals(5, f.cache.removed.size)
        assertTrue(f.db.queryAllHistory().isEmpty())
    }

    @Test fun cancellationPropagatesAfterNonCancellableCleanup() = repositoryTest { f ->
        val gate = Gate()
        f.api.respond = { _, _ -> gate.pause(); resultFor("A") }
        val cleanup = Gate()
        val remove = f.cache.removeFile
        f.cache.removeFile = { path -> cleanup.pause(); remove(path) }
        val job = async { f.search() }
        gate.entered.await()
        job.cancel()
        try {
            runCurrent()
            assertTrue(cleanup.entered.isCompleted)
            assertFalse(job.isCompleted)
            assertTrue(f.target.exists())
        } finally {
            cleanup.open()
        }
        assertFailsWith<CancellationException> { job.await() }
        assertTrue(f.db.queryAllHistory().isEmpty())
        assertFalse(f.target.exists())
        assertTrue(f.input.exists())
        gate.open()
        assertTrue(f.search().consumedQuota)
        assertEquals(2, f.cache.copyCount)
    }

    @Test fun cleanupIoFailureCannotMaskPrimaryFailureOrCancellation() = repositoryTest { f ->
        val primary = IOException("upload")
        f.api.respond = { _, _ -> throw primary }
        f.db.beforeList = { throw IOException("query") }
        assertSame(primary, assertFailsWith<IOException> { f.search() })
        assertTrue(f.cache.removed.isEmpty())
        f.db.beforeList = {}
        f.cache.removeFile = { throw IOException("remove") }
        assertSame(primary, assertFailsWith<IOException> { f.search() })
        f.api.respond = { _, _ -> throw CancellationException("cancel") }
        assertFailsWith<CancellationException> { f.search() }
        assertEquals(2, f.cache.removed.size)
    }

    @Test fun inputPathAndExternalFilesAreNeverDeleted() = repositoryTest { f ->
        f.cache.resolveFile = { f.input }
        f.connected = false
        assertFailsWith<IllegalStateException> { f.search() }
        assertEquals(0, f.cache.copyCount)
        val root = f.cache.directory()!!
        for (path in listOf(f.input.absolutePath(), "$root/../source", "$root/sub/file")) {
            assertEquals(DeleteHistoryResult.CacheCleanupFailed, f.repository.deleteHistory(f.seed(path)))
        }
        f.cache.managedDirectory = null
        assertEquals(DeleteHistoryResult.CacheCleanupFailed, f.repository.deleteHistory(f.seed()))
        assertTrue(f.input.exists())
        assertTrue(f.cache.removed.isEmpty())
    }

    @Test fun restoredSharedReferencesDelayRemovalUntilLastRow() = repositoryTest { f ->
        f.target.put(byteArrayOf(7))
        val first = f.seed("/old/one/${f.digest}")
        val last = f.seed("/old/two/${f.digest}")
        f.cache.restoreFile = { f.cache.file(it.substringAfterLast('/')).absolutePath() }
        assertEquals(DeleteHistoryResult.Deleted, f.repository.deleteHistory(first))
        assertTrue(f.cache.removed.isEmpty())
        assertTrue(f.target.exists())
        assertEquals(DeleteHistoryResult.Deleted, f.repository.deleteHistory(last))
        assertEquals(listOf(normalizeCachePath(f.target.absolutePath())), f.cache.removed)
        assertFalse(f.target.exists())
    }

    @Test fun fileRemovalFailureKeepsDatabaseDeletionCommitted() = repositoryTest { f ->
        f.target.put(byteArrayOf(8))
        for (throws in listOf(false, true)) {
            val id = f.seed()
            f.cache.removeFile = { if (throws) throw IOException() else false }
            assertEquals(DeleteHistoryResult.CacheCleanupFailed, f.repository.deleteHistory(id))
            assertNull(f.db.getById(id))
        }
        val retained = f.seed()
        f.db.deleteAction = { throw IOException() }
        assertFailsWith<IOException> { f.repository.deleteHistory(retained) }
        assertNotNull(f.db.getById(retained))
        assertTrue(f.target.exists())
        assertEquals(2, f.cache.removed.size)
    }
}
