package pw.janyo.whatanime.repository

import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.exists
import io.github.vinceglb.filekit.size
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import pw.janyo.whatanime.model.SearchAnimeResultItem
import pw.janyo.whatanime.utils.md5

fun interface ImageSearchGateway {
    suspend fun search(image: PlatformFile, cutBorders: Boolean): ImageSearchOutput
}

data class ImageSearchOutput(
    val image: PlatformFile,
    val results: List<SearchAnimeResultItem>,
    val consumedQuota: Boolean = true,
    val displayName: String? = null,
    val savedAt: Long? = null,
)

enum class SearchFailure { TooLarge, FileUnavailable, CacheUnavailable, SearchFailed }
class SearchInputException(val failure: SearchFailure) : Exception(failure.name)

internal fun imageSizeFailure(size: Long): SearchFailure? = when {
    size < 0 -> SearchFailure.FileUnavailable
    size > 25L * 1024 * 1024 -> SearchFailure.TooLarge
    else -> null
}

class RepositoryImageSearchGateway(private val repository: AnimationRepository) : ImageSearchGateway {
    override suspend fun search(image: PlatformFile, cutBorders: Boolean): ImageSearchOutput =
        withContext(repository.ioDispatcher) {
            val contentMd5 = try {
                if (!image.exists()) throw SearchInputException(SearchFailure.FileUnavailable)
                imageSizeFailure(image.size())?.let { throw SearchInputException(it) }
                image.md5()
            } catch (e: CancellationException) {
                throw e
            } catch (e: SearchInputException) {
                throw e
            } catch (_: Exception) {
                throw SearchInputException(SearchFailure.FileUnavailable)
            }
            repository.searchByContent(image, contentMd5, cutBorders)
        }
}
