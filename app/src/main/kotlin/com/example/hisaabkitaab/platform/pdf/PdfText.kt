package com.example.hisaabkitaab.platform.pdf

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import android.os.ParcelFileDescriptor
import android.system.ErrnoException
import android.system.Os
import com.example.hisaabkitaab.data.importexport.Word
import kotlinx.coroutines.*
import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.FileOutputStream

sealed interface PdfRead {
    class Words(val list: List<Word>) : PdfRead
    /** It needs a password, or the one given was wrong. */
    data object Locked : PdfRead
    data object Damaged : PdfRead
    data object TooLarge : PdfRead
    data object TooSlow : PdfRead
    /** This Android cannot give the text of a PDF. */
    data object Unsupported : PdfRead
}

/** Has a PDF read by [PdfReaderService]. The document is held in memory only: no copy is ever written to the phone's storage. */
class PdfText(context: Context) {
    private val context = context.applicationContext

    @SuppressLint("NewApi") // memfd is Android 11, and everything PdfSupport accepts is newer.
    suspend fun read(input: InputStream, password: String?, limit: Long = PdfLimits.MILLIS): PdfRead = withContext(Dispatchers.IO) {
        if (!PdfSupport.available) return@withContext PdfRead.Unsupported
        val memory = try { Os.memfd_create("statement", 0) } catch (_: ErrnoException) { return@withContext PdfRead.Damaged }
        try {
            // Counted while copying, because a provider may not know the size or may give a wrong one.
            val out = FileOutputStream(memory); val buffer = ByteArray(65_536); var size = 0
            while (true) { ensureActive(); val n = input.read(buffer); if (n < 0) break; size += n; if (size > PdfLimits.BYTES) return@withContext PdfRead.TooLarge; out.write(buffer, 0, n) }
            ParcelFileDescriptor.dup(memory).use { file -> withTimeoutOrNull(limit) { ask(file, password) } ?: PdfRead.TooSlow }
        } finally { try { Os.close(memory) } catch (_: ErrnoException) { } }
    }

    private suspend fun ask(file: ParcelFileDescriptor, password: String?): PdfRead {
        val bound = CompletableDeferred<IBinder?>()
        val link = object : ServiceConnection {
            override fun onServiceConnected(n: ComponentName?, b: IBinder?) { bound.complete(b) }
            override fun onServiceDisconnected(n: ComponentName?) { bound.complete(null) }
            override fun onNullBinding(n: ComponentName?) { bound.complete(null) } }
        val (from, to) = ParcelFileDescriptor.createPipe()
        try {
            if (!context.bindService(Intent(context, PdfReaderService::class.java), link, Context.BIND_AUTO_CREATE)) return PdfRead.Damaged
            val binder = bound.await() ?: return PdfRead.Damaged
            to.use { Messenger(binder).send(Message.obtain().apply { data = Bundle().apply { putParcelable("file", file); putParcelable("out", it); putString("password", password) } }) }
            // Closing the pipe is what ends a read that waits, so giving up takes effect at once.
            return coroutineScope { val watch = launch { try { awaitCancellation() } finally { runCatching { from.close() } } }
                try { runInterruptible { parse(DataInputStream(ParcelFileDescriptor.AutoCloseInputStream(from).buffered())) } } finally { watch.cancel() } }
        } catch (_: android.os.RemoteException) { return PdfRead.Damaged } finally { runCatching { context.unbindService(link) }; runCatching { from.close() }; runCatching { to.close() } }
    }

    private fun parse(d: DataInputStream): PdfRead = d.use { val words = ArrayList<Word>()
        try {
            while (true) when (Said.entries.getOrNull(it.readByte().toInt())) {
                Said.LOCKED -> return PdfRead.Locked; Said.TOO_LARGE -> return PdfRead.TooLarge; Said.DAMAGED, null -> return PdfRead.Damaged
                Said.WORDS -> { val page = it.readInt(); if (page < 0) return PdfRead.Words(words)
                    words += Word(page, it.readUTF(), it.readFloat(), it.readFloat(), it.readFloat(), it.readFloat()); if (words.size > PdfLimits.WORDS) return PdfRead.TooLarge } }
            @Suppress("UNREACHABLE_CODE") PdfRead.Damaged
        } catch (_: EOFException) { PdfRead.Damaged } catch (_: IOException) { PdfRead.Damaged } }
}
