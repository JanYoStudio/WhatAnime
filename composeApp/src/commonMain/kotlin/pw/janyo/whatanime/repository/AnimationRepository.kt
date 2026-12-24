package pw.janyo.whatanime.repository

import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.absolutePath
import io.github.vinceglb.filekit.mimeType
import io.github.vinceglb.filekit.size
import io.github.vinceglb.filekit.source
import io.ktor.client.request.forms.InputProvider
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.utils.io.InternalAPI
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.io.buffered
import kotlinx.serialization.json.Json
import org.jetbrains.compose.resources.getString
import pw.janyo.whatanime.Configure
import pw.janyo.whatanime.api.SearchApi
import pw.janyo.whatanime.db.service.HistoryService
import pw.janyo.whatanime.model.AnimationHistory
import pw.janyo.whatanime.model.SearchAnimeResult
import pw.janyo.whatanime.model.SearchQuota
import pw.janyo.whatanime.utils.*
import whatanime.composeapp.generated.resources.Res
import whatanime.composeapp.generated.resources.hint_no_result
import kotlin.time.Clock

class AnimationRepository(
    private val searchApi: SearchApi,
    private val historyService: HistoryService,
    private val cache: ImageCache = ManagedImageCache,
    private val online: () -> Boolean = ::isOnline,
    private val apiKey: () -> String = { Configure.apiKey },
    private val detectMimeType: (PlatformFile) -> String? = { it.mimeType()?.toString() },
    internal val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) : HistoryGateway, QuotaGateway {
    private val mutableHistoryVersion = MutableStateFlow(0L)
    override val historyVersion = mutableHistoryVersion.asStateFlow()
    private val cacheStateMutex = Mutex()
    private val inFlightCacheFiles = mutableMapOf<String, Int>()
    private val copies = mutableMapOf<String, CompletableDeferred<Boolean>>()

    private fun checkNetwork() {
        if (!online()) throw IllegalStateException()
    }

    override suspend fun showQuota(apiKey: String): SearchQuota = withContext(ioDispatcher) {
        checkNetwork()
        searchApi.getMe(key = apiKey)
    }

    // 调用方已在 IO 线程校验并计算摘要。仅登记、落库、释放引用与删除互斥。
    internal suspend fun searchByContent(image: PlatformFile, contentMd5: String, cutBorders: Boolean): ImageSearchOutput {
        val displayName = image.nameOrNull()
        val cachedImage = cacheOperation { cache.resolve(contentMd5) }
            ?: throw SearchInputException(SearchFailure.CacheUnavailable)
        val inputPath = normalizeCachePath(image.absolutePath())
        val path = normalizeCachePath(cachedImage.absolutePath())
        val key = searchDedupKey(contentMd5, cutBorders)
        var ownsCopy = false
        val copy = cacheStateMutex.withLock {
            inFlightCacheFiles[path] = (inFlightCacheFiles[path] ?: 0) + 1
            copies.getOrPut(path) {
                ownsCopy = true
                CompletableDeferred()
            }
        }
        var savedVersion: Long? = null
        try {
            // 同一文件只由首个请求复制，其他请求在锁外等待，避免上传尚未写完的内容。
            if (ownsCopy) {
                var ready = false
                try {
                    if (path != inputPath) cacheOperation { cache.copyIfMissing(image, cachedImage) }
                    ready = true
                } finally {
                    copy.complete(ready)
                }
            } else if (!copy.await()) {
                throw SearchInputException(SearchFailure.CacheUnavailable)
            }
            val history = historyService.queryHistoryByOriginPath(key)
            if (history != null) {
                val data = Json.decodeFromString<SearchAnimeResult>(history.result)
                return ImageSearchOutput(cachedImage, data.result, consumedQuota = false, displayName = displayName, savedAt = history.time)
            }
            checkNetwork()
            val data = upload(image, cachedImage, displayName.orEmpty(), cutBorders)
            if (data.error.isNotBlank()) throw IllegalStateException()
            val savedAt = now()
            val row = historyRow(key, cachedImage.absolutePath(), data, savedAt)
            cacheStateMutex.withLock {
                historyService.saveHistory(row)
                mutableHistoryVersion.update { it + 1 }
                savedVersion = historyVersion.value
            }
            return ImageSearchOutput(cachedImage, data.result, consumedQuota = true, displayName = displayName, savedAt = savedAt)
        } finally {
            withContext(NonCancellable) {
                cacheStateMutex.withLock {
                    val remaining = inFlightCacheFiles.getValue(path) - 1
                    if (remaining > 0) {
                        inFlightCacheFiles[path] = remaining
                    } else {
                        inFlightCacheFiles.remove(path)
                        copies.remove(path)
                        // 保存后版本未变时，刚插入的行一定仍在引用该文件。
                        if (path != inputPath && savedVersion != historyVersion.value) {
                            cleanupCache(path, restore = false)
                        }
                    }
                }
            }
        }
    }

    private suspend inline fun <T> cacheOperation(block: () -> T): T = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        throw SearchInputException(SearchFailure.CacheUnavailable)
    }

    @OptIn(InternalAPI::class)
    private suspend fun upload(
        image: PlatformFile,
        cachedImage: PlatformFile,
        name: String,
        cutBorders: Boolean,
    ): SearchAnimeResult {
        val type = resolveUploadMimeType(detectMimeType(image), name)
        val multipart = MultiPartFormDataContent(formData {
            append("image", InputProvider(cachedImage.size()) {
                cachedImage.source().buffered()
            }, Headers.build {
                append(HttpHeaders.ContentType, type)
                append(HttpHeaders.ContentDisposition, "filename=\"${sanitizeUploadFileName(name)}\"")
            })
        })
        return if (cutBorders) searchApi.search(multipart, key = apiKey())
        else searchApi.searchNoCut(multipart, key = apiKey())
    }

    private suspend fun historyRow(key: String, path: String, data: SearchAnimeResult, savedAt: Long) = AnimationHistory().apply {
        originPath = key
        cachePath = path
        result = Json.encodeToString(data)
        time = savedAt
        val first = data.result.firstOrNull()
        if (first == null) {
            title = getString(Res.string.hint_no_result)
        } else {
            title = first.aniList.title.native.orEmpty()
            anilistId = first.aniList.id ?: 0L
            episode = formatEpisode(first.episode).orEmpty()
            similarity = first.similarity
        }
    }

    override suspend fun getHistoryDetails(historyId: Int): HistoryLookup? = withContext(ioDispatcher) {
        val history = historyService.getById(historyId) ?: return@withContext null
        HistoryLookup(
            history.id, cache.restore(history.cachePath), history.time,
            Json.decodeFromString(history.result), history.readonly().isOldData,
        )
    }

    override suspend fun queryAllHistory(): List<AnimationHistory> = withContext(ioDispatcher) {
        historyService.queryAllHistory().onEach { it.cachePath = cache.restore(it.cachePath) }
    }

    override suspend fun deleteHistory(historyId: Int): DeleteHistoryResult = withContext(ioDispatcher) {
        cacheStateMutex.withLock {
            val history = historyService.getById(historyId) ?: return@withLock DeleteHistoryResult.Deleted
            if (historyService.delete(historyId) == 0) return@withLock DeleteHistoryResult.Deleted
            mutableHistoryVersion.update { it + 1 }
            cleanupCache(history.cachePath)
        }
    }

    // 在锁内检查最后一个引用并删除。清理失败不能回滚已删除的记录或覆盖搜索异常。
    private suspend fun cleanupCache(savedPath: String, restore: Boolean = true): DeleteHistoryResult {
        return try {
            val path = if (restore) normalizeCachePath(cache.restore(savedPath)) else savedPath
            if (path in inFlightCacheFiles) return DeleteHistoryResult.Deleted
            val references = historyService.queryAllHistory().map { normalizeCachePath(cache.restore(it.cachePath)) }
            if (path in references) return DeleteHistoryResult.Deleted
            val directory = cache.directory() ?: return DeleteHistoryResult.CacheCleanupFailed
            if (canDeleteCache(path, directory, references) && cache.remove(path)) {
                DeleteHistoryResult.Deleted
            } else DeleteHistoryResult.CacheCleanupFailed
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            DeleteHistoryResult.CacheCleanupFailed
        }
    }
}
