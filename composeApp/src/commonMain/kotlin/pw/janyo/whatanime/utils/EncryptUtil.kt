package pw.janyo.whatanime.utils

import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.io.buffered
import org.kotlincrypto.hash.md.MD5
import org.kotlincrypto.hash.sha1.SHA1
import org.kotlincrypto.hash.sha2.SHA256
import org.kotlincrypto.hash.sha2.SHA384
import org.kotlincrypto.hash.sha2.SHA512

@OptIn(ExperimentalStdlibApi::class)
fun String.md5(): String = MD5().digest(encodeToByteArray()).toHexString()

@OptIn(ExperimentalStdlibApi::class)
fun String.sha1(): String = SHA1().digest(encodeToByteArray()).toHexString()

@OptIn(ExperimentalStdlibApi::class)
fun String.sha256(): String = SHA256().digest(encodeToByteArray()).toHexString()

@OptIn(ExperimentalStdlibApi::class)
fun String.sha512(): String = SHA512().digest(encodeToByteArray()).toHexString()

@OptIn(ExperimentalStdlibApi::class)
fun String.sha384(): String = SHA384().digest(encodeToByteArray()).toHexString()

@OptIn(ExperimentalStdlibApi::class)
suspend fun PlatformFile.md5(): String = withContext(Dispatchers.IO) {
    val digest = MD5()
    source().buffered().use { source ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            currentCoroutineContext().ensureActive()
            val read = source.readAtMostTo(buffer)
            if (read == -1) break
            digest.update(buffer, 0, read)
        }
    }
    digest.digest().toHexString()
}