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

/** What the user is told about capture. Connecting is Android's business and takes a moment, so it is not a state of its own. [NOT_PASSED] is said only after several requests went unanswered. */
enum class CaptureStatus { OFF, NEEDS_ACCESS, NO_SOURCES, ON, NOT_PASSED }

/**
 * Whether Android is really passing notifications on. Known only while this process lives, and only from what Android calls.
 * A lost connection is asked for again, further and further apart. Switching capture off does not end the connection, it only makes the
 * service ignore everything, so [state] must not forget it: Android does not call again for a connection that is already there.
 */
object CaptureLink {
    enum class State { UNKNOWN, WAITING, CONNECTED, FAILED }
    val state = MutableStateFlow(State.UNKNOWN)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var attempts: Job? = null
    /** Android usually binds by itself within a moment, so the first request waits for that. */
    private val waits = longArrayOf(1_500, 5_000, 15_000, 30_000, 120_000, 600_000)

    fun connected() { state.value = State.CONNECTED; scope.launch { attempts?.cancel(); attempts = null } }
    fun lost() { if (state.value == State.CONNECTED) state.value = State.UNKNOWN }
    fun stop() { if (state.value != State.CONNECTED) state.value = State.UNKNOWN; scope.launch { attempts?.cancel(); attempts = null } }

    private fun wanted(app: HisaabApp) = app.capture.enabled.value && app.capture.hasAccess()

    fun reconnect(context: Context) { val app = context.applicationContext as HisaabApp
        scope.launch {
            if (state.value == State.CONNECTED || attempts?.isActive == true || !wanted(app)) return@launch
            state.value = State.WAITING
            attempts = launch {
                var i = 0
                while (true) {
                    delay(waits[minOf(i, waits.lastIndex)])
                    if (state.value == State.CONNECTED) return@launch
                    if (!wanted(app)) { state.value = State.UNKNOWN; return@launch }
                    try { NotificationListenerService.requestRebind(CaptureSettings.component(app)) } catch (_: RuntimeException) { }
                    if (++i == 4) state.value = State.FAILED // Not a slow start any more. It goes on asking.
                }
            }
        }
    }

    fun status(enabled: Boolean, access: Boolean, sources: Boolean, link: State) = when {
        !enabled -> CaptureStatus.OFF; !access -> CaptureStatus.NEEDS_ACCESS; !sources -> CaptureStatus.NO_SOURCES
        link == State.FAILED -> CaptureStatus.NOT_PASSED; else -> CaptureStatus.ON }
}
