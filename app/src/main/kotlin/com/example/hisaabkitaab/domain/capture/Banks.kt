package com.example.hisaabkitaab.domain.capture

/**
 * A bank or wallet in Pakistan. [codes] are the short numbers its messages come from and [names] the sender names, both
 * compared whole. They come from public lists, not from the banks, so a code that lists disagree about is left out.
 * [iban] is the four letters that name the bank inside an IBAN. [words] find it in a sentence.
 */
class Bank(val id: String, val name: String, val iban: String? = null, val codes: Set<String> = emptySet(), val names: Set<String> = emptySet(), words: String, /** The helpline many alerts end with. */ val uan: String? = null) {
    val words = Regex("""(?<![\p{L}\d])(?:$words)(?![\p{L}\d])""", RegexOption.IGNORE_CASE)
}

object Banks {
    val all = listOf(
        Bank("meezan", "Meezan Bank", "MEZN", setOf("8079", "8078"), setOf("meezan", "meezanbank", "meezanbnk"), "meezan(?: bank)?|MBL", "111331331"),
        Bank("hbl", "HBL", "HABB", setOf("4250", "14250"), setOf("hbl", "hblpay", "hblalert", "hblalerts", "hblbank"), "HBL|habib bank"),
        Bank("konnect", "HBL Konnect", null, setOf("8425"), setOf("konnect", "hblkonnect"), "(?:HBL )?konnect"),
        Bank("ubl", "UBL", "UNIL", setOf("8257"), setOf("ubl", "ublbank", "ubldigital", "ublalerts"), "UBL|united bank"),
        Bank("mcb", "MCB Bank", "MUCB", setOf("6222"), setOf("mcb", "mcbbank", "mcblive", "mcbalerts"), "MCB(?: bank)?"),
        Bank("alfalah", "Bank Alfalah", "ALFH", setOf("8287"), setOf("alfalah", "bankalfalah", "bafl", "alfa"), "(?:bank )?al-?falah|BAFL"),
        Bank("allied", "Allied Bank", "ABPA", setOf("9080"), setOf("abl", "alliedbank", "myabl", "ablbank"), "allied bank|ABL"),
        Bank("askari", "Askari Bank", "ASCM", setOf("8870"), setOf("askari", "askaribank", "akbl"), "askari(?: bank)?|AKBL"),
        Bank("faysal", "Faysal Bank", "FAYS", setOf("8757"), setOf("faysalbank", "faysal", "digibank"), "faysal(?: bank)?|FBL"),
        Bank("nbp", "National Bank", "NBPA", setOf("9060"), setOf("nbp", "nbpalerts", "nationalbank"), "NBP|national bank(?: of pakistan)?"),
        Bank("sindh", "Sindh Bank", "SIND", setOf("8987"), setOf("sindhbank"), "sindh bank"),
        Bank("alhabib", "Bank AL Habib", "BAHL", emptySet(), setOf("bahl", "bankalhabib", "alhabib"), "bank al-? ?habib|BAHL"),
        Bank("habibmetro", "HabibMetro", "MPBL", emptySet(), setOf("habibmetro", "hmb"), "habib ?metro(?:politan)?(?: bank)?|HMB"),
        Bank("standard", "Standard Chartered", "SCBL", emptySet(), setOf("scb", "stanchart", "scbpk", "sc"), "standard chartered|SCB"),
        Bank("bankislami", "BankIslami", "BKIP", emptySet(), setOf("bankislami"), "bank ?islami"),
        Bank("js", "JS Bank", "JSBL", emptySet(), setOf("jsbank", "jsbl", "zindigi"), "JS bank|zindigi"),
        Bank("soneri", "Soneri Bank", "SONE", emptySet(), setOf("soneri", "soneribank"), "soneri(?: bank)?"),
        Bank("dib", "Dubai Islamic Bank", "DUIB", emptySet(), setOf("dib", "dibpk"), "dubai islamic(?: bank)?|DIB"),
        Bank("punjab", "Bank of Punjab", "BPUN", emptySet(), setOf("bop", "bankofpunjab"), "bank of punjab|BOP"),
        Bank("easypaisa", "Easypaisa", "TMFB", setOf("3737"), setOf("easypaisa", "telenorbank"), "easy ?paisa|telenor (?:microfinance )?bank"),
        Bank("jazzcash", "JazzCash", "JCMA", setOf("8558"), setOf("jazzcash", "jazzcashpk"), "jazz ?-?cash|mobilink(?: microfinance)? bank"),
        Bank("sadapay", "SadaPay", "SADA", setOf("8890"), setOf("sadapay"), "sada ?pay"),
        Bank("nayapay", "NayaPay", "NAYA", setOf("8729"), setOf("nayapay"), "naya ?pay"),
        Bank("upaisa", "UPaisa", "UMBL", setOf("8011"), setOf("upaisa", "ubank"), "u ?paisa|u ?bank"),
    )
    private val byId = all.associateBy { it.id }
    fun byId(id: String?) = byId[id]
    /** The bank behind a normalized sender, compared whole. */
    fun bySender(normalized: String): Bank? = all.firstOrNull { normalized in it.codes || normalized in it.names }
    fun byIban(code: String): Bank? = code.uppercase().let { c -> all.firstOrNull { it.iban == c } }
}
