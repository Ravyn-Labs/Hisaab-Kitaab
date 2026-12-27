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
    val byDefault get() = proof != Proof.LISTED
}

/** The SMS numbers of Pakistani banks and wallets. A bank whose number could not be found is left out, never guessed. */
object BankSenders {
    val all = listOf(
        BankSender("Al Baraka Bank", listOf("3442"), Proof.OWN_NUMBER, listOf("al baraka", "albaraka")),
        BankSender("Allied Bank", listOf("9080"), Proof.OWN_NUMBER, listOf("allied", "abl", "myabl")),
        BankSender("Askari Bank", listOf("8870"), Proof.LISTED, listOf("askari", "akbl")),
        BankSender("Bank Alfalah", listOf("8287"), Proof.ALERTS, listOf("alfalah", "alfa")),
        BankSender("Bank AL Habib", listOf("8810"), Proof.OWN_NUMBER, listOf("al habib", "alhabib", "bahl")),
        BankSender("Bank of Punjab", listOf("9267", "BOP Info"), Proof.ALERTS, listOf("bank of punjab", "bop", "digibop")),
        BankSender("Easypaisa", listOf("3737"), Proof.ALERTS, listOf("easypaisa", "easy paisa"), setOf("pk.com.telenor.phoenix")),
        BankSender("Faysal Bank", listOf("8757"), Proof.LISTED, listOf("faysal")),
        BankSender("HabibMetro", listOf("9355"), Proof.OWN_NUMBER, listOf("habibmetro", "habib metro", "habib metropolitan")),
        BankSender("HBL", listOf("4250"), Proof.OWN_NUMBER, listOf("hbl", "habib bank")),
        BankSender("HBL Konnect", listOf("8425"), Proof.ALERTS, listOf("konnect")),
        BankSender("JazzCash", listOf("8558"), Proof.ALERTS, listOf("jazzcash", "jazz cash"), setOf("com.techlogix.mobilinkcustomer")),
        BankSender("Khushhali Microfinance Bank", listOf("8023", "80037"), Proof.ALERTS, listOf("khushhali", "khushali")),
        BankSender("MCB Bank", listOf("6222"), Proof.ALERTS, listOf("mcb")),
        BankSender("Meezan Bank", listOf("8079"), Proof.ALERTS, listOf("meezan"), setOf("invo8.meezan.mb")),
        BankSender("National Bank of Pakistan", listOf("8627"), Proof.OWN_NUMBER, listOf("national bank", "nbp")),
        BankSender("NayaPay", listOf("8729"), Proof.LISTED, listOf("nayapay", "naya pay")),
        BankSender("SadaPay", listOf("8890"), Proof.LISTED, listOf("sadapay", "sada pay"), setOf("com.sadapay.app")),
        BankSender("Sindh Bank", listOf("8987"), Proof.OWN_NUMBER, listOf("sindh bank")),
        BankSender("Standard Chartered", listOf("7220"), Proof.OWN_NUMBER, listOf("standard chartered", "scb")),
        BankSender("UBL", listOf("8257"), Proof.OWN_NUMBER, listOf("ubl", "united bank", "omni")),
        BankSender("UPaisa", listOf("8011"), Proof.LISTED, listOf("upaisa")),
        BankSender("Zindigi", listOf("9991"), Proof.ALERTS, listOf("zindigi")),
    )

    /** Separate banks with a similar name. Their numbers are not known. */
    private val others = listOf("mcb islamic", "hbl microfinance", "first microfinance", "hbl asset", "mcb funds", "ubl funds")

    /** The bank an account is at, going by whole words in its name. The longest name wins, so HBL Konnect is not HBL. */
    fun of(account: String): BankSender? {
        val name = " " + account.lowercase().map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("").trim().replace(Regex(" +"), " ") + " "
        if (others.any { " $it " in name }) return null
        return all.flatMap { b -> b.words.filter { " $it " in name }.map { b to it.length + if (b.name == "HBL Konnect") 100 else 0 } }.maxByOrNull { it.second }?.first
    }
    /** The banks among [accounts], each once. */
    fun among(accounts: List<String>): List<BankSender> = accounts.mapNotNull(::of).distinct()
    fun byId(id: String): BankSender? = all.find { it.id == id }
    /** The bank whose app this is. A label or a similar package proves nothing, so only an exact match counts. */
    fun ofPackage(name: String): BankSender? = all.find { name in it.packages }
    fun ofSender(sender: String): BankSender? = all.find { SmsSender.matches(sender, it.senders.toSet()) }
}
