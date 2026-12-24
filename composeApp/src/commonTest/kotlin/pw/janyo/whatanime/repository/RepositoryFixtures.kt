package pw.janyo.whatanime.repository

import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.absolutePath
import io.github.vinceglb.filekit.exists
import io.github.vinceglb.filekit.path
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.readBuffer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.readByteArray
import kotlinx.serialization.json.Json
import pw.janyo.whatanime.api.SearchApi
import pw.janyo.whatanime.db.service.HistoryService
import pw.janyo.whatanime.model.*
import kotlin.uuid.Uuid

internal suspend fun <T> withTemporaryDirectory(block: suspend (Path) -> T): T {
    val root = Path(SystemTemporaryDirectory, "whatanime-${Uuid.random()}")
    SystemFileSystem.createDirectories(root, mustCreate = true)
    fun removeTree(path: Path) {
        if (SystemFileSystem.metadataOrNull(path)?.isDirectory == true) {
            SystemFileSystem.list(path).forEach(::removeTree)
        }
        SystemFileSystem.delete(path)
    }
    return try { block(root) } finally { removeTree(root) }
}

internal fun PlatformFile.put(bytes: ByteArray) {
    SystemFileSystem.sink(Path(path)).buffered().use { it.write(bytes) }
}

internal class Gate {
    val entered = CompletableDeferred<Unit>()
    private val release = CompletableDeferred<Unit>()
    suspend fun pause() {
        entered.complete(Unit)
        release.await()
    }
    fun open() { release.complete(Unit) }
}

internal class FakeHistoryService : HistoryService {
    private val rows = mutableMapOf<Int, AnimationHistory>()
    private var sequence = 0
    val keys = mutableListOf<String>()
    var beforeSave: () -> Unit = {}
    var afterLookup: suspend () -> Unit = {}
    var beforeList: () -> Unit = {}
    var deleteAction: (Int) -> Int = { if (rows.remove(it) == null) 0 else 1 }

    private fun snapshot(row: AnimationHistory) = AnimationHistory().apply {
        id = row.id
        originPath = row.originPath
        cachePath = row.cachePath
        result = row.result
        time = row.time
        title = row.title
        anilistId = row.anilistId
        episode = row.episode
        similarity = row.similarity
    }

    override suspend fun saveHistory(animationHistory: AnimationHistory): Long {
        beforeSave()
        val row = snapshot(animationHistory).apply { id = ++sequence }
        rows[row.id] = row
        return row.id.toLong()
    }

    override suspend fun getById(historyId: Int) = rows[historyId]?.let(::snapshot)
    override suspend fun delete(historyId: Int) = deleteAction(historyId)
    override suspend fun queryAllHistory(): List<AnimationHistory> {
        beforeList()
        return rows.values.map(::snapshot)
    }
    override suspend fun update(animationHistory: AnimationHistory): Int = error("意外更新历史")
    override suspend fun queryHistoryByOriginPath(originPath: String): AnimationHistory? {
        keys += originPath
        val hit = rows.values.lastOrNull { it.originPath == originPath }?.let(::snapshot)
        afterLookup()
        return hit
    }
}

internal class FakeImageCache(val root: Path) : ImageCache {
    init { SystemFileSystem.createDirectories(root) }
    val removed = mutableListOf<String>()
    var copyCount = 0
    var resolveFile: (String) -> PlatformFile? = { file(it) }
    var restoreFile: (String) -> String = { it }
    var managedDirectory: String? = PlatformFile(root).absolutePath()
    var beforeCopy: suspend (PlatformFile) -> Unit = {}
    var afterCopy: () -> Unit = {}
    var removeFile: suspend (String) -> Boolean = { path ->
        val file = Path(PlatformFile(path).path)
        SystemFileSystem.delete(file, mustExist = false)
        !SystemFileSystem.exists(file)
    }

    fun file(name: String) = PlatformFile(Path(root, name))
    override suspend fun resolve(contentMd5: String) = resolveFile(contentMd5)
    override fun restore(path: String) = restoreFile(path)
    override fun directory() = managedDirectory
    override suspend fun copyIfMissing(image: PlatformFile, cachedImage: PlatformFile) {
        if (!cachedImage.exists()) {
            beforeCopy(cachedImage)
            SystemFileSystem.source(Path(image.path)).buffered().use { cachedImage.put(it.readByteArray()) }
            copyCount++
            afterCopy()
        }
    }
    override suspend fun remove(path: String): Boolean {
        removed += path
        return removeFile(path)
    }
}

internal fun resultFor(name: String) = SearchAnimeResult(result = listOf(SearchAnimeResultItem(
    SearchAniListResult(id = 12, title = AniListTitleResult(name)), name, similarity = 0.94,
    video = "https://example.invalid/video", image = "https://example.invalid/image",
)))

internal class FakeSearchApi : SearchApi {
    val modes = mutableListOf<Boolean>()
    val quotaKeys = mutableListOf<String>()
    val quota = SearchQuota(quota = 200, quotaUsed = 3)
    var respond: suspend (Boolean, MultiPartFormDataContent) -> SearchAnimeResult = { cut, _ ->
        resultFor(if (cut) "cut" else "full")
    }

    override suspend fun search(map: MultiPartFormDataContent, key: String, methodName: String): SearchAnimeResult {
        modes += true
        return respond(true, map)
    }
    override suspend fun searchNoCut(map: MultiPartFormDataContent, key: String, methodName: String): SearchAnimeResult {
        modes += false
        return respond(false, map)
    }
    override suspend fun getMe(key: String, methodName: String): SearchQuota {
        quotaKeys += key
        return quota
    }
}

internal data class UploadPart(val headers: List<String>, val bytes: ByteArray)

internal suspend fun MultiPartFormDataContent.readPart(): UploadPart = coroutineScope {
    val channel = ByteChannel()
    launch { writeTo(channel) }
    val body = channel.readBuffer().readByteArray()
    val prefix = "--$boundary\r\n"
    val suffix = "\r\n--$boundary--\r\n"
    val header = body.decodeToString().substringBefore("\r\n\r\n")
    check(header.startsWith(prefix))
    val end = body.size - suffix.length
    check(body.decodeToString(end) == suffix)
    UploadPart(header.removePrefix(prefix).lines(), body.copyOfRange(header.encodeToByteArray().size + 4, end))
}

internal class RepositoryFixture(
    root: Path,
    dispatcher: CoroutineDispatcher,
    now: () -> Long = { 10_000L },
) {
    val input = PlatformFile(Path(root, "photo; sample.HEIF")).apply { put(byteArrayOf(0, -1, 2)) }
    val digest = "0fe560236813811a4db6d709d121bf6b"
    val cache = FakeImageCache(Path(root, "cache"))
    val target = cache.file(digest)
    val db = FakeHistoryService()
    val api = FakeSearchApi()
    var connected = true
    var networkChecks = 0
    var detect: (PlatformFile) -> String? = { null }
    val repository = AnimationRepository(
        api, db, cache, online = { networkChecks++; connected }, apiKey = { "" },
        detectMimeType = { detect(it) }, ioDispatcher = dispatcher, now = now,
    )
    val gateway = RepositoryImageSearchGateway(repository)
    val version get() = repository.historyVersion.value

    suspend fun seed(path: String = target.absolutePath(), key: String = "legacy", old: Boolean = false): Int =
        db.saveHistory(AnimationHistory().apply {
            originPath = key
            cachePath = path
            result = Json.encodeToString(resultFor("saved"))
            similarity = if (old) 0.0 else 0.94
            time = 1000L
        }).toInt()

    // 并发场景从已摘要的入口进入，让所有挂起点由测试调度器控制。
    suspend fun search(cut: Boolean = false) = repository.searchByContent(input, digest, cut)
}

internal fun repositoryTest(
    now: () -> Long = { 10_000L },
    block: suspend TestScope.(RepositoryFixture) -> Unit,
) = runTest {
    withTemporaryDirectory { root -> block(RepositoryFixture(root, StandardTestDispatcher(testScheduler), now)) }
}
