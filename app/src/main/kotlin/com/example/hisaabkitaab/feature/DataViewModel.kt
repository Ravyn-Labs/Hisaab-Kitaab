package com.example.hisaabkitaab.feature

import android.content.ContentResolver
import android.content.Context
import android.content.ContentValues
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.hisaabkitaab.platform.export.writeSplitImage
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.app.LedgerServices
import com.example.hisaabkitaab.core.security.BackupCrypto
import com.example.hisaabkitaab.core.security.BackupException
import com.example.hisaabkitaab.data.importexport.*
import com.example.hisaabkitaab.data.local.CategoryDirection
import com.example.hisaabkitaab.data.local.CategoryEntity
import com.example.hisaabkitaab.data.local.RuleEngine
import com.example.hisaabkitaab.data.local.RuleEntity
import com.example.hisaabkitaab.data.local.RuleField
import com.example.hisaabkitaab.data.local.RuleInput
import com.example.hisaabkitaab.data.repository.*
import com.example.hisaabkitaab.domain.ledger.EntryCommand
import androidx.room.withTransaction
import com.example.hisaabkitaab.platform.pdf.PdfRead
import com.example.hisaabkitaab.platform.pdf.PdfText
import com.example.hisaabkitaab.platform.pdf.MonthlyReport
import com.example.hisaabkitaab.core.time.Period
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID

data class Message(val text: Int, val arg: Int? = null, val share: ShareFile? = null)
data class ShareFile(val uri: Uri, val mime: String, val label: Int)
data class SplitImageResult(val entryId: String, val file: ShareFile?)
data class CsvFile(val header: List<String>, val rows: List<List<String>>, val mapping: ColumnMapping?)
data class ImportDone(val batchId: String, val added: Int, val present: Int, val invalid: Int, val adjusted: Boolean = false)

/** File operations. Work runs in viewModelScope so it survives rotation. */
class DataViewModel(private val services: LedgerServices, private val resolver: ContentResolver, private val pdf: PdfText? = null, private val onBackedUp: () -> Unit = {}) : ViewModel() {
    val busy = MutableStateFlow(false)
    val message = MutableStateFlow<Message?>(null)
    val splitImage = MutableStateFlow<SplitImageResult?>(null)
    val csv = MutableStateFlow<CsvFile?>(null)
    val imported = MutableStateFlow<ImportDone?>(null)
    val pendingRestore = MutableStateFlow<BackupContents?>(null)
    /** Held only between the passphrase dialog and the file picker result, then cleared. */
    var passphrase: CharArray? = null
        set(value) {
            if (field !== value) field?.fill('\u0000')
            field = value
        }

    override fun onCleared() {
        passphrase = null
        pendingRestore.value = null
        super.onCleared()
    }

    private var job: kotlinx.coroutines.Job? = null
    /** A PDF is being read, which can take a while and can be stopped. */
    val reading = MutableStateFlow(false)
    fun stopReading() { if (reading.value) job?.cancel() }

    private fun work(block: suspend () -> Message?) {
        if (busy.value) return
        busy.value = true
        job = viewModelScope.launch {
            message.value = try { withContext(Dispatchers.IO) { block() } }
                catch (e: CancellationException) { throw e }
                catch (e: BackupException) { Message(if (e.reason == BackupException.Reason.WRONG_PASSPHRASE_OR_DAMAGED) R.string.err_backup_wrong else R.string.err_backup_type) }
                catch (e: InvalidBackupContents) { Message(R.string.err_backup_type) }
                catch (e: CsvException) { Message(R.string.err_csv) }
                catch (e: IOException) { Message(R.string.err_file) }
                catch (e: SecurityException) { Message(R.string.err_file) }
                catch (e: android.database.SQLException) { Message(R.string.err_save) }
                finally { busy.value = false; reading.value = false }
        }
    }

    private fun write(uri: Uri, bytes: ByteArray) =
        (resolver.openOutputStream(uri, "wt") ?: throw IOException()).use { it.write(bytes) }

    fun export(uri: Uri) = work { write(uri, services.files.exportCsv().toByteArray()); Message(R.string.msg_exported) }

    /** The picker remembers the selected accounting month even if the activity is recreated. */
    fun exportMonthlyReport(uri: Uri, period: Period) = work {
        val db = services.db
        val today = LocalDate.now()
        val start = period.start.toEpochDay()
        val end = minOf(period.endExclusive, today.plusDays(1)).toEpochDay().coerceAtLeast(start)
        val report = db.withTransaction {
            val entries = db.ledger().weights(start, end).first()
            val categoryNames = db.data().allCategories().associate { it.id to it.name }
            val regular = db.recurring()
            val due = com.example.hisaabkitaab.data.local.dueItems(
                regular.allItems(), regular.resolvedNow(), period.endExclusive.minusDays(1)
            ).filter { !it.item.income && it.dueDay >= start }
            MonthlyReport(period, today, entries, categoryNames, regular.reportPayments(start, end), due)
        }
        (resolver.openOutputStream(uri, "wt") ?: throw IOException()).use { report.writeTo(it) }
        Message(R.string.monthly_report_saved, share = ShareFile(uri, "application/pdf", R.string.share_pdf))
    }

    fun saveSplitImage(context: Context, entryId: String, to: Uri? = null) = work {
        splitImage.value = null
        val bill = services.ledger.splitPayment(entryId)
        if (bill == null || !bill.isSplit) {
            splitImage.value = SplitImageResult(entryId, null)
            return@work null
        }
        var created: Uri? = null
        try {
            val uri = to ?: if (Build.VERSION.SDK_INT >= 29) {
                resolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, "hisaab-kitaab-split-${bill.day}.png")
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Hisaab Kitaab")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                })?.also { created = it } ?: throw IOException()
            } else throw IOException()
            (resolver.openOutputStream(uri, "wt") ?: throw IOException()).use { writeSplitImage(context, bill, it) }
            if (created != null && Build.VERSION.SDK_INT >= 29) {
                val visible = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                if (resolver.update(uri, visible, null, null) != 1) throw IOException()
            }
            created = null
            splitImage.value = SplitImageResult(entryId, ShareFile(uri, "image/png", R.string.split_share_image))
        } catch (_: IOException) {
            splitImage.value = SplitImageResult(entryId, null)
        } catch (_: SecurityException) {
            splitImage.value = SplitImageResult(entryId, null)
        } finally {
            created?.let { runCatching { resolver.delete(it, null, null) } }
        }
        null
    }

    fun backup(uri: Uri) = work {
        val pass = passphrase ?: throw IOException()
        try {
            val saved = services.files.backup(pass)
            write(uri, saved)
            // Verify the exact bytes written before counting this backup. Never read beyond its size plus one.
            val matches = (resolver.openInputStream(uri) ?: throw IOException()).use { backupMatches(it, saved) }
            if (!matches) return@work Message(R.string.backup_unreadable)
            val whole = try { services.files.read(saved, pass).entries.size == services.db.data().allEntries().size } catch (e: BackupException) { false } catch (e: InvalidBackupContents) { false }
            if (!whole) return@work Message(R.string.backup_unreadable)
        } finally { pass.fill('\u0000'); passphrase = null }
        onBackedUp()
        Message(R.string.msg_backed_up)
    }

    fun openBackup(uri: Uri) = work {
        val pass = passphrase ?: throw IOException()
        try {
            val limit = BackupCrypto.MAX_SIZE + 1024
            val data = (resolver.openInputStream(uri) ?: throw IOException()).use { input ->
                val out = java.io.ByteArrayOutputStream(); val buffer = ByteArray(65_536)
                while (true) { val n = input.read(buffer); if (n < 0) break
                    if (out.size() + n > limit) throw BackupException(BackupException.Reason.TOO_LARGE); out.write(buffer, 0, n) }
                out.toByteArray()
            }
            pendingRestore.value = services.files.read(data, pass)
        } finally { pass.fill('\u0000'); passphrase = null }
        null
    }

    fun confirmRestore() = work {
        val c = pendingRestore.value ?: return@work null
        services.files.restore(c); pendingRestore.value = null
        Message(R.string.msg_restored)
    }

    val statement = MutableStateFlow<StatementFile?>(null)
    private var listFile: CsvFile? = null
    /** The same file, read as a plain list of expenses or income. */
    fun asList() { csv.value = listFile ?: return; statement.value = null }
    val hasList get() = listFile != null

    fun openCsv(uri: Uri) = work {
        val all = (resolver.openInputStream(uri) ?: throw IOException()).buffered().use { bytes ->
            // Providers can return short reads, and some exports prefix the PDF with a BOM or line break.
            // Sniff only the leading bytes and preserve the original stream for both PDF and CSV readers.
            bytes.mark(32)
            val prefix = ByteArray(32)
            var size = 0
            while (size < prefix.size) {
                val count = bytes.read(prefix, size, prefix.size - size)
                if (count <= 0) break
                size += count
            }
            bytes.reset()
            val start = String(prefix, 0, size, Charsets.ISO_8859_1).removePrefix("\u00ef\u00bb\u00bf").trimStart()
            if (start.startsWith("%PDF") && pdf != null) return@work readPdf(uri, bytes, null)
            if (start.startsWith("%PDF") || start.startsWith("PK") || start.startsWith("\u00D0\u00CF")) return@work Message(R.string.err_not_csv)
            Csv.read(bytes.reader())
        }
        val found = StatementPlanner.detect(all)
        if (all.size < 2) Message(R.string.err_csv_empty)
        else if (found != null) { imported.value = null; listFile = CsvFile(all.first(), all.drop(1), ImportPlanner.suggest(all.first())); statement.value = found; null }
        else { imported.value = null; csv.value = CsvFile(all.first(), all.drop(1), ImportPlanner.suggest(all.first())); null }
    }

    /** A PDF that needs a password. [again] after one that did not open it. */
    data class LockedPdf(val uri: Uri, val again: Boolean)
    val locked = MutableStateFlow<LockedPdf?>(null)
    fun unlock(password: String) = locked.value?.let { l -> locked.value = null; work { (resolver.openInputStream(l.uri) ?: throw IOException()).use { readPdf(l.uri, it, password) } } }

    private suspend fun readPdf(uri: Uri, input: java.io.InputStream, password: String?): Message? { reading.value = true
        return try { when (val r = pdf!!.read(input, password)) {
            is PdfRead.Words -> when (val t = PdfTable.build(r.list)) {
                is PdfTableResult.Found -> { imported.value = null; listFile = null; statement.value = t.file; null }
                PdfTableResult.NoText -> Message(R.string.pdf_no_text); PdfTableResult.NoTable -> Message(R.string.pdf_no_table); PdfTableResult.ForeignCurrency -> Message(R.string.pdf_currency); PdfTableResult.SeveralAccounts -> Message(R.string.pdf_accounts) }
            PdfRead.Locked -> { locked.value = LockedPdf(uri, password != null); null }
            PdfRead.Damaged -> Message(R.string.pdf_bad); PdfRead.TooLarge -> Message(R.string.pdf_large); PdfRead.TooSlow -> Message(R.string.pdf_slow); PdfRead.Unsupported -> Message(R.string.pdf_old_android)
        } } finally { reading.value = false } }

    val rules = services.db.rules().rules().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    /** Rules only fill rows whose own category is blank. */
    fun ruleCategory(rules: List<RuleEntity>, r: PlannedRow, type: AddType, categories: List<CategoryEntity>): String? =
        RuleEngine.suggest(rules, RuleInput(r.title, type == AddType.INCOME, r.amountMinor))[RuleField.CATEGORY]
            ?.takeIf { id -> categories.any { it.id == id && (it.direction == CategoryDirection.INCOME) == (type == AddType.INCOME) } }

    /** [accounts] maps a payment label to an account ID; the null label is the default. */
    fun import(plan: ImportPlan, type: AddType, accounts: Map<String?, String>) = work {
        val direction = if (type == AddType.INCOME) CategoryDirection.INCOME else CategoryDirection.EXPENSE
        val existing = services.db.ledger().categories().first().filter { it.direction == direction }.associate { it.name.lowercase() to it.id }.toMutableMap()
        val created = ArrayList<CategoryEntity>()
        val saved = services.db.rules().all(); val known = services.db.ledger().categories().first()
        val other = if (direction == CategoryDirection.INCOME) "income.other" else "other"
        val entries = plan.valid.map { r ->
            val account = accounts[r.account]?.let { services.ledger.account(it) } ?: return@work Message(R.string.import_failed)
            val category = r.category?.let { name -> existing.getOrPut(name.lowercase()) {
                UUID.randomUUID().toString().also { created += CategoryEntity(it, name, direction, displayOrder = 1000) } } } ?: ruleCategory(saved, r, type, known) ?: other
            ImportEntry(r.stableKey, if (type == AddType.INCOME) EntryCommand.Income(account, r.amountMinor, category)
                else EntryCommand.Expense(account, r.amountMinor, category), EntryDetails(r.date, r.title, r.notes))
        }
        when (val o = services.ledger.import(entries, created, UUID.randomUUID().toString())) {
            is ImportOutcome.Done -> { csv.value = null; imported.value = ImportDone(o.batchId, o.added, o.alreadyPresent, plan.invalid.size); null }
            is ImportOutcome.Failed -> Message(R.string.import_failed)
        }
    }

    suspend fun checkStatement(p: StatementPlan, account: String?): StatementCheck = withContext(Dispatchers.IO) {
        if (account == null) return@withContext StatementCheck(emptyMap(), emptySet(), 0)
        val first = p.rows.minOf { it.date }.toEpochDay(); val last = p.rows.maxOf { it.date }.toEpochDay()
        val before = p.rows.map { "import:" + it.stableKey }.chunked(500).flatMap { services.db.data().keysPresent(it) }.map { it.removePrefix("import:") }
            .filter { k -> services.db.ledger().entryByKey("import:$k")?.let { services.db.data().hasEffectiveVersion(it.logicalEventId) } == true }.toSet()
        val own = before.mapNotNull { services.db.ledger().entryByKey("import:$it")?.id }.toSet()
        val known = services.db.data().postingsOf(account, first - 2, last + 2).filter { it.entryId !in own }
        StatementCheck(StatementPlanner.alreadyThere(p.rows.filter { it.stableKey !in before }, known), before, services.db.manage().balanceAsOf(account, last))
    }

    /**
     * Adds the new rows, then makes the closing balance true with one adjustment before the first of them, if the user asked for that. Undo takes
     * back all of it. A new account and everything in it are saved together or not at all.
     */
    fun importStatement(p: StatementPlan, rows: List<StatementRow>, account: String, name: String, adjust: Long?) = work {
        if (p.rows.isEmpty() || (adjust != null && (p.closing == null || p.checked == false || p.problems.isNotEmpty())))
            return@work Message(R.string.import_failed)
        val rules = services.db.rules().all(); val known = services.db.ledger().categories().first()
        val first = p.rows.minOf { it.date }; val last = p.rows.maxOf { it.date }
        val done = try { services.db.withTransaction {
            val id = account.ifEmpty { (services.ledger.createAccount(name, com.example.hisaabkitaab.domain.ledger.AccountKind.BANK, 0, first) as? CommandResult.Success)?.entryId ?: throw Refused() }
            val own = services.ledger.account(id) ?: throw Refused()
            val entries = rows.map { r ->
                val income = r.signedMinor > 0; val amount = Math.abs(r.signedMinor)
                val category = RuleEngine.suggest(rules, RuleInput(r.title, income, amount))[RuleField.CATEGORY]?.takeIf { c -> known.any { it.id == c && (it.direction == CategoryDirection.INCOME) == income } } ?: if (income) "income.other" else "other"
                ImportEntry(r.stableKey, if (income) EntryCommand.Income(own, amount, category) else EntryCommand.Expense(own, amount, category), EntryDetails(r.date, r.title))
            } + listOfNotNull(adjust?.let { ImportEntry("balance:$id:$first:$last:${p.closing}", EntryCommand.Adjustment(own, it, "Statement balance"), EntryDetails(first.minusDays(1), notes = "Statement balance")) })
            val o = services.ledger.import(entries, emptyList(), UUID.randomUUID().toString()) as? ImportOutcome.Done ?: throw Refused()
            // Only a statement that adds up can vouch for the account, and only when the records then say the same.
            if (p.verified) p.closing?.let { services.ledger.reconcile(own, last, it, null, "statement:" + UUID.randomUUID()) }
            o
        } } catch (_: Refused) { return@work Message(R.string.import_failed) }
        statement.value = null; imported.value = ImportDone(done.batchId, done.added - (if (adjust != null) 1 else 0).coerceAtMost(done.added), p.rows.size - rows.size, p.problems.count { it.second != StatementProblem.BALANCE }, adjust != null); null
    }
    private class Refused : Exception(null, null, false, false)

    fun undoImport(id: String) = work { val n = services.ledger.undoImport(id); imported.value = null; if (n == 1) Message(R.string.one_undone) else Message(R.string.msg_undone, n) }
}

internal fun backupMatches(input: java.io.InputStream, expected: ByteArray): Boolean {
    val buffer = ByteArray(8192)
    var offset = 0
    while (offset < expected.size) {
        val n = input.read(buffer, 0, minOf(buffer.size, expected.size - offset))
        if (n <= 0) return false
        for (i in 0 until n) if (buffer[i] != expected[offset + i]) return false
        offset += n
    }
    return input.read() == -1
}
