package pw.janyo.whatanime.utils

import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.name
import kotlinx.coroutines.CancellationException

private val map = hashMapOf(
    "jpeg" to "image/jpeg",
    "jpg" to "image/jpeg",
    "png" to "image/png",
    "gif" to "image/gif",
    "bmp" to "image/bmp",
    "svg" to "image/svg+xml",
    "webp" to "image/webp",
    "tiff" to "image/tiff",
    "tif" to "image/tiff",
    "ico" to "image/vnd.microsoft.icon",
    "avif" to "image/avif",
    "heic" to "image/heic",
    "heif" to "image/heif",
)

fun getMimeType(extension: String): String? = map[extension.trim().lowercase()]

fun resolveUploadMimeType(detectedMimeType: String?, fileName: String): String =
    detectedMimeType?.trim()?.takeIf { it.isNotEmpty() && '/' in it }
        ?: getMimeType(fileName.substringAfterLast('.', ""))
        ?: "image/jpeg"

fun sanitizeUploadFileName(rawName: String): String = rawName
    .filterNot { it.isISOControl() || it in "\"\\/;" }
    .trim().ifEmpty { "image.jpg" }

/** 内容 URI 可能需要查询提供方，调用方须在 IO 调度器读取。 */
internal fun PlatformFile.nameOrNull(): String? = try {
    name
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}

internal fun isSafeCacheFileName(name: String): Boolean = name.isNotEmpty() &&
    name.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '-' || it == '_' }

expect suspend fun getCacheFile(cacheFileName: String): PlatformFile?

expect fun getCacheFilePathBySavedCacheFilePath(path: String): String

/** 仅用于校验应用自有缓存清理范围；不可将源文件目录作为替代值。 */
expect fun managedCacheDirectory(): String?