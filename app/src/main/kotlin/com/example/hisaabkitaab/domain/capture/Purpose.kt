package com.example.hisaabkitaab.domain.capture

/** Guesses a built-in category from who was paid. Only ever a suggestion, and the user's own rules come first. */
object Purpose {
    private fun words(s: String) = Regex("""(?<![\p{L}\d])(?:$s)(?![\p{L}\d])""", RegexOption.IGNORE_CASE)
    /** Checked in order, so a narrower group comes before a wider one. */
    private val shops = listOf(
        "food.groceries" to words("imtiaz|carrefour|metro cash|al-? ?fatah|naheed|chase ?up|hyperstar|utility stores?|grocer(?:y|ies)|super ?(?:market|mart|store)|karyana|kiryana|jalal sons|euro store|greenvalley|springs"),
        "food.coffee" to words("gloria jeans?|espresso|coffee|chai|chaaye|cafe|caffe|tim hortons|second cup|bakery|bakers?|gourmet|tehzeeb|dunkin|layers"),
        "food.restaurant" to words("kfc|mc ?donald'?s|pizza|burger|restaurant|biryani|savour|cheezious|optp|howdy|subway|food ?panda|bbq|karahi|tikka|kababjees|broadway|hardee'?s|dhaba|grill|kitchen|foods?"),
        "transport.ride" to words("careem|in-? ?drive|yango|bykea|uber|metro bus|daewoo|faisal movers|sky ?ways"),
        "transport.fuel" to words("pso|shell|total(?: ?parco)?|attock|hascol|caltex|go petrol|petrol(?:eum)?|filling station|fuel|cng|byco|cnergyico"),
        "transport.parking" to words("m-? ?tag|toll|motorway|parking|one network"),
        "bills.phone" to words("jazz|zong|telenor|ufone|onic|ptcl|nayatel|storm ?fiber|transworld|optix|wateen|mobile load|easy ?load|bundle|top ?up"),
        "bills.subscriptions" to words("netflix|spotify|youtube|google(?: one| play)?|apple\\.com|icloud|canva|openai|chatgpt|adobe|microsoft|tapmad|tamasha"),
        "bills" to words("k-? ?electric|lesco|iesco|mepco|fesco|gepco|pesco|hesco|sepco|qesco|tesco|sngpl|ssgc|sui (?:gas|northern|southern)|wasa|kwsb|electricity|gas bill|water bill|utility"),
        "health" to words("pharmacy|pharma|medical|medicos|hospital|clinic|laborator(?:y|ies)|lab|chughtai|dvago|d-? ?watson|fazal din|servaid|sehat|oladoc|shaukat khanum|dr\\.?"),
        "education" to words("university|school|college|academy|tuition|fast ?nuces|nuces|lums|nust|iba|comsats|udemy|coursera|books?|stationers?"),
        "entertainment" to words("cinema|cine ?pax|nueplex|universal cinemas|playstation|steam|gym|club|bookme"),
        "travel" to words("pia|airblue|serene ?air|fly ?jinnah|airsial|air ?arabia|emirates|sastaticket|hotel|booking\\.com|airbnb|railways?"),
        "shopping" to words("daraz|khaadi|gul ahmed|sapphire|outfitters|breakout|limelight|bata|servis|j\\.|junaid jamshed|sana safinaz|alkaram|ideas|miniso|temu|shein|telemart|priceoye|mall|garments|fabrics?|electronics"),
    )

    fun category(kind: AlertKind, party: String?, income: Boolean): String? {
        if (income) return when (kind) { AlertKind.SALARY -> "income.salary"; AlertKind.PROFIT -> "income.other"; else -> null }
        return when (kind) {
            AlertKind.FEE -> "fees"
            AlertKind.TOPUP -> "bills.phone"
            // A person can share a shop's name, so names in transfers say nothing about what was bought.
            AlertKind.TRANSFER, AlertKind.ATM, AlertKind.CARD_BILL, AlertKind.LOAN -> null
            else -> party?.let { p -> shops.firstOrNull { it.second.containsMatchIn(p) }?.first } ?: "bills".takeIf { kind == AlertKind.BILL }
        }
    }
}
