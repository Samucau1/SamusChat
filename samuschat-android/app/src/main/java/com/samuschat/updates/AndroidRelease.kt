package com.samuschat.updates

import com.google.gson.Gson
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

data class AndroidRelease(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val sha256: String,
    val sizeBytes: Long,
    val minSdk: Int,
    val notes: String
) {
    fun newerThan(installed: Int, sdk: Int) = versionCode > installed && minSdk <= sdk

    companion object {
        const val MAX_APK_BYTES = 150L * 1024 * 1024
        fun parse(json: String): AndroidRelease {
            require(json.length <= 65_536) { "Resposta de atualização inválida." }
            val release = Gson().fromJson(json, AndroidRelease::class.java)
            require(release.versionCode > 0 && release.minSdk >= 26)
            require(release.versionName.matches(Regex("[0-9]+\\.[0-9]+\\.[0-9]+(?:-[a-zA-Z0-9.-]+)?")))
            val expected = "https://github.com/Samucau1/SamusChat/releases/download/v${release.versionName}/SamusChat-${release.versionName}.apk"
            require(release.apkUrl == expected) { "Origem de atualização inválida." }
            require(release.sha256.matches(Regex("[a-fA-F0-9]{64}")))
            require(release.sizeBytes in 1..MAX_APK_BYTES)
            require(release.notes.length <= 4_000)
            return release
        }
    }
}

/** A partial or corrupted download never becomes an installable file. */
fun copyVerifiedApk(input: InputStream, destination: File, release: AndroidRelease, progress: (Int) -> Unit = {}) {
    val partial = File(destination.parentFile, destination.name + ".part")
    try {
        val digest = MessageDigest.getInstance("SHA-256")
        var total = 0L
        partial.outputStream().use { output ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                require(total <= release.sizeBytes && total <= AndroidRelease.MAX_APK_BYTES) { "Tamanho de download inválido." }
                digest.update(buffer, 0, count)
                output.write(buffer, 0, count)
                progress((total * 100 / release.sizeBytes).toInt())
            }
        }
        val hash = digest.digest().joinToString("") { "%02x".format(it) }
        require(total == release.sizeBytes && hash.equals(release.sha256, ignoreCase = true)) { "O download não passou na verificação. Tente novamente." }
        check(partial.renameTo(destination)) { "Não foi possível salvar a atualização." }
    } finally { partial.delete() }
}
