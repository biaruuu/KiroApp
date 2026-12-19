package com.biaruuu.kiro.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.biaruuu.kiro.R
import com.biaruuu.kiro.data.AccountStatus
import com.biaruuu.kiro.data.auth.AuthRepository
import com.biaruuu.kiro.data.auth.AuthState
import com.biaruuu.kiro.ui.i18n.Text
import com.biaruuu.kiro.ui.theme.KiroBlue

/**
 * Covers the app when the developer removed or blocked this account, so the person reads a clear
 * message and can sign out instead of meeting failing saves. Listens live (see [AccountStatus]).
 */
@Composable
fun AccountBlockedGate() {
    val auth by AuthRepository.state.collectAsState()
    val uid = (auth as? AuthState.SignedIn)?.uid
    LaunchedEffect(uid) { AccountStatus.watch(uid) }
    val kind by AccountStatus.kind.collectAsState()
    if (uid == null || kind == null) return
    val removed = kind == "removed"
    BackHandler(enabled = true) { }
    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .clickable(enabled = true, indication = null, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) { }
            .statusBarsPadding().navigationBarsPadding(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.widthIn(max = 420.dp).fillMaxWidth().padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(Modifier.size(72.dp).clip(CircleShape).background(Color(0xFF1C1D22)), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_kiro_mark), null, tint = KiroBlue, modifier = Modifier.size(36.dp))
            }
            Spacer(Modifier.height(22.dp))
            Text(
                if (removed) "This account was removed" else "This account is blocked",
                color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                if (removed) "The Kiro developer removed this account, and its data is being deleted. You can sign out and create a new account."
                else "The Kiro developer has blocked this account for now. Sign out, or contact the developer if you think this is a mistake.",
                color = Color(0xFFA1A1A1), fontSize = 14.sp, lineHeight = 21.sp, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(26.dp))
            Box(
                Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(25.dp)).background(KiroBlue)
                    .clickable { AuthRepository.signOut() },
                contentAlignment = Alignment.Center,
            ) {
                Text("Sign out", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
