package com.biaruuu.kiro.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.biaruuu.kiro.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

private val metadataSlots = Semaphore(4)
private fun requiredAge(code: String?): Int = when (code?.trim()?.uppercase()) {
    "G","ALL","TV-G","TV-Y","U" -> 0
    "PG","TV-PG","TV-Y7","TV-Y7-FV","7","7+" -> 7
    "12","12+","12A" -> 12
    "PG-13","13+","13","TV-14","14","14+" -> 14
    "15","15+","16","16+" -> 16
    else -> 18
}

private suspend fun certified(context: android.content.Context, id: Int, anime: Anime?): Int =
    metadataSlots.withPermit {
        val cache = context.getSharedPreferences("kiro_certifications",0)
        val local = AniListRepository.cachedMeta(id)?.certification
        if (local == null && cache.contains("$id") && System.currentTimeMillis()-cache.getLong("t$id",0) < 604800000L)
            return@withPermit requiredAge(cache.getString("$id",null))
        try {
            val code = local ?: AniListRepository.tmdbMeta(anime ?: AnimeCache.get(id)
                ?: AniListRepository.loadDetail(id).anime).certification
            if (!code.isNullOrBlank()) cache.edit().putString("$id",code).putLong("t$id",System.currentTimeMillis()).apply()
            requiredAge(code)
        } catch (e: CancellationException) { throw e } catch (_: Exception) { 18 }
    }

@Composable
internal fun <T> permitted(rows: List<T>, id: (T) -> Int, anime: (T) -> Anime? = { null }): List<T> {
    val viewer by Household.active.collectAsStateWithLifecycle()
    if (viewer.rating >= 18) return rows
    val context = LocalContext.current.applicationContext
    val ages = remember(viewer.id,viewer.rating) { mutableStateMapOf<Int,Int>() }
    val ids = rows.map(id)
    LaunchedEffect(ids,viewer.id,viewer.rating) {
        rows.distinctBy(id).filterNot { id(it) in ages }.chunked(4).forEach { batch ->
            coroutineScope { batch.forEach { item -> launch {
                ages[id(item)] = withContext(Dispatchers.IO) { certified(context,id(item),anime(item)) }
            } } }
        }
    }
    return rows.filter { (ages[id(it)] ?: 18) <= viewer.rating }
}

@Composable
internal fun approved(anime: List<Anime>) = permitted(anime,{ it.id },{ it })

@Composable
internal fun RatingGate(id: Int, back: () -> Unit, content: @Composable () -> Unit) {
    val viewer by Household.active.collectAsStateWithLifecycle()
    if (viewer.rating == 18) { content(); return }
    val context = LocalContext.current.applicationContext
    key(viewer.id,viewer.rating,id) {
        val age by produceState<Int?>(null) { value = withContext(Dispatchers.IO) { certified(context,id,null) } }
        if ((age ?: 18) <= viewer.rating) content()
        else Column(Modifier.fillMaxSize().background(Color.Black).padding(24.dp),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (age == null) "Checking content rating…" else "This title is unrated or above this profile’s limit.",color=Color.White)
            Text("Back",Modifier.clickable(onClick=back).padding(16.dp),color=com.biaruuu.kiro.ui.theme.KiroBlue)
        }
    }
}
