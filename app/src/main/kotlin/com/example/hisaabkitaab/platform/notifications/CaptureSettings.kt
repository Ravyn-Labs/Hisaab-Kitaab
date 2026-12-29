package com.example.hisaabkitaab.platform.notifications

import android.app.NotificationManager
import android.os.Build
import android.content.ComponentName
import android.content.Context
import android.provider.Telephony
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import com.example.hisaabkitaab.domain.capture.BankSender
import com.example.hisaabkitaab.domain.capture.SmsSender
import kotlinx.coroutines.flow.MutableStateFlow

data class SourceApp(val packageName: String, val label: String)
/** Apps and SMS senders that may be read. */
data class Sources(val apps: Set<String> = emptySet(), val senders: Set<String> = emptySet()) { val any get() = apps.isNotEmpty() || senders.isNotEmpty() }

/** Consent and the user's app and SMS sender allowlists. Contains no financial data. */
class CaptureSettings(private val context: Context) {
    private val prefs = context.getSharedPreferences("capture", Context.MODE_PRIVATE)
    val enabled = MutableStateFlow(prefs.getBoolean("enabled", false))
    val packages = MutableStateFlow(prefs.getStringSet("packages", emptySet())!!.toSet())

    val senders = MutableStateFlow(prefs.getStringSet("senders", emptySet())!!.toSet())

    /** Android hid a message that may have been a payment. Only the fact is kept. */
    val hidden = MutableStateFlow(prefs.getBoolean("hidden", false))
    fun noteHidden(value: Boolean) { if (hidden.value != value) { prefs.edit { putBoolean("hidden", value) }; hidden.value = value } }

    fun hasAccess(): Boolean = if (Build.VERSION.SDK_INT >= 27) {
        context.getSystemService(NotificationManager::class.java)?.isNotificationListenerAccessGranted(component(context)) == true
    } else context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)

    /** Takes effect immediately, whatever the system access setting says. */
    fun setEnabled(value: Boolean) {
        prefs.edit { putBoolean("enabled", value); if (value) putLong("consentAt", System.currentTimeMillis()).putInt("consentVersion", 1) }
        enabled.value = value
        if (value) CaptureLink.reconnect(context) else { CaptureLink.stop(); prefs.edit { remove("owed") }; ReviewNotifier.cancelAll(context) }
    }

    /** What the user settled on, all of it at once. An empty choice is a choice too and is kept. */
    fun agree(s: Sources) { prefs.edit { putStringSet("packages", s.apps) }; packages.value = s.apps; saveSenders(s.senders); setEnabled(true) }
    /** The user agreed at least once. From then on nothing is ticked for them, and new finds are only shown. */
    val settled get() = prefs.contains("consentAt")

    /** Phone settings whose page was opened from here, for phones that do not say how they are set, and whether to stop asking on Home. */
    val cared = MutableStateFlow(prefs.getStringSet("cared", emptySet())!!.toSet())
    val careLater = MutableStateFlow(prefs.getBoolean("careLater", false))
    fun careOpened(id: String) { val next = cared.value + id; prefs.edit { putStringSet("cared", next) }; cared.value = next }
    fun setCareLater(v: Boolean) { prefs.edit { putBoolean("careLater", v) }; careLater.value = v }

    /** What the user unticked: "app:" and a package, or "sms:" and a number. Never ticked again by itself. */
    val declined = MutableStateFlow(prefs.getStringSet("declined", emptySet())!!.toSet())
    private fun decline(items: Collection<String>, off: Boolean) { val next = if (off) declined.value + items else declined.value - items.toSet(); prefs.edit { putStringSet("declined", next) }; declined.value = next }

    /**
     * What would be read if the user agreed now. Until then the apps and numbers of [banks] are ticked in advance, except what was
     * unticked by hand, and they follow when an account is added or taken away. Afterwards it is exactly what was agreed to.
     */
    fun sources(banks: List<BankSender>, installed: Set<String>): Sources {
        if (settled) return Sources(packages.value, senders.value)
        val off = declined.value
        val apps = banks.flatMap { it.packages }.filter { it in installed && "app:$it" !in off }
        val numbers = banks.filter { it.byDefault }.flatMap { it.senders }.filter { "sms:" + SmsSender.normalize(it) !in off && !SmsSender.matches(it, senders.value) }
        return Sources(packages.value + apps, senders.value + numbers)
    }

    /** Prompts that wait for an SMS: the draft's id and when to ask. Nothing about the payment. */
    @Synchronized fun owe(id: String, at: Long) = prefs.edit { putStringSet("owed", prefs.getStringSet("owed", emptySet())!!.filter { it.substringBefore('|') != id }.toSet() + "$id|$at") }
    fun owed(): List<Pair<String, Long>> = prefs.getStringSet("owed", emptySet())!!.mapNotNull { x -> x.substringAfter('|').toLongOrNull()?.let { x.substringBefore('|') to it } }
    /** True for whoever asks first, so one alert prompts once. */
    @Synchronized fun settle(id: String): Boolean { val all = prefs.getStringSet("owed", emptySet())!!; val left = all.filter { it.substringBefore('|') != id }.toSet(); prefs.edit(commit = true) { putStringSet("owed", left) }; return left.size < all.size }
    fun setPackage(name: String, allowed: Boolean) {
        val next = if (allowed) packages.value + name else packages.value - name
        prefs.edit { putStringSet("packages", next) }; packages.value = next; decline(listOf("app:$name"), !allowed)
    }
    /** Ticks or unticks a bank's app and the bank's SMS senders with it. While another app of the same bank is [still] read, its senders stay. */
    fun setBankApp(bank: BankSender, name: String, on: Boolean, still: Set<String>) { setPackage(name, on)
        if (bank.senders.isNotEmpty() && (on || bank.packages.none { it != name && it in still })) setBank(bank, on) }
    /** False when nothing usable was typed or the sender is already approved. */
    fun addSender(raw: String): Boolean {
        val name = raw.trim().take(SmsSender.MAX)
        if (SmsSender.normalize(name).isEmpty() || SmsSender.matches(name, senders.value)) return false
        saveSenders(senders.value + name)
        return true
    }
    fun removeSender(name: String) = saveSenders(senders.value - name)
    fun setBank(bank: BankSender, on: Boolean) {
        if (on) bank.senders.forEach(::addSender) else saveSenders(senders.value.filterNot { SmsSender.matches(it, bank.senders.toSet()) }.toSet())
        decline(bank.senders.map { "sms:" + SmsSender.normalize(it) }, !on)
    }
    private fun saveSenders(next: Set<String>) { prefs.edit { putStringSet("senders", next) }; senders.value = next }

    fun allows(name: String) = enabled.value && name in packages.value && name != messagingApp()
    fun clear() { CaptureLink.stop(); prefs.edit { clear() }; enabled.value = false; packages.value = emptySet(); senders.value = emptySet(); hidden.value = false; declined.value = emptySet(); cared.value = emptySet(); careLater.value = false }

    /** The SMS app is read only for approved senders, so this is false until there is one. */
    fun readsSmsFrom(name: String) = enabled.value && senders.value.isNotEmpty() && name == messagingApp()
    fun allowsSender(sender: CharSequence) = enabled.value && SmsSender.matches(sender, senders.value)

    /** The approved sender this title stands for, without the count some phones add. */
    fun sender(shown: CharSequence): String = SmsSender.withoutCount(shown, senders.value).toString()

    /** Personal messages live there, so the SMS app can never be chosen as a whole; see [readsSmsFrom]. */
    private fun messagingApp(): String? = Telephony.Sms.getDefaultSmsPackage(context)

    fun installedApps(): List<SourceApp> {
        val pm = context.packageManager
        val intent = android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER)
        val sms = messagingApp()
        return pm.queryIntentActivities(intent, 0).map { SourceApp(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
            .filter { it.packageName != context.packageName && it.packageName != sms }.distinctBy { it.packageName }.sortedBy { it.label.lowercase() }
    }

    companion object { fun component(c: Context) = ComponentName(c, CaptureListenerService::class.java) }
}
