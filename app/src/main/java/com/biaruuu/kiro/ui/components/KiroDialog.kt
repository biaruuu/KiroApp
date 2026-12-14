package com.biaruuu.kiro.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.biaruuu.kiro.ui.theme.CrBody
import com.biaruuu.kiro.ui.theme.CrBrand

/**
 * The confirm dialog used all through My Lists (measured on the reference): 294 dp wide, #242529, 4 dp corners,
 * Atyp title, DM Sans body, two bold text buttons on the right. [confirmColor] is the right-hand button's colour.
 */
@Composable
fun KiroDialog(
    title: String,
    body: String,
    confirmLabel: String,
    confirmColor: Color,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
    cancelLabel: String = "Cancel",
) {
    val titleSp = fitSp("Delete Crunchylist", 177.5f, CrBrand, FontWeight.Bold)
    val bodySp = fitSp("Are you sure you'd like to delete", 234f, CrBody, FontWeight.Normal)
    val btnSp = fitSp("Delete List", 70.5f, CrBody, FontWeight.Bold)
    // Both buttons close the dialog at once; a second tap does nothing.
    var used by remember { mutableStateOf(false) }
    Dialog(
        onDismissRequest = { if (!used) { used = true; onCancel() } },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(Modifier.width(294.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFF242529)).padding(top = 24.dp, bottom = 10.dp)) {
            Text(
                com.biaruuu.kiro.ui.i18n.I18n.tr(title), color = Color.White, fontFamily = CrBrand, fontWeight = FontWeight.Bold,
                fontSize = titleSp, lineHeight = 23.sp, modifier = Modifier.padding(horizontal = 24.dp),
            )
            Spacer(Modifier.height(16.dp))
            Text(
                com.biaruuu.kiro.ui.i18n.I18n.tr(body), color = Color.White, fontFamily = CrBody, fontSize = bodySp,
                lineHeight = 23.sp, modifier = Modifier.padding(horizontal = 24.dp),
            )
            Spacer(Modifier.height(26.dp))
            Row(Modifier.fillMaxWidth().padding(end = 9.dp), horizontalArrangement = Arrangement.End) {
                Text(
                    com.biaruuu.kiro.ui.i18n.I18n.tr(cancelLabel), color = Color.White, fontFamily = CrBody, fontWeight = FontWeight.Bold, fontSize = btnSp,
                    modifier = Modifier.clickable { if (!used) { used = true; onCancel() } }.padding(8.dp),
                )
                Spacer(Modifier.width(11.dp))
                Text(
                    com.biaruuu.kiro.ui.i18n.I18n.tr(confirmLabel), color = confirmColor, fontFamily = CrBody, fontWeight = FontWeight.Bold, fontSize = btnSp,
                    modifier = Modifier.clickable { if (!used) { used = true; onConfirm() } }.padding(8.dp),
                )
            }
        }
    }
}
