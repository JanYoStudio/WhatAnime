package pw.janyo.whatanime.utils

import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.absolutePath
import io.github.vinceglb.filekit.createDirectories
import io.github.vinceglb.filekit.exists
import io.github.vinceglb.filekit.filesDir
import kotlinx.cinterop.ExperimentalForeignApi

private const val CACHE_IMAGE_FILE_NAME = "cacheImage"

@OptIn(ExperimentalForeignApi::class)
actual suspend fun getCacheFile(cacheFileName: String): PlatformFile? {
    if (!isSafeCacheFileName(cacheFileName)) return null
    val dir = PlatformFile(FileKit.filesDir, CACHE_IMAGE_FILE_NAME)
    if (!dir.exists()) {
        dir.createDirectories()
    }
    return PlatformFile(dir, cacheFileName)
}

actual fun managedCacheDirectory(): String? = PlatformFile(FileKit.filesDir, CACHE_IMAGE_FILE_NAME).absolutePath()

actual fun getCacheFilePathBySavedCacheFilePath(path: String): String {
    val dir = PlatformFile(FileKit.filesDir, CACHE_IMAGE_FILE_NAME)
    val fileName = path.substringAfterLast("/")
    return PlatformFile(dir, fileName).absolutePath()
}