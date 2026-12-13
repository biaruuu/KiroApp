package com.biaruuu.kiro.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/**
 * The sp size at which [text] (measured at font scale 1) is exactly [targetDp] wide. Used to match measured label
 * widths whatever the font's own proportions are; the system font scale still applies on top when drawing.
 */
@Composable
fun fitSp(text: String, targetDp: Float, family: FontFamily, weight: FontWeight): TextUnit {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(text, targetDp, family, weight, density.density) {
        val d = androidx.compose.ui.unit.Density(density.density, 1f)
        val w = measurer.measure(
            androidx.compose.ui.text.AnnotatedString(text),
            androidx.compose.ui.text.TextStyle(fontFamily = family, fontWeight = weight, fontSize = 100.sp),
            softWrap = false, maxLines = 1, density = d,
        ).size.width
        (if (w > 0) 100f * targetDp * density.density / w else 14f).coerceIn(9f, 24f).sp
    }
}
