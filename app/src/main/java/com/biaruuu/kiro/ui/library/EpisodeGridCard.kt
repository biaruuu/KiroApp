package com.biaruuu.kiro.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.biaruuu.kiro.ui.components.fitSp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.biaruuu.kiro.R
import com.biaruuu.kiro.data.EpisodeTitles
import com.biaruuu.kiro.data.WatchHistory
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import com.biaruuu.kiro.data.WatchedStore
import com.biaruuu.kiro.ui.components.KiroMenu
import com.biaruuu.kiro.ui.components.KiroMenuItem
import com.biaruuu.kiro.ui.components.KiroShare
import com.biaruuu.kiro.ui.components.KiroToast
import com.biaruuu.kiro.ui.theme.KiroBlue
import com.biaruuu.kiro.ui.theme.CrBody
import com.biaruuu.kiro.ui.theme.CrBrand

/**
 * One episode card of the 2-column grids (History and a series' downloads): 90 dp thumbnail with the
 * Watched tag or a progress bar, series line, episode name, language line and a ⋮ menu. 167.5 dp pitch.
 * [overlayText] dims the thumbnail and writes a status on it (a download that is not finished).
 */
@Composable
internal fun EpisodeGridCard(
    thumb: Any?, progress: Float, watched: Boolean, seriesTitle: String, epName: String, language: String,
    selecting: Boolean, selected: Boolean, onClick: () -> Unit,
    overlayText: String? = null, overlayProgress: Float? = null, overlayColor: Color = Color.White,
    menuContent: @Composable (close: () -> Unit) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val dim = selecting && !selected
    val seriesSp = fitSp("Overgeared", 64.5f, CrBody, FontWeight.Normal)
    val epSp = fitSp("Legendary Class", 105.5f, CrBody, FontWeight.Normal)
    val lineSp = fitSp("E1 • Dub Italiano | Sub", 119.5f, CrBody, FontWeight.Normal)
    val textAlpha = if (dim) 0.5f else 1f
    Column(
        Modifier.fillMaxWidth()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
    ) {
        Box(Modifier.fillMaxWidth().height(90.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFF1B1B20))) {
            AsyncImage(
                model = thumb, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (dim) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)))
            if (overlayText != null) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)))
                if (overlayProgress != null) {
                    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(overlayProgress.coerceIn(0.02f, 1f)).height(3.dp).background(KiroBlue))
                }
                Text(
                    overlayText, color = overlayColor, fontFamily = CrBody, fontWeight = FontWeight.Medium, fontSize = 14.sp,
                    modifier = Modifier.align(Alignment.Center),
                )
            } else if (watched) {
                Box(
                    Modifier.align(Alignment.BottomEnd).padding(end = 4.5.dp, bottom = 7.dp).height(17.5.dp)
                        .clip(RoundedCornerShape(1.dp)).background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Watched", color = Color.White, fontFamily = CrBody, fontWeight = FontWeight.Medium, fontSize = fitSp("Watched", 44.5f, CrBody, FontWeight.Medium), maxLines = 1)
                }
            } else if (progress > 0f) {
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(progress).height(3.dp).background(KiroBlue))
            }
            if (selecting) {
                Box(
                    Modifier.padding(start = 4.dp, top = 4.dp).size(20.dp)
                        .background(if (selected) Color(0xFF001B1B) else Color.Black)
                        .border(BorderStroke(2.dp, if (selected) HistoryTeal else Color.White)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) Icon(painterResource(R.drawable.fluent_checkmark_regular), null, tint = HistoryTeal, modifier = Modifier.size(14.dp))
                }
            }
        }
        // Text block: series title, episode title (up to 2 lines, 20 dp apart), then the language line with the menu.
        // One line of the episode title is the 167.5 dp card; a second line makes the card 20 dp taller.
        Spacer(Modifier.height(4.dp))
        Text(
            seriesName(seriesTitle), color = Color(0xFFA0A0A0).copy(alpha = textAlpha), fontFamily = CrBody, fontSize = seriesSp,
            maxLines = 1, overflow = TextOverflow.Ellipsis, lineHeight = 20.sp, modifier = Modifier.fillMaxWidth().height(20.dp).wrapCenter(),
        )
        Spacer(Modifier.height(1.dp))
        Text(
            epName, color = Color.White.copy(alpha = textAlpha), fontFamily = CrBody, fontSize = epSp,
            maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 20.sp, modifier = Modifier.fillMaxWidth().heightIn(min = 20.dp),
        )
        Box(Modifier.fillMaxWidth().height(20.dp).offset(y = (-1).dp)) {
            Text(
                language, color = Color(0xFFA0A0A0).copy(alpha = textAlpha), fontFamily = CrBody, fontSize = lineSp,
                maxLines = 1, overflow = TextOverflow.Ellipsis, lineHeight = 20.sp,
                modifier = Modifier.align(Alignment.CenterStart).widthIn(max = 138.dp),
            )
            Box(Modifier.align(Alignment.CenterEnd).offset(x = 10.dp).requiredSize(40.dp)) {
                Box(
                    Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                        if (!selecting) menu = true
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.fluent_more_vertical_regular), "More", tint = Color(0xFFA0A0A0).copy(alpha = textAlpha), modifier = Modifier.size(26.dp))
                }
                KiroMenu(expanded = menu, onDismiss = { menu = false }, offset = DpOffset((-130).dp, 0.dp)) {
                    menuContent { menu = false }
                }
            }
        }
        Spacer(Modifier.height(12.5.dp))
    }
}

internal fun Modifier.wrapCenter(): Modifier = this.then(Modifier.wrapContentHeight(Alignment.CenterVertically))
