package com.biaruuu.kiro.ui.schedule

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.biaruuu.kiro.R
import com.biaruuu.kiro.data.*
import com.biaruuu.kiro.data.AniListExtra.Airing
import com.biaruuu.kiro.data.stream.StreamRepository
import com.biaruuu.kiro.data.stream.StreamRequest
import com.biaruuu.kiro.ui.components.*
import com.biaruuu.kiro.ui.theme.CrBrand
import com.biaruuu.kiro.ui.theme.CrBody
import com.biaruuu.kiro.ui.theme.KiroBlue
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlinx.coroutines.*

private val muted=Color(0xFFA1A1A1)
private val line=Color(0xFF242529)
private val filters=listOf("All Anime","My Watchlist","Upcoming","Released","Filipino Dubbed")
private val tracks=listOf("All","Sub","Dub")
/** One line of the schedule: [air] is 1 sub, 2 dub, 0 the Japanese airing (no sub time known). */
private class Slot(val row:Airing,val air:Int) { val key="${row.anime.id}:${row.episode}:$air" }
private val first=LocalDate.of(2000,1,3)
private val last=LocalDate.of(2037,12,31)
private fun page(d:LocalDate)=(d.coerceIn(first,last).toEpochDay()-first.toEpochDay()).toInt()
private fun LocalDate.label(pattern:String)=format(DateTimeFormatter.ofPattern(pattern,Locale.getDefault()))

@Composable
fun ScheduleScreen(onAnimeClick:(Anime)->Unit,modifier:Modifier=Modifier,onPlay:((Int,Int)->Unit)?=null) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val tick by produceState(Instant.now()) {
        while(true) { delay(60_000-System.currentTimeMillis()%60_000); value=Instant.now() }
    }
    val now=tick.epochSecond
    val zone=remember(tick) { ZoneId.systemDefault() }
    val today=tick.atZone(zone).toLocalDate()
    val pager=rememberPagerState(initialPage=page(today)) { page(last)+1 }
    var previous by remember { mutableStateOf(today) }
    LaunchedEffect(today) {
        if(previous!=today && pager.currentPage==page(previous)) pager.scrollToPage(page(today))
        previous=today
    }
    val selected=first.plusDays(pager.currentPage.toLong())
    val monday=selected.minusDays(selected.dayOfWeek.value-1L)
    fun go(d:LocalDate) { scope.launch { pager.animateScrollToPage(page(d)) } }
    var pick by remember { mutableStateOf(false) }
    var filtering by remember { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf(filters.first()) }
    var query by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var opening by remember { mutableStateOf<String?>(null) }
    var replay by remember { mutableStateOf<Airing?>(null) }
    val start=monday.atStartOfDay(zone).toEpochSecond()
    val end=monday.plusDays(7).atStartOfDay(zone).toEpochSecond()
    var data by remember(start,end) { mutableStateOf(AniListExtra.lastSchedule(start-86400,end)) }
    var failure by remember(start,end) { mutableStateOf(false) }
    LaunchedEffect(start,end,attempt,now/600) {
        failure=false
        delay(140)
        val fresh=withContext(Dispatchers.IO) { AniListExtra.schedule(start-86400,end) }
        if(fresh==null) failure=true else data=fresh
    }
    // Sub and dub release times come from AnimeSchedule; AniList fills in shows it does not list.
    var track by rememberSaveable { mutableStateOf(tracks.first()) }
    val releases by ReleaseTimes.board.collectAsStateWithLifecycle()
    LaunchedEffect(now/900) { ReleaseTimes.ensure(context) }
    val slots by produceState<List<Slot>?>(null,start,end,data,releases) {
        value=withContext(Dispatchers.IO) {
            val due=ReleaseTimes.between(ReleaseTimes.SUB,start,end)+ReleaseTimes.between(ReleaseTimes.DUB,start,end)
            val known=data.orEmpty().associate { it.anime.id to it.anime }
            val more=AniListExtra.byIds(due.map {it.id}.distinct().filter {it !in known}).associateBy {it.id}
            val listed=due.mapNotNull { r -> (known[r.id] ?: more[r.id])?.let { Slot(Airing(it,r.episode,r.at),r.air) } }
            val japan=data.orEmpty().filter {
                ReleaseTimes.at(it.anime.id,ReleaseTimes.SUB,it.episode)==null &&
                    !ReleaseTimes.delayed(it.anime.id,ReleaseTimes.SUB,it.episode)
            }.map { Slot(it,0) }
            if(data==null && listed.isEmpty()) null else (listed+japan).sortedBy {it.row.airingAt}
        }
    }
    val watchedVersion by WatchedStore.version.collectAsStateWithLifecycle()
    val cloud by CloudSync.version.collectAsStateWithLifecycle()
    var changes by remember { mutableIntStateOf(0) }
    DisposableEffect(context) {
        val remove=MyListStore.observe(context) { changes++ }
        onDispose { remove.run() }
    }
    val mine=remember(changes,cloud) { MyListStore.all(context).mapTo(HashSet()) {it.id} }
    val history=remember(watchedVersion,cloud,changes,data,slots) { WatchHistory.all(context).associateBy {it.animeId to it.episode} }
    val watched=remember(watchedVersion,cloud) { WatchedStore.watchedByTitle(context) }
    val downloads by Downloads.items.collectAsStateWithLifecycle()
    val saved=remember(downloads) { downloads.filter { it.completed }.associateBy { it.animeId to it.episode } }
    val dubs by TagalogDub.shows.collectAsStateWithLifecycle()
    fun open(row:Airing,again:Boolean=false) {
        if(opening!=null) return
        val a=row.anime
        val ep=row.episode
        if(row.airingAt>now || onPlay==null) { onAnimeClick(a);return }
        if(!again && ep in watched[a.id].orEmpty()) {replay=row;return}
        fun play() {
            if(again) ReplayRequest.start(a.id,ep)
            onPlay(a.id,ep)
        }
        if(saved.containsKey(a.id to ep)) {play();return}
        if(!Household.active.value.cellular) {
            val cm=context.getSystemService(android.net.ConnectivityManager::class.java)
            val caps=cm?.getNetworkCapabilities(cm.activeNetwork)
            if(caps?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)!=true &&
                caps?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET)!=true) {
                KiroToast.show("Wi-Fi required for streaming.");return
            }
        }
        opening="${a.id}:$ep"
        scope.launch {
            val ok=try {
                val detail=AniListRepository.cachedDetail(a.id)
                StreamRepository.resolve(context,StreamRequest(a.id,ep,a.displayTitle,a.titleEnglish,a.titleRomaji,
                    a.seasonYear,detail?.malId ?: AnimeCache.malId(a.id),a.episodes)).isNotEmpty()
            } catch(e:CancellationException) { throw e } catch(_:Exception) { false }
            finally { opening=null }
            if(ok) play() else { KiroToast.show("Playback isn’t confirmed yet. Opening Details.");onAnimeClick(a) }
        }
    }
    Column(modifier.background(Color.Black)) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(start=16.dp,end=4.dp),verticalAlignment=Alignment.CenterVertically) {
            Text("Schedule",Modifier.weight(1f),fontSize=20.sp,fontFamily=CrBrand,fontWeight=FontWeight.Bold,color=Color.White)
            IconButton(onClick={search=!search;query=""}) {
                Icon(painterResource(R.drawable.fluent_search_regular),"Search schedule",tint=if(search) KiroBlue else Color.White)
            }
            IconButton(onClick={filtering=true}) {
                Icon(painterResource(R.drawable.ic_sliders),"Filter",Modifier.size(24.dp),tint=if(filter!=filters.first()) KiroBlue else Color.White)
            }
        }
        if(search) Box(Modifier.padding(horizontal=16.dp)) {
            com.biaruuu.kiro.ui.me.AccountField("Search this schedule",query,{query=it})
        }
        Row(Modifier.fillMaxWidth().padding(start=16.dp,end=4.dp),verticalAlignment=Alignment.CenterVertically) {
            Row(Modifier.weight(1f).clickable {pick=true}.height(48.dp),verticalAlignment=Alignment.CenterVertically) {
                Text(selected.label("MMMM yyyy"),Modifier.weight(1f,fill=false),fontSize=17.sp,fontFamily=CrBrand,
                    fontWeight=FontWeight.Bold,color=Color.White,maxLines=1,overflow=TextOverflow.Ellipsis)
                Icon(painterResource(R.drawable.fluent_chevron_down_regular),"Choose month",Modifier.size(18.dp),tint=Color.White)
            }
            TextButton(onClick={go(today)}) { Text("Today",color=KiroBlue,fontFamily=CrBrand,fontWeight=FontWeight.Bold) }
            IconButton(onClick={go(selected.minusWeeks(1))},enabled=selected>first) {Icon(painterResource(R.drawable.fluent_chevron_left_regular),"Previous week",tint=Color.White)}
            IconButton(onClick={go(selected.plusWeeks(1))},enabled=selected<last) {Icon(painterResource(R.drawable.fluent_chevron_right_regular),"Next week",tint=Color.White)}
        }
        Row(Modifier.fillMaxWidth().height(68.dp).padding(horizontal=8.dp)) {
            repeat(7) { i ->
                val d=monday.plusDays(i.toLong())
                val ink=when(d){selected->Color.White;today->KiroBlue;else->muted}
                Column(Modifier.weight(1f).fillMaxHeight().clickable(enabled=d<=last){go(d)},
                    horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
                    Text(d.label("EEE").uppercase(),color=ink,fontFamily=CrBody,fontSize=11.sp,maxLines=1)
                    Spacer(Modifier.height(4.dp))
                    Text(d.dayOfMonth.toString(),color=ink,fontFamily=CrBrand,fontWeight=FontWeight.Bold,fontSize=18.sp)
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal=8.dp)) {
            val width=maxWidth/7
            val offset by androidx.compose.animation.core.animateDpAsState(width*(selected.dayOfWeek.value-1),label="Schedule day")
            Box(Modifier.fillMaxWidth().height(1.dp).background(line))
            Box(Modifier.offset(x=offset).width(width).height(2.dp).background(KiroBlue))
        }
        Row(Modifier.padding(start=16.dp,end=16.dp,top=10.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            tracks.forEach { name ->
                Text(name,color=if(track==name) Color.Black else Color.White,fontSize=13.sp,fontFamily=CrBrand,fontWeight=FontWeight.Bold,
                    modifier=Modifier.clip(RoundedCornerShape(18.dp)).background(if(track==name) KiroBlue else line)
                        .clickable {track=name}.padding(horizontal=20.dp,vertical=8.dp))
            }
        }
        if(failure) Text(if(data==null) "Schedule unavailable. Tap to retry." else "Showing saved schedule. Tap to retry.",
            Modifier.clickable {attempt++}.padding(16.dp),color=KiroBlue)
        if(filter!=filters.first()) Text("$filter  ×",Modifier.clickable {filter=filters.first()}.padding(start=16.dp,top=8.dp),color=KiroBlue)
        HorizontalPager(state=pager,modifier=Modifier.weight(1f)) { index ->
            val date=first.plusDays(index.toLong())
            val rows=remember(date,slots,zone,query,track) {
                slots.orEmpty().filter { it.row.episode>0 && Instant.ofEpochSecond(it.row.airingAt).atZone(zone).toLocalDate()==date &&
                    (track=="All" || it.air==tracks.indexOf(track)) &&
                    it.row.anime.displayTitle.contains(query.trim(),true) }.distinctBy { it.key }
            }
            val shown=permitted(rows,{it.row.anime.id},{it.row.anime}).filter { slot ->
                val id=slot.row.anime.id
                val ep=slot.row.episode
                when(filter) {
                    "My Watchlist" -> id in mine
                    "Upcoming" -> slot.row.airingAt>now
                    "Released" -> slot.row.airingAt<=now
                    "Filipino Dubbed" -> saved[id to ep]?.audio=="Filipino" || (dubs.any { it.id==id } && ep in TagalogDub.episodeNumbers(id))
                    else -> true
                }
            }
            BoxWithConstraints(Modifier.fillMaxSize()) {
                // Two columns on tablets and in landscape.
                val columns=if(maxWidth>=600.dp) 2 else 1
                LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(horizontal=16.dp,vertical=18.dp)) {
                    item { Text((if(date==today) "Today, " else date.label("EEEE, "))+date.label("MMMM d"),
                        fontFamily=CrBrand,fontSize=18.sp,fontWeight=FontWeight.Bold,color=Color.White) }
                    if(slots==null && !failure) item { KiroSpinner(Modifier.padding(24.dp),size=28.dp) }
                    else if(shown.isEmpty() && slots!=null) item {
                        Text("No matching episodes for this day.",Modifier.padding(vertical=24.dp),color=muted,fontFamily=CrBody)
                    }
                    for(upcoming in listOf(false,true)) {
                        val group=shown.filter { (it.row.airingAt>now)==upcoming }.let { if(upcoming) it else it.asReversed() }
                        if(group.isEmpty()) continue
                        item { Text(if(upcoming) "Upcoming" else "Recently Released",Modifier.padding(top=20.dp,bottom=6.dp),
                            color=Color.White,fontSize=16.sp,fontFamily=CrBody) }
                        items(group.chunked(columns),key={it.first().key}) { line_ ->
                            Row(horizontalArrangement=Arrangement.spacedBy(20.dp)) {
                                line_.forEach { slot ->
                                    val row=slot.row
                                    val id=row.anime.id
                                    val ep=row.episode
                                    val local=saved[id to ep]
                                    val progress=if(ep in watched[id].orEmpty()) 1f else history[id to ep]?.progress() ?: 0f
                                    Box(Modifier.weight(1f)) {
                                        ScheduleEntry(row,slot.air,zone,now,id in mine,local,progress,opening=="$id:$ep",
                                            dubs.any { it.id==id } && ep in TagalogDub.episodeNumbers(id)) { open(row) }
                                    }
                                }
                                repeat(columns-line_.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                    if(releases.isNotEmpty()) item {
                        val links=androidx.compose.ui.platform.LocalUriHandler.current
                        Text("Release times from AnimeSchedule.net",
                            Modifier.padding(top=16.dp).clickable { runCatching { links.openUri("https://animeschedule.net") } },
                            color=muted,fontSize=12.sp,fontFamily=CrBody)
                    }
                }
            }
        }
    }
    replay?.let { item -> RewatchDialog({replay=null},{replay=null;open(item,true)}) }
    if(filtering) ChoiceSheet("Filter schedule",filters,filter,{filtering=false}) {filter=it; filtering=false}
    if(pick) MonthPicker(selected,{pick=false}) {go(it);pick=false}
}

@Composable
private fun ScheduleEntry(row:Airing,air:Int,zone:ZoneId,now:Long,mine:Boolean,local:Downloads.Item?,progress:Float,
                          opening:Boolean,fil:Boolean,open:()->Unit) {
    val a=row.anime
    val ep=row.episode
    val duration=row.airingAt-now
    val time=Instant.ofEpochSecond(row.airingAt).atZone(zone).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
    val info=remember(a.id,ep) { AniListRepository.cachedTmdbEpisodes(a.id)?.firstOrNull { it.number==ep } }
    val name=remember(a.id,ep,local) { EpisodeTitles.clean(info?.title ?: local?.episodeTitle,ep) ?: EpisodeTitles.cached(a.id,ep) }
    val status=when {
        opening -> "Checking playback…"
        local!=null -> "Downloaded"
        duration>0 -> "In ${spanLabel(duration)}"
        -duration<60 -> "Just released"
        else -> "Released ${spanLabel(duration)} ago"
    }
    Column(Modifier.fillMaxWidth().clickable(onClick=open)) {
        Row(Modifier.fillMaxWidth().padding(vertical=12.dp),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            Box(Modifier.fillMaxWidth(.44f).aspectRatio(16f/9f).clip(RoundedCornerShape(4.dp)).background(line)) {
                AsyncImage(info?.thumbnailUrl ?: local?.thumb ?: a.bannerUrl ?: a.heroUrl,null,
                    Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
                if(mine) Icon(painterResource(R.drawable.fluent_checkmark_regular),"Watchlist",
                    Modifier.padding(4.dp).background(Color.Black).size(18.dp),tint=KiroBlue)
                if(duration>0) CountdownPill(duration,Modifier.align(Alignment.BottomEnd).padding(4.dp))
                if(progress>0) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(progress.coerceIn(0f,1f)).height(3.dp).background(KiroBlue))
            }
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                Text(a.displayTitle,color=Color.White,fontFamily=CrBrand,fontWeight=FontWeight.Bold,fontSize=14.sp,maxLines=2,overflow=TextOverflow.Ellipsis)
                Text(if(name==null) "Episode $ep" else "E$ep - $name",color=muted,fontFamily=CrBody,fontSize=13.sp,maxLines=2,overflow=TextOverflow.Ellipsis)
                Row(horizontalArrangement=Arrangement.spacedBy(6.dp),verticalAlignment=Alignment.CenterVertically) {
                    AirTag(air)
                    if(fil) Text("FIL",color=muted,fontSize=11.sp,fontFamily=CrBody)
                    Text(time,color=Color.White,fontSize=12.sp,fontFamily=CrBody,maxLines=1)
                }
                Text(status,color=if(duration>0 || opening || local!=null) KiroBlue else muted,fontSize=12.sp,fontFamily=CrBody)
            }
        }
        HorizontalDivider(color=line)
    }
}

@Composable
private fun MonthPicker(current:LocalDate,close:()->Unit,choose:(LocalDate)->Unit) {
    var year by remember {mutableIntStateOf(current.year)}
    androidx.compose.ui.window.Dialog(onDismissRequest=close) {
        Column(Modifier.fillMaxWidth().background(line,androidx.compose.foundation.shape.RoundedCornerShape(16.dp)).padding(16.dp)) {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                IconButton(onClick={year--},enabled=year>first.year) {Icon(painterResource(R.drawable.fluent_chevron_left_regular),"Previous year",tint=Color.White)}
                Text(year.toString(),color=Color.White,fontFamily=CrBrand,fontSize=20.sp)
                IconButton(onClick={year++},enabled=year<last.year) {Icon(painterResource(R.drawable.fluent_chevron_right_regular),"Next year",tint=Color.White)}
            }
            for(row in 0..3) Row(Modifier.fillMaxWidth()) {
                repeat(3) { col ->
                    val date=LocalDate.of(year,row*3+col+1,1)
                    TextButton(onClick={choose(date)},modifier=Modifier.weight(1f)) {
                        Text(date.label("MMM"),color=if(current.withDayOfMonth(1)==date) KiroBlue else Color.White)
                    }
                }
            }
        }
    }
}
