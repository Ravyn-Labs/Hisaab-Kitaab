package com.example.hisaabkitaab.platform.update

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private const val REPO = "https://github.com/Ravyn-Labs/Hisaab-Kitaab/releases"
internal const val APK_NAME = "HisaabKitaab.apk"
internal const val UPDATE_MANIFEST_URL = "$REPO/latest/download/HisaabKitaab-update.json"
internal const val MAX_APK_BYTES = 128L * 1024 * 1024
private val stableVersion = Regex("(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})\\.(0|[1-9][0-9]{0,8})")
private val checksum = Regex("[0-9a-f]{64}")

@Serializable
internal data class ReleaseUpdate(
    val version: String,
    val versionCode: Long,
    val minimumSupportedVersionCode: Long,
    val minSdk: Int,
    val size: Long,
    val sha256: String,
) {
    val apkUrl get() = "$REPO/download/v$version/$APK_NAME"

    fun isAvailable(installedCode: Long, sdk: Int) = versionCode > installedCode && sdk >= minSdk

    fun isRequired(installedCode: Long, installedVersion: String): Boolean {
        val installedMajor = stableVersion.matchEntire(installedVersion)?.groupValues?.get(1)?.toInt()
        val releaseMajor = version.substringBefore('.').toInt()
        return installedCode < minimumSupportedVersionCode || (installedMajor != null && releaseMajor > installedMajor)
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun parse(text: String): ReleaseUpdate = json.decodeFromString<ReleaseUpdate>(text).also {
            require(stableVersion.matches(it.version))
            require(it.versionCode in 1..2_100_000_000)
            require(it.minimumSupportedVersionCode in 0..it.versionCode)
            require(it.minSdk > 0)
            require(it.size in 1..MAX_APK_BYTES && checksum.matches(it.sha256))
        }
    }
}
