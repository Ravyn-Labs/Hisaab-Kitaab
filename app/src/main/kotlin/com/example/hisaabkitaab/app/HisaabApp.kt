package com.example.hisaabkitaab.app

import android.app.Application
import com.example.hisaabkitaab.core.security.DatabaseKeyStore
import com.example.hisaabkitaab.core.security.DatabaseKeyUnavailable
import com.example.hisaabkitaab.data.importexport.LedgerFiles
import com.example.hisaabkitaab.data.local.AppDatabase
import com.example.hisaabkitaab.data.repository.CaptureRepository
import com.example.hisaabkitaab.data.repository.FundRepository
import com.example.hisaabkitaab.data.repository.LedgerRepository
import com.example.hisaabkitaab.platform.background.DueReminders
import com.example.hisaabkitaab.platform.notifications.CaptureSettings
import androidx.core.content.edit
import com.example.hisaabkitaab.platform.widgets.figuresFlow
import com.example.hisaabkitaab.platform.widgets.Widgets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class LedgerServices(val db: AppDatabase) {
    val ledger = LedgerRepository(db)
    val files = LedgerFiles(db)
    val capture = CaptureRepository(db)
    val funds = FundRepository(db)
}

sealed interface OpenResult {
    data class Ready(val services: LedgerServices) : OpenResult
    data object KeyUnavailable : OpenResult
    data object Failed : OpenResult
}

@OptIn(kotlinx.coroutines.FlowPreview::class)
class HisaabApp : Application() {
    private val mutex = Mutex()
    private var services: LedgerServices? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var widgetJob: Job? = null
    val lock by lazy { AppLock(this) }
    val ui by lazy { UiPrefs(this) }
    val capture by lazy { CaptureSettings(this) }

    /** The app was opened or came back: what Android was told to stop may have to be started again. */
    fun checkCapture() { if (com.example.hisaabkitaab.BuildConfig.CAPTURE) com.example.hisaabkitaab.platform.notifications.CaptureLink.reconnect(this) }

    /** Explicit user wipe: records, encryption key and settings. Exported files are not affected. */
    suspend fun deleteEverything(): Boolean = mutex.withLock {
        withContext(Dispatchers.IO) {
            DueReminders.cancel(this@HisaabApp)
            capture.clear() // Stops the listener before anything is removed.
            androidx.core.app.NotificationManagerCompat.from(this@HisaabApp).cancelAll()
            widgetJob?.cancelAndJoin()
            services?.db?.close(); services = null
            val deleted = deleteDatabase(AppDatabase.NAME) || !getDatabasePath(AppDatabase.NAME).exists()
            if (deleted) {
                DatabaseKeyStore(this@HisaabApp).destroy()
                getSharedPreferences("ui", MODE_PRIVATE).edit(commit = true) { clear() }
                ui.reload(); Widgets.update(this@HisaabApp, null)
            }
            deleted
        }
    }

    /** Opens the encrypted ledger once per process, off the main thread. Failure never deletes data. */
    suspend fun open(): OpenResult = mutex.withLock {
        services?.let { return OpenResult.Ready(it) }
        withContext(Dispatchers.IO) {
            var db: AppDatabase? = null
            try {
                val key = DatabaseKeyStore(this@HisaabApp).getOrCreate()
                db = try { AppDatabase.open(this@HisaabApp, key) } finally { key.fill(0) }
                val opened = LedgerServices(db)
                opened.ledger.ensureDefaults()
                services = opened
                widgetJob = scope.launch {
                    combine(figuresFlow(opened.db, ui.startDay).debounce(1_000), ui.widgetAmounts, ui.hideAmounts, lock.enabled) { p, _, _, _ -> p }.collect { Widgets.update(this@HisaabApp, it) }
                }
                DueReminders.sync(this@HisaabApp, db) // Also covers a restored backup.
                OpenResult.Ready(opened)
            } catch (e: DatabaseKeyUnavailable) {
                OpenResult.KeyUnavailable
            } catch (e: kotlinx.coroutines.CancellationException) {
                db?.close(); throw e
            } catch (e: Exception) { // Not logged: messages may contain paths or data.
                db?.close(); OpenResult.Failed
            }
        }
    }
}
