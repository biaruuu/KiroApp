package com.biaruuu.kiro.ui.me

import com.biaruuu.kiro.ui.theme.KiroText
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.runtime.mutableIntStateOf
import com.biaruuu.kiro.ui.party.PtButton
import com.biaruuu.kiro.ui.party.PtSegmented
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import com.biaruuu.kiro.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.biaruuu.kiro.data.DeepLink
import com.biaruuu.kiro.data.WatchParty
import androidx.compose.ui.text.input.ImeAction

@Composable
fun PartyPage() {
    val context = LocalContext.current
    val inRoom by WatchParty.session.collectAsState()
    var code by remember { mutableStateOf("") }
    var roomName by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    val waiting by WatchParty.waiting.collectAsState()
    var pendingOpen by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(inRoom?.code, pendingOpen) {
        if (pendingOpen && inRoom != null) {
            pendingOpen = false
            DeepLink.request.value = "room"
        }
    }
    if (waiting != null) {
        androidx.compose.ui.window.Dialog(onDismissRequest = { WatchParty.cancelWaiting() }) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(com.biaruuu.kiro.ui.theme.KiroSurface).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                androidx.compose.material3.CircularProgressIndicator(color = KiroText, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                Spacer(Modifier.height(16.dp))
                Text("Waiting for the host", color = KiroText, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Text("You will join as soon as the host accepts your request.", color = com.biaruuu.kiro.ui.theme.KiroOnSurfaceMuted, fontSize = 13.sp, lineHeight = 18.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(18.dp))
                PtButton("Cancel", Modifier.fillMaxWidth()) { WatchParty.cancelWaiting() }
            }
        }
    }
    val signed by com.biaruuu.kiro.data.auth.AuthRepository.state.collectAsState()
    val canJoin=signed is com.biaruuu.kiro.data.auth.AuthState.SignedIn
    var message by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().background(Color.Black).imePadding().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Watch Together",fontFamily=com.biaruuu.kiro.ui.theme.CrBrand,color=Color.White,fontSize=22.sp,fontWeight=FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Body("Watch anime in sync with friends. The host chooses the episode and controls playback.",color=AccountGray)
        Spacer(Modifier.height(24.dp))
        when {
            !canJoin -> Pill("Log In to Watch Together") { com.biaruuu.kiro.data.auth.AuthRepository.requestLogin() }
            inRoom!=null -> {
                Body("Room code  ${inRoom?.code}")
                Spacer(Modifier.height(12.dp))
                Pill("Return to Party") { DeepLink.request.value="room" }
            }
            else -> {
                val free=!creating && !busy && waiting==null
                AccountField("Room name",roomName,{roomName=it.take(40)},enabled=free)
                Spacer(Modifier.height(16.dp))
                Pill(if(creating) "Creating…" else "Create Watch Party",free && roomName.isNotBlank()) {
                    creating=true
                    message=""
                    WatchParty.host(context,0,0,"",roomName.trim()) { _,err ->
                        creating=false
                        if(err!=null) message=err else DeepLink.request.value="room"
                    }
                }
                Spacer(Modifier.height(32.dp))
                androidx.compose.material3.HorizontalDivider(color=AccountLine)
                Spacer(Modifier.height(28.dp))
                Text("Join a Watch Party",fontFamily=com.biaruuu.kiro.ui.theme.CrBrand,color=Color.White,fontSize=19.sp,fontWeight=FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Body("Enter the six-character code from your host.",color=AccountGray)
                Spacer(Modifier.height(16.dp))
                AccountField("Room code",code,{code=it.uppercase().filter { c-> c in 'A'..'Z'||c in '0'..'9' }.take(6)},enabled=free)
                Spacer(Modifier.height(16.dp))
                Pill(if(busy) "Joining…" else "Join Party",free && code.length==6,outlined=true) {
                    busy=true
                    message=""
                    val target=code
                    WatchParty.lookup(target) { room,err ->
                        busy=false
                        if(room==null) message=err ?: "Couldn’t join. Check the code."
                        else { pendingOpen=true; WatchParty.enter(context,target) }
                    }
                }
                if(message.isNotEmpty()) Body(message,Modifier.padding(top=12.dp),color=Color(0xFFFF7979))
            }
        }
    }
}
