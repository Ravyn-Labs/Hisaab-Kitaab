package com.example.hisaabkitaab.data.repository

import androidx.room.withTransaction
import com.example.hisaabkitaab.data.local.*
import com.example.hisaabkitaab.domain.capture.*
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

sealed interface CaptureResult {
    data class Drafted(val id: String) : CaptureResult
    data object AlreadySeen : CaptureResult
    data class Ignored(val reason: IgnoreReason) : CaptureResult
}

class CaptureRepository(private val db: AppDatabase, private val zone: () -> ZoneId = ZoneId::systemDefault) {
    private val dao = db.capture()
    val pending = dao.pending()

    /** [text] is parsed in memory and then dropped; it is neither stored nor logged. [bank] is known only from a trusted sender. */
    suspend fun ingest(source: String, eventKey: String, text: String, at: Long, bank: Bank? = null): CaptureResult {
        val o = when (val r = AlertParser.parse(text, bank, at, zone())) {
            is ParseResult.Ignored -> return CaptureResult.Ignored(r.reason)
            is ParseResult.Candidate -> r.observation
        }
        val fingerprint = hash("$source\u001f$eventKey\u001f${AlertParser.normalize(text)}")
        val reference = o.reference?.let { hash("ref\u001f$it") }
        return db.withTransaction {
            if (dao.seen(fingerprint)) return@withTransaction CaptureResult.AlreadySeen
            val amount = o.amountMinor
            // The same reference, amount and direction from another channel is the same payment.
            if (reference != null && amount != null && o.direction != null && dao.sameReference(reference, amount, o.direction)) return@withTransaction CaptureResult.AlreadySeen
            val day = (o.date ?: Instant.ofEpochMilli(at).atZone(zone()).toLocalDate()).toEpochDay()
            val occurredAt = o.date?.let { d -> o.time?.let { d.atTime(it).atZone(zone()).toInstant().toEpochMilli() } }
            val reasons = o.reasons.toMutableSet()
            if (amount != null && dao.looksDuplicate(amount, reference, at, day, o.direction)) reasons += ReviewReason.POSSIBLE_DUPLICATE
            if (amount != null && o.direction != null && dao.hasOtherHalf(amount, if (o.direction == Direction.DEBIT) Direction.CREDIT else Direction.DEBIT, occurredAt ?: at)) reasons += ReviewReason.OWN_TRANSFER
            val id = UUID.randomUUID().toString()
            dao.insert(CaptureDraftEntity(id, fingerprint, reference, o.bank?.let { "bank:$it" } ?: source, o.direction, amount, o.feeMinor, o.accountHint, o.merchant,
                reasons.joinToString(",") { it.name }, at, day, DraftStatus.PENDING, AlertParser.VERSION,
                o.kind, o.bank, o.partyBank, o.partyHint, o.via, o.balanceMinor, occurredAt))
            CaptureResult.Drafted(id)
        }
    }

    suspend fun ignore(id: String): Boolean = dao.resolve(id, DraftStatus.IGNORED) == 1

    private fun hash(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
