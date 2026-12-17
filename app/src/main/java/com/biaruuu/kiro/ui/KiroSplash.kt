package com.biaruuu.kiro.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.biaruuu.kiro.R
import com.biaruuu.kiro.ui.theme.KiroBlue

private fun Float.phase(start: Int, end: Int): Float {
    val t = ((this - start) / (end - start)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** The first frame matches the system window. Only the logo layers read the animation clock. */
@Composable
internal fun KiroSplash(onFinished: () -> Unit) {
    val clock = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        clock.animateTo(960f, tween(960, easing = LinearEasing))
        onFinished()
    }
    Box(
        Modifier.fillMaxSize()
            .graphicsLayer { alpha = 1f - clock.value.phase(780, 960) }
            .background(Color.Black)
            .pointerInput(Unit) {
                // Don't activate links underneath the splash.
                awaitPointerEventScope {
                    while (true) awaitPointerEvent().changes.forEach { it.consume() }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painterResource(R.drawable.ic_kiro_mark), contentDescription = "Kiro",
            modifier = Modifier.size(112.dp)
                .graphicsLayer {
                    val ms = clock.value
                    val dip = ms.phase(0, 110) - ms.phase(110, 240)
                    val lift = ms.phase(100, 300) - ms.phase(300, 520)
                    val nod = ms.phase(380, 485) - ms.phase(485, 660)
                    translationY = (3f * dip - 8f * lift + 2f * nod) * density
                    rotationZ = -6f * lift + 3f * nod
                    scaleX = 1f + .035f * dip + .045f * lift
                    scaleY = 1f - .07f * dip + .065f * lift - .035f * nod
                }
                .drawWithCache {
                    val eye = Path()
                    onDrawWithContent {
                        drawContent()
                        val ms = clock.value
                        val open = ms.phase(80, 210) - ms.phase(370, 465)
                        val flash = ms.phase(410, 505) - ms.phase(505, 695)
                        scale(size.width / 100f, pivot = Offset.Zero) {
                            if (open > 0f) {
                                // Replace only the left cutout on the black launch background.
                                drawRect(KiroBlue, Offset(14f, 36f), Size(31f, 32f))
                                eye.setOpenness(open)
                                drawPath(eye, Color.Black)
                            }
                            if (flash > 0f) {
                                val x = -6f - 8f * ms.phase(410, 695)
                                drawLine(KiroBlue, Offset(x, 45f), Offset(x - 8f * flash, 45f - 5f * flash),
                                    strokeWidth = 4f, cap = StrokeCap.Round, alpha = flash)
                                drawLine(KiroBlue, Offset(x - 1f, 57f), Offset(x - 12f * flash - 1f, 57f + 2f * flash),
                                    strokeWidth = 4f, cap = StrokeCap.Round, alpha = flash)
                            }
                        }
                    }
                },
        )
    }
}

// Interpolate the four curves of the wink in kiro_cat_path into an open eye.
private fun Path.setOpenness(t: Float) {
    fun blend(a: Int, b: Int) = a + (b - a) * t
    reset()
    moveTo(blend(17, 21), blend(57, 53))
    cubicTo(blend(20, 21), blend(44, 37), blend(38, 39), blend(42, 37), blend(42, 39), blend(56, 53))
    cubicTo(blend(43, 39), blend(59, 56), blend(41, 38), blend(60, 59), blend(39, 37), blend(59, 61))
    cubicTo(blend(32, 33), blend(55, 67), blend(27, 27), blend(56, 67), blend(20, 23), blend(60, 61))
    cubicTo(blend(18, 22), blend(61, 59), blend(16, 21), blend(60, 56), blend(17, 21), blend(57, 53))
    close()
}
