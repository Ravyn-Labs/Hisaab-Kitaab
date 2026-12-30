package com.example.hisaabkitaab.data.repository

import androidx.room.withTransaction
import com.example.hisaabkitaab.domain.people.*
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.domain.ledger.*
import com.example.hisaabkitaab.domain.capture.AlertKind
import com.example.hisaabkitaab.domain.capture.Direction
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.util.UUID

data class EntryDetails(
    val date: LocalDate, val title: String = "", val notes: String = "",
    val occurredAt: Long? = null, val source: String = "manual", val sourceDraftId: String? = null,
    val refundOfEvent: String? = null, val fundId: String? = null,
    /** Null leaves any event link as it is. */
    val eventLink: EventLink? = null,
)

/** A null [groupId] removes the entry from its event. */
data class EventLink(val groupId: String?)

enum class AddType { EXPENSE, INCOME, TRANSFER }
data class EditableEntry(
    val id: String, val type: AddType, val amountMinor: Long, val accountId: String, val toAccountId: String?, val categoryId: String?,
    val feeMinor: Long, val feeCategoryId: String?, val title: String, val notes: String, val epochDay: Long, val version: Int, val fundId: String? = null, val logicalEventId: String = "",
)

data class SplitPayment(
    val entryId: String, val title: String, val notes: String, val day: LocalDate,
    val total: Long, val ownShare: Long, val accountId: String, val categoryId: String?,
    val shares: List<SplitShare>, val isSplit: Boolean, val recurringId: String?,
) {
    val people get() = shares.map { it.name to it.originalMinor }
}

data class SplitShare(val receivableId: String, val name: String, val originalMinor: Long, val paidMinor: Long) {
    val remaining get() = originalMinor - paidMinor
}

fun CaptureDraftEntity.splitRepaymentMinor(): Long? = effectMinor?.takeIf {
    direction == Direction.CREDIT && kind in setOf(AlertKind.PAYMENT, AlertKind.TRANSFER) && it > 0
}

data class LoanRepaymentRequest(
    val personId: String, val loanId: String, val mine: Boolean, val accountId: String,
    val amount: Long, val day: LocalDate, val key: String, val draftId: String? = null,
    val existingPayment: String? = null,
)

// A separate bank fee is not principal. Leave such alerts in Review for a manual breakdown.
fun CaptureDraftEntity.loanAmount(mine: Boolean): Long? = amountMinor?.takeIf {
    status == DraftStatus.PENDING && direction == (if (mine) Direction.CREDIT else Direction.DEBIT) &&
        kind in setOf(AlertKind.PAYMENT, AlertKind.TRANSFER) && it > 0 && (feeMinor ?: 0L) == 0L
}

data class SplitRepaymentRequest(
    val splitEntryId: String, val receivableId: String, val destinationId: String, val amount: Long,
    val day: LocalDate, val key: String, val draftId: String? = null, val recordedEntryId: String? = null,
)

data class SplitRequest(
    val accountId: String?, val total: Long, val ownShare: Long, val categoryId: String?,
    val people: List<Pair<String, Long>>, val details: EntryDetails, val key: String,
    val existingEntryId: String? = null, val draftId: String? = null, val due: DueItem? = null,
    val rememberShares: Boolean = false,
)

/** One category change, with what is needed to put it back. */
data class Recategorised(val entryId: String, val oldCategoryId: String)

/** [balanceMinor] is signed like the ledger: a card debt is below zero. */
data class NewAccount(val name: String, val kind: AccountKind, val balanceMinor: Long?, val day: LocalDate)

data class ImportEntry(val stableKey: String, val command: EntryCommand, val details: EntryDetails)
sealed interface ImportOutcome {
    data class Done(val batchId: String, val added: Int, val alreadyPresent: Int) : ImportOutcome
    /** Nothing was written. */
    data class Failed(val index: Int, val result: CommandResult) : ImportOutcome
}

sealed interface CommandResult {
    data class Success(val entryId: String, val alreadyApplied: Boolean = false) : CommandResult
    data class Invalid(val error: LedgerError) : CommandResult
    data object NotFound : CommandResult
    data object Conflict : CommandResult
    /** Later repayments or refunds rely on this entry, so the change was refused. */
    data object Dependent : CommandResult
}

/** The single write path to the ledger. Every command is one database transaction. */
class LedgerRepository(
    private val db: AppDatabase,
    private val now: () -> Long = System::currentTimeMillis,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    private val dao = db.ledger()

    suspend fun ensureDefaults(currency: String = "PKR") = db.withTransaction {
        dao.seedAccounts(listOf(
            PostingFactory.incomeAccount(currency), PostingFactory.expenseAccount(currency), PostingFactory.equityAccount(currency),
        ).map { AccountEntity(it.id, it.id, it.kind, it.currency, createdAt = 0) })
        dao.seedCategories(DefaultCategories.all)
        // Clearer names for two built-in categories, but only where the user never used or renamed them.
        db.manage().renameUnused("income.allowance", "Allowance", "Pocket money"); db.manage().renameUnused("income.gift", "Gift", "Family gift")
    }

    /** Creates the account together with its opening entry, so neither can exist half-done. */
    /** Several accounts at once: all of them or none. A null balance is not known yet, which is different from zero. */
    suspend fun createAccounts(list: List<NewAccount>, key: String): CommandResult = try { db.withTransaction {
        if (dao.account("$key:0") != null) return@withTransaction CommandResult.Success("$key:0", alreadyApplied = true)
        list.forEachIndexed { i, a ->
            val r = createAccount(a.name, a.kind, a.balanceMinor ?: 0, a.day, id = "$key:$i"); if (r !is CommandResult.Success) throw Rollback(r)
            if (a.balanceMinor != null) db.manage().addReconciliation(ReconciliationEntity(accountId = r.entryId, epochDay = a.day.toEpochDay(), balanceMinor = a.balanceMinor, postingCount = db.manage().postingCountAsOf(r.entryId, a.day.toEpochDay()), createdAt = now()))
        }
        CommandResult.Success("$key:0")
    } } catch (r: Rollback) { r.result }

    /** Puts a wrong opening right while the account has nothing else in it. The old one is reversed and stays in the history. */
    suspend fun correctOpening(id: String, name: String, balanceMinor: Long, day: LocalDate): CommandResult = try { db.withTransaction {
        val account = account(id) ?: return@withTransaction CommandResult.NotFound
        if (dao.usedCount(id) > 0) return@withTransaction CommandResult.Conflict
        dao.openings(id).forEach { val r = reverseInTransaction(it, "reverse:$it"); if (r !is CommandResult.Success) throw Rollback(r) }
        if (balanceMinor != 0L) { val r = postInTransaction(EntryCommand.Opening(account, balanceMinor), EntryDetails(day), "opening:$id:${newId()}"); if (r !is CommandResult.Success) throw Rollback(r) }
        db.manage().renameAccount(id, name.trim())
        db.manage().addReconciliation(ReconciliationEntity(accountId = id, epochDay = day.toEpochDay(), balanceMinor = balanceMinor, postingCount = db.manage().postingCountAsOf(id, day.toEpochDay()), createdAt = now()))
        CommandResult.Success(id)
    } } catch (r: Rollback) { r.result }

    suspend fun createAccount(name: String, kind: AccountKind, openingMinor: Long, date: LocalDate, currency: String = "PKR", id: String = newId()): CommandResult {
        require(kind.isUserAccount && name.isNotBlank())
        return try {
            db.withTransaction {
                dao.insertAccount(AccountEntity(id, name.trim(), kind, currency, createdAt = now()))
                if (openingMinor != 0L) {
                    val r = postInTransaction(EntryCommand.Opening(LedgerAccount(id, kind, currency), openingMinor), EntryDetails(date), "opening:$id")
                    if (r is CommandResult.Invalid) throw Rollback(r)
                }
                CommandResult.Success(id)
            }
        } catch (r: Rollback) { r.result }
    }

    /** Finds a person by name, ignoring case, or creates the two accounts that track what is owed. */
    suspend fun ensurePerson(name: String, currency: String = "PKR"): String = db.withTransaction {
        val clean = name.trim().take(60)
        require(clean.isNotEmpty())
        db.people().findByName(clean)?.also { db.people().setArchived(it, false) } ?: newId().also { id ->
            dao.insertAccount(AccountEntity(PersonBalance.receivable(id), clean, AccountKind.RECEIVABLE, currency, createdAt = now()))
            dao.insertAccount(AccountEntity(PersonBalance.payable(id), clean, AccountKind.PAYABLE, currency, createdAt = now()))
        }
    }

    suspend fun account(id: String): LedgerAccount? =
        dao.account(id)?.let { LedgerAccount(it.id, it.kind, it.currency, it.archived) }

    /** Loads an entry the editor can represent; null for types it cannot (such as opening balances). */
    suspend fun editable(entryId: String): EditableEntry? = db.withTransaction {
        val e = dao.entry(entryId) ?: return@withTransaction null
        if (e.reversesId != null || dao.isReversed(entryId)) return@withTransaction null
        val rows = dao.postings(entryId).map { it to dao.account(it.accountId)!!.kind }
        val own = rows.filter { it.second.isUserAccount }.map { it.first }
        if (rows.any { it.second == AccountKind.BROKER || it.second == AccountKind.TRANSIT }) return@withTransaction null // The ordinary form has no place for these.
        fun make(type: AddType, amount: Long, account: String, to: String? = null, category: String? = null, fee: PostingEntity? = null) =
            EditableEntry(entryId, type, amount, account, to, category, fee?.signedMinor ?: 0, fee?.categoryId, e.title, e.notes, e.epochDay, e.version, e.fundId, e.logicalEventId)
        when (e.type) {
            EntryType.EXPENSE -> rows.single { it.second == AccountKind.EXPENSE }.first.let { make(AddType.EXPENSE, it.signedMinor, own.single().accountId, category = it.categoryId) }
            EntryType.INCOME -> rows.single { it.second == AccountKind.INCOME }.first.let { make(AddType.INCOME, -it.signedMinor, own.single().accountId, category = it.categoryId) }
            EntryType.TRANSFER, EntryType.CARD_PAYMENT -> own.single { it.signedMinor > 0 }.let { to ->
                make(AddType.TRANSFER, to.signedMinor, own.first { it.signedMinor < 0 }.accountId, to.accountId, fee = rows.find { it.second == AccountKind.EXPENSE }?.first) }
            else -> null
        }
    }

    suspend fun splitPayment(entryId: String): SplitPayment? = db.withTransaction {
        val entry = dao.entry(entryId)?.takeIf { it.type in listOf(EntryType.EXPENSE, EntryType.SHARED_EXPENSE) }
            ?: return@withTransaction null
        if (entry.reversesId != null || dao.isReversed(entryId)) return@withTransaction null
        val postings = dao.postings(entryId)
        val classified = postings.mapNotNull { p -> dao.account(p.accountId)?.let { p to it } }
        val payer = classified.singleOrNull { (p, a) -> p.signedMinor < 0 &&
            (a.kind.isLiquid || a.kind == AccountKind.CREDIT_CARD) } ?: return@withTransaction null
        val paid = db.splits().paid(entry.logicalEventId).associate { it.receivableId to it.minor }
        SplitPayment(
            entry.id, entry.title, entry.notes, LocalDate.ofEpochDay(entry.epochDay), -payer.first.signedMinor,
            classified.filter { it.second.kind == AccountKind.EXPENSE }.sumOf { it.first.signedMinor },
            payer.second.id, postings.firstNotNullOfOrNull { it.categoryId },
            classified.filter { it.second.kind == AccountKind.RECEIVABLE }.map { (p, a) ->
                SplitShare(a.id, a.name, p.signedMinor, paid[a.id] ?: 0)
            },
            entry.type == EntryType.SHARED_EXPENSE, db.splits().scheduleOf(entry.logicalEventId),
        )
    }

    suspend fun recordedSplitAlerts(share: SplitShare, since: Long): List<Pair<CaptureDraftEntity, RecordedSplitAlert>> =
        db.withTransaction {
            db.splits().recordedAlerts(share.receivableId, since).mapNotNull { match ->
                val draft = db.capture().draft(match.draftId)
                val amount = draft?.splitRepaymentMinor()
                if (draft != null && amount != null && amount <= share.remaining) draft to match else null
            }
        }

    /** Sets aside one repayment for one share, atomically with posting or resolving the bank alert. */
    suspend fun repaySplit(request: SplitRepaymentRequest): CommandResult = try {
        db.withTransaction {
            val split = splitPayment(request.splitEntryId)?.takeIf { it.isSplit }
                ?: return@withTransaction CommandResult.Conflict
            val splitEventId = dao.entry(split.entryId)!!.logicalEventId
            val key = request.draftId?.let { "draft:$it" } ?: request.key
            dao.entryByKey(key)?.let { prior ->
                val expected = SplitRepayment(prior.logicalEventId, splitEventId, request.receivableId)
                val allocation = db.splits().allocation(prior.logicalEventId)
                if (allocation == expected) return@withTransaction CommandResult.Success(prior.id, alreadyApplied = true)
                if (request.draftId == null || prior.id != request.recordedEntryId || allocation != null) {
                    return@withTransaction CommandResult.Conflict
                }
            }
            val share = split.shares.find { it.receivableId == request.receivableId }
                ?: return@withTransaction CommandResult.NotFound
            val destination = account(request.destinationId)?.takeIf { it.kind.isLiquid && !it.archived }
                ?: return@withTransaction CommandResult.NotFound
            val receivable = account(share.receivableId) ?: return@withTransaction CommandResult.NotFound
            val draft = request.draftId?.let { db.capture().draft(it) ?: return@withTransaction CommandResult.NotFound }
            if (draft != null && (draft.splitRepaymentMinor() != request.amount || draft.epochDay != request.day.toEpochDay())) {
                return@withTransaction CommandResult.Conflict
            }
            val existing = request.recordedEntryId?.let { dao.entry(it) ?: return@withTransaction CommandResult.NotFound }
            val allocation = existing?.let { db.splits().allocation(it.logicalEventId) }
            val expected = existing?.let { SplitRepayment(it.logicalEventId, splitEventId, share.receivableId) }
            val day = existing?.let { LocalDate.ofEpochDay(it.epochDay) } ?: request.day
            if (request.amount <= 0 || (allocation == null && request.amount > share.remaining) || day < split.day) {
                return@withTransaction CommandResult.Conflict
            }

            if (existing != null) {
                val rows = dao.postings(existing.id)
                val alertFits = when (draft?.status) {
                    DraftStatus.PENDING -> true
                    DraftStatus.CONFIRMED -> existing.sourceDraftId == draft.id
                    DraftStatus.LINKED -> draft.linkedTo == existing.logicalEventId
                    else -> false
                }
                if (draft == null || !alertFits || existing.type != EntryType.LOAN_REPAID_TO_USER || existing.reversesId != null || dao.isReversed(existing.id) ||
                    rows.none { it.accountId == receivable.id && it.signedMinor == -request.amount } ||
                    rows.none { it.accountId == destination.id && it.signedMinor == request.amount } ||
                    allocation != null && allocation != expected || db.splits().appliedToLoan(existing.logicalEventId)
                ) return@withTransaction CommandResult.Conflict
                if (draft.status == DraftStatus.PENDING && db.capture().link(draft.id, existing.logicalEventId) != 1) {
                    throw Rollback(CommandResult.Conflict)
                }
                if (allocation == null) db.splits().putRepayments(listOf(expected!!))
                return@withTransaction CommandResult.Success(existing.id, alreadyApplied = allocation != null)
            }
            if (draft != null && draft.status != DraftStatus.PENDING) return@withTransaction CommandResult.Conflict
            val command = EntryCommand.RepaidToUser(destination, receivable, request.amount, 0)
            val details = EntryDetails(day, split.title.ifBlank { share.name })
            val result = if (draft == null) postInTransaction(command, details, key) else confirmDraft(draft.id, command, details)
            if (result !is CommandResult.Success || result.alreadyApplied) throw Rollback(result)
            db.splits().putRepayments(listOf(SplitRepayment(dao.entry(result.entryId)!!.logicalEventId, splitEventId, share.receivableId)))
            result
        }
    } catch (r: Rollback) { r.result }

    /** Edits reuse the original payment rather than charging the account again. */
    suspend fun saveSplit(request: SplitRequest): CommandResult = try {
        db.withTransaction {
            val key = if (request.existingEntryId == null && request.draftId != null) "draft:${request.draftId}" else request.key
            dao.entryByKey(key)?.let { return@withTransaction CommandResult.Success(it.id, alreadyApplied = true) }
            val previous = request.existingEntryId?.let { id ->
                splitPayment(id) ?: return@withTransaction CommandResult.Conflict
            }
            val old = previous?.let { dao.entry(it.entryId) }
            val account = (previous?.accountId ?: request.accountId)?.let { account(it) }
                ?: return@withTransaction CommandResult.NotFound
            if (!account.kind.isLiquid && account.kind != AccountKind.CREDIT_CARD) {
                return@withTransaction CommandResult.Invalid(LedgerError.WRONG_ACCOUNT_KIND)
            }
            val claims = request.people.map { (name, amount) ->
                account(PersonBalance.receivable(ensurePerson(name, account.currency)))!! to amount
            }
            val category = request.categoryId ?: previous?.categoryId
            if (category == null || db.data().allCategories().none { it.id == category && it.direction == CategoryDirection.EXPENSE }) {
                throw Rollback(CommandResult.Invalid(LedgerError.MISSING_CATEGORY))
            }
            val command = EntryCommand.SharedExpense(
                if (previous != null) account.copy(archived = false) else account,
                previous?.total ?: request.total, request.ownShare, category, claims,
            )
            val result = when {
                old != null && previous != null -> {
                    val details = EntryDetails(
                        previous.day, old.title, old.notes, source = old.source.takeUnless { it.startsWith("import:") } ?: "manual",
                        fundId = old.fundId,
                    )
                    correctInTransaction(old.id, command, details, request.key, previous.accountId, old.fundId)
                }
                request.due != null -> {
                    if (request.due.item.income) throw Rollback(CommandResult.Conflict)
                    postDue(request.due.item.id, request.due.dueDay, command, request.details, request.key, request.draftId)
                }
                request.draftId != null -> confirmDraft(request.draftId, command, request.details)
                else -> postInTransaction(command, request.details, request.key)
            }
            if (result !is CommandResult.Success) throw Rollback(result)
            if (old != null && request.draftId != null && db.capture().link(request.draftId, old.logicalEventId) != 1) {
                throw Rollback(CommandResult.Conflict)
            }
            if (request.rememberShares && claims.isNotEmpty()) {
                val event = dao.entry(result.entryId)!!.logicalEventId
                val schedule = db.splits().scheduleOf(event) ?: throw Rollback(CommandResult.Conflict)
                db.splits().clearRemembered(schedule)
                db.splits().putRemembered(claims.mapIndexed { position, (person, minor) ->
                    RecurringSplitShare(schedule, person.id, minor, position)
                })
            }
            result
        }
    } catch (r: Rollback) { r.result }

    /**
     * Records that [account] matched [balanceMinor] at the end of [day]. A difference is refused unless
     * [adjustReason] is given, in which case an explicit adjustment is posted in the same transaction.
     */
    suspend fun reconcile(account: LedgerAccount, day: LocalDate, balanceMinor: Long, adjustReason: String?, key: String): CommandResult = try {
        db.withTransaction {
            val m = db.manage(); val epoch = day.toEpochDay()
            val difference = Math.subtractExact(balanceMinor, m.balanceAsOf(account.id, epoch))
            var result: CommandResult = CommandResult.Success(account.id)
            if (difference != 0L) {
                if (adjustReason == null) return@withTransaction CommandResult.Conflict
                result = postInTransaction(EntryCommand.Adjustment(account, difference, adjustReason), EntryDetails(day, notes = adjustReason, source = "reconcile"), key)
                if (result !is CommandResult.Success) throw Rollback(result)
            }
            m.addReconciliation(ReconciliationEntity(accountId = account.id, epochDay = epoch, balanceMinor = balanceMinor, postingCount = m.postingCountAsOf(account.id, epoch), createdAt = now()))
            result
        }
    } catch (r: Rollback) { r.result }

    private suspend fun transit(broker: LedgerAccount): LedgerAccount { val id = "transit:${broker.id}"
        dao.seedAccounts(listOf(AccountEntity(id, dao.account(broker.id)!!.name, AccountKind.TRANSIT, broker.currency, createdAt = now()))); return account(id)!! }
    /** The money has left the bank but is not at the broker yet. It is the user's own all the way, so it is never spending. */
    suspend fun sendToBroker(from: LedgerAccount, broker: LedgerAccount, amount: Long, date: LocalDate, key: String): CommandResult = db.withTransaction { postInTransaction(EntryCommand.Transfer(from, transit(broker), amount), EntryDetails(date), key) }
    /** The deposit from [event] arrived. Anything missing was a charge on the way. Confirming again changes nothing. */
    suspend fun arriveAtBroker(broker: LedgerAccount, event: String, amount: Long, date: LocalDate, key: String): CommandResult = db.withTransaction {
        if (db.data().effectiveBySource("broker:$event").isNotEmpty()) return@withTransaction CommandResult.Conflict
        val sent = db.extras().sentAmount(event) ?: return@withTransaction CommandResult.NotFound
        if (amount > sent) return@withTransaction CommandResult.Invalid(LedgerError.EXCEEDS_OUTSTANDING)
        postInTransaction(EntryCommand.Transfer(transit(broker), broker, amount, sent - amount, "fees".takeIf { amount < sent }), EntryDetails(date, source = "broker:$event"), key)
    }

    /** Check the specific debt, not just the person's total, inside the same write transaction. */
    suspend fun repayLoan(r: LoanRepaymentRequest): CommandResult = db.withTransaction {
        val debtId = if (r.mine) PersonBalance.receivable(r.personId) else PersonBalance.payable(r.personId)
        val debt = account(debtId) ?: return@withTransaction CommandResult.NotFound
        val own = account(r.accountId)?.takeIf { it.kind.isLiquid && !it.archived }
            ?: return@withTransaction CommandResult.NotFound
        val rows = db.extras().debts(r.personId).first().filter { it.mine == r.mine }
        val original = rows.singleOrNull { it.eventId == r.loanId } ?: return@withTransaction CommandResult.NotFound
        if (original.type != (if (r.mine) EntryType.LEND else EntryType.BORROW) ||
            r.day.toEpochDay() < original.epochDay || r.amount <= 0) return@withTransaction CommandResult.Conflict
        val ties = db.extras().allocations().first().associate { it.paymentEventId to it.debtEventId }
        val loan = Loans.split(rows.map { LoanEvent(it.eventId, LocalDate.ofEpochDay(it.epochDay), it.title, it.signedMinor) },
            ties, emptyMap()).singleOrNull { it.id == r.loanId } ?: return@withTransaction CommandResult.Conflict
        val key = r.draftId?.let { "draft:$it" } ?: r.key
        val prior = dao.entryByKey(key)
        if (prior != null) {
            if (ties[prior.logicalEventId] != r.loanId || dao.isReversed(prior.id) ||
                dao.postings(prior.id).none { it.accountId == own.id && it.signedMinor == (if (r.mine) r.amount else -r.amount) }
            ) return@withTransaction CommandResult.Conflict
            return@withTransaction CommandResult.Success(prior.id, alreadyApplied = true)
        }
        val draft = r.draftId?.let { id ->
            db.capture().draft(id)?.takeIf { it.loanAmount(r.mine) == r.amount && it.epochDay == r.day.toEpochDay() }
                ?: return@withTransaction CommandResult.Conflict
        }
        if (r.existingPayment != null) {
            val entry = dao.effectiveEntry(r.existingPayment) ?: return@withTransaction CommandResult.NotFound
            if (draft == null || entry.sourceDraftId != null || db.capture().linkedTo(r.existingPayment).isNotEmpty() ||
                entry.type != (if (r.mine) EntryType.LOAN_REPAID_TO_USER else EntryType.REPAY_BORROWED) ||
                loan.history.none { it.id == r.existingPayment && it.change == -r.amount } ||
                dao.postings(entry.id).none { it.accountId == own.id && it.signedMinor == (if (r.mine) r.amount else -r.amount) } ||
                db.capture().link(draft.id, r.existingPayment) != 1) return@withTransaction CommandResult.Conflict
            return@withTransaction CommandResult.Success(entry.id, alreadyApplied = true)
        }
        if (r.amount > loan.left) return@withTransaction CommandResult.Conflict
        val command = if (r.mine) EntryCommand.RepaidToUser(own, debt, r.amount, 0)
            else EntryCommand.RepayBorrowed(own, debt, r.amount, 0)
        val details = EntryDetails(r.day, original.title.ifBlank { dao.account(debtId)!!.name })
        val result = if (draft == null) postInTransaction(command, details, key) else confirmDraft(draft.id, command, details)
        if (result is CommandResult.Success && !result.alreadyApplied) {
            db.extras().setPayment(DebtPaymentEntity(dao.entry(result.entryId)!!.logicalEventId, r.loanId))
        }
        result
    }

    /** Gives up what is left of one loan. No cash moves and nothing counts as income or spending. */
    suspend fun writeOff(account: LedgerAccount, debtEvent: String, amount: Long, date: LocalDate, key: String): CommandResult = db.withTransaction {
        val r = postInTransaction(EntryCommand.WriteOff(account, amount, 0), EntryDetails(date), key)
        if (r is CommandResult.Success) db.extras().setPayment(DebtPaymentEntity(dao.entry(r.entryId)!!.logicalEventId, debtEvent))
        r
    }

    suspend fun setArchived(id: String, archived: Boolean) = dao.setArchived(id, archived) == 1

    suspend fun post(command: EntryCommand, details: EntryDetails, idempotencyKey: String): CommandResult =
        db.withTransaction { postInTransaction(command, details, idempotencyKey) }

    /** Posts a reviewed draft and resolves it together. A second confirmation cannot create a second entry. */
    suspend fun confirmDraft(draftId: String, command: EntryCommand, details: EntryDetails): CommandResult = db.withTransaction {
        dao.entryByKey("draft:$draftId")?.let { return@withTransaction CommandResult.Success(it.id, alreadyApplied = true) }
        val draft = db.capture().draft(draftId) ?: return@withTransaction CommandResult.NotFound
        if (draft.status != DraftStatus.PENDING) return@withTransaction CommandResult.Conflict
        val r = postInTransaction(command, details.copy(source = "capture", sourceDraftId = draftId, occurredAt = draft.occurredAt.takeIf { details.date.toEpochDay() == draft.epochDay }), "draft:$draftId")
        if (r is CommandResult.Success) db.capture().resolve(draftId, DraftStatus.CONFIRMED)
        r
    }

    /** Two alerts that are the two halves of one transfer. What left beyond what arrived is the fee. */
    suspend fun confirmTransfer(outId: String, inId: String, from: LedgerAccount, to: LedgerAccount, feeCategoryId: String): CommandResult = try { db.withTransaction {
        dao.entryByKey("draft:$outId")?.let { return@withTransaction CommandResult.Success(it.id, alreadyApplied = true) }
        val out = db.capture().draft(outId); val into = db.capture().draft(inId)
        if (out == null || into == null) return@withTransaction CommandResult.NotFound
        if (out.status != DraftStatus.PENDING || into.status != DraftStatus.PENDING || out.amountMinor == null || into.amountMinor == null) return@withTransaction CommandResult.Conflict
        val fee = if (out.amountMinor > into.amountMinor) out.amountMinor - into.amountMinor else out.feeMinor ?: 0
        val r = confirmDraft(outId, EntryCommand.Transfer(from, to, into.amountMinor, fee, feeCategoryId.takeIf { fee > 0 }), EntryDetails(LocalDate.ofEpochDay(out.epochDay)))
        if (r is CommandResult.Success) { if (db.capture().link(inId, dao.entry(r.entryId)!!.logicalEventId) != 1) throw Rollback(CommandResult.Conflict) }
        r
    } } catch (r: Rollback) { r.result }

    /**
     * Compares [reportedMinor], as the bank gave it at [at] on [day], with the records at that moment. Anything posted later
     * stays. A difference is refused unless [adjustReason] says why it should be recorded, and a newer check is never replaced.
     */
    suspend fun checkReported(account: LedgerAccount, day: LocalDate, at: Long, reportedMinor: Long, adjustReason: String?, draftId: String?, key: String): CommandResult = try { db.withTransaction {
        dao.entryByKey(key)?.let { return@withTransaction CommandResult.Success(it.id, alreadyApplied = true) }
        val last = db.manage().lastCheck(account.id)
        if (last != null && last.epochDay > day.toEpochDay()) return@withTransaction CommandResult.Dependent
        val later = db.capture().balanceAt(account.id, day.toEpochDay(), at).later
        val r = reconcile(account, day, Math.addExact(reportedMinor, later), adjustReason, key)
        if (r !is CommandResult.Success) throw Rollback(r)
        draftId?.let { id -> db.capture().draft(id)?.let { d -> db.capture().olderBalancesDone(d.source, d.senderId, d.accountHint, d.receivedAt); db.capture().balanceDone(id); if (d.kind == com.example.hisaabkitaab.domain.capture.AlertKind.BALANCE) db.capture().resolve(id, DraftStatus.CONFIRMED) } }
        r
    } } catch (r: Rollback) { r.result }

    /**
     * Opens an account from a reported balance. With [covered] the balance is the starting point and every waiting alert up to then is
     * already in it. Without it the account starts from before this payment, which then still has to be recorded once.
     */
    suspend fun openFromBalance(name: String, kind: AccountKind, draftId: String, covered: Boolean): CommandResult = try { db.withTransaction {
        val d = db.capture().draft(draftId) ?: return@withTransaction CommandResult.NotFound
        val reported = d.balanceMinor?.let { if (kind == AccountKind.CREDIT_CARD) -it else it }
        if (reported == null || d.balanceDone || d.status == DraftStatus.COVERED || d.status == DraftStatus.IGNORED) return@withTransaction CommandResult.Conflict
        val before = if (covered) reported else Math.subtractExact(reported, d.effectMinor ?: return@withTransaction CommandResult.Conflict)
        val day = LocalDate.ofEpochDay(d.epochDay)
        val r = createAccount(name, kind, before, day)
        if (r !is CommandResult.Success) throw Rollback(r)
        d.accountHint?.let { db.manage().setMask(r.entryId, it) }
        if (covered) { db.capture().cover(d.source, d.senderId, d.accountHint, d.receivedAt); db.capture().balanceDone(d.id)
            db.manage().addReconciliation(ReconciliationEntity(accountId = r.entryId, epochDay = d.epochDay, balanceMinor = reported, postingCount = db.manage().postingCountAsOf(r.entryId, d.epochDay), createdAt = now())) }
        r
    } } catch (r: Rollback) { r.result }

    /**
     * Moves several entries to new categories, keeping each earlier version. All of them change or none do.
     * The result can be passed back, as entry to old category, to undo it.
     */
    suspend fun recategorise(changes: Map<String, String>): List<Recategorised>? = try {
        db.withTransaction {
            changes.map { (id, category) ->
                val e = editable(id) ?: throw Rollback(CommandResult.Conflict)
                val own = account(e.accountId)!!
                val command = when (e.type) {
                    AddType.EXPENSE -> EntryCommand.Expense(own, e.amountMinor, category); AddType.INCOME -> EntryCommand.Income(own, e.amountMinor, category)
                    AddType.TRANSFER -> throw Rollback(CommandResult.Conflict)
                }
                val r = correct(id, command, EntryDetails(LocalDate.ofEpochDay(e.epochDay), e.title, e.notes, source = "rule", fundId = e.fundId), "recategorise:${newId()}")
                if (r !is CommandResult.Success) throw Rollback(r)
                Recategorised(r.entryId, e.categoryId!!)
            }
        }
    } catch (r: Rollback) { null }

    /** Stores the figures of a finished period. Reads and writes in one transaction, so they belong together. */
    suspend fun closePeriod(period: com.example.hisaabkitaab.core.time.Period) = db.withTransaction {
        val start = period.start.toEpochDay(); val end = period.endExclusive.toEpochDay(); val e = db.events()
        val t = dao.periodTotals(start, end).first()
        e.addClose(PeriodCloseEntity(start, end, (e.latestClose(start, end).first()?.version ?: 0) + 1, now(), t.income, t.spending, t.inflow, t.outflow, e.liquidBefore(end), e.entryCount(start, end).first()))
    }

    /** Records the payment for one due date. A date can be settled once, however many times this is called. */
    suspend fun postDue(itemId: String, dueDay: Long, command: EntryCommand, details: EntryDetails, key: String, draftId: String? = null): CommandResult = db.withTransaction {
        dao.entryByKey(if (draftId != null) "draft:$draftId" else key)?.let { return@withTransaction CommandResult.Success(it.id, alreadyApplied = true) }
        if (db.recurring().item(itemId) == null) return@withTransaction CommandResult.NotFound
        if (Resolved(itemId, dueDay) in db.recurring().resolvedNow()) return@withTransaction CommandResult.Conflict
        val r = if (draftId != null) confirmDraft(draftId, command, details) else postInTransaction(command, details, key)
        if (r is CommandResult.Success) db.recurring().resolve(listOf(OccurrenceEntity(itemId, dueDay, false, dao.entry(r.entryId)!!.logicalEventId)))
        r
    }

    /** Ties a due date to a payment that is already recorded. One payment settles at most one due date. */
    suspend fun matchDue(itemId: String, dueDay: Long, entryId: String): Boolean = db.withTransaction {
        val e = dao.entry(entryId)
        val item = db.recurring().item(itemId)
        if (e == null || item == null || e.reversesId != null || dao.isReversed(entryId) || e.type !in (if (item.income) listOf(EntryType.INCOME) else listOf(EntryType.EXPENSE, EntryType.SHARED_EXPENSE))) return@withTransaction false
        if (db.recurring().isLinked(e.logicalEventId) || Resolved(itemId, dueDay) in db.recurring().resolvedNow()) return@withTransaction false
        db.recurring().resolve(listOf(OccurrenceEntity(itemId, dueDay, false, e.logicalEventId)))
        true
    }

    /** Reverses [entryId] and posts the replacement atomically; a rejected replacement changes nothing. */
    suspend fun correct(entryId: String, command: EntryCommand, details: EntryDetails, idempotencyKey: String): CommandResult = try {
        db.withTransaction { correctInTransaction(entryId, command, details, idempotencyKey) }
    } catch (r: Rollback) { r.result }

    private suspend fun correctInTransaction(
        entryId: String, command: EntryCommand, details: EntryDetails, key: String,
        unchangedArchivedPayer: String? = null, unchangedArchivedFund: String? = null,
    ): CommandResult {
        dao.entryByKey(key)?.let { return CommandResult.Success(it.id, alreadyApplied = true) }
        val old = dao.entry(entryId) ?: return CommandResult.NotFound
        if (db.splits().allocation(old.logicalEventId) != null) return CommandResult.Dependent
        val reversal = reverseInTransaction(entryId, "reverse:$entryId")
        if (reversal !is CommandResult.Success || reversal.alreadyApplied) return CommandResult.Conflict
        val exact = details.copy(occurredAt = old.occurredAt.takeIf { details.date.toEpochDay() == old.epochDay })
        val posted = postInTransaction(command, exact, key, old.logicalEventId, old.version + 1, unchangedArchivedPayer, unchangedArchivedFund)
        if (posted !is CommandResult.Success) throw Rollback(posted)
        requireDependentsHold(entryId, old.logicalEventId)
        return posted
    }

    suspend fun reverse(entryId: String): CommandResult = try {
        db.withTransaction {
            val r = reverseInTransaction(entryId, "reverse:$entryId")
            dao.entry(entryId)?.let { requireDependentsHold(entryId, it.logicalEventId) }
            r
        }
    } catch (r: Rollback) { r.result }

    /** Undoing an entry must not leave a repayment or refund larger than what it settles. */
    private suspend fun requireDependentsHold(entryId: String, event: String) {
        val overpaid = dao.postings(entryId).map { it.accountId }.distinct().any { id ->
            when (dao.account(id)?.kind) {
                AccountKind.RECEIVABLE -> db.people().balance(id) < 0
                AccountKind.TRANSIT -> db.people().balance(id) < 0 // It has already arrived, so sending it cannot be undone first.
                AccountKind.PAYABLE, AccountKind.CUSTODIAL -> db.people().balance(id) > 0
                else -> false
            }
        }
        if (db.extras().hasActivePayments(event) && dao.effectiveEntry(event) == null) throw Rollback(CommandResult.Dependent)
        val allocated = db.splits().paid(event)
        if (allocated.isNotEmpty()) {
            val replacement = dao.effectiveEntry(event)?.takeIf { it.type == EntryType.SHARED_EXPENSE }
                ?: throw Rollback(CommandResult.Dependent)
            val shares = dao.postings(replacement.id).groupBy { it.accountId }
            if (allocated.any { payment -> shares[payment.receivableId].orEmpty().sumOf { it.signedMinor } < payment.minor }) {
                throw Rollback(CommandResult.Dependent)
            }
        }
        val fund = dao.entry(entryId)?.fundId?.let { db.funds().load(it).singleOrNull() }
        if (fund != null && fund.balanceMinor < 0 || overpaid || db.people().refunded(event) > db.people().spent(event)) throw Rollback(CommandResult.Dependent)
    }

    /** Limits come from the ledger inside the transaction, never from what a screen last displayed. */
    private suspend fun withCurrentLimits(c: EntryCommand, details: EntryDetails): EntryCommand = when (c) {
        is EntryCommand.RepaidToUser -> c.copy(outstandingMinor = db.people().balance(c.receivable.id))
        is EntryCommand.RepayBorrowed -> c.copy(outstandingMinor = -db.people().balance(c.payable.id))
        is EntryCommand.WriteOff -> c.copy(outstandingMinor = Math.abs(db.people().balance(c.account.id)))
        is EntryCommand.CustodialSpend -> c.copy(heldMinor = -db.people().balance(c.custodial.id))
        is EntryCommand.Refund -> details.refundOfEvent?.let { c.copy(refundableMinor = db.people().spent(it) - db.people().refunded(it)) } ?: c
        else -> c
    }

    /** Posts a whole import atomically. Rows already represented by an effective entry are skipped. */
    suspend fun import(rows: List<ImportEntry>, newCategories: List<CategoryEntity>, batchId: String): ImportOutcome = try {
        db.withTransaction {
            dao.seedCategories(newCategories)
            var added = 0
            var skipped = 0
            rows.forEachIndexed { i, r ->
                var key = "import:${r.stableKey}"
                // An undone import may be imported again; a corrected or live one may not.
                while (true) {
                    val old = dao.entryByKey(key) ?: break
                    if (db.data().hasEffectiveVersion(old.logicalEventId)) { skipped++; return@forEachIndexed }
                    key += ":again"
                }
                when (val x = postInTransaction(r.command, r.details.copy(source = "import:$batchId"), key)) {
                    is CommandResult.Success -> added++
                    else -> throw ImportRollback(ImportOutcome.Failed(i, x))
                }
            }
            ImportOutcome.Done(batchId, added, skipped)
        }
    } catch (e: ImportRollback) { e.outcome }

    /** Reverses what is still effective from one import; entries corrected by hand afterwards are kept. */
    suspend fun undoImport(batchId: String): Int = db.withTransaction {
        db.data().effectiveBySource("import:$batchId").filter { id -> dao.entry(id)?.let { db.people().refunded(it.logicalEventId) == 0L } == true }
            .count { reverseInTransaction(it, "reverse:$it") is CommandResult.Success }
    }

    private suspend fun postInTransaction(
        command: EntryCommand, details: EntryDetails, key: String, logicalId: String? = null, version: Int = 1,
        unchangedArchivedPayer: String? = null, unchangedArchivedFund: String? = null,
    ): CommandResult {
        dao.entryByKey(key)?.let { return CommandResult.Success(it.id, alreadyApplied = true) }
        val id = newId()
        return when (val r = PostingFactory.create(id, details.date, withCurrentLimits(command, details))) {
            is PostingResult.Rejected -> CommandResult.Invalid(r.error)
            is PostingResult.Ok -> {
                // Trust the stored archive flag, not the caller's possibly stale copy.
                for (p in r.entry.postings) {
                    val stored = dao.account(p.account.id) ?: return CommandResult.NotFound
                    if (stored.archived && stored.id != unchangedArchivedPayer) return CommandResult.Invalid(LedgerError.ARCHIVED_ACCOUNT)
                    if (stored.kind != p.account.kind || stored.currency != p.account.currency) return CommandResult.Conflict
                }
                details.fundId?.let { fundId ->
                    val fund = db.funds().load(fundId).singleOrNull() ?: return CommandResult.NotFound
                    if ((fund.archived && fundId != unchangedArchivedFund) || fund.kind != FundKind.PERSONAL) return CommandResult.Conflict
                    val change = -r.entry.postings.filter { it.account.kind == AccountKind.INCOME || it.account.kind == AccountKind.EXPENSE }.sumOf { it.signedMinor }
                    if (fund.balanceMinor + change < 0) return CommandResult.Invalid(LedgerError.EXCEEDS_FUND)
                }
                dao.insertEntry(EntryEntity(id, logicalId ?: id, version, r.entry.type, details.date.toEpochDay(), details.occurredAt,
                    now(), details.title.trim(), details.notes.trim(), details.source, key, details.sourceDraftId,
                    refundOfEvent = details.refundOfEvent, fundId = details.fundId))
                val event = logicalId ?: id
                if (r.entry.type !in EVENT_TYPES) { if (logicalId != null) db.events().unlink(event) }
                else details.eventLink?.let { if (it.groupId == null) db.events().unlink(event) else db.events().link(EventLinkEntity(event, it.groupId)) }
                dao.insertPostings(r.entry.postings.mapIndexed { i, p -> PostingEntity(id, i, p.account.id, p.signedMinor, p.categoryId) })
                CommandResult.Success(id)
            }
        }
    }

    private suspend fun reverseInTransaction(entryId: String, key: String): CommandResult {
        dao.entryByKey(key)?.let { return CommandResult.Success(it.id, alreadyApplied = true) }
        val old = dao.entry(entryId) ?: return CommandResult.NotFound
        if (old.reversesId != null || dao.isReversed(entryId)) return CommandResult.Conflict
        val id = newId()
        dao.insertEntry(old.copy(id = id, createdAt = now(), idempotencyKey = key, sourceDraftId = null, reversesId = entryId))
        dao.insertPostings(dao.postings(entryId).map { it.copy(entryId = id, signedMinor = Math.negateExact(it.signedMinor)) })
        return CommandResult.Success(id)
    }

    private class ImportRollback(val outcome: ImportOutcome) : Exception(null, null, false, false)
    private class Rollback(val result: CommandResult) : Exception(null, null, false, false)
}
