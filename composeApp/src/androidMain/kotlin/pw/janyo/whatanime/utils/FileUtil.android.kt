package pw.janyo.whatanime.utils

import io.github.vinceglb.filekit.PlatformFile
import pw.janyo.whatanime.context
import java.io.File

private const val CACHE_IMAGE_FILE_NAME = "cacheImage"

actual suspend fun getCacheFile(cacheFileName: String): PlatformFile? {
    if (!isSafeCacheFileName(cacheFileName)) return null
    val directory = context.getExternalFilesDir(CACHE_IMAGE_FILE_NAME) ?: return null
    if (!directory.exists()) directory.mkdirs()
    return if (directory.isDirectory) PlatformFile(File(directory, cacheFileName)) else null
}

actual fun getCacheFilePathBySavedCacheFilePath(path: String): String = path

actual fun managedCacheDirectory(): String? = context.getExternalFilesDir(CACHE_IMAGE_FILE_NAME)?.absolutePath