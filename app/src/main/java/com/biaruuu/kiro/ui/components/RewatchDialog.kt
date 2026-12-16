package com.biaruuu.kiro.ui.components

import com.biaruuu.kiro.ui.theme.KiroText
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import com.biaruuu.kiro.ui.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.biaruuu.kiro.ui.theme.KiroAccent

/** Asked every time someone taps an episode they have already finished. */
@Composable
fun RewatchDialog(onNo: () -> Unit, onYes: () -> Unit) {
    KiroDialog("Watch Again?", "You’ve already watched this episode. Would you like to watch it again?",
        "Watch Again", KiroAccent, onNo, onYes)
}

/** Consumed once by the player. Never change completion or progress on cancellation. */
internal object ReplayRequest {
    private var pending: Pair<Int,Int>? = null
    fun start(id:Int,episode:Int) { pending=id to episode }
    fun consume(id:Int,episode:Int):Boolean {
        val match=pending==(id to episode)
        pending=null
        return match
    }
}

/** Small "Watched" pill for the corner of an episode thumbnail. */
@Composable
fun WatchedBadge(modifier: Modifier = Modifier) {
    androidx.compose.foundation.layout.Row(
        modifier = modifier
            .padding(4.dp)
            .background(Color.Black.copy(alpha = 0.75f), androidx.compose.foundation.shape.RoundedCornerShape(3.dp))
            .padding(horizontal = 5.dp, vertical = 2.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        androidx.compose.material3.Icon(
            painter = androidx.compose.ui.res.painterResource(com.biaruuu.kiro.R.drawable.fluent_checkmark_regular),
            contentDescription = null,
            tint = KiroAccent,
            modifier = Modifier.size(11.dp),
        )
        androidx.compose.foundation.layout.Spacer(Modifier.width(3.dp))
        Text("Watched", color = KiroText, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}
