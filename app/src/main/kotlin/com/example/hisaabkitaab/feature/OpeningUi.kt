package com.example.hisaabkitaab.feature

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.hisaabkitaab.R
import com.example.hisaabkitaab.core.ui.LocalAccents
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * The line that runs along the mark while the app starts. Measured in the units of the icon, 256 across, from its middle. Android
 * draws the same line from res/drawable-v31/opening_line.xml before the app can, and the app goes on from wherever that has got to.
 * docs/OpeningLine.java writes that file from the same numbers.
 */
object Line {
    /** Units in a millisecond, and how often Android lets the line go round before it closes it by itself. */
    private const val SPEED = .43f
    private const val ROUNDS = 3
    /** The size Android gives the icon in its own opening: 288 dp for the 108 units of the launcher picture. */
    private val unit = (288f / 108f * .21375f).dp
    // The page on the right. The one on the left is its mirror image.
    private val page = listOf(88f to -82.25f, 24f to -55.75f, 24f to -20.25f, -1f to -20.25f, -1f to 19.75f, 24f to 19.75f, 24f to 82.25f, 88f to 55.75f)

    class Side(val outline: Path, val color: Color) { val measure = PathMeasure().apply { setPath(outline, true) }; val part = Path() }
    fun sides(density: androidx.compose.ui.unit.Density): List<Side> = with(density) { val u = unit.toPx()
        listOf(-1 to Color.White, 1 to Color(0xFFF7CDD1)).map { (side, color) -> Side(Path().apply { page.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(side * x * u, y * u) else lineTo(side * x * u, y * u) }; close() }, color) } }

    /** [ms] since the line set out. [close] and [fill] go from 0 to 1 once the app is ready. */
    fun draw(d: androidx.compose.ui.graphics.drawscope.DrawScope, sides: List<Side>, ms: Float, close: Float, fill: Float) = with(d) {
        val u = unit.toPx()
        for (s in sides) {
            val whole = s.measure.length; val long = lerp(lerp(20 * u, 150 * u, out(part(ms, 0f, 500f))), whole, close); val from = (ms * SPEED * u - long).mod(whole)
            val shape = if (long > whole - .5f) s.outline else s.part.apply { reset(); s.measure.getSegment(from, minOf(from + long, whole), this, true); if (from + long > whole) s.measure.getSegment(0f, from + long - whole, this, false) }
            if (fill < 1) drawPath(shape, s.color, part(ms, 0f, 150f) * (1 - fill), Stroke(5 * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
            if (fill > 0) drawPath(s.outline, s.color, fill)
        }
    }
    /** Android has closed the line by itself, because the app took very long. */
    fun closed(sides: List<Side>, density: androidx.compose.ui.unit.Density, ms: Float) = ms >= ROUNDS * sides[0].measure.length / (SPEED * with(density) { unit.toPx() })
}

/** Milliseconds. [LEAST] is how long the line is seen at the least. The others count from the moment the app is ready. */
private object Beat { const val LEAST = 350f; const val CLOSE = 250f; const val NAME = 40f; const val LIFT = 340f; const val UP = 300f }

private fun part(t: Float, a: Float, b: Float) = if (a.isNaN()) 0f else ((t - a) / (b - a)).coerceIn(0f, 1f)
private fun out(k: Float) = 1 - (1 - k).pow(3)
private fun lerp(a: Float, b: Float, k: Float) = a + (b - a) * k

/**
 * The opening: the line closes and fills into the mark, the name comes in, and the front of the shop goes up like a shutter until
 * only the awning of the screen behind it is left. By then that screen has been built, so nothing holds the movement up.
 */
@Composable
fun Opening(/** How long the line has been running in Android's own screen when the app takes over, or null while it still is there. */ shown: Float?, /** Android's screen had the caption, so it is there from the start. */ captioned: Boolean, ready: Boolean,
            /** The screen behind has the awning this one can become. */ awning: Boolean, onLift: () -> Unit, onDone: () -> Unit) {
    val density = LocalDensity.current; val sign = LocalAccents.current.sign; val sides = remember(density) { Line.sides(density) }
    var t by remember { mutableFloatStateOf(0f) }; var set by remember { mutableFloatStateOf(Float.NaN) }; var lift by remember { mutableFloatStateOf(Float.NaN) }; var skip by remember { mutableStateOf(false) }
    val may by rememberUpdatedState(ready); val up by rememberUpdatedState(onLift); val done by rememberUpdatedState(onDone)
    LaunchedEffect(shown) {
        if (shown == null) return@LaunchedEffect
        t = shown; val from = withFrameNanos { it }
        while (true) {
            t = shown + withFrameNanos { (it - from) / 1e6f }
            if (set.isNaN() && may && (t >= Beat.LEAST || skip)) set = t
            if (lift.isNaN() && !set.isNaN() && (t >= set + Beat.LIFT || skip)) { lift = t; up() }
            if (!lift.isNaN() && t >= lift + Beat.UP) break
        }
        done()
    }
    val whole = shown != null && Line.closed(sides, density, shown)
    val hem = 34.dp; val status = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    BoxWithConstraints(Modifier.fillMaxSize().clearAndSetSemantics { }.then(if (lift.isNaN()) Modifier.pointerInput(Unit) { detectTapGestures { skip = true } } else Modifier)) {
        val away = { out(part(t, lift, lift + Beat.UP)) }
        // The lower edge of the plain part, above the scallops. It starts below the screen.
        val low = maxHeight + 6.dp; val rest = if (awning) status else -hem - 4.dp
        val edge = { with(density) { lerp(low.toPx(), rest.toPx(), away()) } }
        val name = { out(part(t, set + Beat.NAME, set + Beat.NAME + 300)) }
        Box(Modifier.fillMaxWidth().wrapContentHeight(Alignment.Top, unbounded = true).height(low).graphicsLayer { translationY = edge() - low.toPx() }.drawBehind { drawRect(lerp(Color(0xFFA62757), sign, away())) }) {
            Box(Modifier.fillMaxWidth().height(this@BoxWithConstraints.maxHeight)) {
                Canvas(Modifier.fillMaxSize()) { translate(size.width / 2, size.height / 2) { Line.draw(this, sides, t, if (whole) 1f else out(part(t, set, set + Beat.CLOSE)), if (whole) 1f else out(part(t, set + 60, set + 60 + Beat.CLOSE))) } }
                // Its size belongs to the picture, so it does not follow the text size of the phone.
                val measurer = rememberTextMeasurer(); val words = stringResource(R.string.app_name); val style = LocalTextStyle.current.copy(color = Color.White, fontSize = with(density) { 31.dp.toSp() }, fontWeight = FontWeight.Bold)
                val text = remember(words, style) { measurer.measure(words, style, softWrap = false, maxLines = 1) }; val around = 16.dp
                // The blurred name hands over to the sharp one. Making the blur itself smaller would go in steps.
                for (soft in listOf(true, false)) Canvas(Modifier.align(Alignment.TopCenter).offset { IntOffset(0, (this@BoxWithConstraints.maxHeight.toPx() / 2 + 88.dp.toPx() - text.firstBaseline - around.toPx()).roundToInt()) }
                    .size(with(density) { text.size.width.toDp() } + around * 2, with(density) { text.size.height.toDp() } + around * 2)
                    .graphicsLayer { val k = name(); alpha = if (soft) k * (1 - k) else k * k; translationY = 12.dp.toPx() * (1 - k) }.then(if (soft) Modifier.blur(4.dp, BlurredEdgeTreatment.Unbounded) else Modifier)) { drawText(text, topLeft = Offset(around.toPx(), around.toPx())) }
                // Where and as large as Android puts it.
                Image(painterResource(R.drawable.opening_caption), null, Modifier.align(Alignment.BottomCenter).padding(bottom = 60.dp).size(200.dp, 80.dp).graphicsLayer { alpha = if (captioned) 1f else part(t, 0f, 200f) })
            }
        }
        if (!lift.isNaN()) Awning(hem, Modifier.offset { IntOffset(0, edge().roundToInt()) })
    }
}
