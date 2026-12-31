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
    private enum class Role { DATE, MONEY, SIDE, TEXT }

    private val FIGURE = Regex("""^[(\-−+]?(?:PKR|Rs\.?|₨|USD|EUR|GBP|AED|SAR|[$€£])?[(\-−+]?\d[\d,]*(?:\.\d+)?\)?-?(?:\(?(?:cr|dr)\.?\)?)?\.?$""", RegexOption.IGNORE_CASE)
    private val SIDE = Regex("""^\(?(?:dr|cr)\.?\)?$""", RegexOption.IGNORE_CASE)
    private val COIN = Regex("""^(?:PKR|Rs\.?|₨|USD|EUR|GBP|AED|SAR|[$€£])$""", RegexOption.IGNORE_CASE)
    /** The foot of a page. Its numbers are not amounts. */
    private val FOOTER = Regex("""\bpage ?(?:no\.?)?:? ?\d+\b|^\s*\d+ (?:of|/) \d+\s*$""", RegexOption.IGNORE_CASE)
    private val FOREIGN = Regex("""\b(?:currency|statement in|amounts? in|balance in)\b[ :()-]{0,4}(?:USD|EUR|GBP|AED|SAR|US dollars?|euros?)\b""", RegexOption.IGNORE_CASE)
    private val FOREIGN_HEADER = Regex("""\b(?:USD|EUR|GBP|AED|SAR)\b|[$€£]""", RegexOption.IGNORE_CASE)
    private val ACCOUNT = Regex("""\b(?:account|a/c)(?: ?(?:no|number|#))\.?[ :#-]{0,3}([\dXx*-]{6,30})""", RegexOption.IGNORE_CASE)
    private val IBAN = Regex("""\bPK\d{2} ?[A-Z]{4}[ \d]{16,24}\b""")

    fun build(words: List<Word>): PdfTableResult {
        if (words.none { it.text.isNotBlank() }) return PdfTableResult.NoText
        val pages = words.filter { it.text.isNotBlank() }.groupBy { it.page }.toSortedMap().mapValues { (p, w) -> lines(p, w) }
        var columns: List<Cell>? = null; var roles: List<Role> = emptyList(); var names: List<String> = emptyList()
        val rows = ArrayList<MutableList<String>>(); val places = ArrayList<RowPlace>(); val above = StringBuilder()
        for ((page, lines) in pages) {
            // Carry the layout across page breaks unless the page has its own heading.
            val first = lines.indices.firstNotNullOfOrNull { i -> heading(lines, i) }
            if (first == null && columns == null) { lines.forEach { above.append(it.text).append('\n') }; continue }
            first?.let { h -> lines.take(h.start).forEach { above.append(it.text).append('\n') } }
            var i = first?.start ?: 0
            var n = 0; var last: Line? = null
            while (i < lines.size) {
                val h = if (i == first?.start) first else heading(lines, i)
                if (h != null) {
                    val next = h.cells.map { it.text }
                    if (next.any(FOREIGN_HEADER::containsMatchIn)) return PdfTableResult.ForeignCurrency
                    // Even equal column counts can put debit and credit in opposite places.
                    if (columns != null && (names.size != next.size ||
                            StatementPlanner.columnsOf(names) != StatementPlanner.columnsOf(next))) return PdfTableResult.NoTable
                    columns = h.cells
                    names = next
                    roles = roles(names)
                    i = h.end
                    last = null
                    continue
                }
                val line = lines[i++]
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

    private class Heading(val start: Int, val end: Int, val cells: List<Cell>)
    private val HEADER_WORD = Regex("""\b(date|dt|posting|txn|transaction|value|debits?|credits?|withdrawals?|deposits?|dr|cr|amount|amt|balance|bal)\b""", RegexOption.IGNORE_CASE)

    private fun headerCells(line: Line): List<Cell> {
        val cells = ArrayList<Cell>()
        for (w in line.words) {
            val c = cells.lastOrNull()
            if (c != null && w.left - c.right < w.height * .55f) {
                cells[cells.lastIndex] = Cell(c.text + " " + w.text, c.left, w.right)
            } else cells += Cell(w.text, w.left, w.right)
        }
        return cells
    }

    /** Rejoin stacked labels only where their horizontal spans overlap. Never merge a data row. */
    private fun heading(lines: List<Line>, i: Int): Heading? {
        val top = lines[i]
        fun label(line: Line) = line.words.size <= 60 && !line.text.any(Char::isDigit) && HEADER_WORD.containsMatchIn(line.text)
        if (!label(top)) return null
        val cells = headerCells(top).toMutableList()
        fun usable(): Boolean {
            if (cells.size < 3) return false
            val columns = StatementPlanner.columnsOf(cells.map { it.text }) ?: return false
            // Two equal amount labels without their upper line have lost their direction.
            return columns.amount == null || cells.count { it.text.equals(cells[columns.amount].text, true) } == 1
        }
        if (usable()) return Heading(i, i + 1, cells)
        val below = lines.getOrNull(i + 1) ?: return null
        if (!label(below) || below.middle - top.middle > 2f * max(top.height, below.height)) return null
        var joined = false
        for (lower in headerCells(below)) {
            val overlap = cells.indices.filter { cells[it].left < lower.right && cells[it].right > lower.left }
            when (overlap.size) {
                0 -> cells += lower
                1 -> {
                    val k = overlap.single()
                    val upper = cells[k]
                    cells[k] = Cell(upper.text + " " + lower.text, min(upper.left, lower.left), max(upper.right, lower.right))
                    joined = true
                }
                else -> return null
            }
        }
        cells.sortBy { it.left }
        return if (joined && usable()) Heading(i, i + 2, cells) else null
    }

    private fun roles(names: List<String>): List<Role> { val c = StatementPlanner.columnsOf(names)!!; val money = setOfNotNull(c.debit, c.credit, c.amount, c.balance)
        return names.indices.map { i -> if (i in money) Role.MONEY else if (i == c.type) Role.SIDE else if (i == c.date || names[i].contains("date", true)) Role.DATE else Role.TEXT } }

    private fun place(line: Line, columns: List<Cell>, roles: List<Role>): MutableList<String> {
        val out = MutableList(columns.size) { "" }; fun put(i: Int, t: String) { out[i] = (out[i] + " " + t).trim() }
        val money = columns.indices.filter { roles[it] == Role.MONEY }; val firstMoney = money.minOfOrNull { columns[it].left } ?: Float.MAX_VALUE
        var i = 0; var lastMoney = -1
        while (i < line.words.size) { val w = line.words[i]
            // "Rs. 1,250" and "PKR 50" are one figure.
            val next = line.words.getOrNull(i + 1); val coin = COIN.matches(w.text) && next != null && FIGURE.matches(next.text)
            val left = w.left; val right = if (coin) next.right else w.right; val text = if (coin) w.text + " " + next.text else w.text
            val figure = coin || FIGURE.matches(w.text)
            // Figures are set flush right under their heading, sometimes flush left. A long description may run up to them, but not over them.
            val near = if (!figure) null else money.minByOrNull { c -> minOf(abs(right - columns[c].right), abs(left - columns[c].left), abs((left + right) / 2 - (columns[c].left + columns[c].right) / 2)) }
            val fits = near?.takeIf { c -> val before = columns.getOrNull(c - 1); right > columns[c].left - w.height && left > (before?.let { (it.left + it.right) / 2 } ?: -Float.MAX_VALUE) && (c in money && (c != money.minByOrNull { columns[it].left } || right >= firstMoney)) }
            if (fits != null) { put(fits, text); lastMoney = fits }
            else if (SIDE.matches(w.text) && lastMoney >= 0) {
                val side = roles.indexOf(Role.SIDE)
                // A separate Dr/Cr column belongs to the transaction, never to its balance.
                if (side >= 0 && left >= columns[side].left - w.height && left <= columns[side].right + w.height) put(side, w.text)
                else put(lastMoney, w.text)
            }
            else {
                // Words belong to the last heading that starts at or before them.
                val c = columns.indices.filter { roles[it] != Role.MONEY }.lastOrNull { columns[it].left <= w.left + w.height * .8f } ?: columns.indices.first { roles[it] != Role.MONEY }
                put(c, text) }
            i += if (coin) 2 else 1 }
        return out
    }
}
