package com.example.hisaabkitaab.domain.capture

/** Compares the sender an SMS app shows with the senders the user approved. Whole names only, never part of one. */
object SmsSender {
    const val MAX = 40

    /** Ignores case, spacing, punctuation and the invisible direction marks some SMS apps add. Blank when nothing usable is left. */
    fun normalize(raw: CharSequence): String = raw.filter { it.isLetterOrDigit() || it == '+' }.toString().lowercase()

    fun matches(shown: CharSequence, approved: Set<String>): Boolean {
        val name = normalize(shown)
        return name.isNotEmpty() && approved.any { normalize(it) == name }
    }

    /** A saved contact may replace the short code on screen. Prefer an explicit telephone
     * address from the SMS app, never a partial match against a contact or a message body. */
    fun identity(name: CharSequence?, uri: String?): CharSequence? =
        if (uri != null && uri.startsWith("tel:", ignoreCase = true)) uri.drop(4) else name

    /** Some phones write the number of unread messages behind the sender: "8079 (2)". Only for a sender already approved, and only a plain count. */
    fun withoutCount(shown: CharSequence, approved: Set<String>): CharSequence =
        COUNTED.matchEntire(shown.trim().filterNot { it.category == CharCategory.FORMAT })?.groupValues?.get(1)?.takeIf { matches(it, approved) } ?: shown
    private val COUNTED = Regex("""(.{1,40}?) ?\(([1-9]\d?)\)""")

    /**
     * The newest message in a notification that is not split into messages. Some SMS apps list every unread message in [expanded],
     * oldest first, and only the newest in [short]. Read together, their amounts mix, and one login code hides every alert after it.
     */
    fun newest(short: CharSequence?, expanded: CharSequence?): CharSequence? =
        if (!short.isNullOrBlank() && expanded != null && expanded.trim().endsWith(short.trim())) short else expanded ?: short
}
