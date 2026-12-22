package com.biaruuu.kiro.ui.me

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.biaruuu.kiro.ui.i18n.Text
import com.biaruuu.kiro.ui.library.ListDivider
import com.biaruuu.kiro.ui.library.ListMuted
import com.biaruuu.kiro.ui.theme.CrBody
import com.biaruuu.kiro.ui.theme.CrBrand
import com.biaruuu.kiro.ui.theme.KiroBlue

private val DialogBg = Color(0xFF141519)
internal val AdmDanger = Color(0xFFFF6B6B)

/** The one confirm dialog of the admin panel. [danger] paints the action red. */
@Composable
internal fun AdmConfirm(title: String, text: String, action: String, danger: Boolean = false, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DialogBg,
        title = { Text(title, color = Color.White, fontSize = 18.sp, fontFamily = CrBrand, fontWeight = FontWeight.Bold) },
        text = { Text(text, color = Color(0xFFD0D0D4), fontSize = 14.sp, lineHeight = 20.sp, fontFamily = CrBody) },
        confirmButton = {
            TextButton(onClick = { onDismiss(); onConfirm() }) { Text(action, color = if (danger) AdmDanger else KiroBlue) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = ListMuted) } },
    )
}

/** Grey placeholder rows while a list is loading. */
@Composable
internal fun AdmLoading(rows: Int = 6) {
    Column(Modifier.fillMaxWidth()) {
        repeat(rows) {
            Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).clip(CircleShape).background(Color(0xFF1C1D22)))
                Spacer(Modifier.width(12.dp))
                Column {
                    Box(Modifier.width(120.dp).height(12.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFF1C1D22)))
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.width(180.dp).height(10.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFF16171B)))
                }
            }
        }
    }
}

/** A list that could not load: what went wrong and a Retry button. */
@Composable
internal fun AdmError(text: String, onRetry: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center) {
        Text(text, color = ListMuted, fontSize = 14.sp, lineHeight = 20.sp, fontFamily = CrBody, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        Text(
            "Retry", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.clip(RoundedCornerShape(24.dp)).background(KiroBlue).clickable(onClick = onRetry).padding(horizontal = 32.dp, vertical = 14.dp),
        )
    }
}

internal class AdmNumber(val label: String, val value: Int, val onClick: () -> Unit)

/** The live numbers at the top of the admin home. One line on wide screens, three per line on phones. */
@Composable
internal fun AdmSummary(numbers: List<AdmNumber>) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val perRow = if (maxWidth >= 560.dp) numbers.size else 3
        Column {
            numbers.chunked(perRow).forEach { line ->
                Row(Modifier.fillMaxWidth()) {
                    line.forEach { n ->
                        Column(Modifier.weight(1f).heightIn(min = 64.dp).clickable(onClick = n.onClick).padding(horizontal = 16.dp, vertical = 10.dp)) {
                            Text(n.value.toString(), color = Color.White, fontSize = 24.sp, fontFamily = CrBrand, fontWeight = FontWeight.Bold)
                            Text(n.label, color = ListMuted, fontSize = 12.sp, fontFamily = CrBody, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    repeat(perRow - line.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(ListDivider))
        }
    }
}

/** One compact "name ... value" line, for diagnostics and detail panes. */
@Composable
internal fun AdmKeyValue(name: String, value: String, alert: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
        Text(name, color = ListMuted, fontSize = 13.sp, fontFamily = CrBody, modifier = Modifier.weight(0.45f))
        Spacer(Modifier.width(8.dp))
        Text(value, color = if (alert) AdmDanger else Color.White, fontSize = 13.sp, fontFamily = CrBody, textAlign = TextAlign.End, modifier = Modifier.weight(0.55f))
    }
}
