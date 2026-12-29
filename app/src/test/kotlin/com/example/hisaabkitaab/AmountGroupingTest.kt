package com.example.hisaabkitaab

import androidx.compose.ui.text.AnnotatedString
import com.example.hisaabkitaab.core.money.Money
import com.example.hisaabkitaab.feature.AmountGrouping
import com.example.hisaabkitaab.feature.amountInput
import com.example.hisaabkitaab.feature.backupMatches
import org.junit.Assert.*
import org.junit.Test

class AmountGroupingTest {
    @Test fun groupsOnlyTheWholeAmount() {
        for ((raw, display) in mapOf(
            "" to "", "-" to "-", "0." to "0.", ".05" to ".05", "123" to "123",
            "-1234.00" to "-1,234.00", "−1234567." to "−1,234,567.",
            "10000000000" to "10,000,000,000", "12,34,567" to "12,34,567",
            "1234.5" to "1,234.5", "1e9" to "1e9", "1,23" to "1,23"
        )) {
            assertEquals(display, AmountGrouping.filter(AnnotatedString(raw)).text.text)
        }
        assertTrue(Money.parse(("0".repeat(23) + "12345").amountInput()) == Money.ParseResult.Ok(1234500))
        assertTrue(Money.parse(("0".repeat(110) + "12").amountInput()) is Money.ParseResult.Invalid)
    }

    @Test fun cursorAndSelectionRoundTrip() {
        for (n in 1..80) for (prefix in listOf("", "-", "−")) for (tail in listOf("", ".", ".05")) {
            val raw = prefix + "7".repeat(n) + tail
            val result = AmountGrouping.filter(AnnotatedString(raw))
            val map = result.offsetMapping
            assertEquals(raw, result.text.text.replace(",", ""))
            for (i in 0..raw.length) assertEquals(i, map.transformedToOriginal(map.originalToTransformed(i)))
            for (j in 0..result.text.length) {
                val k = map.transformedToOriginal(j)
                assertTrue(k in 0..raw.length)
                assertEquals(raw.take(k), result.text.text.take(j).replace(",", ""))
            }
        }
    }

    @Test fun backupReadbackRequiresExactContentsAndStopsAtFirstExtraByte() {
        val data = ByteArray(17001) { it.toByte() }
        assertTrue(backupMatches(data.inputStream(), data))
        assertFalse(backupMatches(data.copyOf(17000).inputStream(), data))
        assertFalse(backupMatches(data.clone().apply { this[8192]++ }.inputStream(), data))
        val longer = (data + ByteArray(4096)).inputStream()
        assertFalse(backupMatches(longer, data))
        assertEquals(4095, longer.available())
    }
}
