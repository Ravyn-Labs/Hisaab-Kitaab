package com.example.hisaabkitaab.domain.capture

/** Decides from the sender alone, before any text is read, whether a message may be read. Whole names only, never part of one. */
object SmsSender {
    const val MAX = 40

    /** Ignores case, spacing, punctuation and the invisible direction marks some SMS apps add. Blank when nothing usable is left. */
    fun normalize(raw: CharSequence): String = raw.filter { it.isLetterOrDigit() || it == '+' }.toString().lowercase()

    fun matches(shown: CharSequence, approved: Set<String>): Boolean {
        val name = normalize(shown)
        return name.isNotEmpty() && approved.any { normalize(it) == name }
    }

    /** An ordinary phone number. Banks send from short codes or names, so a number like this is never read as a bank. */
    fun isPhoneNumber(raw: CharSequence): Boolean = raw.count(Char::isDigit) >= 7 && raw.none(Char::isLetter)
    /** Two to six digits, as short codes are. */
    fun isShortCode(raw: CharSequence): Boolean = normalize(raw).let { it.length in 3..6 && it.all(Char::isDigit) }

    /**
     * Whether [shown] is a sender the user trusts. [address] is the number behind the name when Android gives one: a phone number
     * there means a contact, or a stranger, whose name only looks like a bank's. "~" marks a name the sender chose for itself.
     */
    fun trusted(shown: CharSequence, address: String?, approved: Set<String>, blocked: Set<String>, useDirectory: Boolean): Boolean {
        if ('~' in shown || '@' in shown || isPhoneNumber(shown)) return false
        if (address != null && address.startsWith("tel:", true) && isPhoneNumber(address.substring(4).replace("%2B", "+", true))) return false
        val name = normalize(shown)
        if (name.isEmpty() || name in blocked) return false
        return matches(shown, approved) || useDirectory && Banks.bySender(name) != null
    }

    /**
     * The newest message in a notification that is not split into messages. Some SMS apps list every unread message in [expanded],
     * oldest first, and only the newest in [short]. Read together, their amounts mix, and one login code hides every alert after it.
     */
    fun newest(short: CharSequence?, expanded: CharSequence?): CharSequence? =
        if (!short.isNullOrBlank() && expanded != null && expanded.trim().endsWith(short.trim())) short else expanded ?: short
}
