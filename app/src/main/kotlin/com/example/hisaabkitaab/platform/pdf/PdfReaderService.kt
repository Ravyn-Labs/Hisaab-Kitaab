package com.example.hisaabkitaab.platform.pdf

import android.annotation.SuppressLint
import android.app.Service
import android.content.Intent
import android.graphics.pdf.LoadParams
import android.graphics.pdf.PdfRenderer
import android.graphics.pdf.PdfRendererPreV
import android.graphics.pdf.content.PdfPageTextContent
import android.graphics.pdf.models.selection.PageSelection
import android.graphics.pdf.models.selection.SelectionBoundary
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.ext.SdkExtensions
import java.io.DataOutputStream
import java.io.IOException
import kotlin.concurrent.thread

/** Which Android can hand over the text of a PDF: 15 and later, and older ones from Android 12 whose system modules were updated. */
object PdfSupport {
    // Two separate ways to have it.
    val available: Boolean get() = Build.VERSION.SDK_INT >= 35 || Build.VERSION.SDK_INT >= 31 && SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S) >= 13
}

/** What the reader sends back, first of all. */
internal enum class Said { WORDS, LOCKED, DAMAGED, TOO_LARGE }
internal object PdfLimits { const val BYTES = 20_000_000; const val PAGES = 120; const val WORDS = 60_000; const val CHARS = 1_500_000; const val WORD = 200; const val MILLIS = 60_000L }

/**
 * Reads a statement's words in a process of its own that has no permissions, no files and no access to the records. A file made to
 * harm the reader reaches nothing else. The process ends with the job, so nothing of the document stays behind.
 */
class PdfReaderService : Service() {
    override fun onBind(intent: Intent?): IBinder = Messenger(object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(m: Message) {
            m.data.classLoader = ParcelFileDescriptor::class.java.classLoader
            @Suppress("DEPRECATION") val file = m.data.getParcelable<ParcelFileDescriptor>("file"); @Suppress("DEPRECATION") val out = m.data.getParcelable<ParcelFileDescriptor>("out"); val password = m.data.getString("password")
            if (file != null && out != null) thread { read(file, password, DataOutputStream(ParcelFileDescriptor.AutoCloseOutputStream(out).buffered())) }
        }
    }).binder

    override fun onDestroy() { super.onDestroy(); Process.killProcess(Process.myPid()) }

    @SuppressLint("NewApi") // Only bound where PdfSupport.available.
    private fun read(file: ParcelFileDescriptor, password: String?, out: DataOutputStream) = out.use { o ->
        try {
            val params = LoadParams.Builder().apply { if (password != null) setPassword(password) }.build()
            if (Build.VERSION.SDK_INT >= 35) PdfRenderer(file, params).use { r -> all(o, r.pageCount) { n -> r.openPage(n).use { p -> words(o, n, p.textContents, p::selectContent) } } }
            else PdfRendererPreV(file, params).use { r -> all(o, r.pageCount) { n -> r.openPage(n).use { p -> words(o, n, p.textContents, p::selectContent) } } }
        } catch (_: SecurityException) { o.writeByte(Said.LOCKED.ordinal) } catch (_: TooLarge) { } catch (_: IOException) { runCatching { o.writeByte(Said.DAMAGED.ordinal) } }
        catch (_: RuntimeException) { runCatching { o.writeByte(Said.DAMAGED.ordinal) } }
    }

    private class TooLarge : Exception()
    private var count = 0; private var chars = 0
    private fun all(o: DataOutputStream, pages: Int, page: (Int) -> Unit) {
        if (pages > PdfLimits.PAGES) { o.writeByte(Said.TOO_LARGE.ordinal); return }
        count = 0; chars = 0; repeat(pages, page); o.writeByte(Said.WORDS.ordinal); o.writeInt(-1) // The end, so a reader that died half way is noticed.
    }

    @SuppressLint("NewApi")
    private fun words(o: DataOutputStream, page: Int, contents: List<PdfPageTextContent>, select: (SelectionBoundary, SelectionBoundary) -> PageSelection?) {
        val text = contents.joinToString("") { it.text }; chars += text.length
        for (m in WORD.findAll(text)) {
            if (++count > PdfLimits.WORDS || chars > PdfLimits.CHARS) { o.writeByte(Said.TOO_LARGE.ordinal); throw TooLarge() }
            val box = select(SelectionBoundary(m.range.first), SelectionBoundary(m.range.last + 1))?.selectedTextContents?.flatMap { it.bounds }?.takeIf { it.isNotEmpty() } ?: continue
            o.writeByte(Said.WORDS.ordinal); o.writeInt(page + 1); o.writeUTF(m.value.take(PdfLimits.WORD))
            o.writeFloat(box.minOf { it.left }); o.writeFloat(box.minOf { it.top }); o.writeFloat(box.maxOf { it.right }); o.writeFloat(box.maxOf { it.bottom })
        }
    }
    private companion object { val WORD = Regex("""\S+""") }
}
