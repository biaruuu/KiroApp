package com.biaruuu.kiro.ui.me

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.biaruuu.kiro.BuildConfig
import com.biaruuu.kiro.R
import com.biaruuu.kiro.data.*
import com.biaruuu.kiro.data.auth.*
import com.biaruuu.kiro.ui.auth.Avatar
import com.biaruuu.kiro.ui.auth.rememberAvatarFlow
import com.biaruuu.kiro.ui.theme.CrBody
import com.biaruuu.kiro.ui.theme.CrBrand
import com.biaruuu.kiro.ui.theme.KiroBlue
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.launch

@Composable
internal fun ProfileAccess(content:@Composable ()->Unit) {
    val ready by Household.ready.collectAsStateWithLifecycle()
    val locked by Household.locked.collectAsStateWithLifecycle()
    val viewer by Household.active.collectAsStateWithLifecycle()
    val scope by Household.scope.collectAsStateWithLifecycle()
    when {
        !ready -> Box(Modifier.fillMaxSize().background(Color.Black),contentAlignment=Alignment.Center) {
            Column(horizontalAlignment=Alignment.CenterHorizontally) {
                var waiting by remember { mutableStateOf(false) }
                LaunchedEffect(waiting) { if(!waiting) { kotlinx.coroutines.delay(7000);waiting=true } }
                Body(if(waiting) "Profile verification is taking longer than usual. Check your connection or retry when the account service is available." else "Checking profile access…", Modifier.padding(20.dp),center=true)
                if(waiting) TextButton(onClick={ waiting=false; Household.retryAccess() }) { Text("Retry",color=KiroBlue) }
                TextButton(onClick={AuthRepository.signOut()}) { Text("Log Out",color=KiroBlue) }
            }
        }
        locked -> {
            var pick by remember { mutableStateOf(false) }
            val profile by ProfileRepository.profile.collectAsStateWithLifecycle()
            if (pick) ViewerPicker(profile,{ pick=false },null,{ AuthRepository.signOut() })
            else PinDialog(viewer,true) { pick=true }
        }
        else -> key(scope,viewer.rating) { content() }
    }
}

@Composable
private fun Sheet(title:String,close:()->Unit, body:@Composable ColumnScope.()->Unit) {
    Dialog(onDismissRequest=close,properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)) {
        Column(Modifier.fillMaxSize().background(Color.Black).systemBarsPadding().imePadding()
            .clip(RoundedCornerShape(topStart=16.dp,topEnd=16.dp)).background(AccountModal)) {
            Box(Modifier.align(Alignment.CenterHorizontally).padding(top=5.dp).size(36.dp,5.dp).background(Color(0xFF57585B),CircleShape))
            AccountBar(title,close,true,AccountModal)
            Spacer(Modifier.height(8.dp))
            body()
        }
    }
}

@Composable
internal fun ViewerHeader(viewer:Viewer,onAvatar:()->Unit,onBanner:(()->Unit)?=null) {
    val art by produceState<ByteArray?>(null,viewer.banner) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            runCatching { android.util.Base64.decode(viewer.banner,android.util.Base64.DEFAULT) }.getOrNull()
        }
    }
    Box(Modifier.fillMaxWidth().height(240.dp).background(Color(0xFF152842))) {
        if (art != null) coil.compose.AsyncImage(art,null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop,filterQuality=FilterQuality.High)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x22000000),Color(0x50000000),Color.Black))))
        if (onBanner!=null) Pencil(Modifier.align(Alignment.TopEnd).padding(16.dp),"Edit banner",onBanner)
        Column(Modifier.fillMaxWidth().padding(top=58.dp),horizontalAlignment=Alignment.CenterHorizontally) {
            Box(Modifier.size(96.dp).clickable(onClick=onAvatar)) {
                Avatar(viewer.avatar,viewer.name.ifBlank { "K" },96.dp,Modifier.border(2.dp,Color.White,CircleShape))
                Pencil(Modifier.align(Alignment.BottomEnd).padding(2.dp),"Edit profile picture",onAvatar)
            }
            Text(viewer.name,Modifier.padding(top=12.dp,start=16.dp,end=16.dp),color=Color.White,
                fontFamily=CrBrand,fontSize=16.sp,fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Pencil(modifier:Modifier,label:String,click:()->Unit) {
    Box(modifier.size(28.dp).background(Color.White,CircleShape).clickable(onClick=click),contentAlignment=Alignment.Center) {
        Icon(painterResource(R.drawable.fluent_edit_regular),label,Modifier.size(16.dp),tint=Color.Black)
    }
}

@Composable
internal fun Editor(initial:Viewer, username:String, close:()->Unit) {
    val create = initial.id.isEmpty()
    val id = remember { if(create) java.util.UUID.randomUUID().toString() else initial.id }
    var draft by remember { mutableStateOf(initial) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val avatar = rememberAvatarFlow { draft=draft.copy(avatar=it) }
    val banner = rememberAvatarFlow(banner=true) { draft=draft.copy(banner=it) }
    val valid = draft.name.trim().length in 1..30 && draft != initial && !busy
    var discard by remember { mutableStateOf(false) }
    if (discard) com.biaruuu.kiro.ui.components.KiroDialog("Discard changes?", "Your profile edits haven’t been saved.", "Discard",KiroBlue,{discard=false},close)
    Sheet(if(create) "Add Profile" else "Edit Profile",{ if (!busy) { if(draft==initial) close() else discard=true } }) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            ViewerHeader(draft,avatar,banner)
            Column(Modifier.padding(horizontal=16.dp)) {
                AccountField("Profile Name",draft.name,{ if(it.length <= 30) draft=draft.copy(name=it) })
                Body("This name is visible within your household. You can change it anytime.",Modifier.padding(top=8.dp,bottom=32.dp),AccountGray)
                AccountField("Username",username,{},enabled=false)
                Body("Your account username stays the same across profiles.",Modifier.padding(top=8.dp),AccountGray)
                if(error.isNotBlank()) Body(error,color=Color.Red)
            }
        }
        Box(Modifier.padding(16.dp)) {
            Pill(if(busy) "Saving…" else "Save",valid) {
                busy=true
                Household.save(id,buildMap {
                    put("name",draft.name.trim())
                    if (draft.banner!=initial.banner) put("banner",draft.banner)
                    if (draft.avatar!=initial.avatar) put("avatar",draft.avatar)
                }) {
                    busy=false
                    if(it==null) close() else error=it
                }
            }
        }
    }
}

@Composable
internal fun ViewerPicker(profile:Profile,close:()->Unit,edit:((Viewer)->Unit)?,logout:()->Unit) {
    val viewers by Household.viewers.collectAsStateWithLifecycle()
    val current by Household.active.collectAsStateWithLifecycle()
    var managing by remember { mutableStateOf(false) }
    var verify by remember { mutableStateOf<Viewer?>(null) }
    Sheet(if(managing) "Manage profiles" else "Switch Profile",close) {
        Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(AccountModal,Color.Black,Color(0xFF071221))))
            .padding(horizontal=24.dp,vertical=20.dp),horizontalAlignment=Alignment.CenterHorizontally) {
            val entries:List<Viewer?> = if(edit!=null && !managing && current.rating==18) viewers + listOf(null) else viewers
            Box(Modifier.weight(1f),contentAlignment=Alignment.Center) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    entries.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth().padding(vertical=14.dp),horizontalArrangement=Arrangement.Center) {
                            pair.forEach { item ->
                                val v = item?.withIdentity(profile)
                                Column(Modifier.weight(1f).clickable {
                                    when {
                                        v==null -> edit?.invoke(Viewer(id=""))
                                        managing && v.locked && v.id != current.id -> verify=v
                                        managing -> edit?.invoke(v)
                                        else -> { if (v.id!=current.id) Household.switchTo(v);close() }
                                    }
                                },horizontalAlignment=Alignment.CenterHorizontally) {
                                    Box(Modifier.size(120.dp).border(2.dp,when(v?.id) {
                                        current.id -> KiroBlue
                                        null -> Color.White
                                        else -> Color.Transparent
                                    },CircleShape),contentAlignment=Alignment.Center) {
                                        if(v==null) Text("+",color=Color.White,fontSize=48.sp)
                                        else Avatar(v.avatar,v.name,112.dp)
                                        if(managing) Icon(painterResource(R.drawable.fluent_edit_regular),"Edit",tint=Color.White)
                                    }
                                    Text(v?.name ?: "Add Profile",Modifier.padding(top=10.dp),fontFamily=CrBrand,
                                        color=Color.White,fontSize=16.sp,fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
            if(edit!=null) Pill(if(managing) "Done" else "Manage profiles",outlined=true) { managing=!managing }
            TextButton(onClick=logout) { Text("Log Out",fontFamily=CrBrand,color=Color.White,fontWeight=FontWeight.Bold,fontSize=16.sp) }
        }
    }
    verify?.let { v -> PinDialog(v,true,onVerified={ verify=null;edit?.invoke(v) }) { verify=null } }
}

@Composable
internal fun AccountField(label:String,text:String,change:(String)->Unit,secret:Boolean=false,numeric:Boolean=false,enabled:Boolean=true) {
    TextField(value=text,onValueChange=change,modifier=Modifier.fillMaxWidth().heightIn(min=56.dp),enabled=enabled,
        label={ Text(label,fontFamily=CrBody) },singleLine=true,
        visualTransformation=if(secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions=KeyboardOptions(keyboardType=when {numeric -> KeyboardType.NumberPassword; secret -> KeyboardType.Password; else -> KeyboardType.Text}),
        colors=TextFieldDefaults.colors(focusedContainerColor=AccountLine,unfocusedContainerColor=AccountLine,
            disabledContainerColor=Color.Transparent,focusedTextColor=Color.White,unfocusedTextColor=Color.White,
            disabledTextColor=AccountGray,focusedIndicatorColor=KiroBlue,cursorColor=KiroBlue,
            focusedLabelColor=AccountGray,unfocusedLabelColor=AccountGray))
}

@Composable
internal fun PinDialog(v:Viewer,unlock:Boolean,onVerified:()->Unit={},close:()->Unit) {
    var mode by remember { mutableStateOf(if(unlock) "verify" else "set") }
    var pin by remember { mutableStateOf("") }
    var next by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var reauth by remember { mutableStateOf(false) }
    fun send() {
        busy=true
        Household.secure(v,mode,pin,next) {
            busy=false
            if(it!=null) error=it else { onVerified();close() }
        }
    }
    Sheet("Profile PIN",close) {
        Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            if(v.locked) AccountField("Current PIN",pin,{ if(validDigits(it)) pin=it },true,true)
            if(mode=="set") {
                AccountField("Four-digit PIN",next,{ if(validDigits(it)) next=it },true,true)
                AccountField("Confirm PIN",confirm,{ if(validDigits(it)) confirm=it },true,true)
            }
            if(error.isNotEmpty()) Body(error,color=Color(0xFFFF7064))
            val valid = (!v.locked || pin.length==4) && (mode!="set" || (next.length==4 && next==confirm))
            Pill(if(unlock) "Unlock" else if(v.locked) "Change PIN" else "Enable PIN",valid && !busy) {
                mode=if(unlock) "verify" else "set"
                if(v.locked) send() else reauth=true
            }
            if(v.locked && !unlock) Pill("Disable PIN",pin.length==4 && !busy,true) { mode="disable"; send() }
            if(v.locked) TextButton(onClick={ mode="reset";reauth=true },enabled=!busy) { Text("Forgot PIN? Verify account to remove it",color=KiroBlue) }
        }
    }
    if(reauth) VerifyAccount({reauth=false;mode=if(unlock) "verify" else "set"}) { reauth=false;send() }
}

internal fun validDigits(value:String)=value.length<=4 && value.all { it in '0'..'9' }
