package com.example.hisaabkitaab

import android.graphics.BitmapFactory
import com.example.hisaabkitaab.data.repository.LoanRepaymentRequest
import com.example.hisaabkitaab.data.local.PersonBalance
import com.example.hisaabkitaab.feature.loansOf
import android.os.Build
import com.example.hisaabkitaab.app.LedgerServices
import com.example.hisaabkitaab.feature.DataViewModel
import kotlinx.coroutines.withTimeout
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.hisaabkitaab.data.importexport.LedgerFiles
import com.example.hisaabkitaab.data.local.AppDatabase
import com.example.hisaabkitaab.data.local.CaptureDraftEntity
import com.example.hisaabkitaab.data.local.Channel
import com.example.hisaabkitaab.data.local.DraftStatus
import com.example.hisaabkitaab.data.local.DebtPaymentEntity
import com.example.hisaabkitaab.data.local.DueItem
import com.example.hisaabkitaab.data.local.RecurringEntity
import com.example.hisaabkitaab.data.repository.CaptureRepository
import com.example.hisaabkitaab.data.repository.CaptureResult
import com.example.hisaabkitaab.data.repository.CommandResult
import com.example.hisaabkitaab.data.repository.EntryDetails
import com.example.hisaabkitaab.data.repository.LedgerRepository
import com.example.hisaabkitaab.data.repository.SplitRequest
import com.example.hisaabkitaab.data.repository.SplitRepaymentRequest
import com.example.hisaabkitaab.domain.capture.Direction
import com.example.hisaabkitaab.domain.ledger.AccountKind
import com.example.hisaabkitaab.domain.ledger.EntryCommand
import com.example.hisaabkitaab.domain.recurring.Cadence
import com.example.hisaabkitaab.platform.export.writeSplitImage
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SplitPaymentTest {
    @Test fun alertSplitCanDeferPeopleThenEditWithoutASecondDebit() = withLedger { db, ledger, bank ->
        val at = System.currentTimeMillis()
        val draft = CaptureRepository(db).ingest(
            "invo8.meezan.mb", "synthetic", "Your account ending 1234 was debited PKR 600.00 at TEST CAFE. Ref HKTEST4321",
            at, Channel.NOTIFICATION,
        ) as CaptureResult.Drafted
        val withNobody = SplitRequest(bank, 60_000, 60_000, "food", emptyList(), EntryDetails(LocalDate.now(), "Dinner"), "defer", draftId = draft.id)
        val original = (ledger.saveSplit(withNobody) as CommandResult.Success).entryId
        assertEquals(DraftStatus.CONFIRMED, db.capture().draft(draft.id)?.status)
        assertEquals(original, (ledger.saveSplit(withNobody) as CommandResult.Success).entryId)
        val update = withNobody.copy(ownShare = 20_000, people = listOf("Sami" to 20_000L, "Noor" to 20_000L),
            existingEntryId = original, draftId = null, key = "assign")
        val newer = (ledger.saveSplit(update) as CommandResult.Success).entryId
        assertEquals(140_000L, db.ledger().balances().first().single { it.id == bank }.balanceMinor)
        assertEquals(db.ledger().entry(original)?.logicalEventId, db.ledger().entry(newer)?.logicalEventId)
        val bill = ledger.splitPayment(newer)!!
        assertEquals(listOf("Sami" to 20_000L, "Noor" to 20_000L), bill.people)
        assertEquals(20_000L, bill.ownShare)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val bytes = java.io.ByteArrayOutputStream().also { writeSplitImage(context, bill, it) }.toByteArray()
        val png = context.cacheDir.resolve("split-qa.png")
        png.writeBytes(bytes)
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        assertNotNull(bitmap)
        bitmap.recycle()
        if (Build.VERSION.SDK_INT >= 29) {
            val test = InstrumentationRegistry.getInstrumentation()
            val resolver = test.targetContext.contentResolver
            val data = DataViewModel(LedgerServices(db), resolver)
            test.runOnMainSync { data.saveSplitImage(context, newer) }
            val gallery = withTimeout(10_000) { data.splitImage.first { it?.entryId == newer } }?.file
            assertNotNull(gallery)
            val uri = requireNotNull(gallery).uri
            try {
                assertEquals("media", uri.authority)
                val saved = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                assertNotNull(saved)
                saved?.recycle()
            } finally {
                resolver.delete(uri, null, null)
            }
        }
        val sami = db.people().people().first().first { it.name == "Sami" }
        ledger.post(EntryCommand.RepaidToUser(ledger.account(bank)!!, ledger.account(sami.receivableId)!!, 20_000, 0), EntryDetails(LocalDate.now()), "repaid")
        val invalid = update.copy(existingEntryId = newer, ownShare = 60_000, people = emptyList(), key = "remove-repaid")
        assertEquals(CommandResult.Dependent, ledger.saveSplit(invalid))
        assertEquals(20_000L, ledger.splitPayment(newer)?.ownShare)
    }

    @Test fun recurringExpenseKeepsItsDueLinkWhenConvertedAndTracksTheFullAmountPaid() = withLedger { db, ledger, bank ->
        val today = LocalDate.now()
        val schedule = RecurringEntity("plan", "Family plan", false, 24_000, "bills.subscriptions",
            accountId = bank, cadence = Cadence.MONTHLY, anchorDay = today.toEpochDay(),
            activeFrom = today.toEpochDay(), createdAt = 1)
        db.recurring().save(schedule)
        val details = EntryDetails(today, schedule.title)
        val due = DueItem(schedule, today.toEpochDay())
        val ordinary = ledger.postDue(schedule.id, due.dueDay,
            EntryCommand.Expense(ledger.account(bank)!!, 24_000, schedule.categoryId), details, "first")
        val entryId = (ordinary as CommandResult.Success).entryId
        val updated = ledger.saveSplit(SplitRequest(bank, 24_000, 0, schedule.categoryId,
            listOf("Noor" to 24_000L), details, "convert", existingEntryId = entryId, rememberShares = true)) as CommandResult.Success
        val exact = ledger.splitPayment(updated.entryId)!!
        assertEquals(0L, exact.ownShare)
        assertEquals(schedule.categoryId, exact.categoryId)
        assertEquals(1, db.recurring().resolvedNow().size)
        assertEquals(24_000L, db.recurring().reportPayments(due.dueDay, due.dueDay + 1).single().minor)
        assertEquals(176_000L, db.ledger().balances().first().single { it.id == bank }.balanceMinor)
        val remembered = db.splits().remembered(schedule.id).first()
        assertEquals(listOf("Noor" to 24_000L), remembered.map { it.name to it.minor })

        val next = today.plusMonths(1)
        val second = ledger.saveSplit(SplitRequest(bank, 25_000, 1_000, schedule.categoryId,
            remembered.map { it.name to it.minor }, details.copy(date = next), "renewal",
            due = DueItem(schedule, next.toEpochDay()))) as CommandResult.Success
        assertEquals(1_000L, ledger.splitPayment(second.entryId)?.ownShare)
        assertEquals(0L, ledger.splitPayment(second.entryId)?.shares?.single()?.paidMinor)
        assertEquals(2, db.recurring().resolvedNow().size)
    }

    @Test fun splitRepaymentsArePerBillAndAlertsAreConsumedOnce() = withLedger { db, ledger, bank ->
        val today = LocalDate.now()
        val day = today.toEpochDay()
        val schedule = RecurringEntity("plan", "Family plan", false, 50_000, "food",
            accountId = bank, cadence = Cadence.MONTHLY, anchorDay = day, activeFrom = day, createdAt = 1)
        db.recurring().save(schedule)
        val template = SplitRequest(bank, 50_000, 20_000, "food", listOf("Rana" to 20_000L, "Sara" to 10_000L),
            EntryDetails(today, "Lunch"), "split", due = DueItem(schedule, day), rememberShares = true)
        val first = (ledger.saveSplit(template) as CommandResult.Success).entryId
        val second = (ledger.saveSplit(template.copy(key = "other", due = null, rememberShares = false)) as CommandResult.Success).entryId
        val (rana, sara) = ledger.splitPayment(first)!!.shares

        val manual = SplitRepaymentRequest(first, rana.receivableId, bank, 7_000, today, "manual-repayment")
        val firstRepayment = (ledger.repaySplit(manual) as CommandResult.Success).entryId
        assertEquals(CommandResult.Success(firstRepayment, true), ledger.repaySplit(manual))
        assertEquals(13_000L, ledger.splitPayment(first)?.shares?.first()?.remaining)
        assertEquals(20_000L, ledger.splitPayment(second)?.shares?.first()?.remaining)

        suspend fun alert(id: String, minor: Long, direction: Direction = Direction.CREDIT) {
            db.capture().insert(CaptureDraftEntity(id, id, null, "test", direction, minor, null, "1234",
                "Test sender", "", System.currentTimeMillis(), day, DraftStatus.PENDING, 1))
        }
        alert("debit", 13_000, Direction.DEBIT)
        assertEquals(CommandResult.Conflict, ledger.repaySplit(manual.copy(key = "invalid", amount = 13_000, draftId = "debit")))
        assertEquals(DraftStatus.PENDING, db.capture().draft("debit")?.status)
        alert("part-two", 13_000)
        val captured = manual.copy(key = "bank-repayment", amount = 13_000, draftId = "part-two")
        val repaymentId = (ledger.repaySplit(captured) as CommandResult.Success).entryId
        assertEquals(CommandResult.Success(repaymentId, true), ledger.repaySplit(captured))
        assertEquals(CommandResult.Conflict, ledger.repaySplit(captured.copy(splitEntryId = second)))
        assertEquals(DraftStatus.CONFIRMED, db.capture().draft("part-two")?.status)
        assertEquals(0L, ledger.splitPayment(first)?.shares?.first()?.remaining)
        assertEquals(CommandResult.Dependent, ledger.saveSplit(template.copy(existingEntryId = first, key = "reduce",
            people = listOf("Rana" to 10_000L, "Sara" to 10_000L), ownShare = 30_000)))
        assertEquals(CommandResult.Dependent, ledger.reverse(first))

        alert("already-recorded", 10_000)
        val existing = ledger.confirmDraft("already-recorded", EntryCommand.RepaidToUser(ledger.account(bank)!!,
            ledger.account(sara.receivableId)!!, 10_000, 0), EntryDetails(today)) as CommandResult.Success
        val assignment = SplitRepaymentRequest(first, sara.receivableId, bank, 10_000, today, "assign",
            draftId = "already-recorded", recordedEntryId = existing.entryId)
        val loan = ledger.post(EntryCommand.Lend(ledger.account(bank)!!, ledger.account(sara.receivableId)!!, 10_000),
            EntryDetails(today), "loan") as CommandResult.Success
        db.extras().setPayment(DebtPaymentEntity(existing.entryId, loan.entryId))
        assertTrue(ledger.recordedSplitAlerts(sara, day).isEmpty())
        assertEquals(CommandResult.Conflict, ledger.repaySplit(assignment))
        db.extras().clearPayments()
        assertEquals(existing.entryId, ledger.recordedSplitAlerts(sara, day).single().second.entryId)
        val balance = db.ledger().balances().first().single { it.id == bank }.balanceMinor
        assertEquals(existing, ledger.repaySplit(assignment))
        assertEquals(balance, db.ledger().balances().first().single { it.id == bank }.balanceMinor)
        assertEquals(0L, ledger.splitPayment(first)?.shares?.last()?.remaining)

        val files = LedgerFiles(db)
        val passphrase = "test split backup".toCharArray()
        val restored = files.read(files.backup(passphrase), passphrase)
        assertEquals(2, restored.recurringSplitShares.size)
        assertEquals(3, restored.splitRepayments.size)
        files.restore(restored)
        assertEquals(listOf(0L, 0L), ledger.splitPayment(first)?.shares?.map { it.remaining })
        assertTrue(ledger.reverse(repaymentId) is CommandResult.Success)
        assertEquals(13_000L, ledger.splitPayment(first)?.shares?.first()?.remaining)
    }

    @Test fun loanRepaymentsStayWithTheirLoanAndAlertsNeverDoublePost() = withLedger { db, ledger, bank ->
        val today = LocalDate.now()
        val person = ledger.ensurePerson("Ari")
        val account = ledger.account(bank)!!
        for (mine in listOf(true, false)) {
            val debt = ledger.account(if (mine) PersonBalance.receivable(person) else PersonBalance.payable(person))!!
            val cmd = if (mine) EntryCommand.Lend(account, debt, 10_000L) else EntryCommand.Borrow(account, debt, 10_000L)
            suspend fun originate(key: String): String {
                val entry = (ledger.post(cmd, EntryDetails(today, "Loan"), key) as CommandResult.Success).entryId
                return db.ledger().entry(entry)!!.logicalEventId
            }
            val other = originate("other-$mine")
            val id = originate("origin-$mine")
            suspend fun view(target: String) = loansOf(db.extras().debts(person).first(), mine,
                emptyList(), db.extras().allocations().first()).single { it.id == target }
            suspend fun alert(key: String, amount: Long, credit: Boolean = mine) {
                db.capture().insert(CaptureDraftEntity(key, key, null, "test", if (credit) Direction.CREDIT else Direction.DEBIT,
                    amount, null, "1234", "Sender", "", System.currentTimeMillis(), today.toEpochDay(), DraftStatus.PENDING, 1))
            }
            val r = LoanRepaymentRequest(person, id, mine, bank, 4_000, today, "part-$mine")
            val manual = ledger.repayLoan(r) as CommandResult.Success
            assertTrue((ledger.repayLoan(r) as CommandResult.Success).alreadyApplied)
            val event = db.ledger().entry(manual.entryId)!!.logicalEventId
            alert("manual-$mine", 4_000)
            assertTrue(ledger.repayLoan(r.copy(draftId = "manual-$mine", existingPayment = event)) is CommandResult.Success)
            assertEquals(DraftStatus.LINKED, db.capture().draft("manual-$mine")?.status)
            assertEquals(6_000L, view(id).left)
            assertEquals(CommandResult.Conflict, ledger.repayLoan(r.copy(key = "too-$mine", amount = 6_001)))
            alert("wrong-$mine", 4_000, !mine)
            assertEquals(CommandResult.Conflict, ledger.repayLoan(r.copy(draftId = "wrong-$mine")))
            alert("final-$mine", 6_000)
            val last = r.copy(amount = 6_000, draftId = "final-$mine")
            assertTrue(ledger.repayLoan(last) is CommandResult.Success)
            assertTrue((ledger.repayLoan(last) as CommandResult.Success).alreadyApplied)
            assertEquals(0L, view(id).left)
            assertEquals(2, view(id).history.size)
            assertEquals(10_000L, view(other).left)
            alert("partial-$mine", 4_000)
            assertTrue(ledger.repayLoan(r.copy(loanId = other, draftId = "partial-$mine")) is CommandResult.Success)
            assertEquals(6_000L, view(other).left)
            assertTrue(ledger.repayLoan(r.copy(loanId = other, amount = 6_000, key = "full-$mine")) is CommandResult.Success)
            assertEquals(0L, view(other).left)
        }
    }

    private fun withLedger(block: suspend (AppDatabase, LedgerRepository, String) -> Unit) = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "split-test.db"
        context.deleteDatabase(name)
        val db = AppDatabase.open(context, ByteArray(32) { 9 }, name)
        try {
            val ledger = LedgerRepository(db)
            ledger.ensureDefaults()
            val bank = ledger.createAccount("Bank", AccountKind.BANK, 200_000, LocalDate.now()) as CommandResult.Success
            block(db, ledger, bank.entryId)
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }
}
