package com.biaruuu.kiro.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ResolveInfo
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import coil.compose.AsyncImage
import com.biaruuu.kiro.R
import com.biaruuu.kiro.ui.detail.ShareCard
import com.biaruuu.kiro.ui.theme.CrBody
import com.biaruuu.kiro.ui.theme.CrBrand
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import java.io.File

/** Opens the share sheet from anywhere: `KiroShare.open(id, title, imageUrl)`. One [KiroShareHost] at the root draws it. */
object KiroShare {
    class Req(val id: Int, val title: String, val imageUrl: String?)

    internal val current = MutableStateFlow<Req?>(null)

    fun open(id: Int, title: String, imageUrl: String?) {
        current.value = Req(id, title, imageUrl)
    }

    fun link(id: Int) = "https://anilist.co/anime/$id"
    fun text(req: Req) = "Check Out ${req.title}\n${link(req.id)}"
}

private val SheetBg = Color(0xFF141519)
private val Cream = Color(0xFFECE1C3)
private val TitleCream = Color(0xFFECE2C9)
private val LabelCream = Color(0xFFE9E2CF)
private val Divider = Color(0xFF444250)

private class Target(val info: ResolveInfo, val label: String, val icon: Drawable)

private val Preferred = listOf(
    "com.instagram.android", "com.facebook.katana", "com.google.android.apps.messaging", "com.whatsapp",
    "org.telegram.messenger", "com.facebook.orca", "com.twitter.android", "com.discord",
)

private fun targets(c: Context): List<Target> {
    val pm = c.packageManager
    val probe = Intent(Intent.ACTION_SEND).setType("image/png")
    val found = try { pm.queryIntentActivities(probe, 0) } catch (_: Exception) { emptyList() }
    val byPkg = LinkedHashMap<String, ResolveInfo>()
    found.forEach { if (it.activityInfo.packageName != c.packageName) byPkg.putIfAbsent(it.activityInfo.packageName, it) }
    val ordered = byPkg.values.sortedBy { Preferred.indexOf(it.activityInfo.packageName).let { i -> if (i < 0) 99 else i } }
    return ordered.take(8).mapNotNull {
        try { Target(it, it.loadLabel(pm).toString(), it.loadIcon(pm)) } catch (_: Exception) { null }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KiroShareHost() {
    val req by KiroShare.current.collectAsState()
    val r = req ?: return
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var file by remember(r) { mutableStateOf<File?>(null) }
    val apps = remember(r) { targets(context) }
    LaunchedEffect(r) {
        file = withContext(Dispatchers.IO) { ShareCard.create(context, r.id, r.title, r.imageUrl) }
    }
    fun close() { KiroShare.current.value = null }

    fun send(pkg: ResolveInfo?) {
        val f = file
        val send = Intent(Intent.ACTION_SEND).apply {
            putExtra(Intent.EXTRA_TEXT, KiroShare.text(r))
            if (f != null) {
                val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri("", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } else type = "text/plain"
            if (pkg != null) setClassName(pkg.activityInfo.packageName, pkg.activityInfo.name)
        }
        try {
            context.startActivity(if (pkg == null) Intent.createChooser(send, null) else send)
        } catch (_: Exception) {
            KiroToast.show("Couldn't open that app", KiroToast.Kind.Error)
        }
        close()
    }

    ModalBottomSheet(
        onDismissRequest = { close() },
        sheetState = sheetState,
        containerColor = SheetBg,
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
        scrimColor = Color.Black.copy(alpha = 0.55f),
        dragHandle = {
            Box(Modifier.padding(top = 5.dp, bottom = 0.dp).size(width = 36.dp, height = 6.dp).clip(RoundedCornerShape(3.dp)).background(Cream))
        },
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            AsyncImage(
                model = r.imageUrl, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp).fillMaxWidth().aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(4.dp)).background(Color(0xFF1B1B20)),
            )
            Text(
                r.title, color = TitleCream, fontFamily = CrBrand, fontWeight = FontWeight.Bold, fontSize = 20.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 17.dp, end = 16.dp, top = 14.dp),
            )
            Spacer(Modifier.height(24.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Divider))
            if (apps.isNotEmpty()) {
                LazyRow(Modifier.padding(top = 16.dp, bottom = 12.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 10.dp)) {
                    items(apps) { t ->
                        Column(
                            Modifier.width(90.dp).clickable(
                                interactionSource = remember { MutableInteractionSource() }, indication = null,
                            ) { send(t.info) },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Image(
                                bitmap = t.icon.toBitmap(120, 120).asImageBitmap(), contentDescription = t.label,
                                modifier = Modifier.size(60.dp).clip(RoundedCornerShape(14.dp)),
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                t.label, color = LabelCream, fontFamily = CrBody, fontSize = 12.sp, maxLines = 1,
                                overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(Divider))
            }
            Row(Modifier.padding(start = 10.dp, top = 16.dp, bottom = 20.dp)) {
                ActionCircle(R.drawable.ic_share_link, "Copy Link") {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("Kiro link", KiroShare.link(r.id)))
                    KiroToast.show("Link copied", KiroToast.Kind.Success)
                    close()
                }
                // No QR code here: there is no QR library in this build, so the button is left out.
                ActionCircle(R.drawable.ic_share_more, "More Options") { send(null) }
            }
        }
    }
}

@Composable
private fun ActionCircle(icon: Int, label: String, onClick: () -> Unit) {
    Column(
        Modifier.width(90.dp).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(60.dp).clip(CircleShape).background(Cream), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), label, tint = Color(0xFF1B1B20), modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(label, color = LabelCream, fontFamily = CrBody, fontSize = 12.sp, maxLines = 1, textAlign = TextAlign.Center)
    }
}
