package com.example.hisaabkitaab

import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.hisaabkitaab.core.time.Period
import com.example.hisaabkitaab.data.local.DueItem
import com.example.hisaabkitaab.data.local.EntryWeight
import com.example.hisaabkitaab.data.local.RecurringEntity
import com.example.hisaabkitaab.data.local.ReportPayment
import com.example.hisaabkitaab.domain.recurring.Cadence
import com.example.hisaabkitaab.platform.pdf.MonthlyReport
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MonthlyReportTest {
    @org.junit.After fun removeReports() {
        val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        cache.resolve("monthly-report-test.pdf").delete()
        cache.resolve("monthly-report-compact-test.pdf").delete()
    }

    @Test fun representativeMonthProducesReadablePagesAndACompactReportStaysAtTwo() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val day = LocalDate.of(2026, 3, 10)
        val epoch = day.toEpochDay()
        val period = Period.monthly(day)
        val entries = (1..8).map { EntryWeight("expense$it", 0, 402_500L / it, 0, null, "expense$it", "", epoch) } +
            listOf(
                EntryWeight("salary", 8_250_000, 0, 0, null, "salary", "", epoch),
                EntryWeight("freelance", 1_200_000, 0, 0, null, "freelance", "", epoch),
                EntryWeight("refund", 0, -25_000, 0, null, "refunds", "", epoch),
            )
        val names = listOf("Groceries", "Transport and commute", "Eating out", "Extras", "Other", "Books", "Health", "Subscriptions")
            .mapIndexed { i, value -> "expense${i + 1}" to value }.toMap() +
            mapOf("salary" to "Salary", "freelance" to "Freelance", "refunds" to "Clothing")
        val bill = RecurringEntity("bill", "Internet bill", false, 350_000, "expense8", cadence = Cadence.MONTHLY, anchorDay = epoch, activeFrom = epoch, createdAt = 0)
        val output = context.cacheDir.resolve("monthly-report-test.pdf")
        output.outputStream().use {
            MonthlyReport(period, day, entries, names, listOf(ReportPayment("Phone plan", epoch, 155_000)), listOf(DueItem(bill, epoch + 4))).writeTo(it)
        }
        val compact = context.cacheDir.resolve("monthly-report-compact-test.pdf")
        compact.outputStream().use { MonthlyReport(period, day, entries.take(2), names, emptyList(), emptyList()).writeTo(it) }
        val compactReader = PdfRenderer(ParcelFileDescriptor.open(compact, ParcelFileDescriptor.MODE_READ_ONLY))
        try {
            assertEquals(2, compactReader.pageCount)
        } finally {
            compactReader.close()
        }
        val reader = PdfRenderer(ParcelFileDescriptor.open(output, ParcelFileDescriptor.MODE_READ_ONLY))
        try {
            assertEquals(3, reader.pageCount)
            repeat(reader.pageCount) { i ->
                val page = reader.openPage(i)
                try {
                    assertEquals(595, page.width)
                    assertEquals(842, page.height)
                } finally {
                    page.close()
                }
            }
        } finally {
            reader.close()
        }
    }
}
