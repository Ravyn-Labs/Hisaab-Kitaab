package com.example.hisaabkitaab.platform.notifications

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import com.example.hisaabkitaab.R

/** Makers whose phones are known to stop apps in the background, with the names these settings go by there. */
enum class Maker(val label: String, val names: Set<String>, val start: Int?, val battery: Int) {
    XIAOMI("Xiaomi", setOf("xiaomi", "redmi", "poco"), R.string.care_start_xiaomi, R.string.care_battery_xiaomi),
    OPPO("Oppo", setOf("oppo"), R.string.care_start_oppo, R.string.care_battery_oppo),
    REALME("Realme", setOf("realme"), R.string.care_start_oppo, R.string.care_battery_oppo),
    ONEPLUS("OnePlus", setOf("oneplus"), R.string.care_start_oppo, R.string.care_battery_oppo),
    VIVO("Vivo", setOf("vivo", "iqoo"), R.string.care_start_vivo, R.string.care_battery_vivo),
    HUAWEI("Huawei", setOf("huawei"), R.string.care_start_huawei, R.string.care_battery_other),
    HONOR("Honor", setOf("honor", "hihonor"), R.string.care_start_huawei, R.string.care_battery_other),
    SAMSUNG("Samsung", setOf("samsung"), R.string.care_start_samsung, R.string.care_battery_samsung),
    TRANSSION("Tecno, Infinix or itel", setOf("tecno", "infinix", "itel"), R.string.care_start_transsion, R.string.care_battery_other);

    companion object {
        /** The brand is asked first: a Redmi says it is made by Xiaomi, and a Realme may say Oppo. */
        fun of(brand: String, manufacturer: String): Maker? = listOf(brand, manufacturer).firstNotNullOfOrNull { n -> val w = n.trim().lowercase().substringBefore(' '); entries.find { w in it.names } }
    }
}

/**
 * One setting to change. [done] is what Android itself says or what the user said. [sure] when Android can tell, so nobody has to
 * confirm it by hand. Whether an app may start by itself is something no maker lets an app read.
 */
class CareStep(val id: String, val title: Int, val text: Int, val done: Boolean, val sure: Boolean, val open: List<Intent>)

/** What has to be switched on so that this phone keeps passing alerts on. Nothing is changed here; the right page is opened and the user decides. */
object PhoneCare {
    /** Only for tests: another phone to pretend to be. */
    @Volatile var pretend: Maker? = null
    val maker: Maker? get() = pretend ?: Maker.of(Build.BRAND, Build.MANUFACTURER)

    /** The user has switched background work off for this app. Android 9 and later say so. */
    fun restricted(c: Context) = Build.VERSION.SDK_INT >= 28 && c.getSystemService(ActivityManager::class.java).isBackgroundRestricted

    /** Empty on phones that need nothing, such as a Pixel with its usual settings. */
    fun steps(c: Context, said: Set<String>): List<CareStep> = buildList {
        val app = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", c.packageName, null)); val m = maker
        if (restricted(c)) add(CareStep("restricted", R.string.care_restricted, R.string.care_restricted_text, false, true, listOf(app)))
        if (m == null) return@buildList
        m.start?.let { add(CareStep("start", if (m == Maker.SAMSUNG) R.string.care_sleep else R.string.care_start, it, "start" in said, false, pages(m) + app)) }
        val free = c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName)
        // Xiaomi keeps a battery setting of its own beside Android's, so there Android's answer is not enough.
        val sure = free && m != Maker.XIAOMI
        add(CareStep("battery", R.string.care_battery, m.battery, sure || "battery" in said, sure, (if (m == Maker.XIAOMI) listOf(at("com.miui.powerkeeper", "com.miui.powerkeeper.ui.HiddenAppsConfigActivity").putExtra("package_name", c.packageName).putExtra("package_label", c.getString(R.string.app_name))) else emptyList()) + app))
    }

    private fun at(app: String, page: String) = Intent().setComponent(ComponentName(app, page))
    /** The makers' own pages, newest first. They move between versions, so the app's page in Android's settings always follows. */
    private fun pages(m: Maker): List<Intent> = when (m) {
        Maker.XIAOMI -> listOf(at("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"))
        Maker.OPPO, Maker.REALME, Maker.ONEPLUS -> listOf(at("com.oplus.safecenter", "com.oplus.safecenter.startupapp.view.StartupAppListActivity"), at("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"), at("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
            at("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"), at("com.oneplus.security", "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity"))
        Maker.VIVO -> listOf(at("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"), at("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"))
        Maker.HUAWEI -> listOf(at("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"), at("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"))
        Maker.HONOR -> listOf(at("com.hihonor.systemmanager", "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"), at("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"))
        Maker.SAMSUNG -> listOf(at("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity"), at("com.samsung.android.lool", "com.samsung.android.sm.ui.battery.BatteryActivity"))
        Maker.TRANSSION -> listOf(at("com.transsion.phonemaster", "com.cyin.himgr.autostart.AutoStartActivity"))
    }
}
