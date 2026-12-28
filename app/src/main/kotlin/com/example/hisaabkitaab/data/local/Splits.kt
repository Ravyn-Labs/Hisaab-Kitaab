package com.example.hisaabkitaab.data.local

import androidx.room.*
import kotlinx.serialization.Serializable

@Entity(
    tableName = "recurring_split_share", primaryKeys = ["recurringId", "receivableId"],
    foreignKeys = [
        ForeignKey(RecurringEntity::class, ["id"], ["recurringId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(AccountEntity::class, ["id"], ["receivableId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("receivableId")],
)
@Serializable
data class RecurringSplitShare(val recurringId: String, val receivableId: String, val minor: Long, val position: Int)

/** Each repayment belongs to one share. Its ledger posting supplies the amount and originating alert. */
@Entity(tableName = "split_repayment", indices = [Index("splitEventId")])
@Serializable
data class SplitRepayment(@PrimaryKey val paymentEventId: String, val splitEventId: String, val receivableId: String)

data class ShareAmount(val receivableId: String, val minor: Long)
data class RememberedShare(val name: String, val minor: Long)
data class RecordedSplitAlert(val draftId: String, val entryId: String, val accountId: String)

@Dao
interface SplitDao {
    @Query("SELECT r.recurringId FROM recurring_occurrence r JOIN recurring i ON i.id = r.recurringId WHERE r.eventId = :eventId AND i.income = 0")
    suspend fun scheduleOf(eventId: String): String?

    @Query("""SELECT a.name, s.minor FROM recurring_split_share s JOIN account a ON a.id = s.receivableId
        WHERE s.recurringId = :id ORDER BY s.position""")
    fun remembered(id: String): kotlinx.coroutines.flow.Flow<List<RememberedShare>>

    @Query("DELETE FROM recurring_split_share WHERE recurringId = :id")
    suspend fun clearRemembered(id: String)

    @Query("SELECT * FROM recurring_split_share")
    suspend fun allRemembered(): List<RecurringSplitShare>

    @Insert suspend fun putRemembered(rows: List<RecurringSplitShare>)

    @Query("SELECT * FROM split_repayment")
    suspend fun allRepayments(): List<SplitRepayment>

    @Query("DELETE FROM split_repayment")
    suspend fun clearRepayments()

    @Insert suspend fun putRepayments(rows: List<SplitRepayment>)

    @Query("SELECT EXISTS (SELECT 1 FROM debt_payment WHERE paymentEventId = :eventId)")
    suspend fun appliedToLoan(eventId: String): Boolean

    @Query("SELECT * FROM split_repayment WHERE paymentEventId = :eventId")
    suspend fun allocation(eventId: String): SplitRepayment?

    @Query("""SELECT d.id AS draftId, e.id AS entryId, deposit.accountId
        FROM entry e JOIN posting claim ON claim.entryId = e.id AND claim.accountId = :receivableId AND claim.signedMinor < 0
        JOIN posting deposit ON deposit.entryId = e.id AND deposit.signedMinor > 0
        JOIN capture_draft d ON (d.status = 'CONFIRMED' AND d.id = e.sourceDraftId)
            OR (d.status = 'LINKED' AND d.linkedTo = e.logicalEventId)
        WHERE e.type = 'LOAN_REPAID_TO_USER' AND e.epochDay >= :since
          AND e.reversesId IS NULL AND NOT EXISTS (SELECT 1 FROM entry r WHERE r.reversesId = e.id)
          AND NOT EXISTS (SELECT 1 FROM split_repayment s WHERE s.paymentEventId = e.logicalEventId)
          AND NOT EXISTS (SELECT 1 FROM debt_payment l WHERE l.paymentEventId = e.logicalEventId)
        ORDER BY d.epochDay DESC, d.receivedAt DESC""")
    suspend fun recordedAlerts(receivableId: String, since: Long): List<RecordedSplitAlert>

    @Query("""SELECT s.receivableId, -SUM(p.signedMinor) AS minor
        FROM split_repayment s JOIN entry e ON e.logicalEventId = s.paymentEventId
        JOIN posting p ON p.entryId = e.id AND p.accountId = s.receivableId
        WHERE s.splitEventId = :eventId AND e.type = 'LOAN_REPAID_TO_USER' AND p.signedMinor < 0
          AND e.reversesId IS NULL AND NOT EXISTS (SELECT 1 FROM entry r WHERE r.reversesId = e.id)
        GROUP BY s.receivableId""")
    suspend fun paid(eventId: String): List<ShareAmount>
}
