package com.biaruuu.kiro.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import com.biaruuu.kiro.ui.theme.KiroBlue
import androidx.compose.material3.*
import androidx.compose.ui.res.painterResource
import com.biaruuu.kiro.R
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

@Composable
fun KiroDialog(
    title: String,
    body: String,
    confirmLabel: String,
    confirmColor: Color,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
    cancelLabel: String = "Cancel",
    extraLabel:String? = null,
    onExtra:()->Unit = {},
) {
    var used by remember { mutableStateOf(false) }
    fun once(action:()->Unit) { if(!used) { used=true;action() } }
    Dialog(onDismissRequest={once(onCancel)},properties=DialogProperties(usePlatformDefaultWidth=false)) {
        val progress=remember { androidx.compose.animation.core.Animatable(0f) }
        val view=androidx.compose.ui.platform.LocalView.current
        androidx.compose.runtime.LaunchedEffect(Unit) {
            (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window?.setDimAmount(.60f)
            progress.animateTo(1f,androidx.compose.animation.core.tween(180))
        }
        Box(Modifier.fillMaxWidth().padding(horizontal=28.dp),contentAlignment=Alignment.Center) {
            Column(Modifier.widthIn(max=400.dp).fillMaxWidth().graphicsLayer {
                alpha=progress.value
                scaleX=.94f+.06f*progress.value
                scaleY=scaleX
            }.clip(RoundedCornerShape(16.dp)).background(Color(0xFF242529)).verticalScroll(rememberScrollState())
                .padding(24.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                Text(com.biaruuu.kiro.ui.i18n.I18n.tr(title),color=Color.White,fontFamily=CrBrand,
                    fontWeight=FontWeight.Bold,fontSize=20.sp,lineHeight=24.sp,textAlign=TextAlign.Center)
                Text(com.biaruuu.kiro.ui.i18n.I18n.tr(body),Modifier.padding(top=12.dp,bottom=22.dp),
                    color=Color(0xFFDADADA),fontFamily=CrBody,fontSize=14.sp,lineHeight=21.sp,textAlign=TextAlign.Center)
                com.biaruuu.kiro.ui.me.Pill(com.biaruuu.kiro.ui.i18n.I18n.tr(confirmLabel),!used) { once(onConfirm) }
                if(extraLabel!=null) TextButton(onClick={once(onExtra)}) {Text(extraLabel,color=KiroBlue,fontFamily=CrBrand)}
                TextButton(onClick={once(onCancel)}) {
                    Text(com.biaruuu.kiro.ui.i18n.I18n.tr(cancelLabel),color=Color.White,fontSize=15.sp,fontFamily=CrBrand,fontWeight=FontWeight.Bold)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChoiceSheet(title:String,options:List<String>,selected:String,close:()->Unit,choose:(String)->Unit) {
    val surface=Color(0xFF242529)
    ModalBottomSheet(onDismissRequest=close,sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),
        containerColor=surface,shape=RoundedCornerShape(topStart=16.dp,topEnd=16.dp)) {
        com.biaruuu.kiro.ui.me.AccountBar(title,close,true,surface)
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom=12.dp)) {
            options.forEach { option ->
                Row(Modifier.fillMaxWidth().clickable { choose(option) }.heightIn(min=50.dp).padding(horizontal=8.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    RadioButton(option==selected,null,Modifier.padding(12.dp),
                        colors=RadioButtonDefaults.colors(selectedColor=KiroBlue,unselectedColor=Color.LightGray))
                    Text(option,Modifier.padding(start=12.dp),fontFamily=CrBody,color=Color.White,fontSize=16.sp)
                }
            }
        }
    }
}
