package pw.janyo.whatanime.utils

import kotlin.test.*

class FileUtilTest {
    @Test fun mimeLookupTrimsAndNormalizesExtensions() {
        assertEquals("image/heic", getMimeType(" HeIc "))
        assertEquals("image/heif", getMimeType("HEIF"))
        assertEquals("image/jpeg", getMimeType(" JPG"))
        assertEquals("image/webp", getMimeType("webP"))
        assertNull(getMimeType("xxx"))
    }

    @Test fun detectedTypeWinsOverConflictingExtension() {
        assertEquals("image/png", resolveUploadMimeType(" image/png ", "screenshot.jpg"))
    }

    @Test fun invalidDetectionUsesLastExtensionThenJpeg() {
        for (detected in listOf(null, "", "   ", "invalid")) {
            assertEquals("image/heif", resolveUploadMimeType(detected, "photo.jpg.HeIf"))
            for (name in listOf("png", "image.", "image.bin", "")) {
                assertEquals("image/jpeg", resolveUploadMimeType(detected, name))
            }
        }
    }

    @Test fun uploadNameCannotInjectMultipartHeaders() {
        val raw = " \r\n\t\u0000\u007f\"截图;\\/ 01.png\r\n "
        assertEquals("截图 01.png", sanitizeUploadFileName(raw))
    }

    @Test fun emptySanitizedNameUsesImageJpg() {
        for (name in listOf("", "  ", "\r\n\";", " /\\ ")) {
            assertEquals("image.jpg", sanitizeUploadFileName(name))
        }
    }

    @Test fun cacheNamesStayWithinOneSafeSegment() {
        assertTrue(isSafeCacheFileName("0fe560236813811a4db6d709d121bf6b"))
        for (name in listOf("", " ", ".", "..", "../a", "dir/image", "a\\b", "file.jpg", "a\u0000b")) {
            assertFalse(isSafeCacheFileName(name))
        }
    }
}
