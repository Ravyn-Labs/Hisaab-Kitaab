package com.example.hisaabkitaab.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RewriteQueriesToDropUnusedColumns
import com.example.hisaabkitaab.domain.ledger.AccountKind
import com.example.hisaabkitaab.domain.ledger.EntryType
import kotlinx.coroutines.flow.Flow

data class CategoryUse(val id: String, val at: Long)

data class AccountBalance(
    val id: String, val name: String, val kind: AccountKind, val currency: String,
    val archived: Boolean, val balanceMinor: Long,
    /** The day its starting balance was entered, if it had one. */
    val openedDay: Long? = null,
    /** Dated after today. Not part of [balanceMinor] until its day comes. */
    val laterMinor: Long = 0,
    /** False until a balance was given or anything was recorded, so "not known" is never shown as zero. */
    val known: Boolean = true,
    /** The last digits of the account's own number, where the user started it from a bank's message. */
    val masked: String? = null,
)
data class PeriodTotals(val income: Long, val spending: Long, val inflow: Long, val outflow: Long)
/** What one entry adds to each side of the month. A refund makes [spending] negative. */
data class EntryWeight(val id: String, val income: Long, val spending: Long, val createdAt: Long, val accountId: String?, val categoryId: String?, val title: String, val epochDay: Long)
data class CategoryTotal(val categoryId: String, val name: String, val totalMinor: Long)
data class ActivityRow(
    val id: String, val logicalEventId: String, val type: EntryType, val epochDay: Long, val title: String,
    val source: String, val amountMinor: Long, val accountNames: String?, val categoryName: String?, val notes: String,
    /** Change across the user's own accounts; tells an upward adjustment from a downward one. */
    val ownNet: Long,
    val people: String?,
    /** When it happened, or when it was first written down. Only meaningful through [clock]. */
    val at: Long = 0,
) {
    /** The time of day, when it is really known: from a bank's alert, or because it was typed in on the day itself. Null for a file or an older date. */
    fun clock(zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): java.time.LocalTime? = if (at <= 0 || source.startsWith("import")) null else java.time.Instant.ofEpochMilli(at).atZone(zone).takeIf { it.toLocalDate().toEpochDay() == epochDay }?.toLocalTime()
}

@Dao
interface LedgerDao {
    @Insert suspend fun insertAccount(account: AccountEntity)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun seedAccounts(accounts: List<AccountEntity>)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun seedCategories(categories: List<CategoryEntity>)
    @Insert suspend fun insertEntry(entry: EntryEntity)
    @Insert suspend fun insertPostings(postings: List<PostingEntity>)

    @Query("""SELECT * FROM entry e WHERE e.logicalEventId = :eventId AND e.reversesId IS NULL
        AND NOT EXISTS (SELECT 1 FROM entry r WHERE r.reversesId = e.id) ORDER BY e.version DESC LIMIT 1""")
    suspend fun effectiveEntry(eventId: String): EntryEntity?

    @Query("SELECT * FROM account WHERE id = :id") suspend fun account(id: String): AccountEntity?
    @Query("UPDATE account SET archived = :archived WHERE id = :id") suspend fun setArchived(id: String, archived: Boolean): Int
    @Query("SELECT * FROM category WHERE archived = 0 ORDER BY displayOrder, name") fun categories(): Flow<List<CategoryEntity>>
    @Query("SELECT * FROM entry WHERE id = :id") suspend fun entry(id: String): EntryEntity?
    @Query("SELECT * FROM entry WHERE idempotencyKey = :key") suspend fun entryByKey(key: String): EntryEntity?
    @Query("SELECT * FROM posting WHERE entryId = :id ORDER BY position") suspend fun postings(id: String): List<PostingEntity>
    @Query("SELECT EXISTS(SELECT 1 FROM entry WHERE reversesId = :id)") suspend fun isReversed(id: String): Boolean

    /** Money as of [today]. A later entry counts on its own day and not before. */
    @Query("""SELECT a.id, a.name, a.kind, a.currency, a.archived, a.maskedIdentifier AS masked, COALESCE(SUM(CASE WHEN x.epochDay <= :today THEN p.signedMinor ELSE 0 END), 0) AS balanceMinor,
          COALESCE(SUM(CASE WHEN x.epochDay > :today THEN p.signedMinor ELSE 0 END), 0) AS laterMinor,
          (COUNT(p.entryId) > 0 OR EXISTS (SELECT 1 FROM reconciliation r WHERE r.accountId = a.id)) AS known,
          (SELECT MIN(e.epochDay) FROM entry e JOIN posting q ON q.entryId = e.id WHERE q.accountId = a.id AND e.type = 'OPENING') AS openedDay
        FROM account a LEFT JOIN posting p ON p.accountId = a.id LEFT JOIN entry x ON x.id = p.entryId
        WHERE a.kind IN ('CASH','BANK','DIGITAL_WALLET','CREDIT_CARD')
        GROUP BY a.id ORDER BY a.archived, a.createdAt""")
    fun balances(today: Long = java.time.LocalDate.now().toEpochDay()): Flow<List<AccountBalance>>

    /** Every day that still has a transaction. */
    @Query("SELECT DISTINCT epochDay FROM entry e WHERE e.reversesId IS NULL AND NOT EXISTS (SELECT 1 FROM entry r WHERE r.reversesId = e.id)")
    fun activeDays(): Flow<List<Long>>

    /** Mirrors Reports.period: opening/adjustment excluded from flow, reversals cancel their original. */
    @Query("""WITH e AS (
          SELECT en.id, en.type, en.reversesId IS NOT NULL AS rev,
            SUM(CASE WHEN a.kind = 'INCOME' THEN -p.signedMinor ELSE 0 END) AS inc,
            SUM(CASE WHEN a.kind = 'EXPENSE' THEN p.signedMinor ELSE 0 END) AS exp,
            SUM(CASE WHEN a.kind IN ('CASH','BANK','DIGITAL_WALLET') THEN p.signedMinor ELSE 0 END) AS liq
          FROM entry en JOIN posting p ON p.entryId = en.id JOIN account a ON a.id = p.accountId
          WHERE en.epochDay >= :start AND en.epochDay < :end GROUP BY en.id)
        SELECT COALESCE(SUM(inc), 0) AS income, COALESCE(SUM(exp), 0) AS spending,
          COALESCE(SUM(CASE WHEN type IN ('OPENING','ADJUSTMENT') THEN 0
            WHEN rev = 0 AND liq > 0 THEN liq WHEN rev = 1 AND liq < 0 THEN liq ELSE 0 END), 0) AS inflow,
          COALESCE(SUM(CASE WHEN type IN ('OPENING','ADJUSTMENT') THEN 0
            WHEN rev = 0 AND liq < 0 THEN -liq WHEN rev = 1 AND liq > 0 THEN -liq ELSE 0 END), 0) AS outflow
        FROM e""")
    fun periodTotals(start: Long, end: Long): Flow<PeriodTotals>

    /** The account the user last paid from, or was paid into, whatever month it was. */
    @Query("""SELECT p.accountId FROM entry x JOIN posting p ON p.entryId = x.id JOIN account a ON a.id = p.accountId
        WHERE x.type = :type AND x.reversesId IS NULL AND a.archived = 0 AND a.kind IN ('CASH','BANK','DIGITAL_WALLET','CREDIT_CARD') ORDER BY x.createdAt DESC LIMIT 1""")
    fun lastAccount(type: EntryType): Flow<String?>
    /** Openings of an account that still count. */
    @Query("SELECT x.id FROM entry x JOIN posting p ON p.entryId = x.id WHERE p.accountId = :account AND x.type = 'OPENING' AND x.reversesId IS NULL AND NOT EXISTS (SELECT 1 FROM entry y WHERE y.reversesId = x.id)") suspend fun openings(account: String): List<String>
    @Query("SELECT COUNT(*) FROM entry x JOIN posting p ON p.entryId = x.id WHERE p.accountId = :account AND x.type != 'OPENING'") suspend fun usedCount(account: String): Int
    /** When each category was last used. */
    @Query("SELECT p.categoryId AS id, MAX(x.createdAt) AS at FROM posting p JOIN entry x ON x.id = p.entryId WHERE p.categoryId IS NOT NULL AND x.reversesId IS NULL GROUP BY p.categoryId")
    fun categoryUse(): Flow<List<CategoryUse>>

    /** The entries behind [periodTotals], one row each. Reversed entries and their reversals cancel out, so both are left out. */
    @Query("""SELECT en.id AS id, en.createdAt AS createdAt, en.title AS title, en.epochDay AS epochDay,
          SUM(CASE WHEN a.kind = 'INCOME' THEN -p.signedMinor ELSE 0 END) AS income,
          SUM(CASE WHEN a.kind = 'EXPENSE' THEN p.signedMinor ELSE 0 END) AS spending,
          (SELECT q.accountId FROM posting q JOIN account b ON b.id = q.accountId JOIN entry y ON y.id = q.entryId WHERE q.entryId = en.id AND b.kind IN ('CASH','BANK','DIGITAL_WALLET','CREDIT_CARD')
            ORDER BY CASE WHEN y.type IN ('INCOME','REFUND') THEN -q.signedMinor ELSE q.signedMinor END LIMIT 1) AS accountId,
          MAX(p.categoryId) AS categoryId
        FROM entry en JOIN posting p ON p.entryId = en.id JOIN account a ON a.id = p.accountId
        WHERE en.epochDay >= :start AND en.epochDay < :end
          AND en.reversesId IS NULL AND NOT EXISTS (SELECT 1 FROM entry r WHERE r.reversesId = en.id)
        GROUP BY en.id HAVING income != 0 OR spending != 0""")
    fun weights(start: Long, end: Long): Flow<List<EntryWeight>>

    @Query("""SELECT c.id AS categoryId, c.name AS name, SUM(p.signedMinor) AS totalMinor
        FROM posting p JOIN entry en ON en.id = p.entryId JOIN account a ON a.id = p.accountId
        JOIN category c ON c.id = p.categoryId
        WHERE a.kind = 'EXPENSE' AND en.epochDay >= :start AND en.epochDay < :end
        GROUP BY c.id HAVING SUM(p.signedMinor) != 0 ORDER BY totalMinor DESC""")
    fun spendingByCategory(start: Long, end: Long): Flow<List<CategoryTotal>>

    /**
     * Effective events only: reversals and the entries they cancel are left out. A transfer shows its
     * principal; its fee is part of the entry but not of the amount.
     */
    @Query("""SELECT * FROM (SELECT en.id, en.logicalEventId, en.type, en.epochDay, en.title, en.source, en.notes, en.createdAt,
          COALESCE(en.occurredAt, (SELECT MIN(v.createdAt) FROM entry v WHERE v.logicalEventId = en.logicalEventId)) AS at,
          (SELECT SUM(p.signedMinor) FROM posting p JOIN account a ON a.id = p.accountId WHERE p.entryId = en.id AND p.signedMinor > 0
             AND NOT (en.type IN ('TRANSFER','CARD_PAYMENT') AND a.kind = 'EXPENSE')) AS amountMinor,
          (SELECT COALESCE(SUM(p.signedMinor), 0) FROM posting p JOIN account a ON a.id = p.accountId
             WHERE p.entryId = en.id AND a.kind IN ('CASH','BANK','DIGITAL_WALLET','CREDIT_CARD')) AS ownNet,
          (SELECT GROUP_CONCAT(name, ' → ') FROM (SELECT a.name AS name FROM posting p JOIN account a ON a.id = p.accountId
             WHERE p.entryId = en.id AND a.kind IN ('CASH','BANK','DIGITAL_WALLET','CREDIT_CARD','BROKER','TRANSIT')
             GROUP BY a.id ORDER BY MIN(p.signedMinor))) AS accountNames,
          (SELECT GROUP_CONCAT(name, ', ') FROM (SELECT DISTINCT a.name AS name FROM posting p JOIN account a ON a.id = p.accountId
             WHERE p.entryId = en.id AND a.kind IN ('RECEIVABLE','PAYABLE','CUSTODIAL') ORDER BY a.name)) AS people,
          CASE WHEN en.type IN ('TRANSFER','CARD_PAYMENT') THEN NULL ELSE
            (SELECT c.name FROM posting p JOIN category c ON c.id = p.categoryId WHERE p.entryId = en.id LIMIT 1) END AS categoryName
        FROM entry en
        WHERE en.reversesId IS NULL AND NOT EXISTS (SELECT 1 FROM entry r WHERE r.reversesId = en.id)
          AND (:fundId IS NULL OR en.fundId = :fundId)
          AND (:groupId IS NULL OR EXISTS (SELECT 1 FROM event_link l WHERE l.groupId = :groupId AND l.logicalEventId IN (en.logicalEventId, en.refundOfEvent))) AND en.type IN (:types) AND (:from IS NULL OR en.epochDay >= :from) AND (:to IS NULL OR en.epochDay <= :to)
          AND (:accountId IS NULL OR EXISTS (SELECT 1 FROM posting p WHERE p.entryId = en.id AND p.accountId = :accountId))
          AND (:categoryId IS NULL OR EXISTS (SELECT 1 FROM posting p JOIN category c ON c.id = p.categoryId
             WHERE p.entryId = en.id AND (c.id = :categoryId OR c.parentId = :categoryId))))
        WHERE (:min IS NULL OR amountMinor >= :min) AND (:max IS NULL OR amountMinor <= :max)
          AND (:query = '' OR instr(lower(title), lower(:query)) > 0 OR instr(lower(notes), lower(:query)) > 0
            OR instr(lower(accountNames), lower(:query)) > 0 OR instr(lower(categoryName), lower(:query)) > 0
            OR instr(lower(people), lower(:query)) > 0)
        ORDER BY epochDay DESC, at DESC, createdAt DESC, id DESC LIMIT :limit""")
    @RewriteQueriesToDropUnusedColumns
    fun activity(
        query: String, limit: Int, types: List<EntryType> = EntryType.entries, accountId: String? = null, categoryId: String? = null,
        from: Long? = null, to: Long? = null, min: Long? = null, max: Long? = null, fundId: String? = null, groupId: String? = null,
    ): Flow<List<ActivityRow>>
}
