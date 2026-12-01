package com.biaruuu.kiro.ui.me

import zed.rainxch.rikkaui.components.ui.card.Card as RikkaCard
import zed.rainxch.rikkaui.components.ui.card.CardAnimation as RikkaCardAnimation
import com.biaruuu.kiro.ui.theme.KiroText
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.annotation.DrawableRes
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import com.biaruuu.kiro.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.biaruuu.kiro.BuildConfig
import com.biaruuu.kiro.R
import com.biaruuu.kiro.data.ProfileRepository
import com.biaruuu.kiro.data.auth.AuthRepository
import com.biaruuu.kiro.ui.auth.Avatar
import com.biaruuu.kiro.data.auth.AuthState
import com.biaruuu.kiro.ui.theme.KiroAccent

private val Muted = com.biaruuu.kiro.ui.theme.KiroOnSurfaceMuted
private val Hairline = com.biaruuu.kiro.ui.theme.KiroOutline

/** The Me tab: account header and the settings list. [onOpen] pushes a settings page. */
@Composable
fun MeScreen(onOpen: (String) -> Unit, modifier: Modifier = Modifier, hasUnread: Boolean = false) {
    val context = LocalContext.current
    val configured = remember { AuthRepository.isConfigured(context) }
    val state by AuthRepository.state.collectAsState()
    val signedIn = state as? AuthState.SignedIn
    val profile by ProfileRepository.profile.collectAsState()
    val shownName = profile.username.ifBlank { signedIn?.name.orEmpty() }

    Box(modifier = modifier.statusBarsPadding(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Spacer(Modifier.height(if (signedIn != null) 27.dp else 52.dp))

            if (signedIn != null) {
                ProfileCard(
                    profile = profile,
                    name = shownName,
                    onEdit = { onOpen("account") },
                    onBadges = { onOpen("achievements") },
                    onStats = { onOpen("stats") },
                )
            } else {
            // Header: avatar + greeting. Tapping it opens the account page (or the login screen).
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        when {
                            signedIn != null -> onOpen("account")
                            configured -> AuthRepository.requestLogin()
                        }
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                com.biaruuu.kiro.ui.components.DecoratedAvatar(profile.avatar, shownName.ifBlank { "K" }, 52.dp, profile.decoration)
                Spacer(Modifier.size(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (signedIn != null) "Hello, $shownName!" else "Hello, guest!",
                        fontFamily = com.biaruuu.kiro.data.NameStyles.family(context, profile.nameFont),
                        color = KiroText,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        when {
                            signedIn != null -> signedIn.email
                            configured -> "Log in to sync your account"
                            else -> "Accounts aren't set up in this build"
                        },
                        color = Muted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (signedIn != null || configured) Chevron()
            }
            }

            if (com.biaruuu.kiro.data.Admin.isAdmin(state)) {
                Spacer(Modifier.height(20.dp))
                Group("Developer") { SettingsRow(R.drawable.fluent_shield_regular, "Admin panel") { onOpen("admin") } }
            }
            Group("Your space") {
                if (signedIn != null) SettingsRow(R.drawable.fluent_sparkle_regular, "Customize profile") { onOpen("customize") }
                SettingsRow(R.drawable.fluent_play_circle_regular, "Watch stats") { onOpen("stats") }
                SettingsRow(R.drawable.fluent_trophy_regular, "Achievements") { onOpen("achievements") }
                SettingsRow(R.drawable.fluent_people_regular, "Watch party") { onOpen("party") }
            }

            Group("Alerts") {
                SettingsRow(R.drawable.fluent_alert_regular, "Notification", badge = hasUnread) { onOpen("notifications") }
                SettingsRow(R.drawable.fluent_calendar_regular, "Notification control") { onOpen("alerts") }
            }

            Group("Library and data") {
                SettingsRow(R.drawable.fluent_arrow_download_regular, "Storage") { onOpen("storage") }
                SettingsRow(R.drawable.fluent_inbox_regular, "Backup and restore") { onOpen("backup") }
                SettingsRow(R.drawable.fluent_arrow_download_regular, "Download") { onOpen("download") }
            }

            Group("Preferences") {
                SettingsRow(R.drawable.fluent_play_circle_regular, "Play") { onOpen("play") }
                SettingsRow(R.drawable.fluent_language_regular, "Language") { onOpen("language") }
            }

            Group("About") {
                SettingsRow(R.drawable.fluent_help_circle_regular, "Help Center") { onOpen("help") }
                SettingsRow(R.drawable.fluent_headset_regular, "Contact us") { onOpen("contact") }
                SettingsRow(R.drawable.fluent_terms_regular, "Terms of Use") { onOpen("terms") }
                SettingsRow(R.drawable.fluent_shield_regular, "Privacy Policy") { onOpen("privacy") }
                SettingsRow(R.drawable.fluent_phone_regular, "Version", value = BuildConfig.VERSION_NAME.substringBefore('-')) {
                    onOpen("version")
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

private fun openUrl(context: android.content.Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (_: Exception) {
        com.biaruuu.kiro.ui.i18n.I18nToast.make(context, "No app can open this link", Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun Chevron() {
    Icon(
        painter = painterResource(R.drawable.fluent_chevron_right_regular),
        contentDescription = null,
        tint = com.biaruuu.kiro.ui.theme.KiroOnSurfaceMuted,
        modifier = Modifier.size(22.dp),
    )
}

/** A small label above one rounded card holding the group's rows. */
@Composable
private fun Group(title: String, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Text(title.uppercase(), color = com.biaruuu.kiro.ui.theme.KiroOnSurfaceMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium, fontFamily = com.biaruuu.kiro.ui.theme.HeadingFont, letterSpacing = 0.8.sp, modifier = Modifier.padding(top = 24.dp, bottom = 8.dp, start = 4.dp))
    RikkaCard(modifier = Modifier.fillMaxWidth(), animation = RikkaCardAnimation.None, content = content)
}

@Composable
private fun SettingsRow(@DrawableRes icon: Int, label: String, value: String? = null, badge: Boolean = false, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        Icon(painter = painterResource(icon), contentDescription = null, tint = com.biaruuu.kiro.ui.theme.KiroOnSurfaceMuted, modifier = Modifier.size(20.dp))
        Spacer(Modifier.size(14.dp))
        Text(label, color = KiroText, fontSize = 15.sp, fontWeight = FontWeight.Normal, modifier = Modifier.weight(1f))
        if (value != null) {
            Text(value, color = Muted, fontSize = 13.sp)
            Spacer(Modifier.size(4.dp))
        }
        if (badge) {
            Box(Modifier.size(9.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color(0xFFFF4D4F)))
            Spacer(Modifier.size(6.dp))
        }
        Chevron()
    }
}
