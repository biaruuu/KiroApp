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
private val filters=listOf("All Anime","My Watchlist","Upcoming","Released","Subtitled","English Dubbed","Filipino Dubbed")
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
    // Times shown are the English-sub releases; the dub filter lists the dub releases instead.
    val releases by ReleaseTimes.board.collectAsStateWithLifecycle()
    LaunchedEffect(now/900) { ReleaseTimes.ensure(context) }
    val subbed=remember(data,releases) {
        data?.map { Airing(it.anime,it.episode,ReleaseTimes.at(it.anime.id,ReleaseTimes.SUB,it.episode) ?: it.airingAt) }
    }
    val dubbedRows by produceState(emptyList<Airing>(),start,end,releases,filter) {
        value=if(filter!="English Dubbed") emptyList() else withContext(Dispatchers.IO) {
            val due=ReleaseTimes.between(ReleaseTimes.DUB,start,end)
            val anime=AniListExtra.byIds(due.map {it.id}).associateBy {it.id}
            due.mapNotNull { r -> anime[r.id]?.let { Airing(it,r.episode,r.at) } }.sortedBy {it.airingAt}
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
    val history=remember(watchedVersion,cloud,changes,data) { WatchHistory.all(context).associateBy {it.animeId to it.episode} }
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
        if(failure) Text(if(data==null) "Schedule unavailable. Tap to retry." else "Showing saved schedule. Tap to retry.",
            Modifier.clickable {attempt++}.padding(16.dp),color=KiroBlue)
        if(filter!=filters.first()) Text("$filter  ×",Modifier.clickable {filter=filters.first()}.padding(start=16.dp,top=8.dp),color=KiroBlue)
        HorizontalPager(state=pager,modifier=Modifier.weight(1f)) { index ->
            val date=first.plusDays(index.toLong())
            val source=if(filter=="English Dubbed") dubbedRows else subbed.orEmpty()
            val rows=remember(date,source,zone,query) {
                source.filter { it.episode>0 && Instant.ofEpochSecond(it.airingAt).atZone(zone).toLocalDate()==date &&
                    it.anime.displayTitle.contains(query.trim(),true) }.distinctBy { it.anime.id to it.episode }
            }
            val permittedRows=permitted(rows,{it.anime.id},{it.anime})
            val shown=permittedRows.filter { row ->
                val id=row.anime.id
                val ep=row.episode
                val local=saved[id to ep]
                val fact=rememberEpisodeLangs(id,ep)
                when(filter) {
                    "My Watchlist" -> id in mine
                    "Upcoming" -> row.airingAt>now
                    "Released" -> row.airingAt<=now
                    "Subtitled" -> fact?.enSubs==true || local?.subtitles?.any { it.isEnglish() }==true
                    "English Dubbed" -> true
                    "Filipino Dubbed" -> local?.audio=="Filipino" || (dubs.any { it.id==id } && ep in TagalogDub.episodeNumbers(id))
                    else -> true
                }
            }
            LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(horizontal=16.dp,vertical=18.dp)) {
                item { Text((if(date==today) "Today, " else date.label("EEEE, "))+date.label("MMMM d"),
                    fontFamily=CrBrand,fontSize=18.sp,fontWeight=FontWeight.Bold,color=Color.White) }
                if(data==null && !failure) item { KiroSpinner(Modifier.padding(24.dp),size=28.dp) }
                else if(shown.isEmpty() && data!=null) item {
                    Text("No matching episodes for this day.",Modifier.padding(vertical=24.dp),color=muted,fontFamily=CrBody)
                }
                if(releases.isNotEmpty()) item {
                    val links=androidx.compose.ui.platform.LocalUriHandler.current
                    Text("Release times from AnimeSchedule.net",
                        Modifier.padding(top=8.dp).clickable { runCatching { links.openUri("https://animeschedule.net") } },
                        color=muted,fontSize=12.sp,fontFamily=CrBody)
                }
                for(upcoming in listOf(false,true)) {
                    val group=shown.filter { (it.airingAt>now)==upcoming }.let { if(upcoming) it else it.asReversed() }
                    if(group.isEmpty()) continue
                    item { Text(if(upcoming) "Upcoming" else "Recently Released",Modifier.padding(top=20.dp,bottom=6.dp),
                        color=Color.White,fontSize=16.sp,fontFamily=CrBody) }
                    items(group,key={"${it.anime.id}:${it.episode}"}) { row ->
                        val id=row.anime.id
                        val ep=row.episode
                        val local=saved[id to ep]
                        val progress=if(ep in watched[id].orEmpty()) 1f else history[id to ep]?.progress() ?: 0f
                        ScheduleEntry(row,zone,now,id in mine,local,progress,opening=="$id:$ep",
                            dubs.any { it.id==id } && ep in TagalogDub.episodeNumbers(id)) { open(row) }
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
private fun ScheduleEntry(row:Airing,zone:ZoneId,now:Long,mine:Boolean,local:Downloads.Item?,progress:Float,
                          opening:Boolean,fil:Boolean,open:()->Unit) {
    val a=row.anime
    val ep=row.episode
    val duration=row.airingAt-now
    val time=Instant.ofEpochSecond(row.airingAt).atZone(zone).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
    val fact=rememberEpisodeLangs(a.id,ep)
    val info=remember(a.id,ep) { AniListRepository.cachedTmdbEpisodes(a.id)?.firstOrNull { it.number==ep } }
    val name=remember(a.id,ep,local) { EpisodeTitles.clean(info?.title ?: local?.episodeTitle,ep) ?: EpisodeTitles.cached(a.id,ep) }
    val minutes=kotlin.math.abs(duration)/60
    val relative=when {minutes<1 -> "now";minutes<60 -> "${minutes}m";minutes<1440 -> "${minutes/60}h ${minutes%60}m";else -> "${minutes/1440}d"}
    val status=when {
        opening -> "Checking playback…"
        local!=null -> "Downloaded"
        duration>0 -> if(minutes<1) "$time · In <1m" else "$time · In $relative"
        minutes<1 -> "Just aired"
        else -> "Aired $relative ago"
    }
    Row(Modifier.fillMaxWidth().clickable(onClick=open).padding(vertical=14.dp),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        Box(Modifier.fillMaxWidth(.46f).aspectRatio(16f/9f).background(line)) {
            AsyncImage(info?.thumbnailUrl ?: local?.thumb ?: a.bannerUrl ?: a.heroUrl,null,
                Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
            if(mine) Icon(painterResource(R.drawable.fluent_checkmark_regular),"Watchlist",
                Modifier.padding(4.dp).background(Color.Black).size(18.dp),tint=KiroBlue)
            if(progress>0) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(progress.coerceIn(0f,1f)).height(3.dp).background(KiroBlue))
        }
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
            Text(a.displayTitle,color=Color.White,fontFamily=CrBrand,fontWeight=FontWeight.Bold,fontSize=14.sp,maxLines=2,overflow=TextOverflow.Ellipsis)
            Text(if(name==null) "Episode $ep" else "E$ep - $name",color=Color.White,fontFamily=CrBody,fontSize=14.sp,maxLines=2,overflow=TextOverflow.Ellipsis)
            AudioSubLine(dubbed=fil || local?.audio=="Filipino",enAudio=fact?.enAudio==true || local?.audio=="English",
                enSubs=fact?.enSubs==true || local?.subtitles?.any {it.isEnglish()}==true,gap=5)
            Text(status,color=if(opening || local!=null) KiroBlue else muted,fontSize=12.sp,fontFamily=CrBody)
        }
    }
    HorizontalDivider(color=line)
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
