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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.text.font.FontFamily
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

/** The white bar that confirms an action ("Added to ...", "... successfully deleted"), optionally with an action like UNDO. */
object KiroToast {
    enum class Kind { Success, Error, Info }
    data class Msg(val id: Long, val text: String, val kind: Kind, val actionLabel: String?, val onAction: (() -> Unit)?)

    internal val current = MutableStateFlow<Msg?>(null)
    private var seq = 0L

    /** Extra space (above the system bar) a page keeps at its bottom, e.g. the details page's pinned Continue bar. */
    val bottomInset = androidx.compose.runtime.mutableStateOf(0.dp)

    /** Shows [message]; a newer message replaces the one on screen. Safe to call from any thread. */
    fun show(message: String, kind: Kind = Kind.Success, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
        current.value = Msg(++seq, I18n.tr(message), kind, actionLabel?.let { I18n.tr(it) }, onAction)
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
        delay(if (m.onAction != null) 5000 else 3000)
        KiroToast.dismiss(m.id)
    }
    val inset by KiroToast.bottomInset
    Box(modifier = modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = bottomExtra + inset + 8.dp)) {
        AnimatedVisibility(
            visible = msg != null,
            enter = fadeIn(tween(150)) + slideInVertically(tween(150)) { it / 2 },
            exit = fadeOut(tween(150)) + slideOutVertically(tween(150)) { it / 2 },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            val m = shown
            if (m != null) {
                val hasAction = m.onAction != null && m.actionLabel != null
                val circle = when (m.kind) {
                    KiroToast.Kind.Success -> Color(0xFF63BD77)
                    KiroToast.Kind.Error -> Color(0xFFE5484D)
                    KiroToast.Kind.Info -> Color(0xFF538093)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp)
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.White)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { KiroToast.dismiss(m.id) }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val roomy = hasAction || m.kind == KiroToast.Kind.Info
                    Spacer(Modifier.width(if (roomy) 18.dp else 10.dp))
                    Box(Modifier.size(20.dp).clip(CircleShape).background(circle), contentAlignment = Alignment.Center) {
                        when (m.kind) {
                            KiroToast.Kind.Success -> Icon(painterResource(R.drawable.fluent_checkmark_regular), null, tint = Color.White, modifier = Modifier.size(14.dp))
                            KiroToast.Kind.Error -> Text("!", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            KiroToast.Kind.Info -> Text("i", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(Modifier.width(if (roomy) 11.dp else 10.5.dp))
                    Text(
                        m.text, color = Color.Black, fontSize = fitSp("2 items removed from history", 189f, FontFamily.Default, FontWeight.Normal), fontFamily = FontFamily.Default, lineHeight = 20.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(end = 12.dp),
                    )
                    if (hasAction) {
                        Text(
                            m.actionLabel!!.uppercase(), color = Color(0xFF1F5FCC), fontSize = fitSp("UNDO", 44f, FontFamily.Default, FontWeight.Bold),
                            fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold, maxLines = 1,
                            modifier = Modifier
                                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                                    m.onAction?.invoke(); KiroToast.dismiss(m.id)
                                }
                                .padding(end = 9.5.dp, top = 6.dp, bottom = 6.dp, start = 4.dp),
                        )
                    }
                }
            }
        }
    }
}
