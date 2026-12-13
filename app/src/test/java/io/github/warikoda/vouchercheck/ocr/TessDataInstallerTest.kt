// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.warikoda.vouchercheck.ocr

import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class TessDataInstallerTest {
    private lateinit var dataPath: File
    private val payload = ByteArray(1024) { (it % 251).toByte() }

    @Before fun setUp() {
        dataPath = Files.createTempDirectory("tessdata-test").toFile()
    }

    @After fun tearDown() {
        dataPath.deleteRecursively()
    }

    private fun installer(opens: IntArray = IntArray(1), bytes: ByteArray = payload, expected: Long = payload.size.toLong()) =
        TessDataInstaller({ opens[0]++; ByteArrayInputStream(bytes) }, dataPath, expected)

    @Test fun copiesTheAssetIntoTessdata() {
        assertEquals(dataPath, installer().ensureInstalled())
        assertArrayEquals(payload, File(dataPath, "tessdata/eng.traineddata").readBytes())
        assertFalse(File(dataPath, "tessdata/eng.traineddata.tmp").exists())
    }

    @Test fun installsOnlyOnce() {
        val opens = IntArray(1)
        val installer = installer(opens)
        installer.ensureInstalled()
        installer.ensureInstalled()
        assertEquals(1, opens[0])
    }

    @Test fun replacesAFileWithTheWrongSize() {
        File(dataPath, "tessdata").mkdirs()
        File(dataPath, "tessdata/eng.traineddata").writeBytes(ByteArray(10))
        installer().ensureInstalled()
        assertArrayEquals(payload, File(dataPath, "tessdata/eng.traineddata").readBytes())
    }

    @Test fun wrongAssetSizeFailsAndLeavesNoFiles() {
        val error = assertThrows(IllegalStateException::class.java) {
            installer(bytes = ByteArray(100)).ensureInstalled()
        }
        assertTrue(error.message!!.contains("100"))
        assertFalse(File(dataPath, "tessdata/eng.traineddata").exists())
        assertFalse(File(dataPath, "tessdata/eng.traineddata.tmp").exists())
    }

    @Test fun emptyAssetFails() {
        assertThrows(IllegalStateException::class.java) { installer(bytes = ByteArray(0)).ensureInstalled() }
        assertFalse(File(dataPath, "tessdata/eng.traineddata").exists())
    }

    @Test fun failedReadKeepsAnExistingGoodFileAndRemovesTheTemp() {
        installer().ensureInstalled()
        val broken = TessDataInstaller(
            { object : InputStream() { override fun read(): Int = throw IOException("disk") } },
            dataPath, payload.size.toLong() + 1,
        )
        assertThrows(IOException::class.java) { broken.ensureInstalled() }
        assertArrayEquals(payload, File(dataPath, "tessdata/eng.traineddata").readBytes())
        assertFalse(File(dataPath, "tessdata/eng.traineddata.tmp").exists())
    }

    @Test fun pinnedSizeMatchesTheDocumentedTraineddata() {
        assertEquals(4_113_088L, TessDataInstaller.PINNED_ENG_SIZE_BYTES)
    }

    @Test fun nonPositiveExpectedSizeFailsHard() {
        assertThrows(IllegalArgumentException::class.java) { installer(expected = 0) }
    }
}
