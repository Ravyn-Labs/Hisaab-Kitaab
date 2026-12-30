package com.example.hisaabkitaab.platform.update

import android.app.Application
import android.os.Build
import android.os.SystemClock
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.hisaabkitaab.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

internal enum class CheckStatus { IDLE, CHECKING, CURRENT, FAILED, INCOMPATIBLE, DEBUG }

internal enum class UpdateStage { AVAILABLE, DOWNLOADING, OPEN_INSTALLER, READY, DOWNLOAD_FAILED, INSTALL_FAILED }

internal data class UpdateNotice(
    val release: ReleaseUpdate,
    val required: Boolean,
    val stage: UpdateStage = UpdateStage.AVAILABLE,
    val hidden: Boolean = false,
)

// Snoozing the modal must leave the same verified download available in Settings.
internal fun ReleaseUpdate.noticeFor(
    code: Long, versionName: String, sdk: Int, snoozed: Boolean, previous: UpdateNotice? = null,
): UpdateNotice? {
    if (!isAvailable(code, sdk)) return null
    val required = isRequired(code, versionName)
    val same = previous?.takeIf { it.release == this }
    // A foreground check must not dismiss a manually resumed installer.
    val hide = !required && snoozed && same?.hidden != false
    return UpdateNotice(this, required, same?.stage ?: UpdateStage.AVAILABLE, hidden = hide)
}

internal class UpdateViewModel(app: Application) : AndroidViewModel(app) {
    private val updates = GithubUpdates(app)
    private val preferences = app.getSharedPreferences("updates", Application.MODE_PRIVATE)
    private val installedCode = BuildConfig.VERSION_CODE.toLong()
    private val current = MutableStateFlow(cachedUpdate())
    val notice = current.asStateFlow()
    val apk get() = updates.apk
    private val status = MutableStateFlow(CheckStatus.IDLE)
    val checkStatus = status.asStateFlow()
    private var check: Job? = null
    private val checkedAt = MutableStateFlow(preferences.getLong("checkedAt", 0L))
    val lastSuccess = checkedAt.asStateFlow()
    private var lastCheck: Long? = null

    private fun cachedUpdate(): UpdateNotice? {
        if (BuildConfig.DEBUG) return null
        val saved = preferences.getString("availableUpdate", null)
            ?: preferences.getString("requiredUpdate", null) ?: return null
        val release = runCatching { ReleaseUpdate.parse(saved) }.getOrNull() ?: return null
        // Offline, keep the badge but wait for fresh metadata before an optional prompt.
        return release.noticeFor(installedCode, BuildConfig.VERSION_NAME, Build.VERSION.SDK_INT, snoozed = true)
    }

    fun checkNow() {
        if (BuildConfig.DEBUG) {
            status.value = CheckStatus.DEBUG
            return
        }
        if (current.value?.stage == UpdateStage.DOWNLOADING) return
        // Join an automatic check already in flight, or bypass the foreground cooldown.
        status.value = CheckStatus.CHECKING
        checkOnOpen(manual = true)
    }

    fun checkOnOpen(manual: Boolean = false) {
        if (BuildConfig.DEBUG || check?.isActive == true || current.value?.stage == UpdateStage.DOWNLOADING) return
        val now = SystemClock.elapsedRealtime()
        if (!manual && lastCheck?.let { now - it < 60_000 } == true) return
        if (!manual) status.value = CheckStatus.IDLE
        lastCheck = now
        check = viewModelScope.launch {
            val release = try {
                updates.latest()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (status.value == CheckStatus.CHECKING) status.value = CheckStatus.FAILED
                return@launch
            }
            val requested = status.value == CheckStatus.CHECKING
            status.value = CheckStatus.IDLE
            if (current.value?.stage == UpdateStage.DOWNLOADING) return@launch
            val snoozed = !requested && preferences.getLong("laterVersion", 0) == release.versionCode &&
                System.currentTimeMillis() < preferences.getLong("laterUntil", 0)
            val next = release.noticeFor(
                installedCode, BuildConfig.VERSION_NAME, Build.VERSION.SDK_INT, snoozed, current.value,
            )
            preferences.edit {
                checkedAt.value = System.currentTimeMillis()
                putLong("checkedAt", checkedAt.value)
                remove("requiredUpdate")
                if (next == null) remove("availableUpdate")
                else putString("availableUpdate", Json.encodeToString(release))
            }
            current.value = next
            if (requested && next == null) {
                status.value = if (release.versionCode > installedCode) CheckStatus.INCOMPATIBLE else CheckStatus.CURRENT
            }
        }
    }

    fun later() {
        val offer = current.value ?: return
        if (offer.required || offer.stage == UpdateStage.DOWNLOADING) return
        preferences.edit {
            putLong("laterVersion", offer.release.versionCode)
            putLong("laterUntil", System.currentTimeMillis() + 86_400_000L)
        }
        current.value = offer.copy(hidden = true)
    }

    fun install() {
        val offer = current.value?.copy(hidden = false) ?: return
        when (offer.stage) {
            UpdateStage.DOWNLOADING, UpdateStage.OPEN_INSTALLER -> return
            UpdateStage.READY, UpdateStage.INSTALL_FAILED -> if (apk.isFile) {
                current.value = offer.copy(stage = UpdateStage.OPEN_INSTALLER)
                return
            }
            else -> Unit
        }
        current.value = offer.copy(stage = UpdateStage.DOWNLOADING)
        viewModelScope.launch {
            val stage = try {
                updates.download(offer.release, installedCode)
                UpdateStage.OPEN_INSTALLER
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                UpdateStage.DOWNLOAD_FAILED
            }
            current.value = offer.copy(stage = stage)
        }
    }

    fun resumeInstall() {
        if (current.value?.stage == UpdateStage.READY && apk.isFile) setStage(UpdateStage.OPEN_INSTALLER)
    }

    fun installerOpened() = setStage(UpdateStage.READY)
    fun installerUnavailable() = setStage(UpdateStage.INSTALL_FAILED)

    private fun setStage(stage: UpdateStage) {
        current.value = current.value?.copy(stage = stage)
    }
}
