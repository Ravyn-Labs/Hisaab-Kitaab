package com.example.hisaabkitaab.feature

import android.content.ClipData
import android.content.ClipboardManager
import android.os.PersistableBundle
import android.widget.Toast
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import com.example.hisaabkitaab.R

@Composable
internal fun Modifier.copyAmount(minor: Long): Modifier {
    if (LocalHideAmounts.current) return this
    val context = LocalContext.current
    val label = stringResource(R.string.copy_amount)
    fun copy() {
        val number = java.math.BigDecimal.valueOf(minor, 2).stripTrailingZeros().toPlainString()
        val clip = ClipData.newPlainText(label, number)
        clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
        if (android.os.Build.VERSION.SDK_INT < 33) Toast.makeText(context, R.string.amount_copied, Toast.LENGTH_SHORT).show()
    }
    return semantics { onLongClick(label) { copy(); true } }.pointerInput(minor) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val press = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
            press.consume()
            copy()
            do {
                val event = awaitPointerEvent()
                event.changes.forEach { it.consume() }
            } while (event.changes.any { it.pressed })
        }
    }
}

@Composable
internal fun guardEdits(close: () -> Unit, vararg fields: Any?): () -> Unit {
    val value = fields.joinToString("") { "${it?.toString()?.length}:$it" }
    val initial = rememberSaveable { value }
    return guardDiscard(initial != value, close)
}

@Composable
internal fun guardDiscard(dirty: Boolean, close: () -> Unit): () -> Unit {
    var ask by remember { mutableStateOf(false) }
    if (ask) AlertDialog({ ask = false }, {
        TextButton({ ask = false }) { Text(stringResource(R.string.keep_editing)) }
    }, dismissButton = { TextButton(close) { Text(stringResource(R.string.discard), color = MaterialTheme.colorScheme.error) } },
        title = { Text(stringResource(R.string.discard_title)) }, text = { Text(stringResource(R.string.discard_body)) })
    return { if (dirty) ask = true else close() }
}

@Composable
internal fun ConfirmRemoval(label: Int, message: Int, remove: () -> Unit) {
    var ask by remember { mutableStateOf(false) }
    TextButton({ ask = true }) { Text(stringResource(label), color = MaterialTheme.colorScheme.error) }
    if (ask) AlertDialog({ ask = false }, {
        TextButton({ ask = false; remove() }) { Text(stringResource(label), color = MaterialTheme.colorScheme.error) }
    }, dismissButton = { TextButton({ ask = false }) { Text(stringResource(R.string.cancel)) } },
        text = { Text(stringResource(message)) })
}
