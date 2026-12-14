package com.biaruuu.kiro.ui.components

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.biaruuu.kiro.ui.theme.CrBody

val KiroMenuSurface = Color(0xFF242529)

/** The ⋮ menu: #242529, 196 dp wide, 8 dp above and below, 48 dp items, white DM Sans text 16 dp from the left. */
@Composable
fun KiroMenu(
    expanded: Boolean, onDismiss: () -> Unit, offset: DpOffset = DpOffset((-148).dp, 0.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    DropdownMenu(
        expanded = expanded, onDismissRequest = onDismiss, containerColor = KiroMenuSurface,
        shape = RoundedCornerShape(2.dp), tonalElevation = 0.dp, shadowElevation = 6.dp,
        offset = offset,
        modifier = Modifier.width(196.dp),
    ) {
        androidx.compose.foundation.layout.Column(Modifier.padding(vertical = 8.dp)) { content() }
    }
}

@Composable
fun KiroMenuItem(label: String, color: Color = Color.White, onClick: () -> Unit) {
    val size = fitSp("Remove from Watchlist", 149f, CrBody, FontWeight.Normal)
    DropdownMenuItem(
        text = { Text(com.biaruuu.kiro.ui.i18n.I18n.tr(label), color = color, fontFamily = CrBody, fontSize = size, maxLines = 1) },
        modifier = Modifier.height(48.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        onClick = onClick,
    )
}
