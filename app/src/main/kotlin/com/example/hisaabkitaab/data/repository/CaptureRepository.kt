package com.example.hisaabkitaab.data.repository

import androidx.room.withTransaction
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.domain.capture.*
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

sealed interface CaptureResult {
    data class Drafted(val id: String, val balanceOnly: Boolean = false) : CaptureResult
    data object AlreadySeen : CaptureResult
    data class Ignored(val reason: IgnoreReason) : CaptureResult
}

/** [entries] are already recorded, [twin] is another alert for the same payment, [pair] is the other half of a transfer. */
data class DraftMatch(val entries: List<SameEntry> = emptyList(), val twin: CaptureDraftEntity? = null, val pair: CaptureDraftEntity? = null, val usualAccount: String? = null, val usualCategory: String? = null,
    /** For a reversal: the payment it undoes, still waiting, or the entry it was recorded as. */ val undoes: CaptureDraftEntity? = null, val undoesEntry: String? = null)
private const val HOUR = 3_600_000L
/** Stands between a notification's place and the time it was shown. */
const val SHOWN = "|"

class CaptureRepository(private val db: AppDatabase, private val zone: () -> ZoneId = ZoneId::systemDefault) {
    private val dao = db.capture()
    val pending = dao.pending()

    val balances = dao.balances()

    /** [text] is parsed in memory and then dropped; it is neither stored nor logged. */
    /** Still waiting for the user, so neither joined to another alert nor dealt with. */
    suspend fun waiting(id: String) = db.capture().draft(id)?.status == DraftStatus.PENDING

    suspend fun ingest(source: String, eventKey: String, text: String, at: Long, channel: Channel = Channel.NOTIFICATION): CaptureResult {
        val o = when (val r = AlertParser.parse(text, at, zone())) {
            is ParseResult.Ignored -> return CaptureResult.Ignored(r.reason)
            is ParseResult.Candidate -> r.observation
            is ParseResult.Balance -> r.observation
        }
        val words = AlertParser.normalize(text)
        // Posted again in the same place with the same words and the same stated minute, it is the same notification, whatever time the app now puts on it.
        val posted = hash("$source\u001f$eventKey\u001f$words"); val fingerprint = if (channel == Channel.NOTIFICATION && SHOWN in eventKey && o.date != null && o.time != null) hash("$source\u001f${eventKey.substringBeforeLast(SHOWN)}\u001f$words") else posted
        val reference = o.reference?.let { hash("ref\u001f$it") }
        val arrived = Instant.ofEpochMilli(at).atZone(zone())
        val date = o.date ?: arrived.toLocalDate()
        // A time only means something next to the day it belongs to. Without one, an alert that came the same day is close enough.
        val occurred = o.time?.let { date.atTime(it).atZone(zone()).toInstant().toEpochMilli() } ?: at.takeIf { channel != Channel.SHARED && date == arrived.toLocalDate() }
        return db.withTransaction {
            if (dao.seen(fingerprint) || dao.seen(posted)) return@withTransaction CaptureResult.AlreadySeen
            val amount = o.amountMinor
            // The same reference, amount and direction from another channel is the same payment. It may still know something new.
            val day = date.toEpochDay(); val id = UUID.randomUUID().toString()
            fun draft(reasons: Set<ReviewReason>, status: DraftStatus = DraftStatus.PENDING, link: String? = null) = CaptureDraftEntity(id, fingerprint, reference, source, o.direction, amount, o.feeMinor, o.accountHint, o.merchant,
                reasons.joinToString(",") { it.name }, at, day, status, AlertParser.VERSION, o.kind, o.balanceMinor, o.balanceType, occurred, channel, linkedTo = link, template = o.template)
            if (reference != null && amount != null && o.direction != null) {
                val old = dao.byReference(reference, amount, o.direction) ?: dao.cutOff(reference, o.direction)?.also { c ->
                    dao.complete(c.id, amount, o.direction, c.reasons.split(',').filter { it != ReviewReason.UNREADABLE_AMOUNT.name && it != ReviewReason.SEVERAL_AMOUNTS.name && it != ReviewReason.UNCLEAR_DIRECTION.name }.joinToString(",")) }
                if (old != null) {
                    if (old.status == DraftStatus.PENDING) dao.enrich(old.id, o.merchant, o.accountHint, o.feeMinor, o.balanceMinor, o.balanceType, o.time?.let { occurred }, lead = channel == Channel.SMS)
                    // Already recorded: this is kept beside the entry as evidence, with any balance it reports. Nothing is posted.
                    else if (old.status == DraftStatus.CONFIRMED || old.status == DraftStatus.LINKED) (old.linkedTo?.takeIf { !it.startsWith("draft:") } ?: dao.eventOf(old.id))?.let { dao.insert(draft(o.reasons, DraftStatus.LINKED, it)) }
                    return@withTransaction CaptureResult.AlreadySeen
                }
            }
            if (o.time != null && occurred != null && amount != null && o.direction != null && o.accountHint != null) dao.sameMoment(source, amount, o.direction, o.accountHint, occurred, reference)?.let { same ->
                when (same.status) {
                    DraftStatus.PENDING -> { dao.enrich(same.id, o.merchant, o.accountHint, o.feeMinor, o.balanceMinor, o.balanceType, occurred, reference, channel == Channel.SMS); dao.insert(draft(o.reasons, DraftStatus.LINKED, "draft:${same.id}").copy(balanceDone = true)) }
                    DraftStatus.IGNORED, DraftStatus.COVERED -> dao.insert(draft(o.reasons, same.status))
                    else -> dao.insert(draft(o.reasons, DraftStatus.LINKED, same.linkedTo ?: dao.eventOf(same.id) ?: return@let))
                }
                return@withTransaction CaptureResult.AlreadySeen
            }
            val reasons = LinkedHashSet(o.reasons)
            if (amount != null) {
                if (dao.looksDuplicate(amount, reference, at, day, o.direction, source, o.accountHint)) reasons += ReviewReason.POSSIBLE_DUPLICATE
                if (o.direction != null && reference != null && dao.disagrees(reference, amount, o.direction)) reasons += ReviewReason.SOURCES_DISAGREE
                if (o.direction != null && dao.ignoredBefore(source, amount, o.direction, at, o.accountHint, reference)) reasons += ReviewReason.IGNORED_BEFORE
            }
            dao.insert(draft(reasons))
            if (o.kind == AlertKind.BALANCE) dao.replaceBalances(source, o.accountHint, at, id)
            CaptureResult.Drafted(id, o.kind == AlertKind.BALANCE)
        }
    }

    /** What each waiting alert could belong with. Every match is only offered; nothing is joined without the user. */
    suspend fun matches(drafts: List<CaptureDraftEntity>): Map<String, DraftMatch> = drafts.filter { it.kind != AlertKind.BALANCE }.associate { d ->
        val effect = d.amountMinor?.let { if (d.direction == Direction.DEBIT) -it else if (d.direction == Direction.CREDIT) it else null }
        val others = drafts.filter { it.id != d.id && it.amountMinor != null && it.direction != null && d.direction != null }
        val usual = d.accountHint?.let { dao.usualAccount(d.source, it) }
        suspend fun recorded(signed: Long) = dao.sameEntries(signed, d.epochDay, d.source, d.direction, d.receivedAt, d.accountHint, d.referenceHash)
        // Two channels can be a day and a half apart. In one channel only a quick repeat is suspicious: buying the same thing twice is normal.
        val twin = drafts.filter { it.id != d.id && it.direction != null && it.kind != AlertKind.BALANCE }.filter { (it.amountMinor == d.amountMinor && d.amountMinor != null || (it.amountMinor == null) != (d.amountMinor == null) && Math.abs(it.receivedAt - d.receivedAt) < HOUR / 6 || it.referenceHash != null && it.referenceHash == d.referenceHash) && it.direction == d.direction && (it.accountHint == null || d.accountHint == null || it.accountHint == d.accountHint)
            && (it.referenceHash == null || d.referenceHash == null || it.referenceHash == d.referenceHash) && Math.abs(it.receivedAt - d.receivedAt) < (if (it.source != d.source) 36 * HOUR else HOUR / 6) && (it.receivedAt to it.id).let { (t, i) -> t < d.receivedAt || t == d.receivedAt && i < d.id } }.minByOrNull { Math.abs(it.receivedAt - d.receivedAt) }
        val pair = others.filter { it.direction != d.direction && Math.abs(it.receivedAt - d.receivedAt) < 48 * HOUR && !(it.accountHint != null && it.accountHint == d.accountHint && it.source == d.source) && d.kind != AlertKind.REFUND && it.kind != AlertKind.REFUND
            && (it.amountMinor == d.amountMinor || (if (d.direction == Direction.DEBIT) d else it).let { out -> val into = if (out === d) it else d; out.amountMinor == into.amountMinor!! + (out.feeMinor ?: -1) }) }.minByOrNull { Math.abs(it.receivedAt - d.receivedAt) }
        val undone = if (d.kind == AlertKind.REFUND && d.referenceHash != null && d.amountMinor != null) dao.undone(d.id, d.referenceHash, d.amountMinor) else null
        d.id to DraftMatch(if (effect == null) emptyList() else (recorded(effect) + (d.feeMinor?.let { f -> recorded(effect - f) }.orEmpty())).distinctBy { it.id }.filter { usual == null || it.accountId == usual }, twin, pair, usual,
            if (d.merchant != null && d.direction != null) dao.usualCategory(d.merchant, d.direction) else null, undone?.takeIf { it.status == DraftStatus.PENDING }, undone?.takeIf { it.status != DraftStatus.PENDING }?.let { dao.entryOf(it.id, it.linkedTo) })
    }

    /** The payment is already in the records, so the alert only points at it. */
    suspend fun link(draftId: String, entryId: String): Boolean = db.withTransaction { db.ledger().entry(entryId)?.takeIf { it.reversesId == null && !db.ledger().isReversed(entryId) }?.let { dao.link(draftId, it.logicalEventId) == 1 } ?: false }
    /** Two alerts about one payment. The one kept takes over anything the other knew. */
    suspend fun merge(draftId: String, into: String): Boolean = db.withTransaction {
        val d = dao.draft(draftId) ?: return@withTransaction false
        if (dao.draft(into)?.status != DraftStatus.PENDING || dao.link(draftId, "draft:$into") != 1) return@withTransaction false
        val kept = dao.draft(into)!!; if (kept.amountMinor == null && d.amountMinor != null && d.direction != null) dao.complete(into, d.amountMinor, d.direction, d.reasons)
        dao.enrich(into, d.merchant, d.accountHint, d.feeMinor, d.balanceMinor, d.balanceType, d.occurredAt); dao.balanceDone(draftId); true
    }
    /** A payment that was taken back before it was recorded: nothing moved in the end, so neither is. */
    suspend fun cancelOut(a: String, b: String): Boolean = db.withTransaction { dao.resolve(a, DraftStatus.IGNORED) + dao.resolve(b, DraftStatus.IGNORED) == 2 }
    suspend fun unlink(draftId: String): Boolean = dao.unlink(draftId) == 1
    suspend fun linkedTo(event: String) = dao.linkedTo(event)
    suspend fun setBalanceAside(d: CaptureDraftEntity) = db.withTransaction { dao.olderBalancesDone(d.source, d.accountHint, d.receivedAt); dao.balanceDone(d.id); if (d.kind == AlertKind.BALANCE) dao.resolve(d.id, DraftStatus.IGNORED) }

    suspend fun ignore(id: String): Boolean = dao.resolve(id, DraftStatus.IGNORED) == 1

    private fun hash(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
