package com.example.hisaabkitaab.domain.capture

/** How sure it is that a bank's alerts come from a number. Where each one was found is in docs/sms-senders.md. */
enum class Proof {
    /** Alerts are known to come from it. */ ALERTS,
    /** The bank publishes the number as its own, without saying that alerts come from it. */ OWN_NUMBER,
    /** Only other people's lists name it. Never switched on without the user choosing it. */ LISTED,
}

/** [words] are the names an account at this bank may start with or contain. */
data class BankSender(val name: String, val senders: List<String>, val proof: Proof, val words: List<String>, /** Its consumer apps, by exact package. Only ones seen on its own Play listing. */ val packages: Set<String> = emptySet()) {
    /** Stays the same whatever the bank is called on screen. */
    val id = name.lowercase().filter { it.isLetterOrDigit() }
    /** Its initials, for where its app's own icon is not available. */
    val mark = if (name == "Easypaisa") "EP" else name.filter { it.isUpperCase() }.take(3)
    val byDefault get() = proof != Proof.LISTED
}

/** Pakistani banks, microfinance banks and wallets, by the number of their SMS and by their app. What could not be found is left empty, never guessed. */
object BankSenders {
    val all = listOf(
        BankSender("Al Baraka Bank", listOf("3442"), Proof.OWN_NUMBER, listOf("al baraka", "albaraka"), setOf("com.albaraka.pk.digitalapp")),
        BankSender("Allied Bank", listOf("9080"), Proof.OWN_NUMBER, listOf("allied", "abl", "myabl"), setOf("com.ofss.digx.mobile.android.allied", "com.abl.digitalbanking")),
        BankSender("Askari Bank", listOf("8870"), Proof.LISTED, listOf("askari", "akbl"), setOf("com.askari")),
        BankSender("Bank Alfalah", listOf("8287"), Proof.ALERTS, listOf("alfalah", "alfa"), setOf("com.base.bankalfalah")),
        BankSender("Bank AL Habib", listOf("8810"), Proof.OWN_NUMBER, listOf("al habib", "alhabib", "bahl"), setOf("com.alhabib.digitalapp")),
        BankSender("Bank of Punjab", listOf("9267", "BOP Info"), Proof.ALERTS, listOf("bank of punjab", "bop", "digibop")),
        BankSender("Easypaisa", listOf("3737"), Proof.ALERTS, listOf("easypaisa", "easy paisa"), setOf("pk.com.telenor.phoenix")),
        BankSender("Faysal Bank", listOf("8757"), Proof.LISTED, listOf("faysal"), setOf("com.avanza.ambitwizfbl")),
        BankSender("HabibMetro", listOf("9355"), Proof.OWN_NUMBER, listOf("habibmetro", "habib metro", "habib metropolitan"), setOf("com.avanza.ambitwizhmb")),
        BankSender("HBL", listOf("4250"), Proof.OWN_NUMBER, listOf("hbl", "habib bank"), setOf("com.hbl.android.hblmobilebanking")),
        BankSender("HBL Konnect", listOf("8425"), Proof.ALERTS, listOf("konnect")),
        BankSender("JazzCash", listOf("8558"), Proof.ALERTS, listOf("jazzcash", "jazz cash"), setOf("com.techlogix.mobilinkcustomer")),
        BankSender("Khushhali Microfinance Bank", listOf("8023", "80037"), Proof.ALERTS, listOf("khushhali", "khushali"), setOf("com.kmbl.retail.production")),
        BankSender("MCB Bank", listOf("6222"), Proof.ALERTS, listOf("mcb"), setOf("com.mcb.mcblive")),
        BankSender("Meezan Bank", listOf("8079"), Proof.ALERTS, listOf("meezan"), setOf("invo8.meezan.mb")),
        BankSender("National Bank of Pakistan", listOf("8627"), Proof.OWN_NUMBER, listOf("national bank", "nbp"), setOf("com.paysys.nbpdigital")),
        BankSender("NayaPay", listOf("8729"), Proof.LISTED, listOf("nayapay", "naya pay"), setOf("com.nayapay.app")),
        BankSender("SadaPay", listOf("8890"), Proof.LISTED, listOf("sadapay", "sada pay"), setOf("com.sadapay.app")),
        BankSender("Sindh Bank", listOf("8987"), Proof.OWN_NUMBER, listOf("sindh bank"), setOf("com.avanza.sindhbanklimited")),
        BankSender("Standard Chartered", listOf("7220"), Proof.OWN_NUMBER, listOf("standard chartered", "scb"), setOf("com.scb.pk.bmw")),
        BankSender("UBL", listOf("8257"), Proof.OWN_NUMBER, listOf("ubl", "united bank", "omni"), setOf("app.com.brd")),
        BankSender("UPaisa", listOf("8011"), Proof.LISTED, listOf("upaisa"), setOf("pk.upaisa.com")),
        BankSender("Zindigi", listOf("9991"), Proof.ALERTS, listOf("zindigi"), setOf("com.wallet.zindigi")),
        // Known by their app only. No number was found for their SMS, so the user types it.
        BankSender("Bank Makramah", emptyList(), Proof.LISTED, listOf("bank makramah", "makramah", "summit bank"), setOf("com.avanza.ambitwizsummit")),
        BankSender("Bank of Khyber", emptyList(), Proof.LISTED, listOf("bank of khyber", "bok"), setOf("com.temenos.bok")),
        BankSender("BankIslami", emptyList(), Proof.LISTED, listOf("bankislami", "bank islami", "aik"), setOf("com.bi.digitalbanking", "com.wallet.bankislami")),
        BankSender("Dubai Islamic Bank", emptyList(), Proof.LISTED, listOf("dubai islamic", "dib", "dibpl"), setOf("com.avanza.ambitwizdib")),
        BankSender("First Women Bank", emptyList(), Proof.LISTED, listOf("first women", "fwbl"), setOf("com.avanza.digitalfwbl")),
        BankSender("HBL Microfinance Bank", emptyList(), Proof.LISTED, listOf("hbl microfinance", "first microfinance"), setOf("com.fmfb.firstwallet")),
        BankSender("JS Bank", emptyList(), Proof.LISTED, listOf("js bank", "jsbl"), setOf("com.JSBL.bank")),
        BankSender("Mashreq Pakistan", emptyList(), Proof.LISTED, listOf("mashreq"), setOf("com.mashreq.pakistan")),
        BankSender("MCB Islamic Bank", emptyList(), Proof.LISTED, listOf("mcb islamic"), setOf("com.mcbislamicbank.digital")),
        BankSender("Mobilink Bank", emptyList(), Proof.LISTED, listOf("mobilink", "mmbl"), setOf("com.mobilinkbank")),
        BankSender("NRSP Microfinance Bank", emptyList(), Proof.LISTED, listOf("nrsp"), setOf("pk.com.nrspbank.superapp")),
        BankSender("Raqami Islamic Bank", emptyList(), Proof.LISTED, listOf("raqami"), setOf("com.raqamidigital.cbt")),
        BankSender("Samba Bank", emptyList(), Proof.LISTED, listOf("samba bank"), setOf("com.mobile.samba")),
        BankSender("Soneri Bank", emptyList(), Proof.LISTED, listOf("soneri"), setOf("com.p3.soneridigital")),
        BankSender("U Bank", emptyList(), Proof.LISTED, listOf("u bank", "ubank", "u microfinance"), setOf("com.ubank.consumerdigital")),
    )

    /** Companies with a bank's name that are not that bank. */
    private val others = listOf("hbl asset", "mcb funds", "ubl funds", "nbp funds", "al habib funds", "faysal funds")

    /** The bank an account is at, going by whole words in its name. The longest name wins, so HBL Konnect is not HBL. */
    fun of(account: String): BankSender? {
        val name = " " + account.lowercase().map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("").trim().replace(Regex(" +"), " ") + " "
        if (others.any { " $it " in name }) return null
        return all.flatMap { b -> b.words.filter { " $it " in name }.map { b to it.length + if (b.name == "HBL Konnect") 100 else 0 } }.maxByOrNull { it.second }?.first
    }
    /** The banks among [accounts], then those whose app is one of the [installed] ones, each once. */
    fun among(accounts: List<String>, installed: Set<String> = emptySet()): List<BankSender> = (accounts.mapNotNull(::of) + all.filter { b -> b.packages.any { it in installed } }).distinct()
    fun byId(id: String): BankSender? = all.find { it.id == id }
    /** The bank whose app this is. A label or a similar package proves nothing, so only an exact match counts. */
    fun ofPackage(name: String): BankSender? = all.find { name in it.packages }
    fun ofSender(sender: String): BankSender? = all.find { SmsSender.matches(sender, it.senders.toSet()) }
}
