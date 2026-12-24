package pw.janyo.whatanime.repository

import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.copyTo
import io.github.vinceglb.filekit.delete
import io.github.vinceglb.filekit.exists
import pw.janyo.whatanime.utils.getCacheFile
import pw.janyo.whatanime.utils.getCacheFilePathBySavedCacheFilePath
import pw.janyo.whatanime.utils.managedCacheDirectory

/** 文件操作由仓库在 IO 调度器执行，历史路径始终按当前沙盒还原。 */
interface ImageCache {
    suspend fun resolve(contentMd5: String): PlatformFile?
    fun restore(path: String): String
    fun directory(): String?
    suspend fun copyIfMissing(image: PlatformFile, cachedImage: PlatformFile)
    suspend fun remove(path: String): Boolean
}

internal object ManagedImageCache : ImageCache {
    override suspend fun resolve(contentMd5: String) = getCacheFile(contentMd5)
    override fun restore(path: String) = getCacheFilePathBySavedCacheFilePath(path)
    override fun directory() = managedCacheDirectory()

    override suspend fun copyIfMissing(image: PlatformFile, cachedImage: PlatformFile) {
        if (!cachedImage.exists()) image.copyTo(cachedImage)
    }

    override suspend fun remove(path: String): Boolean {
        val file = PlatformFile(path)
        if (file.exists()) file.delete()
        return !file.exists()
    }
}
