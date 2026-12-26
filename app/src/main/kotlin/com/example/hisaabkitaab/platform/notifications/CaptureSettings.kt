package com.example.hisaabkitaab.platform.notifications

import android.content.ComponentName
import android.content.Context
import android.provider.Telephony
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import com.example.hisaabkitaab.domain.capture.Bank
import com.example.hisaabkitaab.domain.capture.Banks
import com.example.hisaabkitaab.domain.capture.SmsSender
import kotlinx.coroutines.flow.MutableStateFlow

data class SourceApp(val packageName: String, val label: String)

/** Consent and the user's app and SMS sender allowlists. Contains no financial data. */
class CaptureSettings(private val context: Context) {
    private val prefs = context.getSharedPreferences("capture", Context.MODE_PRIVATE)
    val enabled = MutableStateFlow(prefs.getBoolean("enabled", false))
    val packages = MutableStateFlow(prefs.getStringSet("packages", emptySet())!!.toSet())

    val senders = MutableStateFlow(prefs.getStringSet("senders", emptySet())!!.toSet())

    /** Whether the built-in list of Pakistani banks and wallets is trusted, and which of them the user turned off, as [Bank.id]. */
    val directory = MutableStateFlow(prefs.getBoolean("directory", true))
    val banksOff = MutableStateFlow(prefs.getStringSet("banksOff", emptySet())!!.toSet())
    /** Short codes that wrote but are not trusted. Only the code is kept; the message is never read. */
    val unread = MutableStateFlow(prefs.getStringSet("unread", emptySet())!!.toSet())
    fun setDirectory(on: Boolean) { prefs.edit { putBoolean("directory", on) }; directory.value = on }
    fun setBank(id: String, on: Boolean) { val next = if (on) banksOff.value - id else banksOff.value + id; prefs.edit { putStringSet("banksOff", next) }; banksOff.value = next }
    fun noteUnread(sender: CharSequence) { val code = SmsSender.normalize(sender)
        if (!SmsSender.isShortCode(code) || code in unread.value || unread.value.size >= 20) return
        val next = unread.value + code; prefs.edit { putStringSet("unread", next) }; unread.value = next }
    private fun forget(code: String) { val next = unread.value.filterNot { it == SmsSender.normalize(code) }.toSet(); prefs.edit { putStringSet("unread", next) }; unread.value = next }

    fun hasAccess() = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)

    /** Takes effect immediately, whatever the system access setting says. */
    fun setEnabled(value: Boolean) {
        prefs.edit { putBoolean("enabled", value); if (value) putLong("consentAt", System.currentTimeMillis()).putInt("consentVersion", 1) }
        enabled.value = value
    }
    fun setPackage(name: String, allowed: Boolean) {
        val next = if (allowed) packages.value + name else packages.value - name
        prefs.edit { putStringSet("packages", next) }; packages.value = next
    }
    /** False when nothing usable was typed, the sender is already approved, or it is an ordinary phone number. */
    fun addSender(raw: String): Boolean {
        val name = raw.trim().take(SmsSender.MAX)
        if (SmsSender.normalize(name).isEmpty() || SmsSender.isPhoneNumber(name) || SmsSender.matches(name, senders.value)) return false
        saveSenders(senders.value + name); forget(name)
        return true
    }
    fun removeSender(name: String) = saveSenders(senders.value - name)
    private fun saveSenders(next: Set<String>) { prefs.edit { putStringSet("senders", next) }; senders.value = next }

    fun allows(name: String) = enabled.value && name in packages.value && name != messagingApp()
    fun clear() { prefs.edit { clear() }; enabled.value = false; packages.value = emptySet(); senders.value = emptySet(); directory.value = true; banksOff.value = emptySet(); unread.value = emptySet() }

    /** The SMS app is read only for trusted senders, so this is false until there is one. */
    fun readsSmsFrom(name: String) = enabled.value && (directory.value || senders.value.isNotEmpty()) && name == messagingApp()
    /** [address] is the number behind the name, when Android gives one. */
    fun allowsSender(sender: CharSequence, address: String? = null) = enabled.value &&
        SmsSender.trusted(sender, address, senders.value, Banks.all.filter { it.id in banksOff.value }.flatMap { it.codes + it.names }.toSet(), directory.value)
    fun bankOf(sender: CharSequence): Bank? = Banks.bySender(SmsSender.normalize(sender))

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
