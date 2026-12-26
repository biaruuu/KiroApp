package com.biaruuu.kiro.ui.auth

import android.util.Patterns
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.biaruuu.kiro.R
import com.biaruuu.kiro.data.AppSettings
import com.biaruuu.kiro.data.auth.AuthRepository
import com.biaruuu.kiro.data.auth.GoogleSignIn
import com.biaruuu.kiro.ui.components.PageTopBar
import com.biaruuu.kiro.ui.i18n.Text
import com.biaruuu.kiro.ui.theme.CrBody
import com.biaruuu.kiro.ui.theme.CrBrand
import com.biaruuu.kiro.ui.theme.CrunchyrollType
import com.biaruuu.kiro.ui.theme.KiroBlue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class Destination { Welcome, Login, Register, Reset, Guest, Terms, Privacy }
private val Subtext = Color(0xFFB5B6BC)

@Composable
internal fun Brand(modifier: Modifier = Modifier, small: Boolean = false) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_kiro_mark), null, Modifier.size(if (small) 32.dp else 40.dp), tint = KiroBlue)
        Text("Kiro", Modifier.padding(start = 8.dp), color = if (small) Color.White else KiroBlue, fontFamily = CrBrand,
            fontSize = if (small) 26.sp else 34.sp, lineHeight = if (small) 32.sp else 40.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Action(
    label: String, enabled: Boolean, loading: Boolean = false, outline: Boolean = false,
    google: Boolean = false, light: Boolean = false, onClick: () -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) .976f else 1f, tween(110), label = "press")
    val fg = when {
        !enabled && !loading -> Color(0xFF96979D)
        light -> Color.Black
        google -> Color.White
        outline -> KiroBlue
        else -> Color.Black
    }
    val shape = RoundedCornerShape(24.dp)
    val bg = when {
        light -> Color.White
        google -> Color(0xFF242529)
        outline -> Color.Transparent
        enabled || loading -> KiroBlue
        else -> Color(0xFF242529)
    }
    Row(Modifier.fillMaxWidth().scale(scale).heightIn(min = 52.dp).clip(shape).background(bg)
        .then(if (outline) Modifier.border(1.5.dp, KiroBlue, shape) else Modifier)
        .clickable(interactionSource = interactions, indication = null, enabled = enabled && !loading,
            role = Role.Button, onClick = onClick).padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        if (loading) CircularProgressIndicator(Modifier.size(20.dp), color = fg, strokeWidth = 2.dp)
        else {
            if (google) {
                Icon(painterResource(R.drawable.google_g_logo), null, Modifier.size(20.dp), tint = Color.Unspecified)
                Spacer(Modifier.width(10.dp))
            }
            Text(label, color = fg, fontFamily = CrBrand, fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center, fontSize = 16.sp, lineHeight = 20.sp)
        }
    }
}

@Composable
private fun Link(label: String, color: Color = KiroBlue, enabled: Boolean = true, action: () -> Unit) {
    Text(label, Modifier.heightIn(min = 40.dp).clip(CircleShape)
        .clickable(enabled = enabled, role = Role.Button, onClick = action)
        .padding(horizontal = 8.dp, vertical = 10.dp), color = if (enabled) color else Color.Gray,
        fontFamily = CrBody, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
}

@Composable
private fun Notice(message: String?, error: Boolean = true) {
    AnimatedVisibility(message != null, enter = fadeIn(tween(160)) + expandVertically(tween(160)), exit = fadeOut(tween(140))) {
        Text(message.orEmpty(), Modifier.fillMaxWidth().padding(vertical = 8.dp),
            color = if (!error) Subtext else Color(0xFFFF6262),
            fontFamily = CrBody, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center)
    }
}

/** A thin line with "or" in the middle, between the two ways of signing in. */
@Composable
private fun OrDivider() {
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).height(1.dp).background(Color(0xFF2E2F35)))
        Text("or", Modifier.padding(horizontal = 14.dp), color = Subtext, fontFamily = CrBody, fontSize = 13.sp)
        Box(Modifier.weight(1f).height(1.dp).background(Color(0xFF2E2F35)))
    }
}

@Composable
private fun FormPage(
    title: String, back: () -> Unit, subtitle: String? = null, content: @Composable ColumnScope.() -> Unit,
) {
    CenteredPage {
        Column(Modifier.fillMaxSize()
            .background(Brush.verticalGradient(0f to KiroBlue.copy(alpha = .16f), .35f to Color.Transparent))
            .statusBarsPadding().navigationBarsPadding().imePadding()) {
            Box(Modifier.fillMaxWidth().heightIn(min = 64.dp), contentAlignment = Alignment.Center) {
                IconButton(onClick = back, modifier = Modifier.align(Alignment.CenterStart).padding(start = 4.dp)) {
                    Icon(painterResource(R.drawable.ic_arrow_back), "Back", tint = Color.White, modifier = Modifier.size(24.dp))
                }
                Brand()
            }
            Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(title, Modifier.fillMaxWidth().padding(bottom = if (subtitle == null) 24.dp else 6.dp), color = Color.White,
                    fontFamily = CrBrand, fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold)
                if (subtitle != null) Text(subtitle, Modifier.fillMaxWidth().padding(bottom = 24.dp), color = Subtext,
                    fontFamily = CrBody, fontSize = 15.sp, lineHeight = 22.sp)
                content()
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun LegalLinks(show: (Destination) -> Unit) {
    val color = KiroBlue
    Column(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("By continuing, you agree to Kiro’s", color = Subtext,
            fontFamily = CrBody, fontSize = 12.sp, lineHeight = 16.sp, textAlign = TextAlign.Center)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            listOf(Destination.Terms, Destination.Privacy).forEachIndexed { index, page ->
                if (index > 0) Text("·", color = color, fontFamily = CrBody)
                Text(if (index == 0) "Terms of Service" else "Privacy Policy",
                    Modifier.weight(1f, fill = false).clickable(role = Role.Button) { show(page) }
                        .padding(horizontal = 7.dp, vertical = 6.dp),
                    color = color, fontSize = 12.sp, fontFamily = CrBody, lineHeight = 16.sp,
                    fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
internal fun LoginFlow(ready: Boolean, startAtLogin: Boolean) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val google = remember { GoogleSignIn.available(context) }
    var page by rememberSaveable { mutableStateOf(if (startAtLogin) Destination.Login else Destination.Welcome) }
    var previous by rememberSaveable { mutableStateOf(Destination.Welcome) }
    var email by rememberSaveable { mutableStateOf("") }
    // Never put passwords in a saved instance bundle or durable storage.
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var googleBusy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var cooldown by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(cooldown) { if (cooldown > 0) { delay(1000); cooldown-- } }
    val idle = !busy && !googleBusy
    val legal = page == Destination.Terms || page == Destination.Privacy
    fun go(next: Destination) {
        if (!idle) return
        focus.clearFocus()
        if (next == Destination.Terms || next == Destination.Privacy) previous = page
        else if (!legal) { password = ""; confirmation = "" }
        error = null
        info = null
        page = next
    }
    fun back() = go(when {
        legal -> previous
        page == Destination.Reset -> Destination.Login
        else -> Destination.Welcome
    })
    BackHandler(enabled = page != Destination.Welcome || !idle) { back() }
    fun googleLogin() {
        if (busy || googleBusy) return
        googleBusy = true
        error = null
        focus.clearFocus()
        scope.launch {
            try {
                val result = GoogleSignIn.signIn(context)
                if (result == null) AppSettings.setLastLogin(context, "google")
                else error = result.takeIf { it.isNotBlank() }
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { error = "Google sign-in failed. Please try again." }
            finally { googleBusy = false }
        }
    }
    val validEmail = Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()
    CrunchyrollType { AnimatedContent(page, modifier = Modifier.fillMaxSize().background(Color.Black),
        transitionSpec = {
            (fadeIn(tween(220)) + slideInHorizontally(tween(240)) { if (targetState == Destination.Welcome) -it/8 else it/8 })
                .togetherWith(fadeOut(tween(155)))
        }, label = "auth") { screen ->
        when (screen) {
            Destination.Welcome -> WelcomePage(ready) {
                Text("Welcome to Kiro", color = Color.White, fontFamily = CrBrand, fontWeight = FontWeight.Bold,
                    fontSize = 22.sp, lineHeight = 28.sp, textAlign = TextAlign.Center)
                Text("Sign in to save your Kirolist and keep watching", Modifier.padding(top = 4.dp, bottom = 16.dp),
                    color = Subtext, fontFamily = CrBody, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center)
                if (google) {
                    Action("Continue with Google", idle, googleBusy, google = true, light = true) { googleLogin() }
                    OrDivider()
                }
                Action("Create Account", idle) { go(Destination.Register) }
                Spacer(Modifier.height(10.dp))
                Action("Log In", idle, outline = true) { go(Destination.Login) }
                Notice(error)
                Link("BROWSE FREE", Color.White, idle) { go(Destination.Guest) }
                LegalLinks(::go)
            }
            Destination.Terms, Destination.Privacy -> CenteredPage {
                Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                    val terms = screen == Destination.Terms
                    PageTopBar(if (terms) "Terms of Service" else "Privacy Policy", ::back)
                    com.biaruuu.kiro.ui.legal.LegalContent(terms = terms)
                }
            }
            Destination.Guest -> FormPage("Continue as Guest", ::back) {
                Text("If you continue as a guest, your library is not saved and nothing about your viewing is sent to your account.",
                    color = Subtext, fontSize = 16.sp, lineHeight = 24.sp, fontFamily = CrBody)
                Spacer(Modifier.height(28.dp))
                Action("Yes, continue as guest", true) { AuthRepository.continueAsGuest() }
                Link("Go back", Color.White) { back() }
            }
            else -> {
                val register = screen == Destination.Register
                val reset = screen == Destination.Reset
                val title = if (reset) "Reset Password" else if (register) "Create Account" else "Log In"
                val mismatch = register && confirmation.isNotEmpty() && password != confirmation
                val valid = validEmail && when {
                    reset -> cooldown == 0
                    register -> password.length >= 6 && password == confirmation
                    else -> password.isNotEmpty()
                }
                fun submit() {
                    if (!valid || busy || googleBusy || page != screen) return
                    focus.clearFocus()
                    busy = true
                    error = null
                    info = null
                    val done: (String?) -> Unit = { problem ->
                        busy = false
                        error = problem
                        if (problem == null) {
                            if (reset) {
                                cooldown = 60
                                info = "If this email has an account, a reset link is on its way."
                            } else {
                                password = ""
                                confirmation = ""
                                AppSettings.setLastLogin(context, "email")
                            }
                        }
                    }
                    when {
                        reset -> AuthRepository.resetPassword(email.trim(), done)
                        register -> AuthRepository.signUp(email.trim(), password, done)
                        else -> AuthRepository.signIn(email.trim(), password, done)
                    }
                }
                val subtitle = if (reset) "Enter your email to request a password reset link."
                    else if (register) "Save your Kirolist and pick up where you left off."
                    else "Welcome back. Log in to keep watching."
                FormPage(title, ::back, subtitle) {
                    LoginField("Email", email, { email = it; error = null; info = null }, idle, false, register, reset, ::submit)
                    if (!reset) {
                        Spacer(Modifier.height(14.dp))
                        LoginField("Password", password, { password = it; error = null }, idle, true, register, !register, ::submit)
                        if (register) {
                            Text("Use at least 6 characters", Modifier.fillMaxWidth().padding(vertical = 10.dp),
                                fontSize = 13.sp, fontFamily = CrBody, color = if (password.length >= 6) KiroBlue else Subtext)
                            LoginField("Confirm password", confirmation, { confirmation = it; error = null },
                                idle, true, true, true, ::submit)
                        } else Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                            Link("Forgot password?", enabled = idle) { go(Destination.Reset) }
                        }
                    }
                    Notice(if (mismatch) "Passwords do not match." else error)
                    Notice(info, error = false)
                    Spacer(Modifier.height(18.dp))
                    Action(if (!reset) title else if (cooldown > 0) "Resend email ($cooldown)" else "Send reset link",
                        idle && valid, busy) { submit() }
                    if (google && !reset) {
                        OrDivider()
                        Action("Continue with Google", idle, googleBusy, google = true) { googleLogin() }
                    }
                    Link(if (reset) "Back to login" else if (register) "Already have an account? Log in" else "New to Kiro? Create account",
                        enabled = idle) { go(if (register || reset) Destination.Login else Destination.Register) }
                    LegalLinks(::go)
                }
            }
        }
    } }
}

@Composable
internal fun VerificationPage(email: String, leave: () -> Unit) {
    var busy by remember { mutableStateOf(false) }
    var cooldown by rememberSaveable(email) { mutableIntStateOf(30) }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    val sendError by AuthRepository.verificationError.collectAsStateWithLifecycle()
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(cooldown) { if (cooldown > 0) { delay(1000); cooldown-- } }
    fun check() {
        if (busy) return
        busy = true
        info = null
        AuthRepository.checkVerified { problem -> busy = false; error = problem }
    }
    DisposableEffect(owner) {
        // Returning from the inbox, not the initial resume during registration.
        var paused = false
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) paused = true
            if (event == Lifecycle.Event.ON_RESUME && paused) {
                paused = false
                check()
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    BackHandler { if (!busy) leave() }
    CrunchyrollType { FormPage("Verify your email", { if (!busy) leave() }) {
        Icon(painterResource(R.drawable.fluent_mail_filled), null, Modifier.size(58.dp), tint = KiroBlue)
        Text("Open the verification link sent to", Modifier.padding(top = 20.dp), fontSize = 16.sp, color = Subtext)
        Text(email, Modifier.padding(vertical = 8.dp), fontSize = 17.sp, color = Color.White,
            fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text("Please check your spam folder if you don't see the email.", color = Subtext,
            fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center)
        Notice(sendError ?: error)
        Notice(info, error = false)
        Spacer(Modifier.height(26.dp))
        Action("I've verified", !busy, busy) { check() }
        Link(if (cooldown > 0) "Resend email ($cooldown)" else "Resend email", enabled = !busy && cooldown == 0) {
            if (!busy && cooldown == 0) {
                busy = true
                cooldown = 30
                AuthRepository.resendVerification { problem ->
                    busy = false
                    error = problem
                    info = if (problem == null) "Verification email sent again." else null
                }
            }
        }
        Link("Back to login", Color.White, !busy, leave)
    } }
}
