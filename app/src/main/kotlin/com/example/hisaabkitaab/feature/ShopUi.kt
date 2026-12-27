package com.example.hisaabkitaab.feature

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.hisaabkitaab.core.ui.LocalAccents
import kotlin.math.roundToInt

/** The awning over the shop. Always an odd number of stripes, so both ends match. */
@Composable
fun Awning(height: Dp = 34.dp, modifier: Modifier = Modifier) {
    val a = LocalAccents.current
    Canvas(modifier.fillMaxWidth().height(height + 3.dp).clearAndSetSemantics { }) {
        val n = (size.width / 40.dp.toPx() / 2).roundToInt() * 2 + 1; val w = size.width / n; val h = height.toPx(); val round = minOf(h * .42f, w * .5f)
        fun flap(i: Int, down: Float) = Path().apply { val x = i * w; moveTo(x, 0f); lineTo(x + w + .5f, 0f); lineTo(x + w + .5f, h - round + down); arcTo(Rect(Offset(x, h - 2 * round + down), Size(w + .5f, 2 * round)), 0f, 180f, false); close() }
        repeat(n) { drawPath(flap(it, 3.dp.toPx()), Color.Black.copy(alpha = .13f)) }
        repeat(n) { drawPath(flap(it, 0f), if (it % 2 == 0) a.sign else a.stripe) }
    }
}

/** The same shop sign over every screen, with its name on it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShopBar(title: @Composable () -> Unit, navigationIcon: @Composable () -> Unit = {}, actions: @Composable RowScope.() -> Unit = {}) { val a = LocalAccents.current
    Column {
        TopAppBar(title, navigationIcon = navigationIcon, actions = actions, colors = TopAppBarDefaults.topAppBarColors(a.sign, a.sign, a.onSign, a.onSign, a.onSign))
        Awning(14.dp)
    }
}

/** A tag from the shop: a card with a point at the top for the string. */
fun tagShape(point: Float, corner: Float): Shape = GenericShape { s, _ ->
    val mid = s.width / 2; val half = point * 1.35f
    moveTo(corner, point); lineTo(mid - half, point); lineTo(mid, 0f); lineTo(mid + half, point); lineTo(s.width - corner, point); quadraticTo(s.width, point, s.width, point + corner)
    lineTo(s.width, s.height - corner); quadraticTo(s.width, s.height, s.width - corner, s.height); lineTo(corner, s.height); quadraticTo(0f, s.height, 0f, s.height - corner); lineTo(0f, point + corner); quadraticTo(0f, point, corner, point); close()
}
