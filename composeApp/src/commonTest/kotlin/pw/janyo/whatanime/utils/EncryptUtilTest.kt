package pw.janyo.whatanime.utils

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlinx.io.files.Path
import pw.janyo.whatanime.repository.put
import pw.janyo.whatanime.repository.withTemporaryDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class EncryptUtilTest {
    @Test
    fun md5MatchesKnownVectorsAndKeepsLeadingZeroes() {
        assertEquals("d41d8cd98f00b204e9800998ecf8427e", "".md5())
        assertEquals("900150983cd24fb0d6963f7d28e17f72", "abc".md5())
        assertEquals("0cc175b9c0f1b6a831c399e269772661", "a".md5())
    }

    @Test
    fun shaAlgorithmsMatchKnownAbcVectors() {
        assertEquals("a9993e364706816aba3e25717850c26c9cd0d89d", "abc".sha1())
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", "abc".sha256())
        assertEquals(
            "cb00753f45a35e8bb5a03d699ac65007272c32ab0eded1631a8b605a43ff5bed" +
                "8086072ba1e7cc2358baeca134c825a7",
            "abc".sha384(),
        )
        assertEquals(
            "ddaf35a193617abacc417349ae20413112e6fa4e89a97ea20a9eeee64b55d39a" +
                "2192992a274fc1a836ba3c23a3feebbd454d4423643ce80e2a9ac94fa54ca49f",
            "abc".sha512(),
        )
    }

    @Test fun fileMd5MatchesEmptyAndBinaryVectors() = runTest {
        withTemporaryDirectory { root ->
            val file = PlatformFile(Path(root, "vector"))
            file.put(byteArrayOf())
            assertEquals("d41d8cd98f00b204e9800998ecf8427e", file.md5())
            file.put(byteArrayOf(0, -1, 2))
            assertEquals("0fe560236813811a4db6d709d121bf6b", file.md5())
        }
    }

    @Test fun fileMd5HandlesChunkBoundariesAndShortTail() = runTest {
        withTemporaryDirectory { root ->
            val file = PlatformFile(Path(root, "chunks"))
            // 摘要由独立工具对 0..255 循环字节序列预先计算。
            val vectors = mapOf(
                65535 to "db466161116513383232b6852f8a62e1",
                65536 to "8f1445bafe2c2095044af7789462f475",
                65537 to "467a452953ded315733c37360360e507",
                131079 to "d2501d6ad5239f916a0d72c4bff9aba2",
            )
            vectors.forEach { (size, digest) ->
                file.put(ByteArray(size) { it.toByte() })
                assertEquals(digest, file.md5(), "长度 $size")
            }
        }
    }

    @Test fun fileMd5PropagatesMissingFileFailure() = runTest {
        withTemporaryDirectory { root ->
            assertFailsWith<IOException> { PlatformFile(Path(root, "absent")).md5() }
        }
    }

    @Test fun cancelledFileDigestDoesNotReturnAValue() = runTest {
        withTemporaryDirectory { root ->
            val file = PlatformFile(Path(root, "cancelled"))
            file.put(ByteArray(65537))
            var observedCancellation = false
            launch {
                cancel()
                assertFailsWith<CancellationException> { file.md5() }
                observedCancellation = true
            }.join()
            assertTrue(observedCancellation)
        }
    }
}
