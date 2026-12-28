package com.example.hisaabkitaab

import com.example.hisaabkitaab.platform.notifications.*
import org.junit.Assert.*
import org.junit.Test

class MakerTest {
    @Test fun onlyXiaomiPhonesAreAsked() {
        listOf("Redmi" to "Xiaomi", "POCO" to "Xiaomi", "Xiaomi" to "Xiaomi", "xiaomi" to "").forEach { (b, m) -> assertTrue("$b $m", Xiaomi.made(b, m)) }
        listOf("google" to "Google", "samsung" to "samsung", "OPPO" to "OPPO", "realme" to "realme", "OnePlus" to "OnePlus", "vivo" to "vivo", "HUAWEI" to "HUAWEI", "HONOR" to "HONOR", "TECNO" to "TECNO MOBILE LIMITED", "Infinix" to "INFINIX MOBILITY LIMITED", "motorola" to "motorola", "" to "").forEach { (b, m) -> assertFalse("$b $m", Xiaomi.made(b, m)) }
    }
    /** Zero is allowed. Three is a switch nobody has touched, which on these phones means refused. Anything else is no answer. */
    @Test fun whatThePhoneAnswersIsNotGuessedAt() { assertEquals(Answer.ON, PhoneCare.meaning(0)); (1..3).forEach { assertEquals(Answer.OFF, PhoneCare.meaning(it)) }; listOf(null, 4, -1, 99).forEach { assertEquals(Answer.UNKNOWN, PhoneCare.meaning(it)) } }
}
