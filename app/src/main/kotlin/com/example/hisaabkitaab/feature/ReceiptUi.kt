package com.example.hisaabkitaab.feature

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.hisaabkitaab.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

object ReceiptImage {
    private const val SIDE = 1400; private const val LARGEST = 600_000
    /** A small copy without the photo's location or camera details. Null when it is not a picture. */
    fun shrink(resolver: ContentResolver, uri: Uri): ByteArray? = try {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }; resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, size) }
        var sample = 1; while (maxOf(size.outWidth, size.outHeight) / sample > SIDE * 2) sample *= 2
        val raw = if (size.outWidth <= 0) null else resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
        raw?.let { b -> val k = minOf(1f, SIDE.toFloat() / maxOf(b.width, b.height)); val small = if (k < 1f) Bitmap.createScaledBitmap(b, maxOf(1, (b.width * k).toInt()), maxOf(1, (b.height * k).toInt()), true) else b
            var quality = 80; var out: ByteArray; do { out = ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray(); quality -= 15 } while (out.size > LARGEST && quality > 20); out.takeIf { it.size <= LARGEST } }
    } catch (e: java.io.IOException) { null } catch (e: SecurityException) { null } catch (e: OutOfMemoryError) { null }
}

/** The receipt of one entry. It is chosen with the phone's own picker, so the app never asks to see the gallery. */
class Receipt(val image: Bitmap?, val failed: Boolean, val pick: () -> Unit, val remove: () -> Unit)
@Composable
fun rememberReceipt(vm: LedgerViewModel, event: String): Receipt {
    val resolver = LocalContext.current.contentResolver; val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }; var failed by remember { mutableStateOf(false) }
    val image by produceState<Bitmap?>(null, event, version) { value = vm.receipt(event)?.image?.let { withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(it, 0, it.size) } } }
    val pick = rememberLauncherForActivityResult(PickVisualMedia()) { uri -> if (uri != null) scope.launch { val small = withContext(Dispatchers.IO) { ReceiptImage.shrink(resolver, uri) }; failed = small == null; if (small != null) vm.setReceipt(event, small) { version++ } } }
    return Receipt(image, failed, { pick.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }) { vm.setReceipt(event, null) { version++ } }
}
@Composable
fun ReceiptPicture(r: Receipt) {
    if (r.failed) Text(stringResource(R.string.receipt_failed), color = MaterialTheme.colorScheme.error)
    r.image?.let { Image(it.asImageBitmap(), stringResource(R.string.receipt), Modifier.fillMaxWidth().heightIn(max = 280.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Fit)
        Text(stringResource(R.string.receipt_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant); ConfirmRemoval(R.string.remove_receipt, R.string.remove_receipt_confirm, r.remove) }
}
