package com.example.hisaabkitaab.feature

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation

/** Keep syntax and validation in the original string. Only insert display separators. */
internal object AmountGrouping : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val start = if (raw.startsWith('-') || raw.startsWith('−')) 1 else 0
        val end = raw.indexOf('.').takeIf { it >= 0 } ?: raw.length
        // Preserve already grouped pastes and invalid input so errors remain visible.
        if (end - start <= 3 || raw.length > 100 || raw.substring(start, end).any { it !in '0'..'9' })
            return TransformedText(text, OffsetMapping.Identity)
        val forward = IntArray(raw.length + 1)
        val formatted = StringBuilder()
        val backward = IntArray(raw.length + (end - start - 1) / 3 + 1)
        raw.forEachIndexed { i, ch ->
            if (i > start && i < end && (end - i) % 3 == 0) {
                formatted.append(',')
                backward[formatted.length] = i
            }
            formatted.append(ch)
            forward[i + 1] = formatted.length
            backward[formatted.length] = i + 1
        }
        return TransformedText(AnnotatedString(formatted.toString()), object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = forward[offset]
            override fun transformedToOriginal(offset: Int) = backward[offset]
        })
    }
}

// Never accept a numeric prefix of a longer paste as the entire payment.
internal fun String.amountInput(): String = if (length <= 100) this else take(100) + "…"
