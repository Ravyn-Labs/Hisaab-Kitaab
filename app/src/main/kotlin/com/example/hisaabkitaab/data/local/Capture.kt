package com.example.hisaabkitaab.data.local

import androidx.room.*
import com.example.hisaabkitaab.domain.capture.AlertKind
import com.example.hisaabkitaab.domain.capture.BalanceType
import com.example.hisaabkitaab.domain.capture.Direction
import kotlinx.coroutines.flow.Flow

/** LINKED: the payment was already recorded, by hand or from another alert. COVERED: an opening balance already includes it. */
enum class DraftStatus { PENDING, CONFIRMED, IGNORED, LINKED, COVERED }
enum class Channel { NOTIFICATION, SMS, SHARED }

/** A reviewable observation. The alert text is never stored, only parsed fields and hashes. */
@Entity(tableName = "capture_draft", indices = [Index("fingerprint", unique = true), Index("status"), Index("referenceHash")])
data class CaptureDraftEntity(
    @PrimaryKey val id: String,
    /** Hash of source, notification key, post time and text: identical redelivery maps to one draft. */
    val fingerprint: String,
    val referenceHash: String?,
    val source: String,
    val direction: Direction?,
    val amountMinor: Long?,
    val feeMinor: Long?,
    val accountHint: String?,
    val merchant: String?,
    /** Comma-separated ReviewReason names. */
    val reasons: String,
    val receivedAt: Long,
    val epochDay: Long,
    val status: DraftStatus,
    val parserVersion: Int,
    @ColumnInfo(defaultValue = "PAYMENT") val kind: AlertKind = AlertKind.PAYMENT,
    val balanceMinor: Long? = null,
    val balanceType: BalanceType? = null,
    /** When the message says it happened. Null when it only gives a day, or none. */
    val occurredAt: Long? = null,
    @ColumnInfo(defaultValue = "NOTIFICATION") val channel: Channel = Channel.NOTIFICATION,
    /** The recorded event this turned out to be, or "draft:" and the id of the alert it repeats. */
    val linkedTo: String? = null,
    /** The reported balance was compared with the records, or set aside. */
    @ColumnInfo(defaultValue = "0") val balanceDone: Boolean = false,
    @ColumnInfo(defaultValue = "generic") val template: String = "generic",
    // Preserve parsed metadata from drafts created in Island.
    val bank: String? = null,
    val partyBank: String? = null,
    val partyHint: String? = null,
    val via: String? = null,
) {
    /** What it did to the account, with any fee. */
    val effectMinor: Long? get() = amountMinor?.let { a -> when (direction) { Direction.DEBIT -> -a - (feeMinor ?: 0); Direction.CREDIT -> a - (feeMinor ?: 0); null -> null } }
}

/** An entry that could be the payment an alert is about. */
data class SameEntry(val id: String, val logicalEventId: String, val title: String, val epochDay: Long, val accountId: String, val accountName: String)
/** [later] is what was posted after that moment on the same day. [unsure] is set when some of that day has no time. */
data class BalanceAt(val minor: Long, val later: Long, val unsure: Boolean)

@Dao
interface CaptureDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(d: CaptureDraftEntity): Long
    @Query("SELECT * FROM capture_draft WHERE status = 'PENDING' ORDER BY receivedAt DESC") fun pending(): Flow<List<CaptureDraftEntity>>
    @Query("SELECT * FROM capture_draft WHERE id = :id") suspend fun draft(id: String): CaptureDraftEntity?
    @Query("UPDATE capture_draft SET status = :to WHERE id = :id AND status = 'PENDING'") suspend fun resolve(id: String, to: DraftStatus): Int
    @Query("SELECT EXISTS(SELECT 1 FROM capture_draft WHERE fingerprint = :f)") suspend fun seen(f: String): Boolean
    @Query("SELECT EXISTS(SELECT 1 FROM capture_draft WHERE referenceHash = :r AND amountMinor = :amount AND direction = :d)")
    suspend fun sameReference(r: String, amount: Long, d: Direction): Boolean
    @Query("""SELECT EXISTS(SELECT 1 FROM capture_draft WHERE amountMinor = :amount AND (direction = :direction OR direction IS NULL OR :direction IS NULL) AND status != 'IGNORED'
          AND ABS(receivedAt - :at) < (CASE WHEN source = :source THEN 600000 ELSE 129600000 END) AND (accountHint IS NULL OR :hint IS NULL OR accountHint = :hint)
          AND (referenceHash IS NULL OR :r IS NULL))
        OR EXISTS(SELECT 1 FROM entry e JOIN posting p ON p.entryId = e.id JOIN account a ON a.id = p.accountId
          WHERE ABS(p.signedMinor) = :amount AND a.kind IN ('CASH','BANK','DIGITAL_WALLET','CREDIT_CARD') AND e.epochDay = :day
            AND e.sourceDraftId IS NULL AND e.type != 'OPENING' AND e.reversesId IS NULL
            AND NOT EXISTS (SELECT 1 FROM entry x WHERE x.reversesId = e.id))""")
    suspend fun looksDuplicate(amount: Long, r: String?, at: Long, day: Long, direction: Direction?, source: String, hint: String?): Boolean
    /**
     * The same payment told by another source: amount, direction, account ending and the minute stated in both messages agree.
     * Each source can tell about one payment once, so two real payments in one minute still end as two.
     */
    @Query("""SELECT * FROM capture_draft c WHERE c.amountMinor = :amount AND c.direction = :d AND c.accountHint = :hint AND c.source != :source AND c.kind != 'BALANCE' AND ABS(c.occurredAt - :moment) <= 60000
          AND (c.referenceHash IS NULL OR :r IS NULL) AND (c.linkedTo IS NULL OR c.linkedTo NOT LIKE 'draft:%')
          AND NOT EXISTS (SELECT 1 FROM capture_draft l WHERE l.source = :source AND (l.linkedTo = 'draft:' || c.id OR l.linkedTo = c.linkedTo OR l.linkedTo = (SELECT e.logicalEventId FROM entry e WHERE e.sourceDraftId = c.id LIMIT 1)))
        ORDER BY ABS(c.occurredAt - :moment), c.receivedAt LIMIT 1""")
    suspend fun sameMoment(source: String, amount: Long, d: Direction, hint: String, moment: Long, r: String?): CaptureDraftEntity?
    /** The payment a reversal undoes carries the same reference. */
    @Query("SELECT * FROM capture_draft WHERE referenceHash = :r AND amountMinor = :amount AND direction = 'DEBIT' AND id != :id AND status IN ('PENDING','CONFIRMED','LINKED') ORDER BY receivedAt DESC LIMIT 1") suspend fun undone(id: String, r: String, amount: Long): CaptureDraftEntity?

    /** Another source says a different amount for the same reference. */
    @Query("SELECT EXISTS(SELECT 1 FROM capture_draft WHERE referenceHash = :r AND direction = :d AND amountMinor != :amount AND status != 'IGNORED')") suspend fun disagrees(r: String, amount: Long, d: Direction): Boolean
    /** The user already said no to what looks like this payment, told by another source. */
    @Query("""SELECT EXISTS(SELECT 1 FROM capture_draft WHERE status = 'IGNORED' AND kind != 'BALANCE' AND source != :source AND amountMinor = :amount AND direction = :d AND ABS(receivedAt - :at) < 129600000
          AND (accountHint IS NULL OR :hint IS NULL OR accountHint = :hint) AND (referenceHash IS NULL OR :r IS NULL))""")
    suspend fun ignoredBefore(source: String, amount: Long, d: Direction, at: Long, hint: String?, r: String?): Boolean
    /** An alert that was cut off before its amount. */
    @Query("SELECT * FROM capture_draft WHERE referenceHash = :r AND amountMinor IS NULL AND status = 'PENDING' AND (direction = :d OR direction IS NULL) LIMIT 1") suspend fun cutOff(r: String, d: Direction): CaptureDraftEntity?
    @Query("UPDATE capture_draft SET amountMinor = :amount, direction = :d, reasons = :reasons WHERE id = :id AND status = 'PENDING' AND amountMinor IS NULL") suspend fun complete(id: String, amount: Long, d: Direction, reasons: String): Int

    @Query("SELECT * FROM capture_draft WHERE referenceHash = :r AND amountMinor = :amount AND direction = :d LIMIT 1") suspend fun byReference(r: String, amount: Long, d: Direction): CaptureDraftEntity?
    /** Fills in what an alert from another channel adds. Nothing already known is replaced, except that an SMS ([lead]) names the shop better than an app does. */
    @Query("""UPDATE capture_draft SET merchant = CASE WHEN :lead AND :merchant IS NOT NULL THEN :merchant ELSE COALESCE(merchant, :merchant) END, accountHint = COALESCE(accountHint, :hint), feeMinor = COALESCE(feeMinor, :fee),
          balanceType = CASE WHEN balanceMinor IS NULL THEN :type ELSE balanceType END, balanceMinor = COALESCE(balanceMinor, :balance), occurredAt = COALESCE(occurredAt, :at), referenceHash = COALESCE(referenceHash, :ref) WHERE id = :id AND status = 'PENDING'""")
    suspend fun enrich(id: String, merchant: String?, hint: String?, fee: Long?, balance: Long?, type: BalanceType?, at: Long?, ref: String? = null, lead: Boolean = false)

    /**
     * Already recorded within two days for the same amount and direction. An entry made from an alert counts only when that alert came
     * from somewhere else or was the other side of a transfer: twice from one source is two purchases, not one.
     */
    @Query("""SELECT e.id AS id, e.logicalEventId AS logicalEventId, CASE WHEN e.title != '' THEN e.title ELSE COALESCE((SELECT c.name FROM posting q JOIN category c ON c.id = q.categoryId WHERE q.entryId = e.id LIMIT 1), '') END AS title,
          e.epochDay AS epochDay, a.id AS accountId, a.name AS accountName
        FROM entry e JOIN posting p ON p.entryId = e.id JOIN account a ON a.id = p.accountId
        WHERE p.signedMinor = :signed AND a.kind IN ('CASH','BANK','DIGITAL_WALLET','CREDIT_CARD') AND e.epochDay BETWEEN :day - 2 AND :day + 2
          AND (e.sourceDraftId IS NULL OR EXISTS (SELECT 1 FROM capture_draft s WHERE s.id = e.sourceDraftId AND (s.source != :source OR s.direction != :direction) AND ABS(s.receivedAt - :at) < 172800000
            AND (s.direction != :direction OR ((s.accountHint IS NULL OR :hint IS NULL OR s.accountHint = :hint) AND (s.referenceHash IS NULL OR :r IS NULL OR s.referenceHash = :r)))))
          AND e.type NOT IN ('OPENING','ADJUSTMENT') AND e.reversesId IS NULL AND NOT EXISTS (SELECT 1 FROM entry x WHERE x.reversesId = e.id)
          AND NOT EXISTS (SELECT 1 FROM capture_draft d WHERE d.linkedTo = e.logicalEventId AND d.source = :source AND d.direction = :direction)
        ORDER BY ABS(e.epochDay - :day), e.createdAt DESC LIMIT 3""")
    suspend fun sameEntries(signed: Long, day: Long, source: String, direction: Direction?, at: Long, hint: String?, r: String?): List<SameEntry>

    @Query("UPDATE capture_draft SET status = :to, linkedTo = :link WHERE id = :id AND status = 'PENDING'") suspend fun link(id: String, link: String, to: DraftStatus = DraftStatus.LINKED): Int
    @Query("UPDATE capture_draft SET status = 'PENDING', linkedTo = NULL WHERE id = :id AND status = 'LINKED'") suspend fun unlink(id: String): Int
    @Query("SELECT logicalEventId FROM entry WHERE sourceDraftId = :id AND reversesId IS NULL ORDER BY createdAt DESC LIMIT 1") suspend fun eventOf(id: String): String?
    @Query("SELECT id FROM entry e WHERE (e.sourceDraftId = :id OR e.logicalEventId = :event) AND e.reversesId IS NULL AND NOT EXISTS (SELECT 1 FROM entry x WHERE x.reversesId = e.id) ORDER BY e.createdAt DESC LIMIT 1") suspend fun entryOf(id: String, event: String?): String?
    @Query("SELECT * FROM capture_draft WHERE status = 'LINKED' AND linkedTo = :event") suspend fun linkedTo(event: String): List<CaptureDraftEntity>
    @Query("UPDATE capture_draft SET balanceDone = 1 WHERE id = :id") suspend fun balanceDone(id: String)
    /** Older figures for the same account say nothing once a newer one has been dealt with. */
    @Query("UPDATE capture_draft SET balanceDone = 1 WHERE source = :source AND accountHint IS :hint AND receivedAt <= :at") suspend fun olderBalancesDone(source: String, hint: String?, at: Long)
    @Query("UPDATE capture_draft SET status = 'IGNORED' WHERE kind = 'BALANCE' AND status = 'PENDING' AND source = :source AND accountHint IS :hint AND receivedAt <= :at AND id != :keep") suspend fun replaceBalances(source: String, hint: String?, at: Long, keep: String)
    @Query("UPDATE capture_draft SET status = 'COVERED', balanceDone = 1 WHERE status = 'PENDING' AND source = :source AND accountHint IS :hint AND receivedAt <= :at") suspend fun cover(source: String, hint: String?, at: Long): Int
    @Query("SELECT COUNT(*) FROM capture_draft WHERE status = 'PENDING' AND kind != 'BALANCE' AND source = :source AND accountHint IS :hint AND receivedAt <= :at AND id != :id") suspend fun alsoCovered(source: String, hint: String?, at: Long, id: String): Int

    /** Reported balances nobody has looked at yet, newest first. A payment's own balance waits until the payment is recorded. */
    @Query("SELECT * FROM capture_draft WHERE balanceMinor IS NOT NULL AND balanceDone = 0 AND status != 'IGNORED' AND status != 'COVERED' ORDER BY receivedAt DESC LIMIT 100") fun balances(): Flow<List<CaptureDraftEntity>>
    @Query("""SELECT p.accountId FROM entry e JOIN posting p ON p.entryId = e.id JOIN account a ON a.id = p.accountId WHERE (e.sourceDraftId = :id OR e.logicalEventId = :event)
          AND a.kind IN ('CASH','BANK','DIGITAL_WALLET','CREDIT_CARD') AND e.reversesId IS NULL ORDER BY p.position LIMIT 1""")
    suspend fun accountOf(id: String, event: String?): String?
    /** The account that alerts with this source and ending were last recorded against. An alert joined to the one that was recorded counts too. */
    @Query("""SELECT p.accountId FROM capture_draft d JOIN entry e ON e.sourceDraftId = d.id OR (d.linkedTo LIKE 'draft:%' AND e.sourceDraftId = substr(d.linkedTo, 7)) JOIN posting p ON p.entryId = e.id JOIN account a ON a.id = p.accountId
        WHERE d.source = :source AND d.accountHint = :hint AND a.archived = 0 AND a.kind IN ('CASH','BANK','DIGITAL_WALLET','CREDIT_CARD') AND p.signedMinor = (CASE d.direction WHEN 'DEBIT' THEN -1 ELSE 1 END) * d.amountMinor
        ORDER BY d.receivedAt DESC LIMIT 1""")
    suspend fun usualAccount(source: String, hint: String): String?

    /** What the user chose the last time this name was confirmed. */
    @Query("""SELECT p.categoryId FROM capture_draft d JOIN entry e ON e.sourceDraftId = d.id JOIN posting p ON p.entryId = e.id JOIN category c ON c.id = p.categoryId
        WHERE d.merchant = :merchant COLLATE NOCASE AND d.direction = :direction AND e.type IN ('EXPENSE','INCOME') AND c.archived = 0 AND e.reversesId IS NULL AND NOT EXISTS (SELECT 1 FROM entry x WHERE x.reversesId = e.id)
        ORDER BY e.createdAt DESC LIMIT 1""")
    suspend fun usualCategory(merchant: String, direction: Direction): String?

    @Query("""SELECT COALESCE(SUM(CASE WHEN e.epochDay < :day OR e.occurredAt IS NULL OR e.occurredAt <= :at THEN p.signedMinor ELSE 0 END), 0) AS minor,
          COALESCE(SUM(CASE WHEN e.epochDay = :day AND e.occurredAt > :at THEN p.signedMinor ELSE 0 END), 0) AS later,
          COALESCE(MAX(CASE WHEN e.epochDay = :day AND e.occurredAt IS NULL AND e.type != 'OPENING' THEN 1 ELSE 0 END), 0) AS unsure
        FROM posting p JOIN entry e ON e.id = p.entryId WHERE p.accountId = :account AND e.epochDay <= :day""")
    suspend fun balanceAt(account: String, day: Long, at: Long): BalanceAt
    /** Entries that would explain a difference if they were a mistake: recorded twice, or in the wrong account. */
    @Query("""SELECT e.id AS id, e.logicalEventId AS logicalEventId, e.title AS title, e.epochDay AS epochDay, a.id AS accountId, a.name AS accountName FROM entry e JOIN posting p ON p.entryId = e.id JOIN account a ON a.id = p.accountId
        WHERE p.accountId = :account AND p.signedMinor = :signed AND e.epochDay BETWEEN :day - 31 AND :day AND e.type != 'OPENING' AND e.reversesId IS NULL AND NOT EXISTS (SELECT 1 FROM entry x WHERE x.reversesId = e.id)
        ORDER BY e.epochDay DESC LIMIT 3""")
    suspend fun couldExplain(account: String, signed: Long, day: Long): List<SameEntry>
}
