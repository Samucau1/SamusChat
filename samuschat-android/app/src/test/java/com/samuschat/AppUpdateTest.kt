package com.samuschat

import com.google.gson.Gson
import com.samuschat.updates.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest

class AppUpdateTest {
    private val content = "test APK bytes".toByteArray()
    private fun release() = AndroidRelease(20, "1.6.3-beta",
        "https://github.com/Samucau1/SamusChat/releases/download/v1.6.3-beta/SamusChat-1.6.3-beta.apk",
        MessageDigest.getInstance("SHA-256").digest(content).joinToString("") { "%02x".format(it) }, content.size.toLong(), 26, "Correções")
    private fun rejects(block: () -> Unit) { try { block(); fail("Expected invalid release/download rejection") } catch (_: IllegalArgumentException) { } }

    @Test fun onlyOffersNewerCompatibleVersions() {
        val release = AndroidRelease.parse(Gson().toJson(release()))
        assertTrue(release.newerThan(19, 35))
        assertFalse(release.newerThan(20, 35))
        assertFalse(release.newerThan(21, 35))
        assertFalse(release.newerThan(19, 25))
    }

    @Test fun rejectsForeignRepositoriesPlaintextAndUrlSuffixes() {
        for (url in listOf("http://github.com/Samucau1/SamusChat/releases/download/v1.6.3-beta/SamusChat-1.6.3-beta.apk",
            release().apkUrl.replace("Samucau1", "another-owner"), release().apkUrl + "?redirect=other",
            "https://github.com.evil.invalid/Samucau1/SamusChat/releases/download/v1.6.3-beta/SamusChat-1.6.3-beta.apk")) {
            rejects { AndroidRelease.parse(Gson().toJson(release().copy(apkUrl = url))) }
        }
    }

    @Test fun rejectsUnboundedOrIncompleteMetadata() {
        for (invalid in listOf(release().copy(sizeBytes = AndroidRelease.MAX_APK_BYTES + 1),
            release().copy(sizeBytes = 0), release().copy(sha256 = "invalid"), release().copy(versionCode = 0),
            release().copy(notes = "x".repeat(4001)))) {
            rejects { AndroidRelease.parse(Gson().toJson(invalid)) }
        }
        rejects { AndroidRelease.parse(" ".repeat(65_537)) }
    }

    private fun withDestination(block: (File) -> Unit) {
        val directory = Files.createTempDirectory("samuschat-updater-test-").toFile()
        try { block(File(directory, "update.apk")) } finally { directory.deleteRecursively() }
    }

    @Test fun validDownloadReportsProgressAndCommitsOnlyVerifiedBytes() = withDestination { file ->
        val progress = mutableListOf<Int>()
        copyVerifiedApk(content.inputStream(), file, release()) { progress += it }
        assertArrayEquals(content, file.readBytes())
        assertEquals(100, progress.last())
        assertFalse(File(file.parentFile, file.name + ".part").exists())
    }

    @Test fun corruptedDownloadDoesNotReplaceExistingFile() = withDestination { file ->
        file.writeText("previous verified download")
        val corrupt = content.copyOf().also { it[0] = 0 }
        rejects { copyVerifiedApk(corrupt.inputStream(), file, release()) }
        assertEquals("previous verified download", file.readText())
        assertFalse(File(file.parentFile, file.name + ".part").exists())
    }

    @Test fun truncatedAndOversizedDownloadsNeverBecomeInstallable() = withDestination { file ->
        for (bytes in listOf(content.copyOf(content.size - 1), content + byteArrayOf(1))) {
            rejects { copyVerifiedApk(bytes.inputStream(), file, release()) }
            assertFalse(file.exists())
            assertFalse(File(file.parentFile, file.name + ".part").exists())
        }
    }

    @Test fun networkFailureCleansPartialDownload() = withDestination { file ->
        val stream = object : java.io.InputStream() {
            var sent = false
            override fun read(): Int = throw java.io.IOException("Interrupted transfer")
            override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
                if (sent) throw java.io.IOException("Interrupted transfer")
                sent = true; bytes[offset] = content[0]; return 1
            }
        }
        try { copyVerifiedApk(stream, file, release()); fail("Expected IOException") } catch (_: java.io.IOException) { }
        assertFalse(file.exists())
        assertFalse(File(file.parentFile, file.name + ".part").exists())
    }
}
