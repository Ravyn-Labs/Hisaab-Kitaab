package com.example.hisaabkitaab.platform.notifications

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import com.example.hisaabkitaab.app.HisaabApp
import com.example.hisaabkitaab.app.OpenResult
import com.example.hisaabkitaab.data.local.Channel as AlertChannel
import com.example.hisaabkitaab.data.local.DraftStatus
import com.example.hisaabkitaab.data.local.bank
import com.example.hisaabkitaab.data.repository.CaptureResult
import com.example.hisaabkitaab.domain.capture.BankSenders
import com.example.hisaabkitaab.domain.capture.SmsSender
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** Reads notifications only from apps and SMS senders the user chose, and only while capture is switched on. */
class CaptureListenerService : NotificationListenerService() {
    private class Alert(val packageName: String, val key: String, val text: String, val at: Long, val sender: String? = null)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queue = Channel<Alert>(100, BufferOverflow.DROP_OLDEST)
    private val app get() = application as HisaabApp

    override fun onCreate() {
        super.onCreate()
        scope.launch { for (a in queue) try { process(a) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { /* Never log alert content. */ } }
        // A bank ticked just now may have an alert on the screen already. It is read at once, like at the start.
        scope.launch { combine(app.capture.enabled, app.capture.packages, app.capture.senders) { on, apps, senders -> Triple(on, apps, senders) }.drop(1).collectLatest { (on) -> delay(250); if (on) readShowing() } }
    }
    override fun onDestroy() { CaptureLink.lost(); scope.cancel(); super.onDestroy() }

    /** Only now may notifications be asked for. What is still showing is read again; anything seen before is recognised and left out. */
    override fun onListenerConnected() {
        CaptureLink.connected()
        readShowing()
        // A prompt that was waiting for an SMS when the process ended is still owed.
        scope.launch { app.capture.owed().forEach { (id, at) -> promptLater(id, at) } }
    }
    /** Alerts still showing. Those seen before are recognised and left out. */
    private fun readShowing() {
        if (!app.capture.enabled.value || CaptureLink.state.value != CaptureLink.State.CONNECTED) return
        try { activeNotifications?.forEach(::accept) } catch (_: RuntimeException) { }
    }
    /** Some phones end the connection to save power. Android then has to be asked for it again. */
    override fun onListenerDisconnected() { CaptureLink.lost(); CaptureLink.reconnect(app) }
    override fun onNotificationPosted(sbn: StatusBarNotification?) { sbn?.let(::accept) }

    private fun accept(sbn: StatusBarNotification) {
        if (!app.capture.enabled.value) return
        try {
            acceptFromSource(sbn)
        } catch (_: RuntimeException) {
            // A malformed notification must not stop delivery of later alerts. Never log its extras.
        }
    }

    private fun acceptFromSource(sbn: StatusBarNotification) {
        // The source check comes before any content is touched.
        val sms = app.capture.readsSmsFrom(sbn.packageName)
        if (!sms && !app.capture.allows(sbn.packageName)) return
        val n = sbn.notification ?: return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0 || sbn.isOngoing) return
        if (sms) return acceptSms(sbn, n)
        val x = n.extras ?: return
        val body = x.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: x.getCharSequence(Notification.EXTRA_TEXT) ?: return
        val title = x.getCharSequence(Notification.EXTRA_TITLE)?.take(100) ?: ""
        queue.trySend(Alert(sbn.packageName, "${sbn.key}|${n.`when`}", "$title. ${body.take(900)}", sbn.postTime))
    }

    /** The sender is checked before a message's text is used. Group chats and the user's own replies are never read. */
    private fun acceptSms(sbn: StatusBarNotification, n: Notification) {
        // The sender is not added to the text: a short code such as 8001 beside "PKR" would read as an amount.
        fun offer(sender: String, key: String, text: CharSequence, at: Long) {
            queue.trySend(Alert(sbn.packageName, key, text.take(900).toString(), at, sender))
        }
        val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n)
        if (style != null) {
            if (style.isGroupConversation) return
            // From Android 15 a conversation with a one-time code in it is handed over blank, payments and all. Say so, because they are missing.
            if (style.messages.singleOrNull()?.text?.toString()?.let { it == hiddenText } == true) return app.capture.noteHidden(true)
            for (m in style.messages) {
                val person = m.person ?: continue
                val sender = app.capture.sender(SmsSender.identity(person.name, person.uri) ?: continue)
                if (!app.capture.allowsSender(sender)) continue
                // One notification can hold several messages and is posted again for each, so each message has its own key.
                offer(sender, "sms|${SmsSender.normalize(sender)}|${m.timestamp}", m.text ?: continue, m.timestamp.takeIf { it > 0 } ?: sbn.postTime)
            }
            return
        }
        val x = n.extras ?: return
        val sender = app.capture.sender(x.getCharSequence(Notification.EXTRA_TITLE) ?: return)
        if (!app.capture.allowsSender(sender)) return
        // Not the notification's own key: some SMS apps post it again under a new one when another person writes.
        offer(sender, "sms|${SmsSender.normalize(sender)}|${n.`when`}", SmsSender.newest(x.getCharSequence(Notification.EXTRA_TEXT), x.getCharSequence(Notification.EXTRA_BIG_TEXT)) ?: return, sbn.postTime)
    }

    /** What Android puts in place of a message it hides. Null on versions that hide nothing. */
    private val hiddenText by lazy { val r = android.content.res.Resources.getSystem(); r.getIdentifier("redacted_notification_message", "string", "android").takeIf { it != 0 }?.let(r::getString) }

    private suspend fun process(a: Alert) {
        fun stillAllowed() = app.capture.run {
            enabled.value && hasAccess() && if (a.sender == null) allows(a.packageName)
            else readsSmsFrom(a.packageName) && allowsSender(a.sender)
        }
        if (!stillAllowed()) return
        val services = (app.open() as? OpenResult.Ready)?.services ?: return
        if (!stillAllowed()) return // Opening the ledger can suspend while consent changes.
        val r = services.capture.ingest(a.packageName, a.key, a.text, a.at, if (a.sender != null) AlertChannel.SMS else AlertChannel.NOTIFICATION, a.sender)
        if (r !is CaptureResult.Drafted || r.balanceOnly) return
        // SMS comes first. The app's alert is already kept in Review; only the prompt waits, so a payment told twice asks once.
        // There is nothing to wait for when this bank's own number is not read: another bank's SMS is about something else.
        val bank = BankSenders.ofPackage(a.packageName)
        val expected = a.sender == null && (if (bank == null) app.capture.senders.value.isNotEmpty() else bank.senders.any(app.capture::allowsSender))
        if (expected) { app.capture.owe(r.id, System.currentTimeMillis() + SMS_WAIT); promptLater(r.id, System.currentTimeMillis() + SMS_WAIT) } else prompt(services, r.id)
    }

    /** Asks at [at], unless the alert was dealt with or capture was switched off in the meantime. */
    private fun promptLater(id: String, at: Long) = scope.launch {
        delay((at - System.currentTimeMillis()).coerceIn(0, SMS_WAIT))
        if (!app.capture.settle(id) || !app.capture.enabled.value) return@launch // Another run already asked.
        val services = (app.open() as? OpenResult.Ready)?.services ?: return@launch
        prompt(services, id)
    }
    private suspend fun prompt(services: com.example.hisaabkitaab.app.LedgerServices, id: String) { val d = services.db.capture().draft(id)?.takeIf { it.status == DraftStatus.PENDING } ?: return
        ReviewNotifier.show(this, id, d.bank, d.source.takeIf { d.channel == AlertChannel.NOTIFICATION }) }

    private companion object { const val SMS_WAIT = 120_000L }
}
