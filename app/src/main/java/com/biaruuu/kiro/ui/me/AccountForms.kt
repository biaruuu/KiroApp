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

private val levels = listOf(0,7,12,14,16,18)
internal fun ratingLabel(n:Int) = when(n) { 0->"ALL";7->"PG";else->"$n+" }
private val descriptions = listOf(
    "Only titles rated for all audiences.",
    "Some material may call for parental guidance, including rude humor or comic violence.",
    "May include mild violence, light profanity or coming-of-age themes.",
    "May contain profanity, sexual references or other mature themes.",
    "May include graphic violence, stronger language or sexual themes.",
    "Allows all titles, including mature and unrated content.",
)

@Composable
private fun Choice(selected:Boolean) {
    val ink = if(selected) KiroBlue else Color(0xFFDADADA)
    Box(Modifier.size(20.dp).border(2.dp,ink,CircleShape),contentAlignment=Alignment.Center) {
        if(selected) Box(Modifier.size(8.dp).background(ink,CircleShape))
    }
}

@Composable
internal fun Ratings(v:Viewer) {
    var faq by remember { mutableStateOf(false) }
    var request by remember { mutableStateOf<Int?>(null) }
    var pin by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(horizontal=16.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Body("Set the highest watchable content rating for your profile.",Modifier.fillMaxWidth().padding(vertical=16.dp),center=true)
            levels.forEachIndexed { index,level ->
                Row(Modifier.fillMaxWidth().clickable(enabled=!busy) { if(v.rating!=level) { pin="";request=level } }
                    .padding(vertical=12.dp)) {
                    Choice(level==v.rating)
                    Column(Modifier.padding(start=12.dp)) {
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            com.biaruuu.kiro.ui.components.AgeTile(ratingLabel(level),minWidth=30.dp)
                            Text(when(level) {0->"All Audiences";7->"Parental Guidance";else->"Ages $level and up"},
                                Modifier.padding(start=9.dp),color=Color.White,fontFamily=CrBody,fontSize=16.sp)
                        }
                        Text(descriptions[index],Modifier.padding(top=4.dp),color=Color(0xFFDADADA),
                            fontFamily=CrBody,fontSize=12.sp,lineHeight=17.sp)
                    }
                }
                HorizontalDivider(color=AccountLine)
            }
        }
        TextButton(onClick={faq=true},modifier=Modifier.fillMaxWidth()) { Text("Content Restrictions FAQ",color=KiroBlue) }
    }
    if(faq) Info("Content Restrictions","Kiro uses available provider certifications. Under 18+, titles with missing or unrecognized ratings are hidden. Select 18+ for unrestricted access. Changes require a PIN or fresh account verification.") {faq=false}
    request?.let { rating ->
        fun applyLimit() {
            request=null
            busy=true
            Household.secure(v,"rating",pin,rating=rating) { error ->
                busy=false
                if(error!=null) com.biaruuu.kiro.ui.components.KiroToast.show(error)
            }
            pin=""
        }
        if(v.locked) AlertDialog(onDismissRequest={request=null},containerColor=AccountModal,
            title={Body("Verify your profile PIN")},text={AccountField("PIN",pin,{ if(validDigits(it)) pin=it },true,true)},
            confirmButton={TextButton(enabled=pin.length==4,onClick={applyLimit()}) {Text("Confirm",color=KiroBlue)}})
        else VerifyAccount({request=null}) {applyLimit()}
    }
}

@Composable
internal fun AudioDescription(enabled:Boolean, change:()->Unit) {
    var faq by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(horizontal=16.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min=48.dp).clickable(onClick=change),verticalAlignment=Alignment.CenterVertically) {
            Text("Audio Descriptions",Modifier.weight(1f),color=Color.White,fontFamily=CrBrand,fontSize=20.sp,fontWeight=FontWeight.Bold)
            AccountSwitch(enabled)
        }
        Text("When enabled, Kiro automatically plays audio descriptions when available.",
            Modifier.fillMaxWidth(.8f),fontFamily=CrBody,color=Color(0xFFDADADA),fontSize=16.sp,lineHeight=23.sp)
        Spacer(Modifier.weight(1f))
        Text("Audio Description FAQ",Modifier.clickable {faq=true}.padding(vertical=16.dp),color=KiroBlue,fontFamily=CrBody,fontSize=14.sp)
    }
    if(faq) Info("Audio Descriptions","A narrator describes important visual details between lines of dialogue. Availability depends on the audio tracks supplied for each episode. You can still choose a track in the player.") {faq=false}
}

@Composable
private fun Info(title:String,message:String,close:()->Unit) {
    AlertDialog(onDismissRequest=close,containerColor=AccountLine,title={Body(title)},text={Body(message)},
        confirmButton={TextButton(onClick=close) {Text("OK",color=KiroBlue)}})
}

@Composable
internal fun VerifyAccount(close:()->Unit,verified:()->Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val user = FirebaseAuth.getInstance().currentUser ?: return
    val google = user.providerData.any { it.providerId=="google.com" }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    fun finish(success:Boolean) {
        if (!success) { busy=false; error="Verification failed. Please try again.";return }
        user.getIdToken(true).addOnCompleteListener {
            busy=false
            if(it.isSuccessful && FirebaseAuth.getInstance().uid==user.uid) verified()
            else error="Sign in again to continue."
        }
    }
    AlertDialog(onDismissRequest={ if(!busy) close() },containerColor=AccountModal,
        title={Body("Verify your account")},text={
            Column {
                Body(user.email.orEmpty())
                if(!google) AccountField("Current password",password,{password=it},true)
                if(error.isNotBlank()) Body(error,color=Color(0xFFFF7064))
            }
        },confirmButton={
            TextButton(enabled=!busy && (google || password.isNotEmpty()),onClick={
                busy=true
                if(google) scope.launch { finish(GoogleSignIn.signIn(context,verify=true)==null) }
                else {
                    val credential = com.google.firebase.auth.EmailAuthProvider.getCredential(user.email.orEmpty(),password)
                    password=""
                    user.reauthenticate(credential).addOnCompleteListener { finish(it.isSuccessful) }
                }
            }) {Text(if(google) "Verify with Google" else "Verify",color=KiroBlue)}
        },dismissButton={TextButton(onClick=close,enabled=!busy) {Text("Cancel",color=Color.White)}})
}

@Composable
internal fun IdentityPage(page:String,signed:AuthState.SignedIn) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val user=FirebaseAuth.getInstance().currentUser ?: return
    var value by remember { mutableStateOf("") }
    var verify by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var google by remember { mutableStateOf(user.providerData.any {it.providerId=="google.com"}) }
    val hasPassword=user.providerData.any {it.providerId=="password"}
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        when(page) {
            "Email" -> {
                Body(signed.email)
                Body(if(user.isEmailVerified) "Verified" else "Verification required",color=AccountGray)
                if(!user.isEmailVerified) Pill("Verify Email") { AuthRepository.resendVerification {message=it ?: "Check your email."} }
                if(hasPassword) {
                    AccountField("New email address",value,{value=it})
                    Pill("Verify New Email",!busy && android.util.Patterns.EMAIL_ADDRESS.matcher(value.trim()).matches()) {verify=true}
                } else Body("Manage your email address through Google.")
            }
            "Password" -> if(hasPassword) {
                AccountField("New password",value,{value=it},true)
                Pill("Change Password",!busy && value.length>=6) {verify=true}
                TextButton(onClick={AuthRepository.resetPassword(signed.email) {message=it ?: "Check your email for the reset link."}}) {Text("Send password reset email",color=KiroBlue)}
            } else {
                Body("You sign in with Google. Manage your password in your Google Account.")
                Pill("Manage Google Account") {context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,android.net.Uri.parse("https://myaccount.google.com/security")))}
            }
            else -> {
                Body("Manage the services you use to sign in to Kiro. Connecting Google does not share your viewing activity.",color=AccountGray)
                Row(Modifier.padding(top=16.dp)) {
                    Image(painterResource(R.drawable.google_g_logo),"Google",Modifier.size(48.dp))
                    Column(Modifier.padding(start=16.dp)) {
                        Text("Google",fontFamily=CrBody,fontSize=16.sp,color=Color.White)
                        Body(if(google) "Connected" else "Not connected",color=AccountGray)
                        if(google && !hasPassword) Body("This is your only sign-in method.")
                        else TextButton(enabled=!busy,onClick={verify=true}) {Text(if(google) "Disconnect" else "Connect",color=KiroBlue)}
                    }
                }
            }
        }
        if(message.isNotBlank()) Body(message)
    }
    if(verify) VerifyAccount({verify=false}) {
        verify=false
        busy=true
        when(page) {
            "Email" -> user.verifyBeforeUpdateEmail(value.trim()).addOnCompleteListener {
                message=if(it.isSuccessful) "Follow the verification link in your new inbox." else "Couldn’t update your email."
                busy=false
            }
            "Password" -> {
                user.updatePassword(value).addOnCompleteListener {
                    message=if(it.isSuccessful) "Password updated." else "Couldn’t update your password."
                    busy=false
                }
                value=""
            }
            else -> if(google && hasPassword) user.unlink("google.com").addOnCompleteListener {
                if(it.isSuccessful) google=false else message="Couldn’t disconnect Google."
                busy=false
            } else scope.launch {
                message=GoogleSignIn.signIn(context,link=true) ?: "Connected"
                google=user.providerData.any {it.providerId=="google.com"}
                busy=false
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DeletePage(enabled:Boolean,privacy:()->Unit) {
    var checked by remember { mutableStateOf(false) }
    var reason by remember { mutableStateOf("") }
    var stage by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(18.dp)) {
        Text(androidx.compose.ui.text.buildAnnotatedString {
            pushStyle(androidx.compose.ui.text.SpanStyle(color=Color(0xFFFF695A)))
            append("Account deletion is permanent and cannot be reversed. ")
            pop()
            append("You will lose access to your Kiro account, all household profiles, watchlists, watch history, playback positions and reactions.")
        },fontSize=14.sp,lineHeight=20.sp,fontFamily=CrBody,color=Color(0xFFDADADA))
        Body("For information about your data and the choices available to you, review Kiro’s privacy policy.")
        Text("Privacy Policy",Modifier.clickable(onClick=privacy),color=KiroBlue,fontSize=14.sp)
        HorizontalDivider(color=AccountLine)
        Text("What is the main reason you’re deleting your account? (Optional)",fontFamily=CrBrand,
            fontWeight=FontWeight.Bold,fontSize=18.sp,lineHeight=24.sp,color=Color.White)
        AccountRow(reason.ifBlank { "Select a main reason" }) {stage=1}
        Row(Modifier.clickable {checked=!checked},verticalAlignment=Alignment.CenterVertically) {
            Checkbox(checked,null,colors=CheckboxDefaults.colors(checkedColor=KiroBlue,uncheckedColor=Color.LightGray,checkmarkColor=Color.Black))
            Body("I understand account deletion is permanent and cannot be reversed.",Modifier.padding(start=16.dp))
        }
        Pill("Continue to Account Deletion",checked && enabled && stage==0) {stage=2}
        Body(if(enabled) "You’ll verify your account before the final confirmation." else "Secure deletion is unavailable until the account service is configured.",center=true)
        if(error.isNotBlank()) Body(error,color=Color(0xFFFF695A))
    }
    if(stage==1) ModalBottomSheet(onDismissRequest={stage=0},containerColor=AccountLine,
        sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)) {
        var chosen by remember {mutableStateOf(reason)}
        AccountBar("Select Main Reason",{stage=0},true,AccountLine)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
            listOf("I have another Kiro account","The shows I watch have ended","I found another service",
                "I’m no longer interested in anime","There’s a lack of dubbed content","I experience outages","Technical issues","Other").forEach { option ->
                Row(Modifier.fillMaxWidth().heightIn(min=46.dp).clickable {chosen=if(chosen==option) "" else option},
                    verticalAlignment=Alignment.CenterVertically) {
                    Choice(option==chosen)
                    Text(option,Modifier.padding(start=32.dp),color=Color.White,fontFamily=CrBody,fontSize=16.sp)
                }
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End) {
                TextButton(onClick={reason=chosen;stage=0}) { Text("Submit",color=KiroBlue) }
            }
        }
    }
    if(stage==2) VerifyAccount({stage=0}) {stage=3}
    if(stage==3) AlertDialog(onDismissRequest={stage=0},containerColor=AccountModal,
        title={Body("Permanently delete your Kiro account?")},text={Body("This affects every profile and cannot be undone.")},
        confirmButton={TextButton(onClick={
            if(stage==3 && checked) {
                stage=4
                AuthRepository.deleteAccount(reason) {stage=0;error=it.orEmpty()}
            }
        }) { Text("Delete permanently",color=Color(0xFFFF695A)) }},
        dismissButton={TextButton(onClick={stage=0}) {Text("Cancel",color=Color.White)}})
}
