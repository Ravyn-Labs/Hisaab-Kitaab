package com.example.hisaabkitaab.feature

import androidx.compose.animation.core.*
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

// The only movements of the app's own besides the scale. With animations turned off on the phone none of them play.

/** Large buttons give a little under the finger. Not for number keys and rows, which are tapped too often. */
fun Modifier.gives(source: InteractionSource) = composed { val down by source.collectIsPressedAsState()
    val k by animateFloatAsState(if (down) .97f else 1f, if (down) tween(90) else spring(.6f, 600f), label = "press"); graphicsLayer { scaleX = k; scaleY = k } }

/** A short shake each time [refusals] goes up, on the thing that has to be put right. The message beside it says why. */
fun Modifier.shakes(refusals: Int) = composed { val before = remember { refusals }; val t = remember { Animatable(1f) }
    LaunchedEffect(refusals) { if (refusals != before) { t.snapTo(0f); t.animateTo(1f, tween(400, easing = LinearEasing)) } }
    graphicsLayer { translationX = 7.dp.toPx() * (1 - t.value) * sin(t.value * 2 * PI.toFloat() * 2.6f) } }

/** Lands once, for the end of something longer. */
fun Modifier.lands() = composed { val k = remember { Animatable(.6f) }; LaunchedEffect(Unit) { k.animateTo(1f, spring(.5f, 380f)) }; graphicsLayer { scaleX = k.value; scaleY = k.value } }
