package com.example.hisaabkitaab.platform.notifications

import android.content.Context
import android.service.notification.NotificationListenerService
import com.example.hisaabkitaab.app.HisaabApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** What the user is told about capture. A switch that is on, or access that was given, is not yet a connection. */
enum class CaptureStatus { OFF, NEEDS_ACCESS, NO_SOURCES, CONNECTING, CONNECTED, NEEDS_ATTENTION }

/**
 * Whether Android is really passing notifications on. Known only while this process lives, and only from what Android calls.
 * A lost connection is asked for again a few times, further and further apart, and then left until the app is opened.
 */
object CaptureLink {
    enum class State { UNKNOWN, WAITING, CONNECTED, FAILED }
    val state = MutableStateFlow(State.UNKNOWN)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var attempts: Job? = null
    /** Android usually binds by itself within a moment, so the first request waits for that. */
    private val waits = longArrayOf(4_000, 10_000, 30_000, 120_000)

    fun connected() { state.value = State.CONNECTED; scope.launch { attempts?.cancel(); attempts = null } }
    fun lost() { if (state.value == State.CONNECTED) state.value = State.UNKNOWN }
    fun stop() { state.value = State.UNKNOWN; scope.launch { attempts?.cancel(); attempts = null } }

    private fun wanted(app: HisaabApp) = app.capture.enabled.value && app.capture.hasAccess()

    fun reconnect(context: Context) { val app = context.applicationContext as HisaabApp
        scope.launch {
            if (state.value == State.CONNECTED || attempts?.isActive == true || !wanted(app)) return@launch
            state.value = State.WAITING
            attempts = launch {
                for ((i, wait) in waits.withIndex()) {
                    delay(wait)
                    if (state.value == State.CONNECTED) return@launch
                    if (!wanted(app)) { state.value = State.UNKNOWN; return@launch }
                    if (i == waits.lastIndex) break
                    try { NotificationListenerService.requestRebind(CaptureSettings.component(app)) } catch (_: RuntimeException) { }
                    if (i == 1) state.value = State.FAILED // Said early enough to be useful. Two more tries follow.
                }
                attempts = null
            }
        }
    }

    fun status(enabled: Boolean, access: Boolean, sources: Boolean, link: State) = when {
        !enabled -> CaptureStatus.OFF; !access -> CaptureStatus.NEEDS_ACCESS; !sources -> CaptureStatus.NO_SOURCES
        link == State.CONNECTED -> CaptureStatus.CONNECTED; link == State.FAILED -> CaptureStatus.NEEDS_ATTENTION; else -> CaptureStatus.CONNECTING }
}
