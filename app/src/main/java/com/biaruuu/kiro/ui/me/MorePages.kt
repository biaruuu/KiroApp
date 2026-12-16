package com.biaruuu.kiro.ui.me

import com.biaruuu.kiro.ui.theme.KiroText
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import com.biaruuu.kiro.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import com.biaruuu.kiro.ui.theme.CrBody
import com.biaruuu.kiro.ui.theme.CrBrand
import com.biaruuu.kiro.ui.theme.KiroBlue
import kotlinx.coroutines.launch
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.biaruuu.kiro.BuildConfig
import com.biaruuu.kiro.data.ApkInstaller
import com.biaruuu.kiro.data.CloudSync
import com.biaruuu.kiro.data.UpdateChecker
import com.biaruuu.kiro.data.auth.AuthRepository
import com.biaruuu.kiro.data.auth.AuthState
import com.biaruuu.kiro.ui.auth.PrimaryButton
import com.biaruuu.kiro.ui.auth.UnderlineField
import com.biaruuu.kiro.ui.theme.KiroAccent
import com.google.firebase.firestore.FirebaseFirestore

private val Muted = com.biaruuu.kiro.ui.theme.KiroOnSurfaceMuted
private val Body = Color(0xFFB4B4BA)

/**
 * The "What's new" page. [latest] shows the newest published version with an Update Now button;
 * otherwise it shows what changed in the version you are running (opened once after updating).
 */
@Composable
fun WhatsNewPage(latest: Boolean, onBack: () -> Unit, version: String? = null) {
    val context = LocalContext.current
    val current = UpdateChecker.currentVersion
    var release by remember { mutableStateOf<UpdateChecker.Release?>(null) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(latest, version) {
        release = if (version != null) UpdateChecker.forVersion(version) else if (latest) UpdateChecker.latest() else UpdateChecker.forVersion(current)
        loading = false
    }

    val rel = release
    val newer = rel != null && UpdateChecker.isNewer(rel)

    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Spacer(Modifier.height(22.dp))
            if (loading) {
                Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = KiroAccent, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                }
            } else if (rel == null) {
                Text("Version $current", color = KiroText, fontSize = 22.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(12.dp))
                Text("We couldn't load the details right now. Please check your connection.", color = Body, fontSize = 14.sp, lineHeight = 21.sp)
            } else {
                if (newer) {
                    Text(
                        "NEW VERSION",
                        color = Color.Black,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.background(KiroAccent, androidx.compose.foundation.shape.RoundedCornerShape(3.dp)).padding(horizontal = 7.dp, vertical = 3.dp),
                    )
                    Spacer(Modifier.height(10.dp))
                }
                Text("Kiro ${rel.version}", color = KiroText, fontSize = 24.sp, fontWeight = FontWeight.Medium)
                if (!newer && latest) {
                    Spacer(Modifier.height(6.dp))
                    Text("You're up to date.", color = Muted, fontSize = 13.sp)
                }
                ReleaseNotes(rel.notes)
            }
            Spacer(Modifier.height(24.dp))
        }
        Box(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp, top = 8.dp)) {
            if (newer && rel != null) {
                PrimaryButton(
                    label = "Update Now",
                    enabled = true,
                    busy = false,
                    onClick = { ApkInstaller.start(context, rel.apkUrl, rel.version) },
                )
            } else {
                PrimaryButton(label = "Done", enabled = true, busy = false, onClick = onBack)
            }
        }
    }
}

/** Draws release notes written in simple markdown: "### Heading" and "- bullet" lines. */
@Composable
private fun ReleaseNotes(notes: String) {
    val clean = { t: String -> t.replace("**", "").replace("`", "").trim() }
    for (raw in notes.lines()) {
        val line = raw.trim()
        when {
            line.isEmpty() || line.startsWith("## ") || line.startsWith("# ") -> Unit
            line.startsWith("###") -> {
                Spacer(Modifier.height(20.dp))
                Text(clean(line.trimStart('#')), color = KiroText, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            }
            line.startsWith("- ") || line.startsWith("* ") -> {
                Spacer(Modifier.height(10.dp))
                Row {
                    Box(Modifier.padding(top = 8.dp).size(5.dp).background(KiroAccent, CircleShape))
                    Spacer(Modifier.size(10.dp))
                    Text(clean(line.drop(2)), color = Body, fontSize = 14.sp, lineHeight = 21.sp, modifier = Modifier.weight(1f))
                }
            }
            else -> {
                Spacer(Modifier.height(10.dp))
                Text(clean(line), color = Body, fontSize = 14.sp, lineHeight = 21.sp)
            }
        }
    }
}

/** Me > Version: current and latest version; Update Now downloads and installs it. */
@Composable
fun VersionPage() {
    val context = LocalContext.current
    val current = UpdateChecker.currentVersion
    var release by remember { mutableStateOf<UpdateChecker.Release?>(null) }
    LaunchedEffect(Unit) { release = UpdateChecker.latest() }
    val rel = release
    val canUpdate = rel != null && UpdateChecker.isNewer(rel)

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement_Center,
    ) {
        Text("Kiro Android", color = KiroText, fontSize = 18.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(14.dp))
        Text("Latest Version ${rel?.version ?: current}", color = Body, fontSize = 14.sp)
        Spacer(Modifier.height(8.dp))
        Text("Current Version $current", color = Body, fontSize = 14.sp)
        Spacer(Modifier.height(20.dp))
        PrimaryButton(
            label = "Update Now",
            enabled = canUpdate,
            busy = false,
            onClick = { if (rel != null) ApkInstaller.start(context, rel.apkUrl, rel.version) },
        )
    }
}

private val Arrangement_Center = androidx.compose.foundation.layout.Arrangement.Center

private val Faq = listOf(
    "How do I save an anime to Favourites?" to "Log in, open an anime and tap Favourites. Guests can browse, but nothing is saved without an account.",
    "How do I rate an anime?" to "Open the anime, tap Rate, pick a score (tap the left half of a star for a half star) and press Confirm.",
    "My library isn't showing on my other device." to "Make sure you are logged in with the same account and connected to the internet. Changes sync in real time.",
    "An episode won't play." to "Check your connection, then try again or pick another episode. Some episodes may not be available yet.",
    "How do I change my username, bio or photo?" to "Open Me, then Account Setting. Tap the photo, Username or Bio.",
    "How do I update Kiro?" to "Kiro tells you when a new version is out. You can also open Me, then Version, and tap Update Now.",
    "How do I delete my account?" to "Open Me, Account Setting, then Delete account. Your profile and library are deleted.",
)

@Composable
fun HelpPage() {
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        for ((q, a) in Faq) {
            Spacer(Modifier.height(22.dp))
            Text(q, color = KiroText, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(6.dp))
            Text(a, color = Body, fontSize = 13.sp, lineHeight = 20.sp)
        }
        Spacer(Modifier.height(28.dp))
        Text("Still stuck? Use Contact us to send us a message.", color = Muted, fontSize = 13.sp)
        Spacer(Modifier.height(32.dp))
    }
}

/** Send the developer a message. It lands in the admin panel's Letters tab with your username. */
@Composable
fun ContactPage(onDone: () -> Unit) {
    val auth by AuthRepository.state.collectAsState()
    val account=auth as? AuthState.SignedIn
    val profile by com.biaruuu.kiro.data.ProfileRepository.profile.collectAsState()
    val topics=listOf("Playback issue","Subtitle issue","Missing episode","Incorrect anime information",
        "Download issue","Account issue","Watch Party issue","Bug report","Feature suggestion","Other")
    var topic by rememberSaveable { mutableStateOf("") }
    var subject by rememberSaveable { mutableStateOf("") }
    var message by rememberSaveable { mutableStateOf("") }
    var showing by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val valid=topic.isNotEmpty() && subject.isNotBlank() && message.isNotBlank()
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text(if(sent) "Message sent" else "How can we help?",fontFamily=CrBrand,color=Color.White,
            fontWeight=FontWeight.Bold,fontSize=22.sp)
        Spacer(Modifier.height(8.dp))
        if(sent) {
            Body("Your message was received by Kiro support.")
            Spacer(Modifier.height(24.dp))
            Pill("Done",action=onDone)
            return@Column
        }
        Body("Tell us what happened and how to reproduce it. Leave out passwords and private links.",color=AccountGray)
        Spacer(Modifier.height(24.dp))
        Body("Topic",color=AccountGray)
        AccountRow(topic.ifBlank { "Select a topic" }) { if(!sending) showing=true }
        Spacer(Modifier.height(20.dp))
        AccountField("Subject",subject,{subject=it.take(100)},enabled=!sending)
        Spacer(Modifier.height(16.dp))
        androidx.compose.material3.TextField(
            value=message,onValueChange={message=it.take(1000)},enabled=!sending,
            modifier=Modifier.fillMaxWidth().heightIn(min=156.dp),minLines=5,
            label={Text("Message",fontFamily=CrBody,color=AccountGray)},
            placeholder={Text("Describe your issue…",color=AccountGray,fontFamily=CrBody)},
            colors=androidx.compose.material3.TextFieldDefaults.colors(focusedContainerColor=AccountLine,
                unfocusedContainerColor=AccountLine,focusedIndicatorColor=KiroBlue,cursorColor=KiroBlue,
                focusedTextColor=Color.White,unfocusedTextColor=Color.White))
        Text("${message.length}/1000",Modifier.align(Alignment.End).padding(vertical=8.dp),color=AccountGray,fontSize=12.sp)
        if(error.isNotEmpty()) Body(error,color=Color(0xFFFF7979))
        Spacer(Modifier.height(16.dp))
        Pill(if(account==null) "Log In to Contact Us" else if(sending) "Waiting for confirmation…" else "Send Message",
            !sending && (account==null || valid)) {
            if(account==null) AuthRepository.requestLogin()
            else if(!sending && valid) {
                sending=true
                error=""
                FirebaseFirestore.getInstance().collection("feedback").document().set(mapOf(
                    "uid" to account.uid,"username" to profile.username.ifBlank { account.name },
                    "topic" to topic,"subject" to subject.trim(),"message" to message.trim(),
                    "version" to BuildConfig.VERSION_NAME,"createdAt" to System.currentTimeMillis(),
                    "submittedAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
                )).addOnCompleteListener { task ->
                    sending=false
                    sent=task.isSuccessful
                    if(!sent) error="Couldn’t send your message. Your draft is still here."
                }
            }
        }
        if(sending) Body("If you’re offline, this message will be sent when you reconnect.",Modifier.padding(top=12.dp))
    }
    if(showing) com.biaruuu.kiro.ui.components.ChoiceSheet("Select a topic",topics,topic,{showing=false}) {
        topic=it;showing=false
    }
}
