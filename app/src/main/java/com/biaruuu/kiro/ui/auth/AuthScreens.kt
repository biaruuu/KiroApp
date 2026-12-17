package com.biaruuu.kiro.ui.auth

import com.biaruuu.kiro.ui.theme.KiroText
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import com.biaruuu.kiro.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.biaruuu.kiro.R
import com.biaruuu.kiro.data.auth.AuthRepository
import com.biaruuu.kiro.data.auth.AuthState
import com.biaruuu.kiro.ui.theme.AppFont
import com.biaruuu.kiro.ui.theme.KiroBackground
import com.biaruuu.kiro.ui.theme.KiroAccent

private val HintGray = Color(0xFF5E5E63)
private val ButtonGray = Color(0xFF222226)

/**
 * Shows [content] once the user is signed in with a verified email, or chose to look around as a
 * guest. When Firebase isn't set up in this build, sign-in is skipped entirely.
 */
@Composable
fun AuthGate(introFinished: Boolean, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val configured = remember { AuthRepository.start(context) }
    if (!configured) {
        content()
        return
    }
    val state by AuthRepository.state.collectAsStateWithLifecycle()
    val guest by AuthRepository.guest.collectAsStateWithLifecycle()
    var returnToLogin by rememberSaveable { mutableStateOf(false) }
    when (val session = state) {
        AuthState.Loading -> Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            if (introFinished) CircularProgressIndicator(Modifier.size(28.dp), color = KiroAccent)
        }
        AuthState.SignedOut -> if (guest) content() else LoginFlow(introFinished, returnToLogin)
        is AuthState.NeedsVerification -> VerificationPage(session.email) {
            returnToLogin = true
            AuthRepository.signOut()
        }
        is AuthState.SignedIn -> {
            LaunchedEffect(session.uid) { returnToLogin = false }
            ProfileGate(session.uid, session.name, content)
        }
    }
}

/** Keeps page content a comfortable width on tablets and in landscape. */
@Composable
internal fun CenteredPage(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier = modifier.fillMaxSize().background(KiroBackground), contentAlignment = Alignment.TopCenter) {
        Box(modifier = Modifier.widthIn(max = 520.dp).fillMaxSize()) { content() }
    }
}

/**
 * The app's text field: a rounded box whose label sits inside while empty and floats to the top
 * once you type or focus it. A red border and a short message appear under it for an error, but only
 * after the person has left the field, so it never scolds while they are still typing.
 * (Kept under its old name so every form picks up the new look.)
 */
@Composable
internal fun UnderlineField(
    value: String,
    onChange: (String) -> Unit,
    hint: String,
    keyboardType: KeyboardType,
    imeAction: ImeAction,
    onImeAction: () -> Unit,
    transformation: VisualTransformation = VisualTransformation.None,
    trailing: (@Composable () -> Unit)? = null,
    singleLine: Boolean = true,
    error: String? = null,
    autoFocus: Boolean = true,
    minHeight: androidx.compose.ui.unit.Dp = 58.dp,
) {
    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    var touched by remember { mutableStateOf(false) }
    if (autoFocus) LaunchedEffect(Unit) { focus.requestFocus() }
    val floated = focused || value.isNotEmpty()
    val progress by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (floated) 1f else 0f,
        animationSpec = androidx.compose.animation.core.tween(140),
        label = "fieldLabel",
    )
    val showError = error != null && touched && !focused
    val border = when {
        showError -> Color(0xFFFF6B6B)
        focused -> Color.White
        else -> Color(0xFF2E2E33)
    }
    val style = TextStyle(color = KiroText, fontSize = 16.sp, fontWeight = FontWeight.Medium, fontFamily = AppFont)
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = minHeight)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF18181B))
                .border(if (focused || showError) 1.5.dp else 1.dp, border, RoundedCornerShape(12.dp))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { focus.requestFocus() }
                .padding(start = 16.dp, end = if (trailing != null) 8.dp else 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) {
                // Label: big and centred while empty, small and at the top once there is text.
                Text(
                    hint,
                    color = if (showError) Color(0xFFFF8A8A) else if (focused) Color.White else HintGray,
                    fontSize = (16f - 4f * progress).sp,
                    fontWeight = FontWeight.Normal,
                    maxLines = 1,
                    modifier = Modifier.align(Alignment.TopStart).offset(y = (19f - 11f * progress).dp),
                )
                BasicTextField(
                    value = value,
                    onValueChange = onChange,
                    singleLine = singleLine,
                    textStyle = style,
                    cursorBrush = SolidColor(Color.White),
                    visualTransformation = transformation,
                    keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
                    keyboardActions = KeyboardActions(onNext = { onImeAction() }, onDone = { onImeAction() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 26.dp, bottom = 9.dp)
                        .focusRequester(focus)
                        .onFocusChanged {
                            if (focused && !it.isFocused) touched = true
                            focused = it.isFocused
                        },
                )
            }
            trailing?.invoke()
        }
        if (showError) {
            Text(error!!, color = Color(0xFFFF6B6B), fontSize = 12.sp, modifier = Modifier.padding(start = 4.dp, top = 6.dp))
        }
    }
}

@Composable
internal fun CheckBox(text: String, ok: Boolean, icon: Boolean = true) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF18181B), RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon) {
            Icon(
                painter = painterResource(R.drawable.fluent_checkmark_regular),
                contentDescription = null,
                tint = if (ok) Color.White else HintGray,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.size(8.dp))
        }
        Text(text, color = Color(0xFF9A9AA2), fontSize = 13.sp)
    }
}

@Composable
internal fun PrimaryButton(
    label: String,
    enabled: Boolean,
    busy: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(if (enabled) Color.White else ButtonGray)
            .clickable(
                enabled = enabled && !busy,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (busy) {
            CircularProgressIndicator(color = if (enabled) Color.Black else Color.White, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
        } else {
            Text(label, color = if (enabled) Color.Black else HintGray, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        }
    }
}
