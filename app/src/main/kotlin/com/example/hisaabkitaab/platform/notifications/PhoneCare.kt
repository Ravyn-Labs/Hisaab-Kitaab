package com.example.hisaabkitaab.platform.notifications

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.AppOpsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import com.example.hisaabkitaab.R

/** Xiaomi, Redmi and POCO phones stop apps in the background. Other makes were found to work as they are, so they are not asked for anything. */
object Xiaomi { private val names = setOf("xiaomi", "redmi", "poco")
    fun made(brand: String, manufacturer: String) = listOf(brand, manufacturer).any { it.trim().lowercase().substringBefore(' ') in names } }

/** What the phone says about a setting. Some versions do not say. */
enum class Answer { ON, OFF, UNKNOWN }

/** One setting to change. [opened] once its page was opened from here: where the phone gives no answer, that is all that can be known, and asking for ever would help nobody. */
class CareStep(val id: String, val title: Int, val text: Int, val answer: Answer, val opened: Boolean, val open: List<Intent>) { val done get() = answer == Answer.ON || answer == Answer.UNKNOWN && opened }

/** What has to be switched on so that a Xiaomi keeps passing alerts on. Nothing is changed here; the right page is opened, the user decides, and the phone is asked again. */
object PhoneCare {
    /** Only for tests: whether to pretend to be such a phone, and what it answers. */
    @Volatile var pretend: Boolean? = null
    @Volatile var pretendStart: Answer? = null
    @Volatile var pretendBattery: Answer? = null
    val needed: Boolean get() = pretend ?: Xiaomi.made(Build.BRAND, Build.MANUFACTURER)

    /** Empty on every phone that is not a Xiaomi. */
    fun steps(c: Context, opened: Set<String>): List<CareStep> { if (!needed) return emptyList()
        // Xiaomi's own pages. They move between versions, so the app's page in Android's settings always follows.
        val app = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", c.packageName, null))
        return listOf(CareStep("start", R.string.care_start, R.string.care_start_xiaomi, pretendStart ?: autostart(c), "start" in opened, listOf(at("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"), app)),
            CareStep("battery", R.string.care_battery, R.string.care_battery_xiaomi, pretendBattery ?: battery(c), "battery" in opened, listOf(at("com.miui.powerkeeper", "com.miui.powerkeeper.ui.HiddenAppsConfigActivity").putExtra("package_name", c.packageName).putExtra("package_label", c.getString(R.string.app_name)), app)))
    }

    /**
     * Background autostart. Xiaomi has no official way to ask, so its own class is tried first and then its number in Android's list of
     * app permissions. This only reads. Where neither answers, the result is [Answer.UNKNOWN] and never a guess.
     */
    @SuppressLint("PrivateApi", "DiscouragedPrivateApi") // There is no public one.
    private fun autostart(c: Context): Answer = meaning(ask { Class.forName("android.miui.AppOpsUtils").getMethod("getApplicationAutoStart", Context::class.java, String::class.java).invoke(null, c, c.packageName) as? Int }).takeIf { it != Answer.UNKNOWN }
        ?: meaning(ask { AppOpsManager::class.java.getMethod("checkOpNoThrow", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, String::class.java).invoke(c.getSystemService(AppOpsManager::class.java), AUTO_START, Process.myUid(), c.packageName) as? Int })

    /** "Allowed" is on. "Default" means the user never touched it, and Xiaomi then refuses an app that was installed from a file. */
    fun meaning(mode: Int?): Answer = when (mode) { AppOpsManager.MODE_ALLOWED -> Answer.ON; AppOpsManager.MODE_IGNORED, AppOpsManager.MODE_ERRORED, AppOpsManager.MODE_DEFAULT -> Answer.OFF; else -> Answer.UNKNOWN }

    private fun ask(question: () -> Int?): Int? = try { question() } catch (_: ReflectiveOperationException) { null } catch (_: RuntimeException) { null } catch (_: LinkageError) { null }

    /** Android knows of an exemption and of a ban. In between, Xiaomi's own saver may or may not hold the app back, and it does not say. */
    private fun battery(c: Context): Answer = if (Build.VERSION.SDK_INT >= 28 && c.getSystemService(ActivityManager::class.java).isBackgroundRestricted) Answer.OFF
        else if (c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName)) Answer.ON else Answer.UNKNOWN

    private fun at(app: String, page: String) = Intent().setComponent(ComponentName(app, page))
    private const val AUTO_START = 10008
}
