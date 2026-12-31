package com.example.hisaabkitaab.domain.capture

import com.example.hisaabkitaab.core.money.Money
import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

enum class Direction { DEBIT, CREDIT }
enum class IgnoreReason { OTP, FAILED, PENDING, REQUEST, MARKETING, NO_AMOUNT }
enum class ReviewReason { UNVERIFIED_FORMAT, SEVERAL_AMOUNTS, UNREADABLE_AMOUNT, OTHER_CURRENCY, UNCLEAR_DIRECTION, REFUND_OR_REVERSAL, POSSIBLE_DUPLICATE, UNCLEAR_DATE, SOURCES_DISAGREE, IGNORED_BEFORE }
/** What the alert seems to be about. Only a hint for the form that opens; the user still decides. */
enum class AlertKind { PAYMENT, ATM, TRANSFER, SALARY, REFUND, FEE, CARD_BILL, BROKER, BALANCE }
/** A figure the bank reported about an account. Only the first three say what is in it. */
enum class BalanceType { LEDGER, CURRENT, AVAILABLE, OUTSTANDING, AVAILABLE_CREDIT, UNKNOWN;
    /** The bank's own statement of what it holds. Available money may be less because of holds. */
    val isBooked get() = this == LEDGER || this == CURRENT || this == OUTSTANDING }

/** Everything kept from an alert. The message text itself is never part of a result. */
data class Observation(
    val amountMinor: Long?, val direction: Direction?, val accountHint: String?, val reference: String?,
    val merchant: String?, val feeMinor: Long?, val reasons: Set<ReviewReason>,
    val kind: AlertKind = AlertKind.PAYMENT, val balanceMinor: Long? = null, val balanceType: BalanceType? = null,
    /** When it happened according to the message. The time is only known when the message gives one. */
    val date: LocalDate? = null, val time: LocalTime? = null, val template: String = "generic",
)
sealed interface ParseResult {
    data class Candidate(val observation: Observation) : ParseResult
    /** Says what an account holds and nothing else. Never income. */
    data class Balance(val observation: Observation) : ParseResult
    data class Ignored(val reason: IgnoreReason) : ParseResult
}

/**
 * Reads one alert with tested templates first and careful general rules after them. Only one bank has been observed, so
 * every result carries UNVERIFIED_FORMAT and needs review. Patterns are linear and input is bounded.
 */
object AlertParser {
    const val VERSION = 6
    const val MAX = 4000
    private val I = RegexOption.IGNORE_CASE

    // A warning tells the reader to keep something secret. It is set aside only when it holds no digits, because
    // "123456 is your OTP, do not share it" is a code and must be thrown away whole.
    private val WARNING = Regex("""\b(?:never|do not|don'?t|please do not|kindly do not|avoid)\b[^.!?\d]{0,60}\b(?:share|disclose|reveal|tell|give|provide)\b[^.!?\d]{0,160}(?:[.!?]|$)|\b(?:bank|we|staff|officials?|representatives?)\b[^.!?\d]{0,40}\b(?:never|not)\b[^.!?\d]{0,20}\bask\b[^.!?\d]{0,120}(?:[.!?]|$)""", I)
    private val COMPLAINT = Regex("""\b(?:your )?(?:complaint|dispute|query|feedback)\b[^.!?\d]{0,40}\bwill be\b[^.!?\d]{0,80}(?:[.!?]|$)""", I)
    private val OTP = Regex("""\b(otp|one[- ]?time|verification code|security code|authenti[a-z]* code|passcode|password|login code|log ?in|activation code)\b|\b(?:t?pin|code)\b[ :]{0,3}(?:is )?\d{4,8}\b""", I)
    private val FAILED = Regex("""\b(declined|failed|unsuccessful|cancell?ed|expired|insufficient|could not be|not (?:been )?(?:processed|completed)|rejected)\b""", I)
    private val PENDING = Regex("""\b(pending|authori[sz]ation (?:request|required|hold)|awaiting|on hold|being processed|in process|(?:will|shall|to) be (?:debited|credited|charged|deducted|processed|transferred|paid|refunded|reversed|settled)|scheduled|order (?:placed|received))\b""", I)
    private val REQUEST = Regex("""\b(?:has|have) requested\b|\b(?:payment|money|fund) request\b|\brequest(?:ed|ing)? (?:a )?(?:payment|money)\b|\brequest to pay\b|\bpay (?:now|by|before)\b|\b(?:bill|invoice)\b.{0,60}\b(?:due|generated|payable)\b|\bdue (?:on|date|by)\b|\bminimum (?:amount |payment )?due\b""", I)
    private const val WALLET_MESSAGE = """(?:sent you|you sent|you(?:['’]ve| have)? (?:received|got))"""
    private val WALLET_REQUEST = Regex(
        """\b(?:bill[ -]?split|split bill|funds|collect) request\b|\basked you to (?:pay|send|split)\b|\brequested ¤|""" +
            """\b$WALLET_MESSAGE (?:an? |the |their )?(?:¤ )?(?:(?:bill[ -]?split|payment|money) )?(?:request|reminder|invoice|invitation|invite|payment link)\b""", I)
    private val WALLET_PROMO = Regex(
        """\b$WALLET_MESSAGE (?:an? )?(?:free )?(?:¤ )?(?:voucher|coupon|offer|discount|off)\b""", I)
    private val NOT_SETTLED = Regex("""\b(?:not|never|hasn['’]t|haven['’]t) (?:yet )?(?:paid|sent|transferred|received) (?:you\b|their share\b|your share\b|rs\b|pkr\b)""", I)
    private val REFUND = Regex("""\b(refund(ed)?|revers(ed|al))\b""", I)
    private val MARKETING = Regex("""\b(offers?|discount|win|voucher|promo|apply now|up ?to|% off|cashback)\b""", I)
    private val DEBIT = Regex("""\b(debited|debit|paid|sent|purchased?|withdrawn|withdrawal|spent|charged|deducted|payment of|transferred to|transferred from your|transaction of)\b""", I)
    private val CREDIT = Regex("""\b(credited|credit|received|deposited)\b""", I)
    /** The account's own side of a sentence that names both, such as "debited from your account and credited to Ali". */
    private val OWN = Regex("""\b(?:your|ur)\b[^.;\d]{0,40}?(?:a/?c|account|card|wallet)?[^.;]{0,30}?\b(debited|credited|charged)\b|\b(debited|credited|transferred|sent|received)\b[^.;]{0,12}?\b(from|to|in|into)\b (?:your|ur)\b""", I)
    private val AMOUNT = Regex("""(?<![\p{L}\d])(PKR|Rs\.?|₨|USD|EUR|GBP|AED|SAR|[$€£])(?: ?:)? ?([\d][\d,.]{0,20})|(?<![\d.,])([\d][\d,.]{0,20}) ?(PKR|Rs\.?|USD|EUR|GBP|AED|SAR)(?![\p{L}\d])""", I)
    // Match the role of "you" before falling back to isolated words like "paid" in a title.
    private val TO_USER = Regex(
        """\b(?:sent|paid|transferred|returned|repaid) (?:back )?you\b|""" +
            """\b(?:sent|paid|transferred|returned) (?:back )?(?:(?:their |his |her )?(?:bill split )?share of )?(?:¤ )?(?:back )?to (?:you|your (?:\p{L}+ )?(?:wallet|account|a/?c))\b|""" +
            """\byou(?:['’]ve| have)? (?:just )?(?:(?:were|got) paid\b|(?:received|got) (?:a payment of )?¤)""", I)
    private val FROM_USER = Regex("""\byou(?:['’]ve| have)? (?:just |successfully )?(?:sent|paid|transferred|repaid|spent|returned)\b""", I)
    private val LIMIT = Regex("""\b(?:avl|avail(?:able)?)\.? ?(?:credit )?(?:limit|lmt)\b|\bavailable credit\b""", I)
    private val PLAIN_LIMIT = Regex("""\b(?:credit |total |daily |card )?(?:limit|lmt)\b""", I)
    private val OWED = Regex("""\b(?:outstanding|total due|amount due|statement balance|payable)\b""", I)
    private val AVAILABLE = Regex("""\b(?:avl|avail(?:able)?)\.?(?: (?:bal(?:ance)?|amount|funds?))?\b""", I)
    private val BOOKED = Regex("""\b(?:ledger|closing|book) (?:bal|balance)\b""", I)
    private val CURRENT = Regex("""\b(?:(?:current|new|remaining|updated|a/?c|account|wallet) )?(?:bal|balance)\b""", I)
    private val FEE = Regex("""\b(fee|fees|charges?|tax|fed|wht|gst|excise|commission)\b[^\d]{0,12}$""", I)
    private val FEE_AFTER = Regex("""^ ?(?:as |of |in )?(?:service |bank |transaction |atm )?(fee|fees|charges|tax|fed|wht)\b""", I)
    private val HINT = Regex("""(?:[*xX•]{2,} ?|\bending (?:in |with )?|\ba/?c(?: no\.?)?[ :#-]{1,3}(?:[*xX•]+ ?)?)(\d{3,4})(?!\d)""", I)
    /** The account the message is about, which stands after "from", "to" or "in". The other party's account stands in brackets or after a name. */
    private val OWN_ACCOUNT = Regex("""\b(?:from|to|in|into)\b( (?:your|ur|my)\b(?: (?!(?:from|to|in|into|by|at|of|and|via)\b)\p{L}{2,12}){0,3})? (?:a/?c|acc(?:oun)?t|card|wallet)\b[ :#.-]{0,3}(?:no\.?[ :]{0,2})?(?:\d{0,6}[*xX•]{2,}[ -]?|\d{4,20}?)?(\d{3,4})(?![\d*xX])""", I)
    /** A price, a plan or an offer rather than something that happened. */
    private val OFFER = Regex("""(?:/|\bper )(?:day|week|month|min|minute|sec|sms|call|transaction)\b|\+ ?tax\b|\*\d{2,4}(?:\*\d+)*#|\bdial\b|\bunsolicited\b|\bsubscri(?:be|ption)\b|\bapply\b|\bchance to win\b|\bloans?\b|\bmaximum\b|\bonly on\b|\breply with\b|\bcharges? (?:rs|pkr)\b|\bdownload\b""", I)
    private val REFERENCE = Regex("""\b(?:ref|reference|txn|trx|tid|stan|rrn|transaction)\b[ .:#-]{0,3}(?:(?:no|id|number)\b[ .:#-]{0,3})?([A-Z0-9-]{4,30})""", I)
    private val MERCHANT = Regex("""\b(?:at|@) (\p{Lu}[\p{L}\p{N}&'./>_ -]{1,40}?)(?= on | via | from | using | with | dated | for card | internet purchase| [Rr]ef| [Aa]t |[.](?: |$)|[,;*(]| [*(]|$)""")
    /** Where cash was taken out, or what a debit was for: "withdrawn from Example Branch from A/C", "debited for EXAMPLE BILL from your A/C". */
    private val PLACE = Regex("""\b(?:withdrawn (?:from|at)|(?:debited|credited|charged) (?:for|as|towards|at)) (?!your|ur|a/?c|account|wallet|card)([\p{L}\p{N}][\p{L}\p{N}&'./ -]{1,50}?)(?= from (?:your |a/?c)| (?:in|to|into) (?:your |a/?c)| for card | internet purchase| via | using | with | on | at \d|[,;*(]|[.](?: |$)|$)""", I)
    private val CASH_IN = Regex("""\bcash deposit(?:ed)?\b""", I)
    private val PUT_BACK = Regex("""\brevers(?:ed|al)\b[^.;]{0,30}?\b(?:in|into|to) (?:your|ur|a/?c|account)\b""", I)
    private val FOR_A_FEE = Regex("""\b(?:debited|charged|deducted)\b(?: (?:for|as|towards|against))?[^.;(]{0,50}\b(?:fee|fees|charges|fed|tax|duty|wht|gst)\b[^.;(]{0,20} from\b""", I)
    private val PARTY = Regex("""\b(?:sent|paid|transferred|transfer|received|credited)\b(?:[^.;]|(?<=\d)\.(?=\d)){0,50}?\b(?:to|from|by) (?!your|ur|a/?c|account|wallet|card|bank)(\p{Lu}[\p{L}.' -]{1,40}?)(?= on | via | in | into | from | to | through | using | with | as | dated | [Rr]ef| A/?C\b| \p{L}{0,4}\d| \p{L}+-[\p{L}\d]*\d|[.](?: |$)|[,;*(]| [*(\d]|$)""")
    private val DATE = Regex("""(?<![\d/.-])(\d{4})-(\d{1,2})-(\d{1,2})(?!\d)|(?<![\d/.-])(\d{1,2})([/.-])(\d{1,2})\5(\d{4}|\d{2})(?!\d)|(?<![\d/.-])(\d{1,2})[ -]?(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*[ ,'-]{0,2}(\d{4}|\d{2})?(?!\d)|\b(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]* (\d{1,2}),? (\d{4})\b""", I)
    private val TIME = Regex("""(?<![\d:.,])([01]?\d|2[0-3]):([0-5]\d)(?::[0-5]\d)?(?: ?([ap])\.?m\b\.?)?(?![\d:])""", I)
    private val TAIL = Regex("""(?: -)?(?: \p{L}+-[\p{L}\d]*\d[\p{L}\d]*| [\d-]{5,}| a/?c)+$""", I)
    /** What may stand between a person's name and the digits of their account: "(MBL AC ", " A/C no. ". */
    private val THEIRS = Regex("""[ (,-]{0,3}(?:\p{L}{2,12} ){0,2}(?:a/?c|acc(?:oun)?t)?(?: no\.?)?[ :#(.-]{0,3}""", I)
    private val TRACE = Regex("""\b(?:tid|txn|trx|ref|reference|rrn|stan)\b""", I)
    private val LOCAL = setOf("PKR", "RS", "RS.", "₨")
    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    fun normalize(raw: String): String = Normalizer.normalize(raw.take(MAX), Normalizer.Form.NFKC)
        .map { if (it.isISOControl() || it.isWhitespace()) ' ' else if (Character.getType(it) == Character.FORMAT.toInt()) ' ' else it }.joinToString("").replace(Regex(" {2,}"), " ").trim()

    fun parse(raw: String, receivedAt: Long? = null, zone: ZoneId = ZoneId.systemDefault()): ParseResult {
        val received = receivedAt?.let { Instant.ofEpochMilli(it).atZone(zone) }
        val whole = normalize(raw)
        val text = whole.replace(WARNING, " ").replace(COMPLAINT, " ").replace(Regex(" {2,}"), " ").trim()
        if (OTP.containsMatchIn(text)) return ParseResult.Ignored(IgnoreReason.OTP)
        val refund = REFUND.containsMatchIn(text)
        if (FAILED.containsMatchIn(text) && !refund) return ParseResult.Ignored(IgnoreReason.FAILED)
        if (PENDING.containsMatchIn(text)) return ParseResult.Ignored(IgnoreReason.PENDING)
        if (NOT_SETTLED.containsMatchIn(text)) return ParseResult.Ignored(IgnoreReason.PENDING)
        // Treat each currency and amount as a unit, including punctuation in Rs. and decimals.
        val phrasing = AMOUNT.replace(text, "¤")
        if (REQUEST.containsMatchIn(text) || WALLET_REQUEST.containsMatchIn(phrasing)) return ParseResult.Ignored(IgnoreReason.REQUEST)
        if (WALLET_PROMO.containsMatchIn(phrasing)) return ParseResult.Ignored(IgnoreReason.MARKETING)
        val (date, unclearDate) = date(text, received?.toLocalDate())
        val time = time(text)

        AlertTemplates.match(raw)?.let { t ->
            val value = (Money.parse(t.amount.replace("/-", "")) as? Money.ParseResult.Ok)?.minor
            if (value != null) return ParseResult.Candidate(Observation(value, t.direction, t.hint, reference(text), t.party, t.fee?.let { (Money.parse(it) as? Money.ParseResult.Ok)?.minor },
                buildSet { add(ReviewReason.UNVERIFIED_FORMAT); if (unclearDate) add(ReviewReason.UNCLEAR_DATE); if (refund) add(ReviewReason.REFUND_OR_REVERSAL) },
                kind(text, t.direction, refund), t.balance?.let { (Money.parseSigned(it) as? Money.ParseResult.Ok)?.minor }, t.balance?.let { t.balanceType }, date, time, t.id))
        }

        val main = LinkedHashSet<Long>()
        var fee: Long? = null
        val balances = ArrayList<Pair<BalanceType, Long?>>()
        var limit = false; var foreign = false; var unreadable = false
        var previousEnd = 0
        for (m in AMOUNT.findAll(text)) {
            val context = text.substring(maxOf(previousEnd, m.range.first - 52), m.range.first).substringAfterLast(';').let { c -> c.substring(Regex("""\. """).findAll(c).lastOrNull()?.range?.last ?: 0) }
            val after = text.substring(m.range.last + 1, minOf(text.length, m.range.last + 30))
            previousEnd = m.range.last + 1
            val currency = (m.groupValues[1] + m.groupValues[4]).uppercase()
            val number = (m.groupValues[2] + m.groupValues[3]).trimEnd('.', ',')
            val cutOff = text.getOrNull(previousEnd)?.isDigit() == true || text.startsWith("…", previousEnd) || text.startsWith("*", previousEnd) || m.value.endsWith("..")
            // Context still identifies a fee or balance when the figure itself is unusable.
            val value = if (cutOff || currency !in LOCAL) null else (Money.parseSigned(number) as? Money.ParseResult.Ok)?.minor
            when {
                LIMIT.containsMatchIn(context) -> balances += BalanceType.AVAILABLE_CREDIT to value
                PLAIN_LIMIT.containsMatchIn(context) -> limit = true
                OWED.containsMatchIn(context) -> balances += BalanceType.OUTSTANDING to value
                BOOKED.containsMatchIn(context) -> balances += BalanceType.LEDGER to value
                AVAILABLE.containsMatchIn(context) -> balances += BalanceType.AVAILABLE to value
                CURRENT.containsMatchIn(context) -> balances += (if (Regex("""\b(current|new|remaining|updated)\b""", I).containsMatchIn(context)) BalanceType.CURRENT else BalanceType.UNKNOWN) to value
                FEE.containsMatchIn(context) || FEE_AFTER.containsMatchIn(after) -> if (value != null && value > 0) fee = (fee ?: 0) + value
                currency !in LOCAL -> foreign = true
                value == null || value == 0L -> unreadable = true
                else -> main += value
            }
        }
        // Two different figures of the same kind mean the wrong one could be picked, so neither is offered.
        val balance = balances.filter { it.second != null }.minByOrNull { it.first.ordinal }?.takeIf { b -> balances.filter { it.first == b.first }.map { it.second }.distinct().size == 1 }
        val hint = account(text)
        val base = buildSet { add(ReviewReason.UNVERIFIED_FORMAT); if (unclearDate) add(ReviewReason.UNCLEAR_DATE) }
        if (main.isEmpty() && !foreign && !unreadable) {
            // A fee on its own is a payment to the bank.
            val only = fee
            if (only != null && DEBIT.containsMatchIn(text)) return ParseResult.Candidate(Observation(only, Direction.DEBIT, hint, reference(text), null, null, base, AlertKind.FEE, balance?.second, balance?.first, date, time))
            if (balance != null) return ParseResult.Balance(Observation(null, null, hint, null, null, null, base, AlertKind.BALANCE, balance.second, balance.first, date, time))
            return ParseResult.Ignored(IgnoreReason.NO_AMOUNT)
        }

        val words = text.replace(Regex("(credit|debit) (card|alert|advice)", I), "$2")
        val own = OWN.findAll(words).map { m ->
            val verb = (m.groupValues[1] + m.groupValues[2]).lowercase(); val way = m.groupValues[3].lowercase()
            when { verb == "debited" || verb == "charged" -> Direction.DEBIT; verb == "credited" || verb == "received" -> Direction.CREDIT; way == "from" -> Direction.DEBIT; else -> Direction.CREDIT }
        }.toMutableSet()
        if (TO_USER.containsMatchIn(phrasing)) own += Direction.CREDIT
        if (FROM_USER.containsMatchIn(phrasing)) own += Direction.DEBIT
        val debit = DEBIT.containsMatchIn(words); val credit = CREDIT.containsMatchIn(words)
        val direction = when {
            PUT_BACK.containsMatchIn(text) || CASH_IN.containsMatchIn(text) && !debit -> Direction.CREDIT
            own.isNotEmpty() -> own.singleOrNull()
            debit && !credit -> Direction.DEBIT
            credit && !debit -> Direction.CREDIT
            else -> null
        }
        if (direction == null && !refund && MARKETING.containsMatchIn(text)) return ParseResult.Ignored(IgnoreReason.MARKETING)
        // Something that happened names an account, a reference or what is left. An offer names a price. Without either sign there is nothing to record.
        val traced = hint != null || balance != null || TRACE.containsMatchIn(text) && reference(text) != null
        if (!traced && !refund && (OFFER.containsMatchIn(text) || own.isEmpty() && !DEBIT.containsMatchIn(text) && !CREDIT.containsMatchIn(text) && !foreign)) return ParseResult.Ignored(IgnoreReason.MARKETING)

        val reasons = LinkedHashSet(base)
        if (main.size > 1) reasons += ReviewReason.SEVERAL_AMOUNTS
        if (unreadable) reasons += ReviewReason.UNREADABLE_AMOUNT
        if (foreign) reasons += ReviewReason.OTHER_CURRENCY
        if (direction == null) reasons += ReviewReason.UNCLEAR_DIRECTION
        if (refund) reasons += ReviewReason.REFUND_OR_REVERSAL
        return ParseResult.Candidate(Observation(
            // Any doubt about the amount leaves it blank for the user rather than guessing.
            amountMinor = main.singleOrNull()?.takeIf { !foreign && !unreadable }, direction = direction, accountHint = hint, reference = reference(text),
            merchant = (PLACE.find(text) ?: MERCHANT.find(text) ?: PARTY.find(text))?.groupValues?.get(1)?.let(::tidy), feeMinor = fee, reasons = reasons, kind = kind(text, direction, refund),
            balanceMinor = balance?.second, balanceType = balance?.first, date = date, time = time,
        ))
    }

    /** The last digits of the user's own account. A message that names two and does not say whose they are gives none. */
    private fun account(text: String): String? {
        val found = OWN_ACCOUNT.findAll(text).toList(); val mine = found.filter { it.groupValues[1].isNotEmpty() }.map { it.groupValues[2] }.distinct()
        return if (mine.isNotEmpty()) mine.singleOrNull() else found.map { it.groupValues[2] }.distinct().let { l -> if (l.isNotEmpty()) return@let l.singleOrNull()
            // Digits right behind the other person's name are that person's account, never the user's.
            val names = PARTY.findAll(text).mapNotNull { it.groups[1]?.range?.last }.toList()
            HINT.findAll(text).filter { h -> names.none { end -> end < h.range.first && THEIRS.matches(text.substring(end + 1, h.range.first)) } }.map { h -> h.groupValues[1] }.distinct().singleOrNull() }
    }

    private fun reference(text: String) = REFERENCE.findAll(text).map { it.groupValues[1].trim('-').uppercase() }.firstOrNull { r -> r.length >= 4 && r.any(Char::isDigit) }

    /** A name often drags the other bank and a piece of its account number behind it. Those are not part of the name and are not kept. */
    private fun tidy(name: String): String? = name.substringBefore(" for card").replace(TAIL, "").trim(' ', '.', '-', '/').take(40).ifEmpty { null }

    private fun kind(text: String, direction: Direction?, refund: Boolean) = when {
        refund -> AlertKind.REFUND
        Regex("""\b(atm|cash withdrawal|cash withdrawn)\b""", I).containsMatchIn(text) && direction != Direction.CREDIT || CASH_IN.containsMatchIn(text) && direction == Direction.CREDIT -> AlertKind.ATM
        FOR_A_FEE.containsMatchIn(text) -> AlertKind.FEE
        Regex("""\b(salary|payroll)\b""", I).containsMatchIn(text) && direction == Direction.CREDIT -> AlertKind.SALARY
        Regex("""\b(brokerage|broker|securities|finqalab|cdc|trading account|ncc?pl)\b""", I).containsMatchIn(text) -> AlertKind.BROKER
        Regex("""\bcredit card (?:bill |payment)|\bpayment (?:received )?(?:for|towards|on) (?:your )?credit card\b""", I).containsMatchIn(text) -> AlertKind.CARD_BILL
        Regex("""\b(raast|ibft|transfer(?:red)?|sent)\b|\breceived from\b""", I).containsMatchIn(text) -> AlertKind.TRANSFER
        else -> AlertKind.PAYMENT
    }

    /** The date in the message, and whether it could be read in two ways. A two-way date is settled only by the day it arrived. */
    private fun date(text: String, received: LocalDate?): Pair<LocalDate?, Boolean> {
        val m = DATE.find(text) ?: return null to false
        val g = m.groupValues
        fun year(s: String) = s.toInt().let { if (it < 100) 2000 + it else it }
        fun of(y: Int, mo: Int, d: Int) = runCatching { LocalDate.of(y, mo, d) }.getOrNull()
        // Something far from when it arrived is an expiry or a due date, not when the money moved.
        fun near(d: LocalDate) = received == null || !d.isAfter(received.plusDays(1)) && d.isAfter(received.minusDays(60))
        if (g[1].isNotEmpty()) return of(g[1].toInt(), g[2].toInt(), g[3].toInt())?.takeIf(::near) to false
        if (g[4].isNotEmpty()) {
            val a = g[4].toInt(); val b = g[6].toInt(); val y = year(g[7])
            val both = listOfNotNull(of(y, b, a), of(y, a, b)).distinct().filter(::near)
            return if (both.size == 1) both[0] to false else if (both.isEmpty()) null to false else null to true
        }
        val month = MONTHS.indexOf((g[9] + g[11]).lowercase()) + 1
        val day = (g[8] + g[12]).toInt()
        val y = (g[10] + g[13]).takeIf { it.isNotEmpty() }?.let(::year) ?: received?.year?.let { ry -> if (of(ry, month, day)?.isAfter(received.plusDays(1)) == true) ry - 1 else ry } ?: return null to false
        return of(y, month, day)?.takeIf(::near) to false
    }

    private fun time(text: String): LocalTime? {
        val m = TIME.findAll(text).toList().singleOrNull() ?: return null
        val h = m.groupValues[1].toInt(); val half = m.groupValues[3].lowercase()
        if (half.isNotEmpty() && h !in 1..12) return null
        return LocalTime.of(when (half) { "p" -> h % 12 + 12; "a" -> h % 12; else -> h }, m.groupValues[2].toInt())
    }
}
