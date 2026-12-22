package com.biaruuu.kiro.ui.me

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.selection.toggleable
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

internal val AccountGray = Color(0xFFA1A1A1)
internal val AccountLine = Color(0xFF242529)
internal val AccountModal = Color(0xFF141519)

@Composable
fun MeScreen(onOpen: (String) -> Unit, modifier: Modifier = Modifier, hasUnread: Boolean = false) {
    val auth by AuthRepository.state.collectAsStateWithLifecycle()
    val signed = auth as? AuthState.SignedIn
    val viewer by Household.active.collectAsStateWithLifecycle()
    val enabled by Household.backend.collectAsStateWithLifecycle()
    val account by ProfileRepository.profile.collectAsStateWithLifecycle()
    val v = viewer.withIdentity(account)
    var page by remember { mutableStateOf("") }
    val pages=androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    var returnToDelete by remember { mutableStateOf(false) }
    var contactFrom by remember { mutableStateOf("") }
    var modal by remember { mutableStateOf("") }
    var wrapped by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
    if (wrapped > 0) com.biaruuu.kiro.ui.wrapped.WrappedStory(wrapped) { wrapped = 0 }
    var editing by remember { mutableStateOf<Viewer?>(null) }
    val scroll = rememberScrollState()
    val context = LocalContext.current
    val back:()->Unit = {
        if(page=="Contact Us" && contactFrom.isNotEmpty()) { page=contactFrom;contactFrom="" }
        else { page=if(returnToDelete) "Delete My Account" else ""; returnToDelete=false }
    }
    BackHandler(page.isNotEmpty()) { back() }
    fun change(field: String, value: Boolean) {
        Household.save(viewer.id,mapOf(field to value)) { error ->
            if (error != null) com.biaruuu.kiro.ui.components.KiroToast.show(error)
            else if (field == "share" && signed != null) Presence.write(signed.uid,true)
        }
    }
    fun edit() {
        if (signed == null) AuthRepository.requestLogin() else editing = v
    }

    Box(modifier.background(Color.Black).statusBarsPadding()) {
        AnimatedContent(page,transitionSpec = {
            val direction = if (targetState.isEmpty()) -1 else 1
            (slideInHorizontally(tween(210)) { it * direction } + fadeIn()) togetherWith
                (slideOutHorizontally(tween(180)) { -it * direction / 3 } + fadeOut())
        },label="Account navigation") { screen ->
            if (screen.isEmpty()) Box(Modifier.fillMaxSize().background(Color.Black)) {
                Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                    ViewerHeader(v,onAvatar={ edit() })
                    if (signed != null) {
                        // Shown December to 15 January only.
                        val wrappedYear = com.biaruuu.kiro.data.Wrapped.season()
                        if (wrappedYear > 0) AccountRow("Kiro Wrapped $wrappedYear") { wrapped = wrappedYear }
                        AccountRow("Switch Profile") { modal="switch" }
                        if (enabled) AccountRow("Profile PIN",checked=v.locked) { modal="pin" }
                        SectionName(v.name)
                        if (enabled) AccountRow("Content Restrictions",ratingLabel(v.rating)) { page="Content Restrictions" }
                        AccountRow("Audio Descriptions") { page="Audio Descriptions" }
                        AccountRow("Closed Captions",checked=v.cc) { change("cc",!v.cc) }
                        SectionName("Account")
                        AccountRow("Email",signed.email) { page="Email" }
                        AccountRow("Password") { page="Password" }
                        SectionName("App Experience")
                        AccountRow("Stream Using Cellular",checked=v.cellular) { change("cellular",!v.cellular) }
                        AccountRow("Connected Apps") { page="Connected Apps" }
                        AccountRow("Watch Party") { page="Watch Party" }
                        SectionName("Privacy")
                        AccountRow("Privacy Preferences") { page="Privacy Preferences" }
                        AccountRow("Delete My Account") { page="Delete My Account" }
                    } else AccountRow("Log In") { AuthRepository.requestLogin() }
                    SectionName("Support")
                    AccountRow("Need Help?") { page="Need Help?" }
                    AccountRow("Contact Us") { page="Contact Us" }
                    if (Admin.isAdmin(auth)) AccountRow("Admin panel") { onOpen("admin") }
                    if (signed != null) {
                        Spacer(Modifier.height(24.dp))
                        AccountRow("Log Out",chevron=false) { modal="logout" }
                    }
                    Spacer(Modifier.height(24.dp))
                    Column(Modifier.fillMaxWidth(), horizontalAlignment=Alignment.CenterHorizontally) {
                        Body("Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                        for (label in listOf("Terms of Service","Privacy Policy")) {
                            Text(label,Modifier.clickable { page=label }.padding(vertical=6.dp),
                                color=KiroBlue,fontFamily=CrBrand,fontWeight=FontWeight.Bold,fontSize=16.sp)
                        }
                    }
                    Spacer(Modifier.height(42.dp))
                }
                val px = with(LocalDensity.current) { 1.dp.toPx() }
                Box(Modifier.graphicsLayer { alpha=((scroll.value / px - 135f)/49f).coerceIn(0f,1f) }) {
                    AccountBar("My Account")
                }
            } else Column(Modifier.fillMaxSize().background(Color.Black)) {
                AccountBar(screen,back)
                when(screen) {
                    "Terms of Service","Privacy Policy" -> pages.SaveableStateProvider(screen) {
                        com.biaruuu.kiro.ui.legal.LegalContent(screen=="Terms of Service",onContact={contactFrom=screen;page="Contact Us"})
                    }
                    "Need Help?" -> HelpPage()
                    "Watch Party" -> PartyPage()
                    "Contact Us" -> ContactPage(back)
                    "Content Restrictions" -> Ratings(viewer)
                    "Audio Descriptions" -> AudioDescription(viewer.ad) { change("ad",!viewer.ad) }
                    "Privacy Preferences" -> {
                        AccountRow("Share viewing activity",checked=viewer.share) { change("share",!viewer.share) }
                        Body("Allow Kiro’s administrator to see the title and episode you’re watching while online. This does not affect your private watch history.",Modifier.padding(16.dp))
                    }
                    "Delete My Account" -> DeletePage(enabled) { returnToDelete=true;page="Privacy Policy" }
                    else -> if (signed != null) IdentityPage(screen,signed)
                }
            }
        }
    }
    when (modal) {
        "logout" -> ConfirmLogout { modal="" }
        "pin" -> PinDialog(viewer,false) { modal="" }
        "switch" -> ViewerPicker(account,{ modal="" },{ editing=it },{ modal="logout" })
    }
    editing?.let { Editor(it,account.username) { editing=null } }
}

internal fun Viewer.withIdentity(profile: Profile) = copy(
    name=name.ifBlank { if (id=="main") profile.username.ifBlank { "Account" } else "Profile" },
    avatar=avatar.ifBlank { if (id=="main") profile.avatar else "" },
)

@Composable
internal fun Body(text:String, modifier:Modifier=Modifier, color:Color=Color(0xFFDADADA), center:Boolean=false) {
    Text(text,modifier,color=color,fontFamily=CrBody,fontSize=14.sp,lineHeight=20.sp,
        textAlign=if(center) TextAlign.Center else TextAlign.Start)
}

@Composable
internal fun AccountBar(title:String, back:(()->Unit)?=null, centered:Boolean=false, background:Color=Color.Black) {
    Box(Modifier.fillMaxWidth().height(56.dp).background(background),contentAlignment=Alignment.CenterStart) {
        if(back!=null) IconButton(onClick=back,modifier=Modifier.padding(start=if(centered) 12.dp else 4.dp)) {
            Icon(painterResource(R.drawable.ic_arrow_back),"Back",Modifier.size(24.dp),tint=Color.White)
        }
        Text(title,Modifier.padding(start=if(back==null) 16.dp else 56.dp,end=if(centered) 56.dp else 8.dp).fillMaxWidth(),
            fontFamily=CrBrand,fontWeight=FontWeight.Bold,fontSize=20.sp,color=Color.White,maxLines=1,
            overflow=TextOverflow.Ellipsis,textAlign=if(centered) TextAlign.Center else TextAlign.Start)
    }
}

@Composable
private fun SectionName(name:String) {
    Text(name,Modifier.padding(start=16.dp,end=16.dp,top=32.dp,bottom=8.dp),color=AccountGray,
        fontSize=16.sp,fontFamily=CrBody,maxLines=1,overflow=TextOverflow.Ellipsis)
}

@Composable
internal fun AccountRow(label:String, value:String="", checked:Boolean?=null, chevron:Boolean=true, action:()->Unit) {
    val interaction = if (checked==null) Modifier.clickable(onClick=action)
        else Modifier.toggleable(checked,role=Role.Switch) { action() }
    Row(Modifier.fillMaxWidth().then(interaction).heightIn(min=49.dp).padding(horizontal=16.dp),
        verticalAlignment=Alignment.CenterVertically) {
        Text(label,Modifier.weight(1f).padding(end=6.dp),color=Color.White,fontFamily=CrBody,
            fontSize=16.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
        if(value.isNotEmpty()) Text(value,Modifier.widthIn(max=156.dp).padding(end=12.dp),fontFamily=CrBody,
            color=AccountGray,fontSize=12.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
        if(checked!=null) AccountSwitch(checked)
        else if(chevron) Icon(painterResource(R.drawable.fluent_chevron_right_regular),null,Modifier.size(20.dp),tint=AccountGray)
    }
    HorizontalDivider(Modifier.padding(start=16.dp),color=AccountLine)
}

@Composable
internal fun AccountSwitch(checked:Boolean) {
    val offset by animateDpAsState(if(checked) 20.dp else 4.dp,tween(180),label="thumb")
    val edge by animateColorAsState(if(checked) KiroBlue else AccountGray,tween(180),label="outline")
    val fill by animateColorAsState(if(checked) KiroBlue else Color.White,tween(180),label="fill")
    Box(Modifier.size(40.dp,24.dp).background(Color.Black,CircleShape).border(2.dp,edge,CircleShape)) {
        Box(Modifier.offset(x=offset,y=4.dp).size(16.dp).background(fill,CircleShape),contentAlignment=Alignment.Center) {
            Icon(painterResource(if(checked) R.drawable.fluent_checkmark_regular else R.drawable.fluent_dismiss_regular),
                null,Modifier.size(12.dp),tint=Color.Black)
        }
    }
}

@Composable
internal fun Pill(label:String, enabled:Boolean=true, outlined:Boolean=false, action:()->Unit) {
    val filled = enabled && !outlined
    val ink = if(!enabled) Color(0xFF505156) else if(filled) Color.Black else Color.White
    Box(Modifier.fillMaxWidth().height(44.dp).clip(CircleShape)
        .background(if(filled) KiroBlue else Color.Transparent)
        .then(if(filled) Modifier else Modifier.border(2.dp,ink,CircleShape))
        .clickable(enabled=enabled,role=Role.Button,onClick=action),contentAlignment=Alignment.Center) {
        Text(label,color=ink,fontFamily=CrBrand,fontWeight=FontWeight.Bold,fontSize=16.sp,maxLines=1)
    }
}

@Composable
internal fun ConfirmLogout(close:()->Unit) {
    com.biaruuu.kiro.ui.components.KiroDialog("Log out of Kiro?", "Your synced profiles and library will stay in your account.", "Log Out", KiroBlue, close, {close();AuthRepository.signOut()})
}
