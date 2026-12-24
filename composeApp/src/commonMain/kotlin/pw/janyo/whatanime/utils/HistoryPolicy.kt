package pw.janyo.whatanime.utils

fun searchDedupKey(contentMd5: String, cutBorders: Boolean): String =
    "md5:$contentMd5:cut=${if (cutBorders) 1 else 0}"

internal fun normalizeCachePath(path: String): String = path.replace('\\', '/')

const val PREVIEW_TTL_MILLIS: Long = 600_000L

fun isPreviewExpired(savedAt: Long?, now: Long): Boolean =
    savedAt != null && isVideoExpired(savedAt, now)

fun isVideoExpired(savedAt: Long, now: Long): Boolean =
    savedAt <= Long.MAX_VALUE - PREVIEW_TTL_MILLIS && now > savedAt + PREVIEW_TTL_MILLIS

/** 只清理管理目录的直接子文件；传入的引用已在平台层统一恢复为当前缓存路径。 */
fun canDeleteCache(path: String, directory: String, referencedPaths: List<String>): Boolean {
    val root = normalizeCachePath(directory).trimEnd('/')
    val target = normalizeCachePath(path)
    if (target.substringBeforeLast('/', "") != root) return false
    if (target.substringAfterLast('/') in setOf("", ".", "..")) return false
    if (target.split('/').any { it == "." || it == ".." }) return false
    return referencedPaths.none { normalizeCachePath(it) == target }
}

/** 不解码或重编码已有 Token；仅替换 size 参数并保留 fragment。 */
fun previewUrl(url: String): String {
    val beforeFragment = url.substringBefore('#')
    val fragment = if ('#' in url) "#${url.substringAfter('#')}" else ""
    val base = beforeFragment.substringBefore('?')
    val query = beforeFragment.substringAfter('?', "").split('&')
        .filter { it.isNotEmpty() && it.substringBefore('=') != "size" }
    return "$base?${(query + "size=l").joinToString("&")}$fragment"
}
