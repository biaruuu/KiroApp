package com.biaruuu.kiro.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.biaruuu.kiro.ui.components.fitSp
import com.biaruuu.kiro.ui.theme.CrBody

private val tileShade = Brush.verticalGradient(
    0f to Color(0x66000000),
    .35f to Color(0x88202227),
    .70f to Color(0xC2242529),
    1f to Color(0xFA242529),
)

@Composable
internal fun GenreTiles(onPick: (String) -> Unit) {
    val labelSize = fitSp("ADVENTURE", 69f, CrBody, FontWeight.Normal)
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize().background(Color.Black),
    ) {
        items(genreCatalog, key = { it.name }) { genre ->
            var useFallback by rememberSaveable(genre.name) { mutableStateOf(false) }
            val banner = if (useFallback) genre.fallback else genre.primary
            Box(
                Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color(0xFF242529))
                    .clickable { onPick(genre.name) },
                contentAlignment = Alignment.Center,
            ) {
                AsyncImage(
                    model = "$BANNER_ROOT$banner.jpg", contentDescription = null,
                    alignment = BiasAlignment(if (useFallback) 0f else genre.horizontalBias, 0f),
                    contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize(),
                    onError = { useFallback = true },
                )
                Box(Modifier.matchParentSize().background(tileShade))
                Icon(painterResource(genre.icon), null, tint = Color.White,
                    modifier = Modifier.offset(y = (-11).dp).size(24.dp))
                Box(Modifier.offset(y = 15.dp).height(20.dp), contentAlignment = Alignment.Center) {
                    androidx.compose.material3.Text(
                        genre.name.uppercase(), fontSize = labelSize, lineHeight = 18.sp,
                        fontFamily = CrBody, fontWeight = FontWeight.Normal, color = Color.White, maxLines = 1,
                    )
                }
            }
        }
    }
}
