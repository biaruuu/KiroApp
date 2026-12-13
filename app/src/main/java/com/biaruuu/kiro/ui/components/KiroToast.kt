package com.biaruuu.kiro.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.biaruuu.kiro.R
import com.biaruuu.kiro.ui.i18n.I18n
import com.biaruuu.kiro.ui.theme.CrBody
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

/** The white bar that confirms an action ("Added to ...", "... successfully deleted"). */
object KiroToast {
    enum class Kind { Success, Error }
    data class Msg(val id: Long, val text: String, val kind: Kind)

    internal val current = MutableStateFlow<Msg?>(null)
    private var seq = 0L

    /** Shows [message]; a newer message replaces the one on screen. */
    fun show(message: String, kind: Kind = Kind.Success) {
        current.value = Msg(++seq, I18n.tr(message), kind)
    }

    internal fun dismiss(id: Long) {
        if (current.value?.id == id) current.value = null
    }
}

/** Draw once, at the root, above every page. [bottomExtra] lifts it above Kiro's bottom bar when that is showing. */
@Composable
fun KiroToastHost(bottomExtra: Dp, modifier: Modifier = Modifier) {
    val msg by KiroToast.current.collectAsState()
    var shown by remember { mutableStateOf<KiroToast.Msg?>(null) }
    LaunchedEffect(msg) {
        val m = msg ?: return@LaunchedEffect
        shown = m
        delay(3000)
        KiroToast.dismiss(m.id)
    }
    Box(modifier = modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = bottomExtra + 8.5.dp)) {
        AnimatedVisibility(
            visible = msg != null,
            enter = fadeIn(tween(150)) + slideInVertically(tween(150)) { it / 2 },
            exit = fadeOut(tween(150)) + slideOutVertically(tween(150)) { it / 2 },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            val m = shown
            if (m != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp)
                        .height(44.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.White)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { KiroToast.dismiss(m.id) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Spacer(Modifier.width(10.dp))
                    Box(
                        modifier = Modifier.size(20.dp).clip(CircleShape)
                            .background(if (m.kind == KiroToast.Kind.Success) Color(0xFF63BC78) else Color(0xFFE5484D)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (m.kind == KiroToast.Kind.Success) {
                            Icon(painterResource(R.drawable.fluent_checkmark_regular), null, tint = Color.White, modifier = Modifier.size(14.dp))
                        } else {
                            Text("!", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(Modifier.width(10.5.dp))
                    Text(
                        m.text, color = Color.Black, fontSize = 16.sp, fontFamily = CrBody,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(end = 12.dp),
                    )
                }
            }
        }
    }
}
