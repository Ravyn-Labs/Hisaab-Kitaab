package com.example.hisaabkitaab.platform.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.ContextCompat
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.core.money.formatPkr
import com.example.hisaabkitaab.data.repository.SplitPayment
import java.io.IOException
import java.io.OutputStream
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Original shares only. No account identifiers, balances, notes or bank alert data. */
internal fun writeSplitImage(context: Context, bill: SplitPayment, stream: OutputStream) {
    val people = bill.people
    val rows = (people.size + 1).coerceAtLeast(2)
    val columns = ((rows + 24) / 25).coerceAtMost(8)
    val rowsPerColumn = (rows + columns - 1) / columns
    if (rowsPerColumn > 35) throw IOException("Split image exceeds the supported dimensions")
    val width = 960 + (columns - 1) * 590
    val height = 498 + rowsPerColumn * 68
    val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    try {
        val canvas = Canvas(image)
        val pen = TextPaint(Paint.ANTI_ALIAS_FLAG)
        val ink = 0xFF352027.toInt()
        val muted = 0xFF69505B.toInt()
        val accent = 0xFF963F5A.toInt()
        val brand = 0xFF75233F.toInt()
        val paper = 0xFFFAF1F4.toInt()
        val regular = Typeface.create("sans-serif", Typeface.NORMAL)
        val strong = Typeface.create("sans-serif", Typeface.BOLD)

        fun label(
            text: String, x: Float, y: Float, size: Float, color: Int,
            bold: Boolean = false, maxWidth: Float = width - 128f, right: Boolean = false, fitAmount: Boolean = false,
        ) {
            pen.color = color
            pen.textSize = size
            pen.typeface = if (bold) strong else regular
            pen.textAlign = if (right) Paint.Align.RIGHT else Paint.Align.LEFT
            val clean = text.replace(Regex("[\\r\\n\\t]+"), " ")
            val measured = pen.measureText(clean)
            if (fitAmount && measured > maxWidth) pen.textSize *= maxWidth / measured
            val display = if (fitAmount) clean else TextUtils.ellipsize(clean, pen, maxWidth, TextUtils.TruncateAt.END).toString()
            canvas.drawText(display, x, y, pen)
        }

        canvas.drawColor(paper)
        pen.color = Color.WHITE
        canvas.drawRoundRect(26f, 26f, width - 26f, height - 26f, 34f, 34f, pen)
        pen.color = brand
        canvas.drawRoundRect(26f, 26f, width - 26f, 154f, 34f, 34f, pen)
        canvas.drawRect(26f, 94f, width - 26f, 154f, pen)
        pen.color = 0xFF963957.toInt()
        canvas.drawRoundRect(62f, 52f, 139f, 129f, 18f, 18f, pen)
        // The launcher mark has transparent adaptive-icon padding around the logo.
        ContextCompat.getDrawable(context, R.drawable.ic_launcher_foreground)?.let { logo ->
            logo.bounds = Rect(33, 22, 169, 158)
            logo.draw(canvas)
        }
        label("Hisaab Kitaab", 159f, 100f, 33f, Color.WHITE, true)
        label("SPLIT BILL", width - 64f, 99f, 25f, 0xFFF7CDD1.toInt(), true, right = true)

        label(bill.title.ifBlank { "Shared payment" }, 64f, 226f, 48f, ink, true)
        label(bill.day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)), 64f, 267f, 27f, muted)
        pen.color = paper
        canvas.drawRoundRect(64f, 296f, width - 64f, 389f, 19f, 19f, pen)
        label("Total paid", 90f, 354f, 29f, muted)
        label(formatPkr(bill.total), width - 90f, 356f, 43f, brand, true, maxWidth = width - 338f, right = true, fitAmount = true)

        label("Share breakdown", 64f, 447f, 24f, muted, true)
        val columnWidth = (width - 128f) / columns
        (listOf("Your share" to bill.ownShare) + people).forEachIndexed { index, (name, minor) ->
            val x = 64f + columnWidth * (index / rowsPerColumn)
            val y = 491f + 68f * (index % rowsPerColumn)
            label(name, x, y, 31f, ink, index == 0, maxWidth = columnWidth - 250f)
            label(formatPkr(minor), x + columnWidth - 12f, y, 31f, accent, true, maxWidth = 225f, right = true, fitAmount = true)
            pen.color = 0xFFF0E0E6.toInt()
            canvas.drawRect(x, y + 17f, x + columnWidth - 12f, y + 19f, pen)
        }
        if (people.isEmpty()) label("No other shares assigned yet", 64f, 557f, 25f, muted)
        if (!image.compress(Bitmap.CompressFormat.PNG, 100, stream)) throw IOException("Could not encode the split image")
    } finally {
        image.recycle()
    }
}
