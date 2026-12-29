package com.example.hisaabkitaab.platform.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

/** Only this client uses the network. It has no access to the ledger or alerts. */
internal class GithubUpdates(private val context: Context) {
    val apk = File(context.cacheDir, "updates/$APK_NAME")

    suspend fun latest(): ReleaseUpdate = withContext(Dispatchers.IO) {
        fetch(UPDATE_MANIFEST_URL) { stream ->
            val bytes = ByteArray(8 * 1024 + 1)
            var used = 0
            while (used < bytes.size) {
                val count = stream.read(bytes, used, bytes.size - used)
                if (count < 0) break
                used += count
            }
            if (used == bytes.size) throw IOException("Update metadata is too large")
            ReleaseUpdate.parse(String(bytes, 0, used, Charsets.UTF_8))
        }
    }

    suspend fun download(release: ReleaseUpdate, installedCode: Long): Unit = withContext(Dispatchers.IO) {
        val coroutine = currentCoroutineContext()
        val directory = checkNotNull(apk.parentFile)
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Cannot create update folder")
        val partial = File.createTempFile("download-", ".apk", directory)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var received = 0L
            fetch(release.apkUrl) { stream ->
                partial.outputStream().buffered().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        coroutine.ensureActive()
                        val count = stream.read(buffer)
                        if (count < 0) break
                        received += count
                        if (received > release.size) throw IOException("Update exceeds published size")
                        digest.update(buffer, 0, count)
                        out.write(buffer, 0, count)
                    }
                }
            }
            val sha = digest.digest().joinToString("") { "%02x".format(it) }
            if (received != release.size || sha != release.sha256) throw IOException("Update checksum mismatch")
            if (!matchesInstalledApp(partial, release, installedCode)) throw IOException("Update package does not match")
            if (!partial.renameTo(apk)) throw IOException("Cannot save update")
        } finally {
            partial.delete()
        }
    }

    @Suppress("DEPRECATION")
    private fun matchesInstalledApp(file: File, release: ReleaseUpdate, installedCode: Long): Boolean {
        val packageManager = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val incoming = packageManager.getPackageArchiveInfo(file.absolutePath, flags) ?: return false
        val installed = packageManager.getPackageInfo(context.packageName, flags)
        val installedSigners = signers(installed)
        val version = PackageInfoCompat.getLongVersionCode(incoming)
        return incoming.packageName == context.packageName && incoming.versionName == release.version &&
            version == release.versionCode && version > installedCode && installedSigners.isNotEmpty() && signers(incoming) == installedSigners
    }

    @Suppress("DEPRECATION")
    private fun signers(info: PackageInfo) = if (Build.VERSION.SDK_INT >= 28) {
        info.signingInfo?.apkContentsSigners.orEmpty().toSet()
    } else {
        info.signatures.orEmpty().toSet()
    }

    private fun <T> fetch(address: String, read: (InputStream) -> T): T {
        var url = URL(address)
        repeat(6) {
            if (url.protocol != "https" || url.host !in hosts || url.userInfo != null || url.port !in listOf(-1, 443)) {
                throw IOException("Unexpected update host")
            }
            val connection = (url.openConnection() as HttpsURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 5_000
                readTimeout = 10_000
                setRequestProperty("Accept-Encoding", "identity")
            }
            try {
                when (connection.responseCode) {
                    200 -> return connection.inputStream.use(read)
                    301, 302, 303, 307, 308 -> {
                        val target = connection.getHeaderField("Location") ?: throw IOException("Missing update redirect")
                        url = URL(url, target)
                    }
                    else -> throw IOException("Update unavailable")
                }
            } finally {
                connection.disconnect()
            }
        }
        throw IOException("Too many update redirects")
    }

    private companion object {
        val hosts = setOf("github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com")
    }
}
