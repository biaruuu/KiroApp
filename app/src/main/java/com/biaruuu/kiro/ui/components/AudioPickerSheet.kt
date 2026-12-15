package com.biaruuu.kiro.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.biaruuu.kiro.R
import com.biaruuu.kiro.ui.theme.CrBrand
import com.biaruuu.kiro.ui.theme.KiroBlue
import com.biaruuu.kiro.ui.theme.KiroSurface
import kotlinx.coroutines.launch

/** "Audio": pick English Dub or Japanese Dub before an episode is downloaded. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioPickerSheet(options: List<String>, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var chosen by remember { mutableStateOf(options.first()) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        containerColor = KiroSurface,
        scrimColor = Color.Black.copy(alpha = 0.72f),
        shape = RectangleShape,
        tonalElevation = 0.dp,
        dragHandle = null,
    ) {
        Column(Modifier.navigationBarsPadding().padding(top = 16.dp, bottom = 16.dp)) {
            Text(
                "Audio", color = Color.White, fontFamily = CrBrand, fontWeight = FontWeight.Bold, fontSize = 20.sp,
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 8.dp),
            )
            options.forEach { name ->
                Row(
                    Modifier.fillMaxWidth().height(56.dp)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { chosen = name }
                        .padding(horizontal = 22.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(44.dp)) {
                        if (name == chosen) {
                            Icon(painterResource(R.drawable.fluent_checkmark_regular), null, tint = KiroBlue, modifier = Modifier.size(26.dp))
                        }
                    }
                    Text(com.biaruuu.kiro.data.stream.audioLabel(name), color = Color.White, fontSize = 19.sp)
                }
            }
            Spacer(Modifier.height(12.dp))
            Box(
                Modifier.padding(horizontal = 22.dp).fillMaxWidth().height(44.dp)
                    .clip(RoundedCornerShape(22.dp)).background(KiroBlue)
                    .clickable { scope.launch { state.hide() }.invokeOnCompletion { onPick(chosen) } },
                contentAlignment = Alignment.Center,
            ) {
                Text("Download", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 16.sp, textAlign = TextAlign.Center)
            }
        }
    }
}
