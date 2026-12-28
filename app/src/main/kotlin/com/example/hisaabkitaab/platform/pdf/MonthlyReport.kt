package com.example.hisaabkitaab.platform.pdf

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.example.hisaabkitaab.core.money.formatPkr
import com.example.hisaabkitaab.core.time.Period
import com.example.hisaabkitaab.data.local.DueItem
import com.example.hisaabkitaab.data.local.EntryWeight
import com.example.hisaabkitaab.data.local.ReportPayment
import java.io.OutputStream
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Two pages of summaries, with a category breakdown when the charts need grouping. */
internal class MonthlyReport(
    private val period: Period,
    private val today: LocalDate,
    private val entries: List<EntryWeight>,
    private val names: Map<String, String>,
    private val paid: List<ReportPayment>,
    private val due: List<DueItem>,
) {
    private data class Category(val name: String, val amount: Long)

    private val ink = 0xFF352027.toInt()
    private val muted = 0xFF69545C.toInt()
    private val line = 0xFFEBDDE1.toInt()
    private val paper = 0xFFFBF5F6.toInt()
    private val palette = intArrayOf(0xFF9C3A59.toInt(), 0xFF286E61.toInt(), 0xFFAD6326.toInt(), 0xFF725195.toInt(), 0xFF3D6C9E.toInt(), 0xFF8B6F5C.toInt())
    private val font = Paint(Paint.ANTI_ALIAS_FLAG)
    private val regular = Typeface.create("sans-serif", Typeface.NORMAL)
    private val bold = Typeface.create("sans-serif", Typeface.BOLD)
    private val date = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())
    private val shortDate = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())
    private val income = entries.sumOf { it.income }
    private val spending = entries.sumOf { it.spending }
    private val spendingCategories = categories(EntryWeight::spending)
    private val incomeCategories = categories(EntryWeight::income)
    private val needsBreakdown = listOf(spendingCategories, incomeCategories).any { amounts ->
        amounts.size > palette.size || amounts.any { it.amount < 0 }
    }
    private val pages = if (needsBreakdown) 3 else 2

    fun writeTo(stream: OutputStream) {
        val document = PdfDocument()
        try {
            page(document, 1, "Spending") {
                summary(this)
                val amounts = spendingCategories
                chart(this, 280f, "Spending by category", amounts)
                val offsets = amounts.filter { it.amount < 0 }.sumOf { -it.amount }
                if (offsets > 0) text(this, "Categories with net refunds reduce total spending by ${formatPkr(offsets)}.", 44f, 505f, 11f, muted)
                section(this, "Categories to note", 548f)
                val misc = amounts.filter { it.name.equals("Other", true) || it.name.equals("Extras", true) }
                val highlights = (misc + amounts.filter { it.amount > 0 }).distinct().take(4)
                if (highlights.isEmpty()) text(this, "No spending was recorded in this period.", 44f, 580f, 12f, muted)
                highlights.forEachIndexed { i, item -> row(this, item.name, formatPkr(item.amount), 579f + i * 29f) }
            }
            page(document, 2, "Money received") {
                chart(this, 158f, "${formatPkr(income)} received by category", incomeCategories)
                section(this, "Regular payments recorded", 404f)
                val paidEnd = payments(this, paid.map { "${shortDate.format(LocalDate.ofEpochDay(it.epochDay))}  /  ${it.title}" to it.minor }, 432f, "No linked regular payments recorded.")
                val billTitle = maxOf(505f, paidEnd + 42f)
                section(this, "Bills still open in this period", billTitle)
                payments(this, due.map { "${shortDate.format(LocalDate.ofEpochDay(it.dueDay))}  /  ${it.item.title}" to it.item.amountMinor }, billTitle + 28f, "No open bills for this period.")
            }
            if (needsBreakdown) page(document, 3, "Category breakdown") {
                categoryColumn(this, "Spent", spendingCategories, 44f)
                categoryColumn(this, "Received", incomeCategories, 307f)
            }
            document.writeTo(stream)
        } finally {
            document.close()
        }
    }

    private fun categories(amount: (EntryWeight) -> Long): List<Category> = entries.groupBy { it.categoryId }
        .map { (id, rows) -> Category(names[id] ?: "Uncategorised", rows.sumOf(amount)) }
        .filter { it.amount != 0L }
        .sortedByDescending { it.amount }

    private fun page(document: PdfDocument, number: Int, title: String, content: Canvas.() -> Unit) {
        val page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, number).create())
        try {
            val canvas = page.canvas
            text(canvas, "HISAAB KITAAB  /  MONTHLY REPORT", 44f, 51f, 11f, palette[0], true)
            text(canvas, title, 44f, 91f, 30f, ink, true)
            text(canvas, "${date.format(period.start)} to ${date.format(period.endExclusive.minusDays(1))}", 44f, 117f, 12f, muted)
            if (today < period.endExclusive.minusDays(1)) {
                text(canvas, "Recorded through ${date.format(today)}", 44f, 138f, 10f, muted)
            }
            canvas.content()
            rule(canvas, 786f)
            text(canvas, "All accounts  /  PKR", 44f, 807f, 10f, muted)
            right(canvas, "$number / $pages", 551f, 807f, 10f, muted)
        } finally {
            document.finishPage(page)
        }
    }

    private fun summary(canvas: Canvas) {
        val cards = listOf("Spent" to spending, "Received" to income, "Net received" to income - spending)
        cards.forEachIndexed { index, (label, amount) ->
            val left = 44f + index * 172f
            font.color = paper
            canvas.drawRoundRect(left, 158f, left + 163f, 229f, 10f, 10f, font)
            text(canvas, label, left + 13f, 182f, 11f, muted)
            text(canvas, formatPkr(amount), left + 13f, 208f, 16f, ink, true, 137f)
        }
    }

    private fun chart(canvas: Canvas, y: Float, title: String, categories: List<Category>) {
        section(canvas, title, y)
        val positive = categories.filter { it.amount > 0 }
        if (positive.isEmpty()) {
            text(canvas, "No positive category amounts for this chart.", 44f, y + 35f, 12f, muted)
            return
        }
        val slices = if (positive.size <= palette.size) positive else positive.take(palette.size - 1) +
            Category("Remaining categories", positive.drop(palette.size - 1).sumOf { it.amount })
        val total = slices.sumOf { it.amount }
        val bounds = RectF(49f, y + 22f, 221f, y + 194f)
        var angle = -90f
        slices.forEachIndexed { index, category ->
            val ratio = category.amount.toDouble() / total
            val sweep = if (index == slices.lastIndex) 270f - angle else (ratio * 360).toFloat()
            font.color = palette[index]
            canvas.drawArc(bounds, angle, sweep, true, font)
            val rowY = y + 41f + index * 27f
            canvas.drawCircle(254f, rowY - 4f, 4f, font)
            text(canvas, category.name, 267f, rowY, 11f, ink, width = 138f)
            right(canvas, "${formatPkr(category.amount)}  ·  ${String.format(Locale.getDefault(), "%.1f%%", ratio * 100)}", 550f, rowY, 10f, muted)
            angle += sweep
        }
    }

    private fun payments(canvas: Canvas, rows: List<Pair<String, Long>>, top: Float, empty: String): Float {
        if (rows.isEmpty()) {
            text(canvas, empty, 44f, top, 12f, muted)
            return top
        }
        var y = top
        rows.take(4).forEach { (label, amount) ->
            row(canvas, label, formatPkr(amount), y)
            y += 24f
        }
        val remaining = rows.drop(4)
        if (remaining.isNotEmpty()) {
            row(canvas, "${remaining.size} more", formatPkr(remaining.sumOf { it.second }), y)
            y += 24f
        }
        row(canvas, "Total", formatPkr(rows.sumOf { it.second }), y)
        return y
    }

    private fun categoryColumn(canvas: Canvas, title: String, categories: List<Category>, x: Float) {
        text(canvas, title, x, 177f, 16f, ink, true)
        if (categories.isEmpty()) {
            text(canvas, "No activity", x, 203f, 11f, muted)
            return
        }
        val rows = if (categories.size <= 30) categories else categories.take(29) +
            Category("${categories.size - 29} more categories", categories.drop(29).sumOf { it.amount })
        rows.forEachIndexed { index, value ->
            val y = 203f + 19f * index
            text(canvas, value.name, x, y, 10f, ink, width = 142f)
            right(canvas, formatPkr(value.amount), x + 244f, y, 10f, muted)
        }
    }

    private fun section(canvas: Canvas, title: String, y: Float) = text(canvas, title, 44f, y, 16f, ink, true)
    private fun row(canvas: Canvas, label: String, value: String, y: Float) {
        text(canvas, label, 44f, y, 12f, ink, width = 350f)
        right(canvas, value, 551f, y, 11f, muted)
        rule(canvas, y + 7f)
    }

    private fun rule(canvas: Canvas, y: Float) {
        font.color = line
        canvas.drawRect(44f, y, 551f, y + 1f, font)
    }

    private fun style(size: Float, color: Int, strong: Boolean = false) {
        font.textSize = size
        font.typeface = if (strong) bold else regular
        font.color = color
    }

    private fun text(canvas: Canvas, value: String, x: Float, y: Float, size: Float, color: Int, strong: Boolean = false, width: Float = 507f) {
        style(size, color, strong)
        val label = value.replace(Regex("[\\r\\n\\t]+"), " ")
        val count = font.breakText(label, true, width - font.measureText("…"), null)
        canvas.drawText(if (font.measureText(label) <= width) label else label.take(count) + "…", x, y, font)
    }

    private fun right(canvas: Canvas, value: String, x: Float, y: Float, size: Float, color: Int) {
        style(size, color)
        canvas.drawText(value, x - font.measureText(value), y, font)
    }
}
