package com.example.hisaabkitaab.domain.capture

import com.example.hisaabkitaab.core.money.Money
import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

enum class Direction { DEBIT, CREDIT }
enum class IgnoreReason { OTP, FAILED, PENDING, REQUEST, BALANCE_ONLY, MARKETING, SUSPICIOUS, NOT_A_PAYMENT, NO_AMOUNT }
enum class ReviewReason { UNVERIFIED_FORMAT, SEVERAL_AMOUNTS, UNREADABLE_AMOUNT, OTHER_CURRENCY, UNCLEAR_DIRECTION, REFUND_OR_REVERSAL, POSSIBLE_DUPLICATE, OWN_TRANSFER }
/** What the money was for, as far as the message says. A hint for the form; the user still decides. */
enum class AlertKind { PAYMENT, PURCHASE, TRANSFER, ATM, BILL, TOPUP, SALARY, PROFIT, DEPOSIT, REFUND, FEE, LOAN, CARD_BILL }

/** Everything kept from an alert. The message text itself is never part of a result. */
data class Observation(
    val amountMinor: Long?, val direction: Direction?,
    /** The last digits of the user's own account or card. */
    val accountHint: String?, val reference: String?,
    /** Who was paid, or who paid. */
    val merchant: String?, val feeMinor: Long?, val reasons: Set<ReviewReason>,
    val kind: AlertKind = AlertKind.PAYMENT,
    /** The user's own bank or wallet, as a [Bank.id]. */
    val bank: String? = null,
    /** The other side's bank or wallet, as a [Bank.id], and the last digits of its account. */
    val partyBank: String? = null, val partyHint: String? = null,
    /** How the money moved: Raast, IBFT, 1Link, QR, Online, ATM or a card machine. */
    val via: String? = null, val balanceMinor: Long? = null,
    /** When the message says it happened. */
    val date: LocalDate? = null, val time: LocalTime? = null,
)
sealed interface ParseResult {
    data class Candidate(val observation: Observation) : ParseResult
    data class Ignored(val reason: IgnoreReason) : ParseResult
}

/**
 * Reads one bank or wallet message on the phone. The rules follow how Pakistani banks and wallets word their messages, but no
 * bank has confirmed them, so every result needs review and any doubt leaves a field blank instead of guessing. Patterns are
 * linear and input is bounded.
 */
object AlertParser {
    const val VERSION = 4
    const val MAX = 1000
    private val I = RegexOption.IGNORE_CASE

    // What is said around a payment but is not about it. A warning is dropped only when it holds no digits, because
    // "123456 is your OTP, do not share it" is a code and must be thrown away whole.
    private val WARNING = Regex("""\b(?:never|do not|don'?t|avoid)\b[^.!?\d]{0,60}\b(?:share|disclose|reveal|tell|give|provide)\b[^.!?\d]{0,160}(?:[.!?]|$)|[^.!?\d]{0,40}\b(?:never|not) (?:\w+ )?ask\b[^.!?\d]{0,120}(?:[.!?]|$)""", I)
    private val HELP = Regex("""\b(?:need help|for (?:help|queries|assistance|details|complaints?|info(?:rmation)?)|helpline|if not (?:done|made|initiated) by you|not you\?)\b[^.!?]{0,80}(?:[.!?]|$)|\bUAN[: ]{0,2}[\d-]{6,16}""", I)

    private val OTP = Regex("""\b(otp|one[- ]?time|on time password|verification code|security code|authenti[a-z]* code|passcode|password|login code|log ?in|activation code)\b|\b(?:[tm]?pin|code)\b[ :]{0,3}(?:is )?\d{4,8}\b""", I)
    private val FAILED = Regex("""\b(declined|failed|unsuccessful|cancell?ed|expired|insufficient|could not be|not (?:been )?(?:processed|completed|successful)|rejected|unable to)\b""", I)
    private val PENDING = Regex("""\b(pending|authori[sz]ation|awaiting|on hold|being processed|in process|(?:will|shall|to) be (?:debited|credited|charged|deducted|processed|transferred|paid|refunded|reversed|settled)|will be|scheduled|order (?:placed|received))\b""", I)
    private val REQUEST = Regex("""\b(?:has|have) requested\b|\b(?:payment|money|fund) request\b|\brequest(?:ed|ing)? (?:a )?(?:payment|money)\b|\brequest to pay\b|\bpay (?:now|by|before)\b|\b(?:bill|invoice)\b.{0,60}\b(?:generated|payable)\b|\b(?:is |are )?due (?:on|date|by)\b|\bminimum (?:amount |payment )?due\b|\boverdue\b|\brepay (?:by|before|now|to)\b""", I)
    private val MARKETING = Regex("""\b(offers?|discount|win|voucher|promo|apply now|up ?to|% off|cashback|eligible|dial \*|t&cs? apply|avail|pre-?approved|instantly)\b""", I)

    // Tricks used on phone users in Pakistan. Real alerts never ask for money back, a call to a mobile number, or a secret.
    private val MOBILE = """(?:\+?92|0)[ -]?3\d{2}[ -]?\d{7}"""
    private val SCAM = listOf(
        Regex("""\b(?:by mistake|mistakenly|wrong(?:ly)? (?:number|sent|account)|g[h]?alt[i]|ghalati)\b""", I),
        Regex("""\b(?:send|return|transfer|wapi?s|bhej)\b[^.!?]{0,30}\b(?:back|wapi?s|it to|karo|karein|kar ?d[eo]|d[eo]in)\b""", I),
        Regex("""\b(?:call|contact|whats ?app|rabta|msg|sms)\b[^.!?]{0,40}$MOBILE|$MOBILE[^.!?]{0,20}\b(?:call|contact|rabta|whats ?app)\b""", I),
        Regex("""\b(?:lottery|lucky draw|prize|inaa?m|jeeto|jeet(?:a|ay)|mubarak|congratulations?|winner|benazir|bisp|ehsaas)\b""", I),
        Regex("""\b(?:account|card|wallet|a/?c|sim)\b[^.!?]{0,20}\b(?:(?:is|has been|have been|will be|was) (?:temporarily |permanently )?(?:blocked|suspended|deactivated|closed)|band ho)\b""", I),
        Regex("""\b(?:send|share|provide|confirm|verify|update|enter)\b[^.!?]{0,30}\b(?:o\.?t\.?p|pin|cvv|cnic|card number|password|biometric)\b""", I),
        Regex("""\b(?:click|claim|verify|update|install|download|tap)\b[^!?]{0,60}(?:https?://|www\.|\b\w{2,15}\.(?:ly|me|xyz|top|click|link)\b)|\b(?:bit\.ly|tinyurl|cutt\.ly|wa\.me)\b""", I),
    )

    private val REFUND = Regex("""\b(refund(?:ed)?|revers(?:ed|al))\b""", I)
    private val DEBIT = Regex("""\b(debited|debit (?:alert|transaction|of)|paid(?! by)|sent(?! by| you\b)|purchased?|withdrawn|withdrawal|withdrew|spent|charged|deducted|used (?:for|at)|payment (?:of|made|to(?! your| ur))|transferred(?! to your)|mobile load)\b""", I)
    private val CREDIT = Regex("""\b(credited|credit (?:alert|transaction|of)|received|deposited|cash deposit|disbursed|sent you|transferred to your|pft dst|profit)\b""", I)
    /** The owner's side of a sentence that names both, such as "debited from your account and credited to Ali". */
    private val OWN = Regex("""\b(?:your|ur)\b[^.;\d]{0,40}?(?:a/?c|account|card|wallet)?[^.;]{0,30}?\b(debited|credited|charged)\b|\b(debited|credited|transferred|sent|received)\b[^.;]{0,12}?\b(from|to|in|into)\b (?:your|ur)\b""", I)

    private val AMOUNT = Regex("""(?<![\p{L}\d])(PKR|Rs\.?|₨|USD|EUR|GBP|AED|SAR|[$€£])[: ]{0,2}([\d][\d,.]{0,20})|(?<![\d.,])([\d][\d,.]{0,20}) ?(PKR|Rs\.?|rupees|USD|EUR|GBP|AED|SAR)(?![\p{L}\d])""", I)
    private val LOCAL = setOf("PKR", "RS", "RS.", "₨", "RUPEES")
    private val BALANCE = Regex("""\b(bal|balance|limit|lmt|available|avl|outstanding|total due)\b""", I)
    private val LIMIT = Regex("""\b(limit|lmt|outstanding|due)\b""", I)
    private val FEE = Regex("""\b(fee|fees|charges?|tax|fed|wht|gst|excise|commission)\b[^\d;]{0,30}$""", I)
    private val FEE_AFTER = Regex("""^ ?(?:as |of |in )?(?:service |bank |transaction |atm )?(fee|fees|charges|tax|fed|wht)\b(?! ?[:.]? ?(?:rs|pkr)?\.? ?\d)""", I)
    /** A fee written without a currency, as wallets often do. */
    private val BARE_FEE = Regex("""\b(?:fee|charges|fed|wht|tax)[: ]{1,3}(\d[\d,]{0,12}(?:\.\d{1,2})?)(?![\d%])""", I)

    private val ACCOUNT = Regex("""(?<![\p{L}\d*•])(?:(PK[\d*xX]{2}([A-Z]{4})[A-Za-z\d*]{2,24})|((?:AC)?[*xX•]{1,20}[ -]?\d{3,}|\d{2,8}[*xX•]{2,}\d{2,}|\d{3,24}))(?![\p{L}\d])""")
    private val LABEL = Regex("""(?:a/?c|ac|account|iban|card|wallet|ending(?: in| with)?)(?: ?(?:no\.?|number|id))? ?[#:.]{0,2} ?$""", I)
    private val MINE_BEFORE = Regex("""\b(?:your|ur)\b[^.,;(]{0,30}$|\b(?:debit|credit) card(?: no\.?| number| ending)?[: ]{0,2}$|\bcard (?:ending|no\.?|number|used)[^.,;]{0,12}$|\bin(?:to)? [\p{L} ]{0,20}(?:account|wallet|a/?c)[ #:]{0,3}$|(?:^|[.] )(?:a/?c|iban|account)(?: no)?[: #.]{0,3}$""", I)
    private val MINE_AFTER = Regex("""^[ ,]{0,2}(?:was |is |has been |have been )?(?:debited|credited|charged)\b""", I)
    private val THEIRS_BEFORE = Regex("""(?:\bof iban(?: no\.?)?[: ]{0,2}|raast id ?\(|\((?:[A-Z]{2,5} )?|, ?a/?c ?[: #]{0,3}|\bagainst [\p{L} ]{0,20}[: ]{0,2})$""", I)

    /** Words of the same sentence. The dot in "Rs. 500" or "2.50" does not end it. */
    private const val SAME = """(?:[^.;]|\.(?= ?\d))"""
    private const val NAME = """([\p{L}][\p{L}\p{N}&'’./ -]{0,60}?)"""
    /** What ends a name. */
    private const val STOP = """(?= ?(?:$|[,;:*(\[]|(?<!\b(?:Dr|Mr|Ms|St))\.(?: |$)|PK[\d*xX]{2}[A-Z]|[*xX•]{2,}\d)| (?:on|via|from|using|with|dated|into|to|of iban|raast id|against|till|tid|trx|txn|ref|reference|as|for|has|was|is|through|in your|in a/?c|and (?:credited|debited|is|has|your)|ac#?|a/?c|at \d{1,2}|\d{4,})(?![\p{L}\p{N}])| (?:ac|jazz-|easy-)[*xX]{2})"""
    private val PAID_TO = Regex("""\b(?:sent|paid|transferred|transfer|payment|payable|load|ibft|raast)\b$SAME{0,60}? to (?!your\b|ur\b|a/?c|account|wallet|card)$NAME$STOP""", I)
    private val PAID_AT = Regex("""\b(?:at|@) (?!\d)$NAME$STOP""", I)
    private val PAID_AS = Regex("""\b(?:debited|credited) as (?:\d{1,8}-)?$NAME$STOP""", I)
    private val PAID_FOR = Regex("""\b(?:bill|payment|paid)\b$SAME{0,40}? (?:for|of) (?!your\b|rs|pkr)$NAME(?: bill)?$STOP""", I)
    private val GOT_FROM = Regex("""\b(?:received|credited|transferred|deposited|transfer|refund|refunded|salary)\b[^;]{0,90}? (?:from|by) (?!your\b|ur\b|a/?c|account|wallet|card)$NAME$STOP""", I)
    private val SENT_YOU = Regex("""(?:^|[.,!] ?)$NAME (?:has )?sent you\b""", I)

    private val REFERENCE = Regex("""\b(?:ref|reference|txn|trx|tid|stan|rrn|transaction)\b[ .:#-]{0,3}(?:(?:no|id|number)\b[ .:#-]{0,3})?([A-Z0-9-]{4,30})""", I)
    private val DATE = Regex("""(?<![\d/.-])(\d{4})-(\d{1,2})-(\d{1,2})(?!\d)|(?<![\d/.-])(\d{1,2})([/.-])(\d{1,2})\5(\d{4}|\d{2})(?!\d)|(?<![\d/.-])(\d{1,2})[ -]?(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]{0,6}[ ,'-]{0,2}(\d{4}|\d{2})?(?![\d:])|\b(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]{0,6} (\d{1,2}),? (\d{4})\b""", I)
    private val TIME = Regex("""(?<![\d:.,])([01]?\d|2[0-3]):([0-5]\d)(?::[0-5]\d)?(?: ?([ap])\.?m\b\.?)?(?![\d:])""", I)
    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    fun normalize(raw: String): String = Normalizer.normalize(raw.take(MAX), Normalizer.Form.NFKC)
        .map { if (it.isISOControl() || it.isWhitespace() || Character.getType(it) == Character.FORMAT.toInt()) ' ' else it }.joinToString("").replace(Regex(" {2,}"), " ").trim()

    /** [bank] is the sender's bank when the sender is known. [receivedAt] settles which dates are possible. */
    fun parse(raw: String, bank: Bank? = null, receivedAt: Long? = null, zone: ZoneId = ZoneId.systemDefault()): ParseResult {
        val text = normalize(raw).replace(WARNING, " ").replace(HELP, " ").replace(Regex(" {2,}"), " ").trim()
        if (OTP.containsMatchIn(text)) return ParseResult.Ignored(IgnoreReason.OTP)
        if (SCAM.any { it.containsMatchIn(text) }) return ParseResult.Ignored(IgnoreReason.SUSPICIOUS)
        val refund = REFUND.containsMatchIn(text)
        if (FAILED.containsMatchIn(text) && !refund) return ParseResult.Ignored(IgnoreReason.FAILED)
        if (PENDING.containsMatchIn(text)) return ParseResult.Ignored(IgnoreReason.PENDING)
        if (REQUEST.containsMatchIn(text)) return ParseResult.Ignored(IgnoreReason.REQUEST)

        val main = LinkedHashSet<Long>(); val balances = LinkedHashSet<Long?>()
        var fee: Long? = null; var foreign = false; var unreadable = false; var end = 0
        for (m in AMOUNT.findAll(text)) {
            val before = text.substring(maxOf(end, m.range.first - 50), m.range.first).substringAfterLast(';').let { c -> c.substring(Regex("""\. """).findAll(c).lastOrNull()?.range?.last ?: 0) }
            end = m.range.last + 1
            val after = text.substring(end, minOf(text.length, end + 30))
            val number = (m.groupValues[2] + m.groupValues[3]).trimEnd('.', ',')
            val cutOff = after.startsWith("…") || after.startsWith("*") || m.value.endsWith("..")
            val zero = number.all { it == '0' || it == '.' || it == ',' }
            val value = if (zero) 0L else (Money.parse(number) as? Money.ParseResult.Ok)?.minor
            when {
                BALANCE.containsMatchIn(before) -> if (!LIMIT.containsMatchIn(before) && !cutOff) balances += value
                FEE.containsMatchIn(before) || FEE_AFTER.containsMatchIn(after) -> if (value != null && value > 0) fee = (fee ?: 0) + value
                (m.groupValues[1] + m.groupValues[4]).uppercase() !in LOCAL -> foreign = true
                value == null || zero || cutOff -> unreadable = true
                else -> main += value
            }
        }
        BARE_FEE.findAll(text).forEach { m -> (Money.parse(m.groupValues[1]) as? Money.ParseResult.Ok)?.minor?.let { fee = (fee ?: 0) + it } }

        val words = text.replace(Regex("(credit|debit) card", I), "card")
        val own = OWN.findAll(words).map { m ->
            val verb = (m.groupValues[1] + m.groupValues[2]).lowercase(); val way = m.groupValues[3].lowercase()
            when { verb == "debited" || verb == "charged" -> Direction.DEBIT; verb == "credited" || verb == "received" -> Direction.CREDIT; way == "from" -> Direction.DEBIT; else -> Direction.CREDIT }
        }.toSet()
        val debit = DEBIT.containsMatchIn(words); val credit = CREDIT.containsMatchIn(words)
        val direction = when { own.size == 1 -> own.first(); own.size > 1 -> null; debit && !credit -> Direction.DEBIT; credit && !debit -> Direction.CREDIT; refund && !debit -> Direction.CREDIT; else -> null }

        // A fee on its own is a payment to the bank.
        val feeOnly = main.isEmpty() && !foreign && !unreadable && fee != null && direction == Direction.DEBIT
        if (feeOnly) { main += fee!!; fee = null }
        if (main.isEmpty() && !foreign && !unreadable) return ParseResult.Ignored(if (balances.isNotEmpty()) IgnoreReason.BALANCE_ONLY else IgnoreReason.NO_AMOUNT)
        if (!debit && !credit && !refund) return ParseResult.Ignored(if (MARKETING.containsMatchIn(text)) IgnoreReason.MARKETING else IgnoreReason.NOT_A_PAYMENT)
        // An advertisement says what could happen. A receipt has a reference, a date or an account in it.
        val evidence = reference(text) != null || DATE.containsMatchIn(text) || ACCOUNT.findAll(text).any { it.value.contains('*') || it.value.contains('x', true) }
        if (MARKETING.containsMatchIn(text) && !evidence) return ParseResult.Ignored(IgnoreReason.MARKETING)

        val kind = kind(text, direction, refund, feeOnly)
        val via = via(text, kind)
        val (mine, theirs) = accounts(text, direction)
        val name = if (feeOnly) null else party(text, direction, kind)
        val through = Regex("""\bvia ([\p{L} ]{4,20})""", I).find(text)?.let { m -> Banks.all.firstOrNull { it.words.find(m.groupValues[1])?.range?.first == 0 } }
        // Paying a shop "via Easypaisa" uses the user's own wallet; sending to a person "via JazzCash" reaches theirs.
        val throughMine = through != null && (through == bank || bank == null && name != null && kind != AlertKind.TRANSFER)
        val partyBank = theirs?.bank ?: Regex("""\((MBL)\b""").find(text)?.let { Banks.byId("meezan") } ?: Regex("""\b(JAZZ|EASY)-[*xX]{2,}""", I).find(text)?.let { Banks.byId(if (it.groupValues[1].equals("jazz", true)) "jazzcash" else "easypaisa") }
            ?: through.takeIf { !throughMine }
        val ownBank = bank ?: through.takeIf { throughMine } ?: Banks.all.firstOrNull { it.uan != null && it.uan in normalize(raw).replace("-", "") } ?: Banks.all.filter { b -> b != partyBank && b.words.containsMatchIn(name?.let { text.replace(it, " ", true) } ?: text) }.singleOrNull()

        val reasons = linkedSetOf(ReviewReason.UNVERIFIED_FORMAT)
        if (main.size > 1) reasons += ReviewReason.SEVERAL_AMOUNTS
        if (unreadable) reasons += ReviewReason.UNREADABLE_AMOUNT
        if (foreign) reasons += ReviewReason.OTHER_CURRENCY
        if (direction == null) reasons += ReviewReason.UNCLEAR_DIRECTION
        if (refund) reasons += ReviewReason.REFUND_OR_REVERSAL
        val received = receivedAt?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
        return ParseResult.Candidate(Observation(
            // Any doubt about the amount leaves it blank for the user rather than guessing.
            amountMinor = main.singleOrNull()?.takeIf { !foreign && !unreadable }, direction = direction, accountHint = mine, reference = reference(text),
            merchant = name, feeMinor = fee, reasons = reasons, kind = kind, bank = ownBank?.id, partyBank = partyBank?.id, partyHint = theirs?.digits, via = via,
            balanceMinor = balances.singleOrNull(), date = date(text, received), time = time(text),
        ))
    }

    private fun reference(text: String) = REFERENCE.findAll(text).map { it.groupValues[1].trim('-').uppercase() }.firstOrNull { r -> r.length >= 4 && r.any(Char::isDigit) }

    private class Theirs(val digits: String?, val bank: Bank?)
    /** The user's own account, and the other side's. A number is used only when the words around it say what it is. */
    private fun accounts(text: String, direction: Direction?): Pair<String?, Theirs?> {
        val mine = LinkedHashSet<String>(); val theirs = ArrayList<Theirs>(); val unsure = LinkedHashSet<String>()
        for (m in ACCOUNT.findAll(text)) {
            val before = text.substring(maxOf(0, m.range.first - 45), m.range.first); val after = text.substring(m.range.last + 1, minOf(text.length, m.range.last + 30))
            val iban = m.groupValues[1].isNotEmpty(); val masked = m.groupValues[3].any { !it.isDigit() }; val labelled = LABEL.containsMatchIn(before)
            // A bare number is an account only when it is called one.
            if (!iban && !masked && !labelled) continue
            val digits = m.value.takeLastWhile(Char::isDigit).takeLast(4).takeIf { it.length >= 3 }
            val bank = if (iban) Banks.byIban(m.groupValues[2]) else null
            val from = Regex("""\bfrom (?:a/?c|ac|account|card)?[ #:]{0,3}$""", I).containsMatchIn(before); val to = Regex("""\bto (?:a/?c|ac|account|wallet|card)?[ #:]{0,3}$""", I).containsMatchIn(before)
            when {
                MINE_BEFORE.containsMatchIn(before) || MINE_AFTER.containsMatchIn(after) || from && direction == Direction.DEBIT || to && direction == Direction.CREDIT -> digits?.let { mine += it }
                iban || from || to || THEIRS_BEFORE.containsMatchIn(before) -> theirs += Theirs(digits, bank)
                else -> digits?.let { unsure += it }
            }
        }
        // One number and nothing to say otherwise is nearly always the user's own.
        return (mine.singleOrNull() ?: unsure.singleOrNull()?.takeIf { mine.isEmpty() }) to (theirs.firstOrNull { it.bank != null } ?: theirs.firstOrNull())
    }

    private fun party(text: String, direction: Direction?, kind: AlertKind): String? {
        if (kind == AlertKind.TOPUP) Regex("""\b(jazz|zong|telenor|ufone|onic|ptcl|nayatel|scom)\b""", I).find(text)?.let { m -> return m.value.lowercase().replaceFirstChar(Char::uppercase) }
        val order = when {
            kind == AlertKind.ATM || kind == AlertKind.FEE -> return null
            direction == Direction.CREDIT -> listOf(GOT_FROM, SENT_YOU, PAID_AS)
            else -> listOf(PAID_TO, PAID_AS, PAID_AT, PAID_FOR)
        }
        val found = order.firstNotNullOfOrNull { r -> r.findAll(text).map { it.groupValues[1].trim(' ', '.', '-', '/', '’', '\'') }.firstOrNull(::isName) } ?: return null
        val clean = found.replace(Regex(""" PK$"""), "").trim().take(40)
        if (clean.any(Char::isLowerCase)) return clean
        // Banks shout. Short words in a shop's name are often initials, but in a person's they are names.
        return clean.split(' ').joinToString(" ") { w -> if (kind != AlertKind.TRANSFER && direction != Direction.CREDIT && (w.length <= 3 || w.none { it in "AEIOUY" })) w else w.lowercase().replace(Regex("""(^|[.'/&-])(\p{L})""")) { it.value.uppercase() } }
    }
    private val NOT_NAMES = Regex("""^(?:your|you|us|(?:the )?(?:beneficiary|merchant|recipient|sender|customer|following)|(?:a|an|this|that|any)(?= )|branch|internet|online|pos|atm|bank|account|wallet|card|mobile|raast|ibft|1link|successful(?:ly)?|transaction|payment|rs|pkr|jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)\b""", I)
    private fun isName(s: String) = s.count(Char::isLetter) >= 1 && !NOT_NAMES.containsMatchIn(s)

    private fun has(text: String, words: String) = Regex("""(?<![\p{L}\d])(?:$words)(?![\p{L}\d])""", I).containsMatchIn(text)
    private fun via(text: String, kind: AlertKind): String? = when {
        has(text, "raast") -> "Raast"; has(text, "ibft") -> "IBFT"; has(text, "1-?link") -> "1Link"; has(text, "qr(?: code)?") -> "QR"
        kind == AlertKind.ATM -> "ATM"; has(text, "internet purchase|e-?commerce|online (?:purchase|transaction|payment|shopping)") -> "Online"; has(text, "pos|card used") -> "POS"
        else -> null
    }
    private fun kind(text: String, direction: Direction?, refund: Boolean, feeOnly: Boolean): AlertKind = when {
        refund -> AlertKind.REFUND
        feeOnly -> AlertKind.FEE
        has(text, "loan|qarza?|advance salary") -> AlertKind.LOAN
        has(text, "atm|cash withdraw(?:al|n)|withdrawn|withdrew|withdrawal") && direction != Direction.CREDIT -> AlertKind.ATM
        has(text, "credit card (?:bill|payment)|payment (?:received )?(?:for|towards|on|of) (?:your )?credit card") -> AlertKind.CARD_BILL
        has(text, "mobile load|easy ?load|top-? ?up|bundle|prepaid|package") && direction != Direction.CREDIT -> AlertKind.TOPUP
        has(text, "bill|consumer (?:id|no|number)|challan|1bill") && direction != Direction.CREDIT -> AlertKind.BILL
        direction == Direction.CREDIT && has(text, "salary|payroll|wages") -> AlertKind.SALARY
        direction == Direction.CREDIT && has(text, "profit|pft|dividend|mudarba|markup") -> AlertKind.PROFIT
        direction == Direction.CREDIT && has(text, "cash deposit(?:ed)?|deposited") -> AlertKind.DEPOSIT
        has(text, "purchased?|charged at|pos|till id|qr(?: code)?|spent|card used") || has(text, "(?:debit|credit) card") && direction == Direction.DEBIT -> AlertKind.PURCHASE
        has(text, "raast|ibft|1-?link|transfer(?:red)?|sent|iban|(?:received|credited)$SAME{0,60} from|sent you") -> AlertKind.TRANSFER
        else -> AlertKind.PAYMENT
    }

    /** Numeric dates are read day first, as Pakistani banks write them. Something far from the day it arrived is an expiry or a due date. */
    private fun date(text: String, received: LocalDate?): LocalDate? {
        fun year(s: String) = s.toInt().let { if (it < 100) 2000 + it else it }
        fun of(y: Int, m: Int, d: Int) = runCatching { LocalDate.of(y, m, d) }.getOrNull()
        fun near(d: LocalDate) = received == null || !d.isAfter(received.plusDays(1)) && d.isAfter(received.minusDays(400))
        for (m in DATE.findAll(text)) { val g = m.groupValues
            val found = when {
                g[1].isNotEmpty() -> listOf(of(g[1].toInt(), g[2].toInt(), g[3].toInt()))
                g[4].isNotEmpty() -> listOf(of(year(g[7]), g[6].toInt(), g[4].toInt()), of(year(g[7]), g[4].toInt(), g[6].toInt()))
                else -> { val month = MONTHS.indexOf((g[9] + g[11]).lowercase()) + 1; val day = (g[8] + g[12]).toInt(); val y = (g[10] + g[13]).takeIf { it.isNotEmpty() }?.let(::year)
                    if (y != null) listOf(of(y, month, day)) else if (received == null) emptyList() else listOf(of(received.year, month, day), of(received.year - 1, month, day)) }
            }.firstOrNull { it != null && near(it) }
            if (found != null) return found
        }
        return null
    }

    private fun time(text: String): LocalTime? {
        val m = TIME.findAll(text).toList().singleOrNull() ?: return null
        val h = m.groupValues[1].toInt(); val half = m.groupValues[3].lowercase()
        if (half.isNotEmpty() && h !in 1..12) return null
        return LocalTime.of(when (half) { "p" -> h % 12 + 12; "a" -> h % 12; else -> h }, m.groupValues[2].toInt())
    }
}
