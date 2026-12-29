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

internal enum class UpdateStage { AVAILABLE, DOWNLOADING, OPEN_INSTALLER, READY, DOWNLOAD_FAILED, INSTALL_FAILED }

internal data class UpdateNotice(
    val release: ReleaseUpdate,
    val required: Boolean,
    val stage: UpdateStage = UpdateStage.AVAILABLE,
)

internal class UpdateViewModel(app: Application) : AndroidViewModel(app) {
    private val updates = GithubUpdates(app)
    private val preferences = app.getSharedPreferences("updates", Application.MODE_PRIVATE)
    private val installedCode = BuildConfig.VERSION_CODE.toLong()
    private val current = MutableStateFlow(cachedRequiredUpdate())
    val notice = current.asStateFlow()
    val apk get() = updates.apk
    private var check: Job? = null
    private var lastCheck: Long? = null

    private fun cachedRequiredUpdate(): UpdateNotice? {
        if (BuildConfig.DEBUG) return null
        val saved = preferences.getString("requiredUpdate", null) ?: return null
        val release = runCatching { ReleaseUpdate.parse(saved) }.getOrNull() ?: return null
        return release.takeIf {
            it.isAvailable(installedCode, Build.VERSION.SDK_INT) && it.isRequired(installedCode, BuildConfig.VERSION_NAME)
        }?.let { UpdateNotice(it, required = true) }
    }

    fun checkOnOpen() {
        if (BuildConfig.DEBUG || check?.isActive == true || current.value?.stage == UpdateStage.DOWNLOADING) return
        val now = SystemClock.elapsedRealtime()
        if (lastCheck?.let { now - it < 60_000 } == true) return
        lastCheck = now
        check = viewModelScope.launch {
            val release = try {
                updates.latest()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep any known requirement. Without one, an unavailable update check stays silent.
                return@launch
            }
            if (current.value?.stage == UpdateStage.DOWNLOADING) return@launch
            val available = release.isAvailable(installedCode, Build.VERSION.SDK_INT)
            val required = available && release.isRequired(installedCode, BuildConfig.VERSION_NAME)
            preferences.edit {
                if (required) putString("requiredUpdate", Json.encodeToString(release))
                else remove("requiredUpdate")
            }
            if (!available) {
                current.value = null
                return@launch
            }
            if (!required && preferences.getLong("laterVersion", 0) == release.versionCode &&
                System.currentTimeMillis() < preferences.getLong("laterUntil", 0)
            ) return@launch
            if (current.value?.release != release) current.value = UpdateNotice(release, required)
        }
    }

    fun later() {
        val offer = current.value ?: return
        if (offer.required || offer.stage == UpdateStage.DOWNLOADING) return
        preferences.edit {
            putLong("laterVersion", offer.release.versionCode)
            putLong("laterUntil", System.currentTimeMillis() + 86_400_000L)
        }
        current.value = null
    }

    fun install() {
        val offer = current.value ?: return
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
