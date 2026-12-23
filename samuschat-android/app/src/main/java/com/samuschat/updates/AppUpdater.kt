package com.samuschat.updates

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.samuschat.BuildConfig
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

data class UpdateState(
    val release: AndroidRelease? = null,
    val checking: Boolean = false,
    val progress: Int? = null,
    val ready: Boolean = false,
    val message: String? = null,
    val automatic: Boolean = true
)

class AppUpdater(private val context: Context) {
    private val preferences = context.getSharedPreferences("app_updates", Context.MODE_PRIVATE)
    private val mutable = MutableStateFlow(UpdateState(automatic = preferences.getBoolean("automatic", true)))
    val state = mutable.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val client = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS).callTimeout(10, TimeUnit.MINUTES)
        .followSslRedirects(false).addNetworkInterceptor { chain ->
            val url = chain.request().url
            check(url.isHttps && url.host in setOf("raw.githubusercontent.com", "github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com"))
            chain.proceed(chain.request())
        }.build()
    private var lastAttempt = 0L
    private var readyFile: File? = null
    private val supported = BuildConfig.APPLICATION_ID == "com.samuschat"

    init {
        // Preserve a discovered update across app restarts, including while offline.
        preferences.getString("release", null)?.let { json ->
            runCatching { AndroidRelease.parse(json) }.getOrNull()?.let { release ->
                mutable.update { it.copy(release = release.takeIf { value -> value.newerThan(BuildConfig.VERSION_CODE, Build.VERSION.SDK_INT) }) }
            }
        }
    }

    fun automatic(enabled: Boolean) {
        preferences.edit().putBoolean("automatic", enabled).apply()
        mutable.update { it.copy(automatic = enabled) }
        if (enabled) check()
    }

    fun check(manual: Boolean = false) {
        if (!supported || mutable.value.checking || mutable.value.progress != null) return
        val now = System.currentTimeMillis()
        val lastSuccess = preferences.getLong("last_success", 0)
        if (!manual && (!mutable.value.automatic || now - lastAttempt in 0..299_999 || now - lastSuccess in 0..21_599_999)) return
        lastAttempt = now
        mutable.update { it.copy(checking = true, message = null) }
        scope.launch {
            try {
                val release = withContext(Dispatchers.IO) {
                    val request = Request.Builder().url(FEED_URL).header("Cache-Control", "no-cache").build()
                    client.newCall(request).execute().use { response ->
                        check(response.isSuccessful)
                        val body = requireNotNull(response.body)
                        val source = body.source()
                        source.request(65_537)
                        require(source.buffer.size <= 65_536)
                        AndroidRelease.parse(source.readUtf8())
                    }
                }
                preferences.edit().putLong("last_success", now).putString("release", com.google.gson.Gson().toJson(release)).apply()
                val newer = release.takeIf { it.newerThan(BuildConfig.VERSION_CODE, Build.VERSION.SDK_INT) }
                val keepReady = newer != null && newer == mutable.value.release && mutable.value.ready
                if (!keepReady) readyFile = null
                mutable.update { it.copy(release = newer, ready = keepReady,
                    message = if (manual && newer == null) "Você está usando a versão mais recente disponível para este aparelho." else null) }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { if (manual) mutable.update { it.copy(message = "Não foi possível verificar agora. Confira sua conexão e tente novamente.") } }
            finally { mutable.update { it.copy(checking = false) } }
        }
    }

    fun download() {
        val release = mutable.value.release ?: return
        if (mutable.value.progress != null || mutable.value.ready) return
        mutable.update { it.copy(progress = 0, message = null) }
        scope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    val directory = File(context.cacheDir, "updates").apply { mkdirs() }
                    val apk = File(directory, "samuschat-${release.versionCode}.apk")
                    // Only this updater's scratch files; never touches conversations or accounts.
                    directory.listFiles()?.filter { it.name.matches(Regex("samuschat-[0-9]+\\.apk(?:\\.part)?")) }?.forEach { it.delete() }
                    try {
                        client.newCall(Request.Builder().url(release.apkUrl).build()).execute().use { response ->
                            check(response.isSuccessful)
                            requireNotNull(response.body).byteStream().use { stream ->
                                copyVerifiedApk(stream, apk, release) { value -> mutable.update { it.copy(progress = value) } }
                            }
                        }
                        validatePackage(apk, release)
                        apk
                    } catch (error: Exception) { apk.delete(); throw error }
                }
                readyFile = file
                mutable.update { it.copy(ready = true, message = "Download pronto. Toque em Instalar e confirme no Android.") }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { mutable.update { it.copy(message = "Não foi possível baixar ou validar a atualização. Tente novamente.") } }
            finally { mutable.update { it.copy(progress = null) } }
        }
    }

    @Suppress("DEPRECATION")
    private fun validatePackage(file: File, release: AndroidRelease) {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val archive = requireNotNull(pm.getPackageArchiveInfo(file.absolutePath, flags))
        val installed = pm.getPackageInfo(context.packageName, flags)
        val version = if (Build.VERSION.SDK_INT >= 28) archive.longVersionCode else archive.versionCode.toLong()
        require(archive.packageName == context.packageName && archive.versionName == release.versionName && version == release.versionCode.toLong() && version > BuildConfig.VERSION_CODE)
        require(signers(archive).isNotEmpty() && signers(archive) == signers(installed)) { "Assinatura diferente da instalação atual." }
    }

    @Suppress("DEPRECATION")
    private fun signers(info: PackageInfo): Set<String> {
        val certificates = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else info.signatures
        return certificates.orEmpty().map { it.toCharsString() }.toSet()
    }

    fun install() {
        val file = readyFile ?: return
        val release = mutable.value.release ?: return
        try {
            if (!context.packageManager.canRequestPackageInstalls()) {
                mutable.update { it.copy(message = "Permita atualizações pelo SamusChat nesta tela. Depois volte e toque em Instalar.") }
                context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            }
            validatePackage(file, release)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.attachments", file)
            context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION))
        } catch (_: Exception) { mutable.update { it.copy(message = "Não foi possível abrir o instalador. Tente novamente ou use o APK oficial no GitHub.") } }
    }

    companion object {
        const val FEED_URL = "https://raw.githubusercontent.com/Samucau1/SamusChat/deploy/render-free-beta/releases/android/latest.json"
    }
}
