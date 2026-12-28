package com.example.hisaabkitaab.platform.notifications

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.util.LruCache
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toBitmap
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.domain.capture.BankSender

/** What a bank looks like: the icon of its own app when that is on this phone, else its initials. Nobody's logo is bundled. Kept only in memory. */
object BankFace {
    private val icons = LruCache<String, Bitmap>(24)

    fun app(context: Context, name: String): Bitmap? = icons.get(name) ?: try { context.packageManager.getApplicationIcon(name).toBitmap(192, 192).also { icons.put(name, it) } } catch (_: PackageManager.NameNotFoundException) { null } catch (_: RuntimeException) { null }

    /** What was asked for before, at once and without the disk. */
    fun ready(bank: BankSender?): Bitmap? = bank?.packages?.firstNotNullOfOrNull { icons.get(it) }

    /** The app that spoke, else any app of that bank. */
    fun of(context: Context, bank: BankSender?, app: String?): Bitmap? = (listOfNotNull(app) + bank?.packages.orEmpty()).firstNotNullOfOrNull { app(context, it) }

    /** The same for a notification, which cannot draw initials by itself. Null when it is not known who spoke. */
    fun large(context: Context, bank: BankSender?, app: String?): Bitmap? = of(context, bank, app) ?: bank?.let { initials(context, it.mark) }

    private fun initials(context: Context, mark: String): Bitmap = createBitmap(192, 192).also { b ->
        val dark = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES; val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = if (dark) 0xFF5B3444.toInt() else 0xFFF2D5DF.toInt(); c.drawRoundRect(0f, 0f, 192f, 192f, 52f, 52f, p)
        p.color = if (dark) 0xFFFBE4EC.toInt() else 0xFF682945.toInt(); p.textAlign = Paint.Align.CENTER; p.typeface = ResourcesCompat.getFont(context, R.font.anek_bold); p.textSize = if (mark.length > 2) 68f else 86f
        c.drawText(mark, 96f, 96f - (p.ascent() + p.descent()) / 2, p) }
}
