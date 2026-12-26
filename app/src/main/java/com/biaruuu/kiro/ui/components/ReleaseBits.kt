package com.biaruuu.kiro.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.biaruuu.kiro.data.ReleaseTimes
import com.biaruuu.kiro.ui.i18n.Text
import com.biaruuu.kiro.ui.theme.CrBrand
import com.biaruuu.kiro.ui.theme.KiroBlue

/** "2d 3h 5m" until a release, or since one. */
fun spanLabel(seconds: Long): String {
    val m = kotlin.math.abs(seconds) / 60
    return when {
        m < 1 -> "<1m"
        m < 60 -> "${m}m"
        m < 1440 -> "${m / 60}h ${m % 60}m"
        else -> "${m / 1440}d ${m % 1440 / 60}h"
    }
}

/** SUB (blue outline of the accent) or DUB (filled); [air] is a [ReleaseTimes] type, anything else is the Japanese airing. */
@Composable
fun AirTag(air: Int, modifier: Modifier = Modifier) {
    val dub = air == ReleaseTimes.DUB
    Text(
        if (dub) "DUB" else if (air == ReleaseTimes.SUB) "SUB" else "JP",
        color = if (dub) Color.Black else Color.White,
        fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = CrBrand,
        modifier = modifier.clip(RoundedCornerShape(3.dp))
            .background(if (dub) KiroBlue else Color(0xFF2E2E33))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/** The countdown shown on a thumbnail. */
@Composable
fun CountdownPill(seconds: Long, modifier: Modifier = Modifier) {
    Text(
        spanLabel(seconds), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = CrBrand,
        modifier = modifier.clip(RoundedCornerShape(3.dp)).background(Color(0xE6000000)).padding(horizontal = 6.dp, vertical = 3.dp),
    )
}
