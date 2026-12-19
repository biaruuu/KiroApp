package com.biaruuu.kiro.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.biaruuu.kiro.R
import com.biaruuu.kiro.data.ApkInstaller
import com.biaruuu.kiro.data.UpdateChecker
import com.biaruuu.kiro.data.UpdateWorker
import com.biaruuu.kiro.ui.theme.KiroBackground
import com.biaruuu.kiro.ui.theme.KiroOnSurfaceMuted
import com.biaruuu.kiro.ui.theme.KiroSurface
import com.biaruuu.kiro.ui.theme.KiroText
import kotlinx.coroutines.delay

/**
 * Keeps every phone on the newest version. While the app is open it asks once a minute (a repeat
 * check costs almost nothing, see UpdateChecker); when a newer build exists, a full-screen
 * "Please update" page covers the app and cannot be dismissed. Nothing is blocked when the check itself fails.
 */
@Composable
fun UpdateGate() {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val auth by com.biaruuu.kiro.data.auth.AuthRepository.state.collectAsState()
    LaunchedEffect(auth) {
        com.biaruuu.kiro.data.Rollout.remember(
            context, com.biaruuu.kiro.data.Admin.isAdmin(auth), auth is com.biaruuu.kiro.data.auth.AuthState.SignedOut,
        )
    }
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                UpdateChecker.latest()?.let {
                    UpdateChecker.onLatest(context, it)
                    if (UpdateChecker.isNewer(it)) UpdateWorker.notifyIfNew(context, it)
                    else androidx.core.app.NotificationManagerCompat.from(context).cancel(UpdateWorker.NOTIFICATION_ID)
                }
                // The developer can also set a oldest-allowed build; it carries its own link, so it works without GitHub.
                UpdateChecker.applyMinimum(com.biaruuu.kiro.data.Rollout.minimum())
                delay(60_000L)
            }
        }
    }

    val rel by UpdateChecker.required.collectAsState()
    val r = rel ?: return
    BackHandler(enabled = true) { }
    var busy by remember(r.version) { mutableStateOf(false) }
    LaunchedEffect(busy) { if (busy) { delay(20_000); busy = false } }

    Box(
        Modifier.fillMaxSize().background(KiroBackground).clickable(enabled = true, indication = null, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) { }
            .statusBarsPadding().navigationBarsPadding(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.widthIn(max = 420.dp).fillMaxWidth().padding(horizontal = 28.dp).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.size(72.dp).clip(CircleShape).background(KiroSurface), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.fluent_arrow_download_regular), null, tint = KiroText, modifier = Modifier.size(34.dp))
            }
            Spacer(Modifier.height(22.dp))
            Text("Please update Kiro", color = KiroText, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(10.dp))
            Text(
                "You're using an older version. Update to the latest version to keep using Kiro with the newest features and fixes.",
                color = KiroOnSurfaceMuted, fontSize = 14.sp, lineHeight = 21.sp, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.Center) {
                Text("${UpdateChecker.currentVersion}  →  ${r.version}", color = KiroText, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
            val bullets = r.notes.lines().map { it.trim() }.filter { it.startsWith("- ") || it.startsWith("* ") }
                .map { it.drop(2).replace("**", "").replace("`", "") }.take(5)
            if (bullets.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(KiroSurface).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("What's new", color = KiroText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    bullets.forEach { Text("•  $it", color = KiroOnSurfaceMuted, fontSize = 13.sp, lineHeight = 19.sp) }
                }
            }
            Spacer(Modifier.height(26.dp))
            Box(
                Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(25.dp))
                    .background(if (busy) KiroSurface else com.biaruuu.kiro.ui.theme.KiroBlue)
                    .clickable(enabled = !busy) { busy = true; ApkInstaller.start(context, r.apkUrl, r.version) },
                contentAlignment = Alignment.Center,
            ) {
                Text(if (busy) "Downloading…" else "Update now", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(10.dp))
            Text("The installer opens when the download finishes.", color = KiroOnSurfaceMuted, fontSize = 12.sp, textAlign = TextAlign.Center)
        }
    }
}
