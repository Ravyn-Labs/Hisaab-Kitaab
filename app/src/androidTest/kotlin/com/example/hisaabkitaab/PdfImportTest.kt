package com.example.hisaabkitaab

import android.content.Context
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.hisaabkitaab.app.LedgerServices
import com.example.hisaabkitaab.data.importexport.*
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.data.repository.*
import com.example.hisaabkitaab.domain.ledger.*
import com.example.hisaabkitaab.feature.DataViewModel
import com.example.hisaabkitaab.platform.pdf.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.runner.RunWith
import java.io.*
import java.time.LocalDate

/** Real PDF files, drawn here with invented figures, through the reader in its own process and into the encrypted records. */
@RunWith(AndroidJUnit4::class)
class PdfImportTest {
    private val inst = InstrumentationRegistry.getInstrumentation(); private val context: Context = inst.targetContext
    private val name = "test-pdf.db"; private lateinit var db: AppDatabase; private lateinit var services: LedgerServices; private lateinit var vm: DataViewModel
    private val csv = "Date,Description,Debit,Credit,Balance\n,Opening balance,,,1000.00\n2026-10-02,Campus Cafe,125.50,,874.50\n2026-10-03,Project payment,,750.00,1624.50\n2026-10-04,Bus fare,50.00,,1574.50\n2026-10-04,Bus fare,50.00,,1524.50\n2026-10-05,Book return,,25.50,1550.00\n,Closing balance,,,1550.00"
    @Before fun setUp() = runBlocking { assumeTrue(PdfSupport.available); context.deleteDatabase(name); db = AppDatabase.open(context, ByteArray(32) { 3 }, name); services = LedgerServices(db); services.ledger.ensureDefaults(); vm = DataViewModel(services, context.contentResolver, PdfText(context)) }
    @After fun tearDown() { if (::db.isInitialized) db.close(); context.deleteDatabase(name); context.cacheDir.listFiles()?.filter { it.name.startsWith("t-") }?.forEach { it.delete() } }

    private fun pdf(vararg pages: List<String>, text: Boolean = true, header: List<String> = listOf("Date,Description,Debit,Credit,Balance")): ByteArray { val d = PdfDocument(); val paint = Paint().apply { textSize = 11f }
        pages.forEachIndexed { n, lines -> val p = d.startPage(PdfDocument.PageInfo.Builder(595, 842, n + 1).create()); var y = 120f
            if (!text) p.canvas.drawRect(50f, 50f, 300f, 300f, paint) else {
                p.canvas.drawText("Example Bank", 50f, 60f, paint); p.canvas.drawText("Statement in PKR", 50f, 80f, paint)
                (header + lines).forEach { l -> l.split(',').forEachIndexed { i, c -> if (c.isNotEmpty()) p.canvas.drawText(c, when (i) { 0 -> 50f; 1 -> 150f; else -> listOf(350f, 440f, 540f)[i - 2] - paint.measureText(c) }, y, paint) }; y += if (l in header) 13f else 26f }
                p.canvas.drawText("Page ${n + 1} of ${pages.size}", 480f, 800f, paint) }
            d.finishPage(p) }
        return ByteArrayOutputStream().also { d.writeTo(it); d.close() }.toByteArray() }
    private fun month(bus: String = "1574.50") = csv.lines().drop(1).let { pdf(it.take(3), it.drop(3).map { l -> l.replace("1574.50", bus) }) }
    private fun save(b: ByteArray, n: String = "t-${System.nanoTime()}.pdf") = File(context.cacheDir, n).apply { writeBytes(b) }
    private suspend fun idle() = withTimeout(70_000) { vm.busy.first { !it } }
    private suspend fun open(b: ByteArray): StatementFile? { vm.statement.value = null; val f = save(b); inst.runOnMainSync { vm.openCsv(Uri.fromFile(f)) }; idle(); return vm.statement.value }
    private fun plan(f: StatementFile, a: String) = StatementPlanner.plan(f, f.columns, DateStyle.ISO, a, latest = LocalDate.of(2027, 1, 1))
    private suspend fun account(minor: Long = 100_000) = (services.ledger.createAccount("Bank", AccountKind.BANK, minor, LocalDate.of(2026, 9, 30)) as CommandResult.Success).entryId
    private suspend fun import(p: StatementPlan, a: String, adjust: Long? = null): Int { val c = vm.checkStatement(p, a.ifEmpty { null }); inst.runOnMainSync { vm.importStatement(p, p.rows.filter { it.stableKey !in c.matched && it.stableKey !in c.imported }, a, "New", adjust) }; idle(); return vm.imported.value?.added ?: -1 }
    private suspend fun balance() = db.ledger().balances(LocalDate.of(2026, 12, 1).toEpochDay()).first().sumOf { it.balanceMinor }
    private suspend fun count() = db.data().allEntries().size

    @Test fun wrappedHeaderAndUppercaseDatesReachReviewBeforeImport() = runBlocking {
        val a = account()
        val b = pdf(listOf("02-OCT-2026,Shop,125.00,,875.00Cr", "03-OCT-2026,Salary,,50.00,925.00Cr"),
            header = listOf("Posting,Transaction,Withdrawal,Deposit,Running", "Date,Details,Amount,Amount,Balance"))
        val f = checkNotNull(open(b))
        val style = ImportPlanner.dateStyles(f.rows, f.columns.date).single()
        val p = StatementPlanner.plan(f, f.columns, style, a, latest = LocalDate.of(2027, 1, 1))
        assertEquals(listOf(-12_500L, 5_000L), p.rows.map { it.signedMinor })
        assertTrue(p.verified)
        assertEquals(100_000L, balance())
        assertEquals(2, import(p, a))
        assertEquals(92_500L, balance())
    }

    @Test fun pdfWithLeadingWhitespaceIsNotSentToTheCsvReader() = runBlocking {
        val f = checkNotNull(open("\uFEFF\r\n".toByteArray() + month()))
        assertEquals(5, plan(f, "acc").rows.size)
        assertFalse(vm.hasList)
    }

    @Test fun P01_twoPagesFivePayments() = runBlocking { val a = account(); val p = plan(open(month())!!, a)
        assertEquals(5, p.rows.size); assertEquals(100_000L, p.opening); assertEquals(155_000L, p.closing); assertEquals(77_550L, p.rows.sumOf { maxOf(0, it.signedMinor) }); assertEquals(22_550L, p.rows.sumOf { maxOf(0, -it.signedMinor) }); assertTrue(p.verified)
        assertEquals(5, import(p, a)); assertEquals(155_000L, balance()); assertEquals(1, db.manage().latest().first().size) }
    @Test fun P02_P03_csvAndPdfAreTheSameStatementInEitherOrder() = runBlocking {
        for (order in listOf(listOf(csv.toByteArray(), month()), listOf(month(), csv.toByteArray()))) { val a = account(); val before = balance()
            assertEquals(5, import(plan(open(order[0])!!, a), a)); assertEquals(0, import(plan(open(order[1])!!, a), a)); assertEquals(0, import(plan(open(order[1])!!, a), a)); assertEquals(before + 55_000, balance()); services.ledger.setArchived(a, true); db.manage().renameAccount(a, "Old") } }
    @Test fun P03_oneFareInTheRecordsStandsForOneOfTheTwo() = runBlocking { val a = account(); services.ledger.post(EntryCommand.Expense(services.ledger.account(a)!!, 5_000, "transport"), EntryDetails(LocalDate.of(2026, 10, 4), "Bus"), "hand"); assertEquals(4, import(plan(open(month())!!, a), a)); assertEquals(155_000L, balance()) }
    @Test fun P04_onePaisaIsShownAndVouchesForNothing() = runBlocking { val a = account(); val f = open(month("1574.51"))!!; val p = plan(f, a)
        assertEquals(false, p.checked); val n = p.problems.single().first; assertEquals(157_451L to 157_450L, p.gaps[n]); assertEquals(RowPlace(2, 1), f.place(n))
        assertEquals(5, import(p, a)); assertEquals(0, db.manage().latest().first().size); assertEquals(155_000L, balance()); assertTrue(db.data().allEntries().none { it.type == EntryType.ADJUSTMENT }) }
    @Test fun P05_filesThatCannotBeReadChangeNothing() = runBlocking { account(); val before = count(); val good = month()
        fun cachedPdfs() = context.cacheDir.listFiles().orEmpty().filter { !it.name.startsWith("t-") && it.name.contains("pdf", true) }.toSet()
        val existing = cachedPdfs()
        suspend fun says(b: ByteArray): Int? { vm.message.value = null; assertNull(open(b)); return vm.message.value?.text }
        assertEquals(R.string.pdf_no_text, says(pdf(emptyList(), text = false))); assertEquals(R.string.pdf_bad, says("%PDF-1.7 nothing".toByteArray())); assertEquals(R.string.pdf_bad, says(good.copyOf(good.size / 3)))
        assertEquals(R.string.err_not_csv, says(byteArrayOf(0x50, 0x4B, 3, 4, 0, 0, 0, 0, 0))); assertEquals(R.string.pdf_large, says("%PDF-1.7".toByteArray() + ByteArray(21_000_000)))
        assertEquals(before, count()); assertTrue((cachedPdfs() - existing).isEmpty()) }
    @Test fun P05_aStopEndsTheReadAndLeavesNothing() = runBlocking { val f = save(month()); inst.runOnMainSync { vm.openCsv(Uri.fromFile(f)); vm.reading.value = true; vm.stopReading() }; idle(); delay(300); assertNull(vm.statement.value); assertFalse(vm.reading.value); assertNotNull(open(month())) }
    @Test fun P05_aReadThatTakesTooLongIsStopped() = runBlocking { assertEquals(PdfRead.TooSlow, PdfText(context).read(month().inputStream(), null, 1)); assertTrue(PdfText(context).read(month().inputStream(), null) is PdfRead.Words) }
    @Test fun P06_twoTapsImportOnceAndItCanBeUndoneAndDoneAgain() = runBlocking { val a = account(); val p = plan(open(month())!!, a)
        inst.runOnMainSync { vm.importStatement(p, p.rows, a, "", null); vm.importStatement(p, p.rows, a, "", null) }; idle(); assertEquals(155_000L, balance()); assertEquals(5, db.ledger().activity("", 50).first().count { it.type != EntryType.OPENING })
        inst.runOnMainSync { vm.undoImport(vm.imported.value!!.batchId) }; idle(); assertEquals(100_000L, balance()); assertEquals(5, import(plan(open(month())!!, a), a)); assertEquals(155_000L, balance()) }
    @Test fun aNewAccountThatCannotBeFilledIsNotLeftBehind() = runBlocking { val p = plan(open(month())!!, ""); val wrong = p.rows.map { it.copy(signedMinor = Long.MAX_VALUE / 2) }
        inst.runOnMainSync { vm.importStatement(p, wrong, "", "Stray", null) }; idle(); assertEquals(0, db.ledger().balances().first().size); assertEquals(5, import(p, "", 100_000)); assertEquals(155_000L, balance()) }
    @Test fun P05_aLockedFileAsksAndForgetsThePassword() = runBlocking { val b = java.util.Base64.getDecoder().decode(LOCKED)
        assertNull(open(b)); assertFalse(vm.locked.value!!.again); inst.runOnMainSync { vm.unlock("wrong") }; idle(); assertTrue(vm.locked.value!!.again); assertNull(vm.statement.value)
        inst.runOnMainSync { vm.unlock("test123") }; idle(); assertNull(vm.locked.value); assertEquals(listOf(-12_550L), plan(vm.statement.value!!, "x").rows.map { it.signedMinor }) }
    /** Extra files for a run by hand, when they were put on the emulator. */
    @Test fun suppliedFiles() = runBlocking { val dir = File("/data/local/tmp/statements"); assumeTrue(File(dir, "ledger.pdf").canRead()); val a = account()
        val p = plan(open(File(dir, "ledger.pdf").readBytes())!!, a); assertEquals(listOf(-12_550L, 75_000L, -5_000L, -5_000L, 2_550L), p.rows.map { it.signedMinor }); assertTrue(p.verified); assertEquals(plan(open(File(dir, "ledger.csv").readBytes())!!, a).rows.map { it.stableKey }, p.rows.map { it.stableKey })
        val f = open(File(dir, "mismatch.pdf").readBytes())!!; val m = plan(f, a); assertFalse(m.verified); assertEquals(157_451L to 157_450L, m.gaps.values.single()); assertEquals(RowPlace(2, 1), f.place(m.problems.single().first)) }

    private companion object {
        /** One invented row, locked with the password test123. */
        const val LOCKED = "JVBERi0xLjQKMSAwIG9iajw8L1R5cGUvQ2F0YWxvZy9QYWdlcyAyIDAgUj4+ZW5kb2JqCjIgMCBvYmo8PC9UeXBlL1BhZ2VzL0tpZHNbMyAwIFJdL0NvdW50IDE+PmVuZG9iagozIDAgb2JqPDwvVHlwZS9QYWdlL1BhcmVudCAyIDAgUi9NZWRpYUJveFswIDAgNTk1IDg0Ml0vQ29udGVudHMgNCAwIFIvUmVzb3VyY2VzPDwvRm9udDw8L0YxIDUgMCBSPj4+Pj4+ZW5kb2JqCjQgMCBvYmo8PC9MZW5ndGggMzc2Pj5zdHJlYW0K37vkLRt0k+aqawGLr6jMblXLC2E/+VAk4O8ATSRiUq4mFd1/jsGgJpCYB6Rj7kMI1+cQkCbeWDReAMt4my9daE/fO75qsshKvUIkjDlVPed5UXp/3uk3c3Y/+qUUx6lzgmmeZPj2cBEHoFjoJY32ylLFfxfftDtuilX/usAaQ7cOSt7QxS9Ew49t7GgIwQxxs4qS30gniybMjFU+tmTUftloLPRcRI1oIfiI8vedjrbLd4zN2VEj/HD85EYhEB8Yl4LpINrsLVB4ndlqGRjNibNMmaZb34VYEpheuuDweIaFQQd21+ftAgnazhjtRAkYGG7rXfeqVtlJlB6Iv9B9VfjxhYXXHvaX3rvivXKmQAAqbepRZlG+ecCxLhqzuBwy1FiYHiazz5YmqemdY1l8XEEu7ByL3XwmoxNuBJl5+ERDNnTqEDjK7WRC6U1pqpFn4JrfqChhCCKgd88H8pvKN8iaN7prBK+n/pmHcBlMRoyk7ONZg0H65QplbmRzdHJlYW1lbmRvYmoKNSAwIG9iajw8L1R5cGUvRm9udC9TdWJ0eXBlL1R5cGUxL0Jhc2VGb250L0hlbHZldGljYS9FbmNvZGluZy9XaW5BbnNpRW5jb2Rpbmc+PmVuZG9iago2IDAgb2JqPDwvRmlsdGVyL1N0YW5kYXJkL1YgMS9SIDIvTyA8YzExMTFlODNhMDYzYmQ3ZjBkNTg2YmIzMDc0ZmQyNDc4YjE1ZDIzNWU1ZDRmOGIyYWM2ODkwNjg4MjU0NTEwYz4vVSA8NmMzM2NmMGVhZDYyMjE0MmEwODIzNzBlZGMxZWViOTMxODVhNzU2NGU5YTIxYjVjMzJmYWJkNWY5ZmEzYjFjNj4vUCAtND4+ZW5kb2JqCnhyZWYKMCA3CjAwMDAwMDAwMDAgNjU1MzUgZiAKMDAwMDAwMDAwOSAwMDAwMCBuIAowMDAwMDAwMDUyIDAwMDAwIG4gCjAwMDAwMDAxMDEgMDAwMDAgbiAKMDAwMDAwMDIxMSAwMDAwMCBuIAowMDAwMDAwNjMzIDAwMDAwIG4gCjAwMDAwMDA3MTkgMDAwMDAgbiAKdHJhaWxlcjw8L1NpemUgNy9Sb290IDEgMCBSL0VuY3J5cHQgNiAwIFIvSURbPGZkODg2MjI2YTc0M2U0NGQ3MjE3NzNjZWM3YjI4ZjZmPjxmZDg4NjIyNmE3NDNlNDRkNzIxNzczY2VjN2IyOGY2Zj5dPj4Kc3RhcnR4cmVmCjkwNAolJUVPRg=="
    }
}
