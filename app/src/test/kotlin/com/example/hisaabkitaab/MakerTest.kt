package com.example.hisaabkitaab

import com.example.hisaabkitaab.platform.notifications.Maker
import org.junit.Assert.*
import org.junit.Test

class MakerTest {
    @Test fun phonesThatStopAppsAreRecognisedByBrandOrMaker() {
        listOf(Triple("Redmi", "Xiaomi", Maker.XIAOMI), Triple("POCO", "Xiaomi", Maker.XIAOMI), Triple("realme", "OPPO", Maker.REALME), Triple("OPPO", "OPPO", Maker.OPPO), Triple("OnePlus", "OnePlus", Maker.ONEPLUS), Triple("vivo", "vivo", Maker.VIVO), Triple("iQOO", "vivo", Maker.VIVO),
            Triple("HUAWEI", "HUAWEI", Maker.HUAWEI), Triple("HONOR", "HONOR", Maker.HONOR), Triple("samsung", "samsung", Maker.SAMSUNG), Triple("TECNO", "TECNO MOBILE LIMITED", Maker.TRANSSION), Triple("Infinix", "INFINIX MOBILITY LIMITED", Maker.TRANSSION), Triple("Itel", "ITEL", Maker.TRANSSION)).forEach { (b, m, want) -> assertEquals("$b $m", want, Maker.of(b, m)) }
        listOf("google" to "Google", "motorola" to "motorola", "" to "", "generic" to "unknown").forEach { (b, m) -> assertNull("$b $m", Maker.of(b, m)) }
    }
}
