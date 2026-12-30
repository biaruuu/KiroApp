package com.biaruuu.kiro.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.biaruuu.kiro.R
import com.biaruuu.kiro.ui.components.KiroMenu
import com.biaruuu.kiro.ui.components.fitSp
import com.biaruuu.kiro.ui.i18n.Text
import com.biaruuu.kiro.ui.theme.CrBody
import com.biaruuu.kiro.ui.theme.CrBrand
import com.biaruuu.kiro.ui.theme.KiroBlue

internal val ListDivider = Color(0xFF242529)
internal val ListMuted = Color(0xFFA1A1A1)
internal val ListSoft = Color(0xFFDBDBDB)
internal val ListChip = Color(0xFFBCBCBC)
internal val MenuSurface = Color(0xFF24252A)
internal val DeleteRed = Color(0xFFC75441)
internal val ListOutline = Color(0xFF59595B)
internal val RingGrey = Color(0xFFDADADA)
internal val RowLine = Color(0xFF1A1A1A)

/** Full-screen page header: a close (X) or back button, then the title starting 72 dp from the left. */
@Composable
internal fun ListsPageHeader(
    title: String,
    back: Boolean = false,
    onClose: () -> Unit,
    divider: Boolean = true,
    titleFit: Pair<String, Float> = "Create Crunchylist" to 181.5f,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val sp = fitSp(titleFit.first, titleFit.second, CrBrand, FontWeight.Bold)
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.width(8.dp))
            Box(Modifier.size(48.dp).clickable(onClick = onClose), contentAlignment = Alignment.Center) {
                Icon(
                    painterResource(if (back) R.drawable.ic_arrow_back else R.drawable.ic_close_x),
                    if (back) "Back" else "Close", tint = Color.White, modifier = Modifier.size(24.dp),
                )
            }
            Spacer(Modifier.width(16.dp))
            Text(
                title, color = Color.White, fontFamily = CrBrand, fontWeight = FontWeight.Bold, fontSize = sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
            trailing()
        }
        if (divider) Box(Modifier.fillMaxWidth().height(1.dp).background(ListDivider))
    }
}

/** The blue pill. Disabled: transparent with a grey outline. */
@Composable
internal fun PillButton(
    text: String, enabled: Boolean = true, height: Int = 40, modifier: Modifier = Modifier,
    fit: Pair<String, Float> = "Update sorting" to 116.5f, onClick: () -> Unit,
) {
    val sp = fitSp(fit.first, fit.second, CrBrand, FontWeight.Bold)
    Box(
        modifier = modifier
            .height(height.dp)
            .clip(RoundedCornerShape(50))
            .then(if (enabled) Modifier.background(KiroBlue) else Modifier.border(2.dp, ListOutline, RoundedCornerShape(50)))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text, color = if (enabled) Color.Black else ListOutline,
            fontFamily = CrBrand, fontWeight = FontWeight.Bold, fontSize = sp, maxLines = 1,
        )
    }
}

/** Centered artwork with a title, a line under it and an optional blue pill. */
@Composable
internal fun ListsEmptyState(
    art: Int,
    title: String,
    subtitle: String?,
    button: String?,
    modifier: Modifier = Modifier,
    onButton: () -> Unit = {},
    titleSize: Int = 18,
    subSize: Int = 14,
    titleFit: Float? = null,
    subFit: Float? = null,
    gaps: Triple<Int, Int, Int> = Triple(16, 6, 24),
    footer: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Image(painterResource(art), null, modifier = Modifier.size(width = 140.dp, height = 160.dp))
        Spacer(Modifier.height(gaps.first.dp))
        Text(title, color = Color.White, fontFamily = CrBody, fontWeight = if (titleFit != null) FontWeight.Normal else FontWeight.SemiBold, fontSize = if (titleFit != null) fitSp(title, titleFit, CrBody, FontWeight.Normal) else titleSize.sp, textAlign = TextAlign.Center)
        if (subtitle != null) {
            Spacer(Modifier.height(gaps.second.dp))
            Text(subtitle, color = if (subFit != null) Color.White else ListMuted, fontFamily = CrBody, fontSize = if (subFit != null) fitSp(subtitle, subFit, CrBody, FontWeight.Normal) else subSize.sp, textAlign = TextAlign.Center)
        }
        if (button != null) {
            Spacer(Modifier.height(gaps.third.dp))
            PillButton(button, modifier = Modifier.fillMaxWidth(), onClick = onButton)
        }
        if (footer != null) {
            Spacer(Modifier.height(20.dp))
            footer()
        }
    }
}

internal class MenuAction(val label: String, val color: Color = Color.White, val onClick: () -> Unit)

/** The three-dot button and its dropdown. */
@Composable
internal fun DotsMenu(actions: List<MenuAction>, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Box(Modifier.size(40.dp).clickable { open = true }, contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.fluent_more_vertical_regular), "More", tint = Color.White, modifier = Modifier.size(24.dp))
        }
        com.biaruuu.kiro.ui.components.KiroMenu(expanded = open, onDismiss = { open = false }) {
            actions.forEach { a ->
                com.biaruuu.kiro.ui.components.KiroMenuItem(a.label, a.color) { open = false; a.onClick() }
            }
        }
    }
}

/**
 * One title in the Watchlist / History / Downloads / Kirolist. Measured from the reference (dp): poster 78x117 at x=16,
 * text at x=114 (title centre 28.5, subtitle 50.5, language line 84 from the row top), heart centre 88 and
 * three-dot centre 40 from the right edge, both centred 73 from the row top.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PosterRow(
    title: String,
    poster: String,
    subtitle: String?,
    dubbed: Boolean?,
    menu: List<MenuAction>,
    modifier: Modifier = Modifier,
    saved: Boolean? = null,
    onHeart: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
    art: com.biaruuu.kiro.data.Anime? = null,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier.fillMaxWidth().height(117.dp)
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() }, indication = null,
                onClick = onClick, onLongClick = onLongClick,
            ),
    ) {
        if (art != null) {
            com.biaruuu.kiro.ui.components.TitleArtPoster(
                art, Modifier.padding(start = 16.dp).size(width = 78.dp, height = 117.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFF1C1C1E)),
                contentDescription = title,
            )
        } else AsyncImage(
            model = poster.ifEmpty { null }, contentDescription = title, contentScale = ContentScale.Crop,
            modifier = Modifier.padding(start = 16.dp).size(width = 78.dp, height = 117.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFF1C1C1E)),
        )
        Column(Modifier.padding(start = 114.dp, top = 17.5.dp, end = if (saved != null) 112.dp else 64.dp)) {
            Text(title, color = Color.White, fontFamily = CrBody, fontSize = 14.sp, lineHeight = 22.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, color = ListMuted, fontFamily = CrBody, fontSize = 12.sp, lineHeight = 22.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (dubbed != null) {
                Spacer(Modifier.height(0.5.dp))
                Box(Modifier.height(22.dp), contentAlignment = Alignment.CenterStart) {
                    com.biaruuu.kiro.ui.components.AudioSubLine(dubbed = dubbed, color = ListChip, size = 12, iconSize = 15, gap = 8, anime = art)
                }
            }
        }
        if (saved != null) {
            var pulse by remember { mutableStateOf(false) }
            val scale by androidx.compose.animation.core.animateFloatAsState(
                if (pulse) 1.2f else 1f, androidx.compose.animation.core.tween(75), label = "heart",
                finishedListener = { pulse = false },
            )
            Box(
                Modifier.align(Alignment.TopEnd).padding(top = 53.dp, end = 68.dp).size(40.dp)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { pulse = true; onHeart() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(if (saved) R.drawable.ic_heart_filled else R.drawable.ic_heart_outline),
                    if (saved) "Remove from Watchlist" else "Add to Watchlist",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp).graphicsLayer { scaleX = scale; scaleY = scale },
                )
            }
        }
        DotsMenu(menu, Modifier.align(Alignment.TopEnd).padding(top = 53.dp, end = 20.dp))
    }
}


/**
 * Manage / Cancel row shared by History, Downloads and the downloaded-episodes page:
 * 47 dp row, white Bold text, then a 1 dp #242529 divider. Menu items go in [menu].
 */
@Composable
internal fun ManageRow(selecting: Boolean, expanded: Boolean, onToggleMenu: (Boolean) -> Unit, onCancel: () -> Unit, menu: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxWidth().height(47.dp)) {
        Box(Modifier.align(Alignment.CenterEnd).padding(end = 8.dp).width(80.dp).height(47.dp)) {
            Text(
                if (selecting) "Cancel" else "Manage", color = Color.White, fontFamily = CrBody, fontWeight = FontWeight.Bold,
                fontSize = fitSp("Manage", 47.5f, CrBody, FontWeight.Bold),
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 8.dp)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                        if (selecting) onCancel() else onToggleMenu(true)
                    },
            )
            KiroMenu(expanded = expanded, onDismiss = { onToggleMenu(false) }, offset = DpOffset((-116).dp, (-11.5).dp), content = menu)
        }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(ListDivider))
}
