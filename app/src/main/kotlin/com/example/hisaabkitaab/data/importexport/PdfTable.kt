package com.example.hisaabkitaab.data.importexport

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** One word on a page and where it stands. [page] counts from 1. Distances are the page's own units, downwards and to the right. */
data class Word(val page: Int, val text: String, val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val middle get() = (top + bottom) / 2; val height get() = bottom - top }
/** Where a row was found, to point the user back at it. */
data class RowPlace(val page: Int, val row: Int)
sealed interface PdfTableResult {
    data class Found(val file: StatementFile) : PdfTableResult
    data object NoText : PdfTableResult
    data object NoTable : PdfTableResult
    data object ForeignCurrency : PdfTableResult
    data object SeveralAccounts : PdfTableResult
}

/**
 * Rebuilds the table of a statement from where its words stand. The order in which a PDF stores its text says nothing about its
 * columns, so only positions are used. What does not fit a column stays visible as a problem row; no figure is made up or moved.
 */
object PdfTable {
    private class Cell(val text: String, val left: Float, val right: Float)
    private class Line(val page: Int, val words: List<Word>) { val middle = words.map { it.middle }.average().toFloat(); val height = words.maxOf { it.height }; val text = words.joinToString(" ") { it.text } }
    private enum class Role { DATE, MONEY, TEXT }

    private val FIGURE = Regex("""^[(\-−+]?(?:PKR|Rs\.?|₨|USD|EUR|GBP|AED|SAR|[$€£])?[(\-−+]?\d[\d,]*(?:\.\d+)?\)?-?(?:cr|dr)?\.?$""", RegexOption.IGNORE_CASE)
    private val SIDE = Regex("""^\(?(?:dr|cr)\.?\)?$""", RegexOption.IGNORE_CASE)
    private val COIN = Regex("""^(?:PKR|Rs\.?|₨|USD|EUR|GBP|AED|SAR|[$€£])$""", RegexOption.IGNORE_CASE)
    /** The foot of a page. Its numbers are not amounts. */
    private val FOOTER = Regex("""\bpage ?(?:no\.?)?:? ?\d+\b|^\s*\d+ (?:of|/) \d+\s*$""", RegexOption.IGNORE_CASE)
    private val FOREIGN = Regex("""\b(?:currency|statement in|amounts? in|balance in)\b[ :()-]{0,4}(?:USD|EUR|GBP|AED|SAR|US dollars?|euros?)\b""", RegexOption.IGNORE_CASE)
    private val ACCOUNT = Regex("""\b(?:account|a/c)(?: ?(?:no|number|#))\.?[ :#-]{0,3}([\dXx*-]{6,30})""", RegexOption.IGNORE_CASE)
    private val IBAN = Regex("""\bPK\d{2} ?[A-Z]{4}[ \d]{16,24}\b""")

    fun build(words: List<Word>): PdfTableResult {
        if (words.none { it.text.isNotBlank() }) return PdfTableResult.NoText
        val pages = words.filter { it.text.isNotBlank() }.groupBy { it.page }.toSortedMap().mapValues { (p, w) -> lines(p, w) }
        var columns: List<Cell>? = null; var roles: List<Role> = emptyList(); var names: List<String> = emptyList()
        val rows = ArrayList<MutableList<String>>(); val places = ArrayList<RowPlace>(); val above = StringBuilder()
        for ((page, lines) in pages) {
            // A page that repeats the heading is read from there. One that does not carries on with the columns it had.
            val at = lines.indexOfFirst { heading(it) != null }
            if (at < 0 && columns == null) { lines.forEach { above.append(it.text).append('\n') }; continue }
            if (at >= 0) { val cells = heading(lines[at])!!
                lines.take(at).forEach { above.append(it.text).append('\n') }
                // Another set of columns further on is another table. It is not forced into the first one.
                if (columns != null && cells.size != columns.size) continue
                columns = cells; if (names.isEmpty()) { names = cells.map { it.text }; roles = roles(names) } }
            var n = 0; var last: Line? = null
            for (line in lines.drop(at + 1)) {
                if (heading(line) != null) { last = null; continue }
                val row = place(line, columns!!, roles); val hasMoney = row.indices.any { roles[it] == Role.MONEY && row[it].isNotEmpty() }; val hasDate = row.indices.any { roles[it] == Role.DATE && row[it].any(Char::isDigit) }
                if (!hasDate && FOOTER.containsMatchIn(line.text)) { last = null; continue }
                if (hasMoney || hasDate) { rows += row; places += RowPlace(page, ++n); last = line }
                // The rest of a long description stands right below its row.
                else { val before = last
                    if (before != null && line.middle - before.middle < 1.9f * max(before.height, line.height)) { val text = roles.indexOf(Role.TEXT); if (text >= 0) rows.last()[text] = (rows.last()[text] + " " + row.filter { it.isNotEmpty() }.joinToString(" ")).trim(); last = line } else last = null }
            }
        }
        if (FOREIGN.containsMatchIn(above)) return PdfTableResult.ForeignCurrency
        if ((ACCOUNT.findAll(above).map { it.groupValues[1] }.toSet().size) > 1 || IBAN.findAll(above).map { it.value.replace(" ", "") }.toSet().size > 1) return PdfTableResult.SeveralAccounts
        val header = columns?.let { names } ?: return PdfTableResult.NoTable
        if (rows.isEmpty()) return PdfTableResult.NoTable
        val found = StatementPlanner.detect(listOf(header) + rows) ?: return PdfTableResult.NoTable
        return PdfTableResult.Found(found.copy(places = places))
    }

    private fun lines(page: Int, words: List<Word>): List<Line> {
        val out = ArrayList<MutableList<Word>>()
        words.sortedWith(compareBy({ it.middle }, { it.left })).forEach { w ->
            val line = out.lastOrNull()?.takeIf { l -> abs(l.map { it.middle }.average() - w.middle) < min(l.maxOf { it.height }, w.height) * .5f }
            if (line != null) line += w else out += mutableListOf(w) }
        return out.map { l -> Line(page, l.sortedBy { it.left }) }
    }

    /** The headings of a statement, or null when this line is not one. Words close together are one heading, such as "Value Date". */
    private fun heading(line: Line): List<Cell>? {
        if (line.words.size < 3 || line.words.any { FIGURE.matches(it.text) }) return null
        val cells = ArrayList<Cell>()
        line.words.forEach { w -> val c = cells.lastOrNull(); if (c != null && w.left - c.right < w.height * .55f) cells[cells.lastIndex] = Cell(c.text + " " + w.text, c.left, w.right) else cells += Cell(w.text, w.left, w.right) }
        return cells.takeIf { StatementPlanner.columnsOf(it.map { c -> c.text }) != null }
    }

    private fun roles(names: List<String>): List<Role> { val c = StatementPlanner.columnsOf(names)!!; val money = setOfNotNull(c.debit, c.credit, c.amount, c.balance)
        return names.indices.map { i -> if (i in money) Role.MONEY else if (i == c.date || names[i].contains("date", true)) Role.DATE else Role.TEXT } }

    private fun place(line: Line, columns: List<Cell>, roles: List<Role>): MutableList<String> {
        val out = MutableList(columns.size) { "" }; fun put(i: Int, t: String) { out[i] = (out[i] + " " + t).trim() }
        val money = columns.indices.filter { roles[it] == Role.MONEY }; val firstMoney = money.minOfOrNull { columns[it].left } ?: Float.MAX_VALUE
        var i = 0; var lastMoney = -1
        while (i < line.words.size) { val w = line.words[i]
            // "Rs. 1,250" and "PKR 50" are one figure.
            val next = line.words.getOrNull(i + 1); val coin = COIN.matches(w.text) && next != null && FIGURE.matches(next.text)
            val left = w.left; val right = if (coin) next!!.right else w.right; val text = if (coin) w.text + " " + next!!.text else w.text
            val figure = coin || FIGURE.matches(w.text)
            // Figures are set flush right under their heading, sometimes flush left. A long description may run up to them, but not over them.
            val near = if (!figure) null else money.minByOrNull { c -> minOf(abs(right - columns[c].right), abs(left - columns[c].left), abs((left + right) / 2 - (columns[c].left + columns[c].right) / 2)) }
            val fits = near?.takeIf { c -> val before = columns.getOrNull(c - 1); right > columns[c].left - w.height && left > (before?.let { (it.left + it.right) / 2 } ?: -Float.MAX_VALUE) && (c in money && (c != money.minByOrNull { columns[it].left } || right >= firstMoney)) }
            if (fits != null) { put(fits, text); lastMoney = fits }
            else if (SIDE.matches(w.text) && lastMoney >= 0) put(lastMoney, w.text)
            else {
                // Words belong to the last heading that starts at or before them.
                val c = columns.indices.filter { roles[it] != Role.MONEY }.lastOrNull { columns[it].left <= w.left + w.height * .8f } ?: columns.indices.first { roles[it] != Role.MONEY }
                put(c, text) }
            i += if (coin) 2 else 1 }
        return out
    }
}
