package com.example.hisaabkitaab

import com.example.hisaabkitaab.domain.capture.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

/**
 * Structures seen on a phone on 26 December 2026, with every name, number, amount and date invented. Each family has the message as it comes, another
 * spelling of it, one that was cut off, one with a figure that must not be taken for the amount, and one that only looks like it.
 */
class AlertFormatsTest {
    private fun read(s: String) = (AlertParser.parse(s) as? ParseResult.Candidate)?.observation ?: throw AssertionError("$s gave ${AlertParser.parse(s)}")
    private fun nothing(vararg all: String) = all.forEach { assertTrue("$it gave ${AlertParser.parse(it)}", AlertParser.parse(it) is ParseResult.Ignored) }
    private fun check(s: String, amount: Long?, d: Direction?, kind: AlertKind, account: String?, name: String?, fee: Long? = null, ref: String? = null) = read(s).let { o ->
        assertEquals(s, amount, o.amountMinor); assertEquals(s, d, o.direction); assertEquals(s, kind, o.kind); assertEquals(s, account, o.accountHint); assertEquals(s, name, o.merchant); assertEquals(s, fee, o.feeMinor); assertEquals(s, ref, o.reference); o }
    private val at = "on 05-Mar-2026 at 14:05"

    @Test fun cardPurchase() {
        check("PKR 1,250.00 charged at EXAMPLE MART for card used, from A/C XXX1234 (Lahore) $at TID:123456", 125_000, Direction.DEBIT, AlertKind.PAYMENT, "1234", "EXAMPLE MART", ref = "123456").run { assertEquals(LocalDate.of(2026, 3, 5), date); assertEquals(LocalTime.of(14, 5), time) }
        check("PKR 1,250.00 charged at EXAMPLE.COM/PAY internet purchase, from A/C XXX1234 (Lahore) on 05-Mar-26 at 14:05 TID:123456", 125_000, Direction.DEBIT, AlertKind.PAYMENT, "1234", "EXAMPLE.COM/PAY", ref = "123456")
        check("Example Bank Alert. PKR 1,250.00 charged at EXAMPLE MART for card used, from A/C XXX1234 (Lahore) $at", 125_000, Direction.DEBIT, AlertKind.PAYMENT, "1234", "EXAMPLE MART") // The app leaves the reference out
        assertNull(read("PKR 1,2… charged at EXAMPLE MART for card used, from A/C XXX1234").amountMinor)
        check("PKR 1,250.00 charged at SHOP 786 LAHORE for card used, from A/C XXX1234 $at TID:500000", 125_000, Direction.DEBIT, AlertKind.PAYMENT, "1234", "SHOP 786 LAHORE", ref = "500000")
        nothing("Get 10% off at EXAMPLE MART up to Rs. 1,250 with your Example Bank card", "Your card was declined at EXAMPLE MART for PKR 1,250.00")
    }
    @Test fun received() {
        check("PKR 20,000.00 received from INVENTED PERSON (HBL AC XXX9876) to your A/C XXX1234 $at TID:223344", 2_000_000, Direction.CREDIT, AlertKind.TRANSFER, "1234", "INVENTED PERSON", ref = "223344")
        check("PKR 20,000.00 received from INVENTED PERSON (UBL AC1234XXX9876) to your A/C XXX1234 on 05-Mar-26 at 14:05 TID:223344", 2_000_000, Direction.CREDIT, AlertKind.TRANSFER, "1234", "INVENTED PERSON", ref = "223344")
        check("PKR 20,000.00 received from INVENTED PERSON JAZZCASH-5678 to A/C XXX1234 of EXAMPLE BRANCH $at", 2_000_000, Direction.CREDIT, AlertKind.TRANSFER, "1234", "INVENTED PERSON")
        check("Rs 500.00 received from JazzCash A/C: 03000000001 in your SADAPAY A/C: 03000004321 on 05/03/2026 at 14:05:09. TID:9988776 via IBFT", 50_000, Direction.CREDIT, AlertKind.TRANSFER, "4321", "JazzCash", ref = "9988776")
        assertNull(read("PKR 20,0… received from INVENTED PERSON to your A/C XXX1234").amountMinor)
        nothing("INVENTED PERSON has requested PKR 20,000.00 from your A/C XXX1234", "Receive up to Rs. 20,000 from friends with our app! Download now")
    }
    @Test fun sent() {
        check("PKR 5,000.00 sent to INVENTED PERSON (HBL AC 1234XXX9876) from your A/C XXX1234 $at TID:334455 Call 0000000000", 500_000, Direction.DEBIT, AlertKind.TRANSFER, "1234", "INVENTED PERSON", ref = "334455")
        check("PKR 5,000.00 sent to INVENTED PERSON (HBL AC from your A/C XXX1234 $at TID:334455", 500_000, Direction.DEBIT, AlertKind.TRANSFER, "1234", "INVENTED PERSON", ref = "334455") // The bank itself cuts this one
        check("PKR 5,000.00 sent to INVENTED PERSON JAZZCASH-5678 from your A/C XXX1234 of EXAMPLE BRANCH $at Fee: Rs.25 TID:334455", 500_000, Direction.DEBIT, AlertKind.TRANSFER, "1234", "INVENTED PERSON", 2_500, "334455") // The fee is not the amount
        check("PKR 5,000.00 sent to INVENTED PERSON AC# PK12XXX9876 as RAAST payment from your AC# XXX1234 of EXAMPLE BRANCH $at TID:334455.", 500_000, Direction.DEBIT, AlertKind.TRANSFER, "1234", "INVENTED PERSON", ref = "334455")
        assertNull(read("PKR 5,0… sent to INVENTED PERSON from your A/C XXX1234").amountMinor)
        nothing("PKR 5,000.00 to INVENTED PERSON could not be sent from your A/C XXX1234", "PKR 5,000.00 will be debited from your A/C XXX1234 on 05-Mar-2026")
        assertEquals(AlertKind.BROKER, read("PKR 5,000.00 sent to FINQALAB from your A/C XXX1234 $at TID:334455").kind)
    }
    @Test fun cashAtAMachineAndOverTheCounter() {
        check("PKR 8,000.00 cash withdrawn from EXAMPLE BRANCH from A/C XXX1234 Lahore $at TID:445566 Call 0000000000", 800_000, Direction.DEBIT, AlertKind.ATM, "1234", "EXAMPLE BRANCH", ref = "445566")
        check("PKR 8,000.00 cash withdrawn from 1LINK ATM from A/C XXX1234 Lahore on 05-Mar-26 at 14:05 TID:445566", 800_000, Direction.DEBIT, AlertKind.ATM, "1234", "1LINK ATM", ref = "445566")
        read("PKR 8,000.00 CASH DEPOSIT-ABC at EXAMPLE BRANCH in A/C XXX1234 $at").run { assertEquals(Direction.CREDIT, direction); assertEquals(AlertKind.ATM, kind); assertEquals("1234", accountHint) }
        assertNull(read("PKR 8,0… cash withdrawn from EXAMPLE BRANCH from A/C XXX1234").amountMinor)
        nothing("You can do maximum Cash Withdrawal of Rs.50,000 on your debit card per day.")
    }
    @Test fun billsAndCharges() {
        check("PKR 3,400.00 is debited for EXAMPLE ELECTRIC 1BILL 12345678 from your A/C XXX1234 of EXAMPLE BRANCH $at TID:556677", 340_000, Direction.DEBIT, AlertKind.PAYMENT, "1234", "EXAMPLE ELECTRIC 1BILL", ref = "556677")
        check("PKR 90.00 is debited for SMS ALERT FEE from your A/C XXX1234 of EXAMPLE BRANCH $at TID:556677", 9_000, Direction.DEBIT, AlertKind.FEE, "1234", "SMS ALERT FEE", ref = "556677")
        read("PKR 3,400.00 has been debited at 14:05 on 05-Mar-2026, If you have not done this transaction, please inform Example Bank at 0000000").run { assertEquals(340_000L, amountMinor); assertEquals(Direction.DEBIT, direction); assertNull(accountHint); assertEquals(LocalTime.of(14, 5), time) }
        nothing("Your EXAMPLE ELECTRIC bill of PKR 3,400.00 is due on 05-Mar-2026", "Dear Customer, the Schedule of Charges applicable to your A/C has been revised from Mar 05, 2026")
    }
    @Test fun takenBack() {
        check("PKR 1,250.00 is reversed into your A/C XXX1234 of EXAMPLE BRANCH $at TID:123456", 125_000, Direction.CREDIT, AlertKind.REFUND, "1234", null, ref = "123456").run { assertTrue(ReviewReason.REFUND_OR_REVERSAL in reasons) }
        assertNull(read("PKR 1,2… is reversed into your A/C XXX1234").amountMinor); nothing("PKR 1,250.00 will be reversed into your A/C XXX1234 within 3 days")
    }
    @Test fun walletPurchase() { read("Example Bundle for number 03000000000 of Rs 120.00 has been purchased on 05-03-2026 Fee: Rs 0.00 , TID: 998877").run { assertEquals(12_000L, amountMinor); assertEquals(Direction.DEBIT, direction); assertNull(feeMinor) } }

    @Test fun theBalanceIsNeverTheAmount() {
        listOf("PKR 2,500 debited from your account ending 4821. Available balance PKR 47,500.", "Avl Bal PKR 47,500. PKR 2,500 debited from your account ending 4821.", "PKR 2,500.00 debited from A/C XXX4821. Remaining balance: Rs.47,500/-").forEach { s ->
            read(s).run { assertEquals(s, 250_000L, amountMinor); assertEquals(s, Direction.DEBIT, direction); assertEquals(s, 4_750_000L, balanceMinor); assertEquals(s, "4821", accountHint) } }
    }
    /** Adverts from telecoms and wallets were the largest source of false drafts. */
    @Test fun offersAreNotPayments() = nothing("Rs.5,000 ka loan chahiye? Instant cash loan ke liye JazzCash App use karein ya *786*1# dial karein! https://example.test", "Example Tune @Rs.2.50 +tax/week 1.One 2.Two 3.Three reply with number. Service Charges RS 1.50",
        "Missed call service reply YES for only Rs. 3/day", "Caller (03000000000) is calling at 9:15 pm. Dial *7777# for Call Now @ Rs. 1.20/min only", "Ab 30 din tak 500 minutes, 5000 SMS sirf Rs.999 main. Dial *123#", "Play and win Rs.10,000 with UPaisa app! T&C apply. Download the app: https://example.test",
        "Win cashback worth Rs. 500! Pay your bills using the UPaisa app", "Example Health bundle Rs.5 daily. Hospital cover. Call 0000000", "Enjoy 10% cashback on all POS transactions every month with a UPaisa Mastercard for just Rs. 999")
    @Test fun codesAreThrownAwayAndSafetyWarningsAreNot() {
        assertEquals(ParseResult.Ignored(IgnoreReason.OTP), AlertParser.parse("123456 is your OTP for PKR 1,250.00 at EXAMPLE MART from A/C XXX1234. Do not share it"))
        assertEquals(125_000L, read("PKR 1,250.00 charged at EXAMPLE MART for card used, from A/C XXX1234 $at TID:123456. Never share your OTP or PIN with anyone.").amountMinor)
    }
}
