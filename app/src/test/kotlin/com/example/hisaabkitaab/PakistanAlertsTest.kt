package com.example.hisaabkitaab

import com.example.hisaabkitaab.domain.capture.*
import com.example.hisaabkitaab.domain.capture.AlertKind.*
import com.example.hisaabkitaab.domain.capture.Direction.*
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

/**
 * Messages worded the way Pakistani banks and wallets word theirs. Every name, number and amount is invented, and none of
 * this proves what any bank sends today.
 */
class PakistanAlertsTest {
    private val zone = ZoneId.of("Asia/Karachi"); private val at = Instant.parse("2026-12-26T10:00:00Z").toEpochMilli()
    private fun parse(s: String, bank: String? = null) = AlertParser.parse(s, Banks.byId(bank), at, zone)

    /** Every mismatch is listed, not only the first. */
    private val wrong = ArrayList<String>()
    @org.junit.After fun report() = assertEquals(emptyList<String>(), wrong)

    /** What must be read: way, rupees, kind, then any of name, own, theirs, via, fee, balance, date, time, category. */
    private fun read(s: String, way: Direction, rupees: Double, kind: AlertKind, name: String? = null, own: String? = null, their: String? = null, theirBank: String? = null, via: String? = null,
                     fee: Double? = null, balance: Double? = null, date: String? = "2026-12-21", time: String? = null, category: String? = null, bank: String? = null, ref: String? = null) {
        val o = ((parse(s, bank) as? ParseResult.Candidate) ?: run { wrong += "gave ${parse(s, bank)} in: $s"; return }).observation
        fun check(what: String, want: Any?, got: Any?) { if (want != got) wrong += "$what: wanted $want, got $got in: $s" }
        check("way", way, o.direction); check("amount", Math.round(rupees * 100), o.amountMinor); check("kind", kind, o.kind); check("name", name, o.merchant); check("own account", own, o.accountHint)
        check("their account", their, o.partyHint); check("their bank", theirBank, o.partyBank); check("via", via, o.via); check("fee", fee?.let { Math.round(it * 100) }, o.feeMinor); check("balance", balance?.let { Math.round(it * 100) }, o.balanceMinor)
        check("date", date, o.date?.toString()); check("time", time, o.time?.toString()); check("category", category, Purpose.category(o.kind, o.merchant, o.direction == CREDIT)); if (ref != null) check("reference", ref, o.reference)
    }

    @Test fun cardsAndShops() {
        read("PKR 2,350.00 charged at IMTIAZ SUPER MARKET for card used, from A/C xxx4821 on 21-Dec-2026 at 18:42", DEBIT, 2350.0, PURCHASE, "Imtiaz Super Market", "4821", via = "POS", time = "18:42", category = "food.groceries", bank = "meezan")
        read("PKR 1,100 charged at NETFLIX.COM as internet purchase, from A/C xxx4821 on 21-Dec-2026", DEBIT, 1100.0, PURCHASE, "Netflix.Com", "4821", via = "Online", category = "bills.subscriptions")
        read("Dear Customer, your HBL Debit Card **6623 has been used for PKR 780.00 at KFC GULBERG on 21/12/2026 21:05. Avl Bal: PKR 12,340.50", DEBIT, 780.0, PURCHASE, "KFC Gulberg", "6623", balance = 12340.5, time = "21:05", category = "food.restaurant")
        read("Rs. 3,000.00 spent on your Credit Card ending 4321 at SHELL DHA on 21-12-2026. Available limit Rs. 97,000.00", DEBIT, 3000.0, PURCHASE, "Shell DHA", "4321", category = "transport.fuel")
        read("You have paid Rs. 450 to CAREEM via Easypaisa on 21/12/2026 at 09:05. Your new balance is Rs. 3,100.00", DEBIT, 450.0, PAYMENT, "Careem", balance = 3100.0, time = "09:05", category = "transport.ride")
        read("Rs 220.00 paid to CHAI WALA, Till ID: 100200300 on 21/12/2026 at 17:15:02. Fee 0.00, TID: 900100200300 via QR Code.", DEBIT, 220.0, PURCHASE, "CHAI WALA".let { "Chai Wala" }, via = "QR", time = "17:15", category = "food.coffee", ref = "900100200300")
    }
    @Test fun moneySent() {
        read("PKR 5,000.00 sent to SANA TARIQ (MBL AC from your A/C xxx4821 on 21-Dec-2026 at 09:16 TID:310055 UAN 021111331331", DEBIT, 5000.0, TRANSFER, "Sana Tariq", "4821", theirBank = "meezan", time = "09:16", ref = "310055")
        read("PKR 5,000.00 sent to OMAR FAROOQ JAZZ-xxxCASH from your A/C xxx4821 on 21-Dec-2026 at 09:16 Fee: Rs.25 TID:310055", DEBIT, 5000.0, TRANSFER, "Omar Farooq", "4821", theirBank = "jazzcash", fee = 25.0, time = "09:16")
        read("PKR 17,400.00 sent to S.TARIQ PK52HABBxx1009 as RAAST payment from your AC# xxx4821 of MEEZAN BANK LIMITED on 21-Dec-2026 at 08:56 TID:530077.", DEBIT, 17400.0, TRANSFER, "S.Tariq", "4821", "1009", "hbl", "Raast", time = "08:56")
        read("Dear Ali, an amount of Rs. 900 has been successfully sent to SANA TARIQ of IBAN No: ****5820 on 2026-12-21 at 11:20:45. TID:900870563921 via RAAST", DEBIT, 900.0, TRANSFER, "Sana Tariq", their = "5820", via = "Raast", time = "11:20")
        read("Your A/C 0123***4455 has been debited with PKR 15,000.00 on 21-Dec-26 for IBFT to Sana Tariq. Charges PKR 23.20. Bal PKR 84,976.80", DEBIT, 15000.0, TRANSFER, "Sana Tariq", "4455", via = "IBFT", fee = 23.2, balance = 84976.8)
        read("You have successfully transferred Rs. 700 to Sana Tariq 03001234567. Fee: Rs. 0. Your balance is Rs. 1,300. Trx ID 12345678901 on 21 Dec 2026", DEBIT, 700.0, TRANSFER, "Sana Tariq", balance = 1300.0, ref = "12345678901")
    }
    @Test fun moneyReceived() {
        read("PKR 8,150.00 received from B.SALEEM AC# xxxPYMT PK48JCMA07319 as RAAST payment to your AC# 0999004821 of MEEZAN BANK LIMITED on 21-Dec-2026 at 16:16", CREDIT, 8150.0, TRANSFER, "B.Saleem", "4821", "7319", "jazzcash", "Raast", time = "16:16")
        read("PKR 41,300.00 received from SANA TARIQ (MBL ACxxx7740) to your A/C xxx4821 on 21-Dec-2026 at 20:41 TID:420066", CREDIT, 41300.0, TRANSFER, "Sana Tariq", "4821", "7740", "meezan", time = "20:41")
        read("Dear Ali, Rs. 1000 received in easypaisa account ***********4567 from SANA TARIQ (PK**HABB****7788) via Raast on 21-12-2026 at 00:31:40. Trx ID: 70000011122.", CREDIT, 1000.0, TRANSFER, "Sana Tariq", "4567", "7788", "hbl", "Raast", time = "00:31")
        read("Hey ALI, PKR 450.00 received from SANA TARIQ (**4567) via 1Link on 21-Dec-2026 at 11:33 AM. A/C: **7788. Trx ID: 640088001. Need Help: 051-111000000", CREDIT, 450.0, TRANSFER, "Sana Tariq", "7788", "4567", via = "1Link", time = "11:33")
        read("Sana Tariq sent you PKR 1,500 via Raast on 21 Dec 2026", CREDIT, 1500.0, TRANSFER, "Sana Tariq", via = "Raast")
        read("Dear Customer, your UBL A/C *4455 has been credited with PKR 95,000.00 on 21-12-26 as SALARY from EXAMPLE TEXTILES. Balance PKR 101,220.10", CREDIT, 95000.0, SALARY, "Example Textiles", "4455", balance = 101220.1, category = "income.salary")
        read("PKR 25,000.00 CASH DEPOSIT at MODEL TOWN BR in A/C xxx4821 on 21-Dec-2026", CREDIT, 25000.0, DEPOSIT, null, "4821")
        read("MUDARBA PFT DST: PKR 312.45 WHT: 46.86 A/C xxx4821 on 21-Dec-2026", CREDIT, 312.45, PROFIT, null, "4821", fee = 46.86, category = "income.other")
    }
    @Test fun cashBillsLoadsLoansAndFees() {
        read("PKR 10,000.00 cash withdrawn from HBL ATM GULSHAN from A/C xxx4821 on 21-Dec-2026 at 13:01", DEBIT, 10000.0, ATM, null, "4821", via = "ATM", time = "13:01")
        read("Trx ID 70000033344. You have successfully withdrawn Rs. 5,000.00 on 21-12-2026 15:56. Fee for this transaction is Rs. 23.44.", DEBIT, 5000.0, ATM, via = "ATM", fee = 23.44, time = "15:56")
        read("PKR 4,210.00 debited as K-ELECTRIC from your A/C xxx4821 on 21-Dec-2026", DEBIT, 4210.0, PAYMENT, "K-Electric", "4821", category = "bills")
        read("Your bill of Rs. 2,499 for PTCL has been paid on 21-12-2026. TID 900100200300", DEBIT, 2499.0, BILL, "PTCL", category = "bills.phone")
        read("Rs 1500 paid to LESCO against Consumer ID: 01112223334445 on 21/12/2026 at 10:10. Fee: Rs 0.00, TID:900100200300", DEBIT, 1500.0, BILL, "Lesco", time = "10:10", category = "bills")
        read("Mobile load of Rs. 200 sent to 03001234567 (Jazz) on 21/12/2026. TID 900100200300", DEBIT, 200.0, TOPUP, "Jazz", category = "bills.phone")
        read("Telenor Bundle for Prepaid number 0344xxxxxxx of Rs 800.00 has been purchased on 21-12-2026 Fee: Rs 0.00 , TID: 900100200300", DEBIT, 800.0, TOPUP, "Telenor", category = "bills.phone")
        read("Your loan of Rs 5,000 has been disbursed to your JazzCash account. Trx ID 9988776655 on 21-12-2026", CREDIT, 5000.0, LOAN)
        read("Rs 5,250 has been deducted from your JazzCash account for loan repayment on 21-12-2026.", DEBIT, 5250.0, LOAN)
        read("SMS alert charges of PKR 60 deducted from A/C xxx4821 on 21-Dec-2026", DEBIT, 60.0, FEE, null, "4821", category = "fees")
        read("PKR 700.00 is reversed into your A/C xxx4821 on 21-Dec-2026", CREDIT, 700.0, REFUND, null, "4821")
    }
    @Test fun footersDoNotHideAPayment() = listOf("Never share your OTP or PIN with anyone.", "HBL will never ask for your password.", "If not done by you, call 111-425-888 immediately.", "To block your card call 021-111000000.", "For queries visit www.example.test", "Need Help: 051-111000000").forEach {
        read("PKR 700.00 sent to SANA TARIQ from your A/C xxx4821 on 21-Dec-2026. $it", DEBIT, 700.0, TRANSFER, "Sana Tariq", "4821") }

    /** Texts that try to pass for a payment. None may become an entry, even when pasted. */
    @Test fun scamsAreRefused() = listOf(
        "Dear customer Rs 5000 credited to your account by mistake. Please send it back to 03001234567",
        "Bhai ghalti se aap ke account mein Rs 3000 chale gaye hain, wapis kar do 0300-1234567", "Aap ke JazzCash account mein Rs 25000 received huay hain. Rabta karein 0301 1234567",
        "Congratulations! You have won Rs 500,000 from Jeeto Pakistan. Call 03111234567", "Mubarak ho! BISP se Rs 25,000 aap ko mila hai", "Your ATM card has been blocked. Rs 1 charged. Call 03001234567 to verify",
        "Rs 10,000 received in your account. Share OTP to confirm", "PKR 4,999 debited from your account. Click http://bit.ly/x1 to cancel", "Your account will be closed. Update at http://hbl-verify.xyz now. PKR 100 charged",
        "Rs 2000 received from ALI. Send your CNIC and PIN to receive it", "Easypaisa: Rs 5000 sent to you mistakenly, please return to sender",
    ).forEach { val r = parse(it); assertTrue("$it gave $r", r is ParseResult.Ignored) }
    @Test fun notPayments() = mapOf(
        "482913 is your OTP for PKR 2,500 at DARAZ. Do not share it." to IgnoreReason.OTP, "Your transaction of PKR 900 at KFC was declined due to insufficient balance" to IgnoreReason.FAILED,
        "Your electricity bill of Rs 4,499 is due on 10-Jan-2027" to IgnoreReason.REQUEST, "Sana Tariq has requested PKR 1,000 via Raast" to IgnoreReason.REQUEST, "Your loan of Rs 5,000 is overdue. Please repay to avoid charges" to IgnoreReason.REQUEST,
        "PKR 900 will be debited from your account on 1 Jan" to IgnoreReason.PENDING, "Your balance in A/C xxx4821 is PKR 12,345.00" to IgnoreReason.BALANCE_ONLY,
        "Get a loan up to Rs 10,000 instantly! Dial *786# to apply now" to IgnoreReason.MARKETING, "50% off! Save Rs 500 at FoodPanda when you paid with your card" to IgnoreReason.MARKETING,
        "Your cheque book is ready for collection" to IgnoreReason.NO_AMOUNT, "ATM withdrawal limit is now PKR 100,000 per day" to IgnoreReason.NO_AMOUNT, "Annual fee for your account is PKR 1,200 from January" to IgnoreReason.NO_AMOUNT,
    ).forEach { (s, why) -> val r = parse(s); assertTrue("$s gave $r, wanted $why", r is ParseResult.Ignored) }

    @Test fun onlyTrustedSendersAreRead() {
        fun ok(name: String, address: String? = null, mine: Set<String> = emptySet(), blocked: Set<String> = emptySet(), list: Boolean = true) = SmsSender.trusted(name, address, mine, blocked, list)
        listOf("8079", "4250", "8558", "3737", "HBL", "Meezan Bank", "EASYPAISA", "8079\u200E").forEach { assertTrue(it, ok(it)) }
        listOf("03001234567", "+92 300 1234567", "0300-1234567", "8171", "80790", "180079", "Ali", "HBL Offers", "~HBL", "hbl@mail.test", "", "Meezan Bank Ali").forEach { assertFalse(it, ok(it)) }
        assertFalse("A contact named like a bank", ok("HBL", "tel:+923001234567")); assertTrue(ok("HBL", "tel:4250"))
        assertFalse(ok("8079", list = false)); assertTrue(ok("8424", mine = setOf("8424"))); assertFalse(ok("8079", blocked = setOf("8079")))
        assertFalse("A personal number is never a bank, even if added", ok("03001234567", mine = setOf("03001234567")))
    }
    @Test fun theDirectoryIsConsistent() {
        val keys = Banks.all.flatMap { it.codes + it.names }; assertEquals(keys.size, keys.toSet().size); assertTrue(keys.all { SmsSender.normalize(it) == it })
        assertEquals(Banks.all.size, Banks.all.map { it.id }.toSet().size); Banks.all.mapNotNull { it.iban }.let { assertEquals(it.size, it.toSet().size) }
        assertTrue(Banks.all.flatMap { it.codes }.all(SmsSender::isShortCode))
    }
    @Test fun hostileTextIsQuick() {
        val t = System.nanoTime()
        listOf("sent to ".repeat(200), "A ".repeat(500), "PKR 5 from ".repeat(100), "xxx".repeat(400), "your ".repeat(250) + "debited", "call ".repeat(250), "1-1-".repeat(300), "Rs 5 received from " + "a".repeat(900), "(".repeat(1000)).forEach { repeat(20) { _ -> parse(it) } }
        val ms = (System.nanoTime() - t) / 1_000_000; assertTrue("$ms ms", ms < 4_000)
    }
}
