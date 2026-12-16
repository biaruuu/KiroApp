package com.biaruuu.kiro.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.biaruuu.kiro.R
import com.biaruuu.kiro.data.KiroListStore
import com.biaruuu.kiro.ui.components.KiroToast
import com.biaruuu.kiro.ui.components.fitSp
import com.biaruuu.kiro.ui.i18n.Text
import com.biaruuu.kiro.ui.theme.CrBody
import com.biaruuu.kiro.ui.theme.CrBrand
import com.biaruuu.kiro.ui.theme.KiroBlue

private val FormSurface = Color(0xFF0E0E0E)
private val CardSurface = Color(0xFF141519)
private val SheetSurface = Color(0xFF242529)

private fun updatedText(ms: Long): String =
    java.text.SimpleDateFormat("MMM d, yyyy", java.util.Locale.US).format(java.util.Date(ms))

private fun subtitleFor(l: KiroListStore.KiroList): String =
    "${l.items.size} ${if (l.items.size == 1) "Item" else "Items"} • Updated on ${updatedText(l.updatedAt)}"

// ---------------------------------------------------------------------------------------------
// Sort and filter pages (measured on the reference; all sizes in dp)
// ---------------------------------------------------------------------------------------------

/** "SORT BY" / "FILTER BY" / "SERIES & MOVIES" ...: 16 dp from the left, 20 dp tall box. */
@Composable
private fun SectionLabel(text: String) {
    val sp = fitSp("SERIES & MOVIES", 112.5f, CrBody, FontWeight.Normal)
    Box(Modifier.fillMaxWidth().height(20.dp).padding(start = 16.dp), contentAlignment = Alignment.CenterStart) {
        Text(text, color = ListSoft, fontFamily = CrBody, fontSize = sp, maxLines = 1)
    }
}

@Composable
private fun Radio(selected: Boolean) {
    Box(
        modifier = Modifier.size(20.dp).clip(CircleShape).border(2.dp, if (selected) KiroBlue else RingGrey, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Box(Modifier.size(11.dp).clip(CircleShape).background(KiroBlue))
    }
}

/** A 49 dp radio row with a divider inset 16 dp on both sides along its bottom edge. */
@Composable
private fun OptionRow(title: String, selected: Boolean, onClick: () -> Unit) {
    val sp = fitSp("Series Only", 83.5f, CrBody, FontWeight.Normal)
    Box(Modifier.fillMaxWidth().height(49.dp).clickable(onClick = onClick)) {
        Row(Modifier.fillMaxSize().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Radio(selected)
            Spacer(Modifier.width(12.dp))
            Text(title, color = Color.White, fontFamily = CrBody, fontSize = sp, maxLines = 1)
        }
        Box(Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp).fillMaxWidth().height(1.dp).background(RowLine))
    }
}

/** A 65 dp radio row with a title and a line under it. */
@Composable
private fun SortRow(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    val titleSp = fitSp("Recent Activity", 113f, CrBody, FontWeight.Normal)
    val subSp = fitSp("Sort by recently added, updated, or watched", 252f, CrBody, FontWeight.Normal)
    Box(Modifier.fillMaxWidth().height(65.dp).clickable(onClick = onClick)) {
        Box(Modifier.padding(start = 16.dp, top = 15.dp)) { Radio(selected) }
        Column(Modifier.padding(start = 48.dp, top = 14.dp, end = 16.dp)) {
            Text(title, color = Color.White, fontFamily = CrBody, fontSize = titleSp, lineHeight = 22.sp, maxLines = 1)
            Spacer(Modifier.height(2.7.dp))
            Text(subtitle, color = ListSoft, fontFamily = CrBody, fontSize = subSp, lineHeight = 18.sp, maxLines = 1)
        }
        Box(Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp).fillMaxWidth().height(1.dp).background(RowLine))
    }
}

@Composable
private fun FullDivider() = Box(Modifier.fillMaxWidth().height(1.dp).background(ListOutline))

@Composable
private fun CheckRow(title: String, checked: Boolean, onClick: () -> Unit) {
    val sp = fitSp("Favorites Only", 91.5f, CrBody, FontWeight.Normal)
    Row(
        Modifier.fillMaxWidth().height(49.dp).clickable(onClick = onClick).padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(20.dp).clip(RoundedCornerShape(1.dp)).border(2.dp, if (checked) KiroBlue else RingGrey, RoundedCornerShape(1.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) Icon(painterResource(R.drawable.fluent_checkmark_regular), null, tint = KiroBlue, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(12.dp))
        Text(title, color = Color.White, fontFamily = CrBody, fontSize = sp, maxLines = 1)
    }
}

@Composable
fun SortPage(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val savedSort = remember { LibraryPrefs.sort(context) }
    val savedOrder = remember { LibraryPrefs.order(context) }
    var sort by remember { mutableStateOf(savedSort) }
    var order by remember { mutableIntStateOf(savedOrder) }
    val orders = LibraryPrefs.option(sort).orders
    val changed = sort != savedSort || (orders.isNotEmpty() && order != savedOrder)
    var done by remember { mutableStateOf(false) }
    val back = { if (!done) { done = true; onBack() } }
    Column(modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
        ListsPageHeader("Sort", onClose = { back() }, divider = false, titleFit = "Filter" to 47f)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Spacer(Modifier.height(18.5.dp))
            SectionLabel("SORT BY")
            Spacer(Modifier.height(6.5.dp))
            LibraryPrefs.sortOptions.forEach { o ->
                SortRow(o.title, o.subtitle, sort == o.key) {
                    if (sort != o.key) order = if (o.key == savedSort) savedOrder else 0
                    sort = o.key
                }
            }
            if (orders.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                FullDivider()
                Spacer(Modifier.height(19.dp))
                SectionLabel("SORT ORDER")
                Spacer(Modifier.height(6.5.dp))
                orders.forEachIndexed { i, t -> OptionRow(t, order == i) { order = i } }
            }
        }
        PillButton(
            "Update sorting", enabled = changed, fit = "Update sorting" to 116.5f,
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.5.dp),
        ) {
            if (!done) LibraryPrefs.saveSort(context, sort, if (orders.isEmpty()) 0 else order)
            back()
        }
    }
}

@Composable
fun FilterPage(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val saved = remember { LibraryPrefs.filters(context) }
    var draft by remember { mutableStateOf(saved) }
    var done by remember { mutableStateOf(false) }
    val back = { if (!done) { done = true; onBack() } }
    Column(modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
        ListsPageHeader("Filter", onClose = { back() }, divider = false, titleFit = "Filter" to 47f)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Spacer(Modifier.height(18.5.dp))
            SectionLabel("FILTER BY")
            Spacer(Modifier.height(3.5.dp))
            CheckRow("Favorites Only", draft.favoritesOnly) { draft = draft.copy(favoritesOnly = !draft.favoritesOnly) }
            Spacer(Modifier.height(5.5.dp))
            FullDivider()
            Spacer(Modifier.height(19.dp))
            SectionLabel("SERIES & MOVIES")
            Spacer(Modifier.height(6.5.dp))
            LibraryPrefs.typeTitles.forEachIndexed { i, t -> OptionRow(t, draft.type == i) { draft = draft.copy(type = i) } }
            Spacer(Modifier.height(8.5.dp))
            FullDivider()
            Spacer(Modifier.height(19.dp))
            SectionLabel("LANGUAGE")
            Spacer(Modifier.height(6.5.dp))
            LibraryPrefs.languageTitles.forEachIndexed { i, t -> OptionRow(t, draft.language == i) { draft = draft.copy(language = i) } }
        }
        PillButton(
            "Update filters", enabled = draft != saved, fit = "Update filters" to 106.5f,
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.5.dp),
        ) {
            if (!done) LibraryPrefs.saveFilters(context, draft)
            back()
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Browse: Sort and Filter (same frame as the My Lists pages, applied to the Browse list)
// ---------------------------------------------------------------------------------------------

private val BrowseSortOptions = listOf(
    "Popularity" to com.biaruuu.kiro.data.SortOrder.POPULARITY,
    "Newest" to com.biaruuu.kiro.data.SortOrder.RECENT,
    "Alphabetical" to com.biaruuu.kiro.data.SortOrder.ALPHABETICAL,
)

@Composable
fun BrowseSortPage(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: com.biaruuu.kiro.ui.search.SearchViewModel = androidx.lifecycle.viewmodel.compose.viewModel(),
) {
    val state by viewModel.state.collectAsState()
    BrowseSortChoices(state.sort, viewModel::onSortChange, onBack, modifier)
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun BrowseSheet(title:String,modifier:Modifier,back:()->Unit,content:@Composable androidx.compose.foundation.layout.ColumnScope.()->Unit) {
    ModalBottomSheet(onDismissRequest=back,sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),
        containerColor=SheetSurface,shape=RoundedCornerShape(topStart=16.dp,topEnd=16.dp)) {
        Column(modifier.fillMaxWidth().fillMaxHeight(.82f).navigationBarsPadding()) {
            com.biaruuu.kiro.ui.me.AccountBar(title,back,true,SheetSurface)
            content()
        }
    }
}

@Composable
internal fun BrowseSortChoices(
    current: com.biaruuu.kiro.data.SortOrder,
    apply: (com.biaruuu.kiro.data.SortOrder) -> Unit,
    onBack: () -> Unit, modifier: Modifier = Modifier,
) {
    val saved = remember { if (BrowseSortOptions.any { it.second == current }) current else com.biaruuu.kiro.data.SortOrder.POPULARITY }
    var draft by remember { mutableStateOf(saved) }
    var done by remember { mutableStateOf(false) }
    val back = { if (!done) { done = true; onBack() } }
    BrowseSheet("Sort",modifier,back) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Spacer(Modifier.height(18.5.dp))
            SectionLabel("SORT BY")
            Spacer(Modifier.height(6.5.dp))
            BrowseSortOptions.forEach { (label, order) -> OptionRow(label, draft == order) { draft = order } }
        }
        PillButton(
            "Update sorting", enabled = draft != saved, fit = "Update sorting" to 116.5f,
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.5.dp),
        ) {
            if (!done) apply(draft)
            back()
        }
    }
}

@Composable
fun BrowseFilterPage(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: com.biaruuu.kiro.ui.search.SearchViewModel = androidx.lifecycle.viewmodel.compose.viewModel(),
) {
    val state by viewModel.state.collectAsState()
    BrowseFilterChoices(state.format, state.language, viewModel::applyFilters, onBack, modifier)
}

@Composable
internal fun BrowseFilterChoices(
    currentFormat: Int, currentLanguage: Int,
    apply: (Int, Int) -> Unit, onBack: () -> Unit, modifier: Modifier = Modifier,
) {
    val savedFormat = remember { currentFormat }
    val savedLanguage = remember { currentLanguage }
    var format by remember { mutableIntStateOf(savedFormat) }
    var language by remember { mutableIntStateOf(savedLanguage) }
    var done by remember { mutableStateOf(false) }
    val back = { if (!done) { done = true; onBack() } }
    BrowseSheet("Filter",modifier,back) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Spacer(Modifier.height(18.5.dp))
            SectionLabel("SHOW ME")
            Spacer(Modifier.height(6.5.dp))
            listOf("All", "Series", "Movies").forEachIndexed { i, t -> OptionRow(t, format == i) { format = i } }
            Spacer(Modifier.height(8.5.dp))
            FullDivider()
            Spacer(Modifier.height(19.dp))
            SectionLabel("LANGUAGE")
            Spacer(Modifier.height(6.5.dp))
            listOf("All", "Subtitled", "Dubbed").forEachIndexed { i, t -> OptionRow(t, language == i) { language = i } }
        }
        PillButton(
            "Update filters", enabled = format != savedFormat || language != savedLanguage, fit = "Update filters" to 106.5f,
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.5.dp),
        ) {
            if (!done) apply(format, language)
            back()
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Create / rename
// ---------------------------------------------------------------------------------------------

@Composable
fun KirolistFormPage(renameId: String?, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val existing = remember(renameId) { renameId?.let { KiroListStore.get(context, it) } }
    var name by remember { mutableStateOf(existing?.name ?: "") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val rename = renameId != null
    var done by remember { mutableStateOf(false) }
    val close = { if (!done) { done = true; onBack() } }
    val submit = {
        val n = name.trim()
        if (n.isNotEmpty() && !done) {
            done = true
            if (rename) {
                if (KiroListStore.rename(context, renameId!!, n)) KiroToast.show("$n successfully renamed")
                onBack()
            } else {
                if (KiroListStore.create(context, n) != null) {
                    KiroToast.show("$n successfully created")
                } else {
                    KiroToast.show("You can have up to ${KiroListStore.MAX_LISTS} Kirolists", KiroToast.Kind.Error)
                }
                onBack()
            }
        }
    }
    val hintSp = fitSp("List Name", 73f, CrBody, FontWeight.Normal)
    val labelSp = fitSp("List Name", 53.5f, CrBody, FontWeight.Normal)
    val textSp = fitSp("test", 27.5f, CrBody, FontWeight.Normal)
    // The hint floats up and shrinks into a label once there is text; empty, it stays where the text goes.
    val float by androidx.compose.animation.core.animateFloatAsState(
        if (name.isNotEmpty()) 1f else 0f, androidx.compose.animation.core.tween(150), label = "float",
    )
    Column(modifier.fillMaxSize().background(Color.Black).navigationBarsPadding().imePadding()) {
        // The status area is a touch lighter than the page on the reference.
        Spacer(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(Color(0xFF0E0E0E)))
        ListsPageHeader(if (rename) "Rename Kirolist" else "Create Kirolist", onClose = { close() })
        Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.Center) {
            // 46.5 dp field block: label centre 8, text centre 32.5, 2 dp underline at 44.5.
            Box(Modifier.padding(horizontal = 20.dp).fillMaxWidth().height(46.5.dp)) {
                val hintColor = androidx.compose.ui.graphics.lerp(Color(0xFF9A9A9A), Color(0xFFDBDBDB), float)
                Text(
                    "List Name", color = hintColor, fontFamily = CrBody, maxLines = 1,
                    fontSize = (hintSp.value + (labelSp.value - hintSp.value) * float).sp,
                    modifier = Modifier.offset(y = (22.5f + (-2f - 22.5f) * float).dp).height(20.dp).wrapContentHeight(Alignment.CenterVertically),
                )
                BasicTextField(
                    value = name,
                    onValueChange = { if (it.length <= KiroListStore.NAME_MAX) name = it.replace("\n", "") },
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontFamily = CrBody, fontSize = textSp),
                    cursorBrush = SolidColor(KiroBlue),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier.fillMaxWidth().offset(y = 20.5.dp).height(24.dp).focusRequester(focus),
                    decorationBox = { inner -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) { inner() } },
                )
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(2.dp).background(Color(0xFFDADADA)))
            }
            Spacer(Modifier.height(56.dp))
            PillButton(
                if (rename) "Save" else "Create list", enabled = name.isNotBlank(), height = 36,
                fit = "Create list" to 79.5f,
                modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
            ) { submit() }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Delete confirmation
// ---------------------------------------------------------------------------------------------

@Composable
internal fun DeleteListDialog(list: KiroListStore.KiroList, onDismiss: () -> Unit, onDeleted: () -> Unit) {
    val context = LocalContext.current
    com.biaruuu.kiro.ui.components.KiroDialog(
        title = "Delete Kirolist",
        body = "Are you sure you'd like to delete this Kirolist? It can't be undone.",
        confirmLabel = "Delete List", confirmColor = Color(0xFFEE4325),
        onCancel = onDismiss,
        onConfirm = {
            KiroListStore.delete(context, list.id)
            KiroToast.show("Kirolist deleted")
            onDismiss()
            onDeleted()
        },
    )
}

// ---------------------------------------------------------------------------------------------
// Kirolists tab
// ---------------------------------------------------------------------------------------------

@Composable
internal fun KirolistsTab(onOpen: (String) -> Unit, onCreate: () -> Unit, onRename: (String) -> Unit) {
    val context = LocalContext.current
    val version by KiroListStore.version.collectAsState()
    val lists = remember(version) { KiroListStore.all(context) }
    var deleting by remember { mutableStateOf<KiroListStore.KiroList?>(null) }
    val create = {
        if (lists.size >= KiroListStore.MAX_LISTS) KiroToast.show("You can have up to ${KiroListStore.MAX_LISTS} Kirolists", KiroToast.Kind.Error)
        else onCreate()
    }
    if (lists.isEmpty()) {
        ListsEmptyState(R.drawable.ic_empty_shelf, "You don't have any Kirolists yet.", "Let's create one!", "Create New List", onButton = onCreate)
    } else {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${lists.size}/${KiroListStore.MAX_LISTS} Lists", color = ListMuted, fontFamily = CrBody, fontSize = 16.sp, modifier = Modifier.weight(1f))
                val full = lists.size >= KiroListStore.MAX_LISTS
                Text(
                    "Create New List", color = if (full) Color(0xFF5A5A5C) else KiroBlue, fontFamily = CrBrand,
                    fontWeight = FontWeight.Bold, fontSize = fitSp("Create New List", 90.5f, CrBrand, FontWeight.Bold), maxLines = 1,
                    modifier = Modifier.clickable { create() },
                )
            }
            val nameSp = fitSp("test", 27.5f, CrBody, FontWeight.Normal)
            val infoSp = fitSp("0 Items • Updated on Dec 14, 2026", 222f, CrBody, FontWeight.Normal)
            LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp, top = 0.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(lists, key = { it.id }) { l ->
                    Box(
                        Modifier.fillMaxWidth().height(79.dp).background(CardSurface).clickable { onOpen(l.id) },
                    ) {
                        Column(Modifier.padding(start = 16.5.dp, top = 16.75.dp, end = 52.dp)) {
                            Text(l.name, color = Color.White, fontFamily = CrBody, fontSize = nameSp, lineHeight = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(8.5.dp))
                            Text(subtitleFor(l), color = Color(0xFFA1A1A3), fontFamily = CrBody, fontSize = infoSp, lineHeight = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        DotsMenu(
                            listOf(
                                MenuAction("Rename") { onRename(l.id) },
                                MenuAction("Delete List", Color(0xFFEE4325)) { deleting = l },
                            ),
                            modifier = Modifier.align(Alignment.TopEnd).padding(top = 29.dp, end = 2.dp),
                        )
                    }
                }
            }
        }
    }
    deleting?.let { l -> DeleteListDialog(l, onDismiss = { deleting = null }, onDeleted = {}) }
}

// ---------------------------------------------------------------------------------------------
// One Kirolist
// ---------------------------------------------------------------------------------------------

@Composable
fun KirolistPage(
    listId: String,
    onBack: () -> Unit,
    onOpenAnime: (Int) -> Unit,
    onSearch: () -> Unit,
    onBrowse: () -> Unit,
    onRename: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val version by KiroListStore.version.collectAsState()
    val list = remember(version, listId) { KiroListStore.get(context, listId) }
    var confirmDelete by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(false) }
    val back = { if (!done) { done = true; onBack() } }
    if (list == null) {
        LaunchedEffect(Unit) { back() }
        Box(modifier.fillMaxSize().background(Color.Black))
        return
    }
    Column(modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
        ListsPageHeader(list.name, back = true, onClose = { back() }, trailing = {
            DotsMenu(
                listOf(
                    MenuAction("Rename Kirolist") { onRename(list.id) },
                    MenuAction("Delete Kirolist", DeleteRed) { confirmDelete = true },
                ),
            )
            Spacer(Modifier.width(4.dp))
        })
        if (list.items.isEmpty()) {
            ListsEmptyState(
                R.drawable.ic_empty_shelf, "Your Kirolist is Empty",
                "Add to this Kirolist by searching for a series or from an anime's page.", "Search for anime",
                onButton = onSearch,
                footer = {
                    val line = androidx.compose.ui.text.buildAnnotatedString {
                        append("Need help? Start with our most ")
                        pushStyle(androidx.compose.ui.text.SpanStyle(color = KiroBlue))
                        append("popular anime")
                        pop()
                        append(".")
                    }
                    Text(line, color = ListMuted, fontFamily = CrBody, fontSize = 14.sp, modifier = Modifier.clickable(onClick = onBrowse))
                },
            )
        } else {
            LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                items(list.items, key = { it.id }) { it ->
                    PosterRow(
                        title = it.title, poster = it.poster, subtitle = null, dubbed = null,
                        art = com.biaruuu.kiro.data.Anime(it.id, it.title, it.title, null, it.poster, null, null, null, null, 0, 0, null, 0, emptyList(), null),
                        menu = listOf(
                            MenuAction("Remove from Kirolist") {
                                KiroListStore.remove(context, list.id, it.id)
                                KiroToast.show("Removed from ${list.name}")
                            },
                            MenuAction("Series Info") { onOpenAnime(it.id) },
                            MenuAction("Share") { com.biaruuu.kiro.ui.components.KiroShare.open(it.id, it.title, it.poster) },
                        ),
                        onClick = { onOpenAnime(it.id) },
                    )
                }
            }
        }
    }
    if (confirmDelete) DeleteListDialog(list, onDismiss = { confirmDelete = false }, onDeleted = { back() })
}

// ---------------------------------------------------------------------------------------------
// "Add to Kirolist" sheet, opened from the details page menu
// ---------------------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToKirolistSheet(animeId: Int, title: String, poster: String, onDismiss: () -> Unit, onCreate: () -> Unit) {
    val context = LocalContext.current
    val version by KiroListStore.version.collectAsState()
    val lists = remember(version) { KiroListStore.all(context) }
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss, sheetState = state, containerColor = SheetSurface,
        scrimColor = Color.Black.copy(alpha = 0.72f), shape = RectangleShape, dragHandle = null,
    ) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 8.dp)) {
            Text("Add to Kirolist", color = Color.White, fontFamily = CrBrand, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 12.dp))
            lists.forEach { l ->
                val inList = l.items.any { it.id == animeId }
                Row(
                    Modifier.fillMaxWidth().height(56.dp).clickable {
                        if (inList) {
                            KiroListStore.remove(context, l.id, animeId)
                            KiroToast.show("Removed from ${l.name}")
                        } else if (KiroListStore.add(context, l.id, KiroListStore.Item(animeId, title, poster, System.currentTimeMillis()))) {
                            KiroToast.show("Added to ${l.name}")
                        } else {
                            KiroToast.show("${l.name} is full", KiroToast.Kind.Error)
                        }
                    }.padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(22.dp).clip(RoundedCornerShape(3.dp))
                            .then(if (inList) Modifier.background(KiroBlue) else Modifier.border(2.dp, ListMuted, RoundedCornerShape(3.dp))),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (inList) Icon(painterResource(R.drawable.fluent_checkmark_regular), null, tint = Color.Black, modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(l.name, color = Color.White, fontFamily = CrBody, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${l.items.size} ${if (l.items.size == 1) "Item" else "Items"}", color = ListSoft, fontFamily = CrBody, fontSize = 12.sp)
                    }
                }
            }
            Box(Modifier.padding(vertical = 4.dp).fillMaxWidth().height(1.dp).background(ListDivider))
            Row(
                Modifier.fillMaxWidth().height(56.dp).clickable {
                    if (lists.size >= KiroListStore.MAX_LISTS) {
                        KiroToast.show("You can have up to ${KiroListStore.MAX_LISTS} Kirolists", KiroToast.Kind.Error)
                    } else {
                        onDismiss(); onCreate()
                    }
                }.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(R.drawable.fluent_add_regular), null, tint = KiroBlue, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(16.dp))
                Text("Create New List", color = KiroBlue, fontFamily = CrBrand, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        }
    }
}


/** Browse > Simulcasts > season picker: the season list, newest first; the shown one is in blue. */
@Composable
fun BrowseSeasonsPage(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: com.biaruuu.kiro.ui.search.SearchViewModel = androidx.lifecycle.viewmodel.compose.viewModel(),
) {
    val current by viewModel.simSeason.collectAsState()
    val options = remember { com.biaruuu.kiro.ui.search.SimSeason.options() }
    val sp = fitSp("Winter 2027", 89.5f, CrBody, FontWeight.Normal)
    var done by remember { mutableStateOf(false) }
    val back = { if (!done) { done = true; onBack() } }
    Column(modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
        ListsPageHeader("Seasons", onClose = { back() }, divider = true, titleFit = "Seasons" to 79f)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            options.forEach { o ->
                Box(
                    Modifier.fillMaxWidth().height(49.dp).clickable {
                        if (!done) viewModel.setSimSeason(o)
                        back()
                    }.padding(start = 16.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(o.label, color = if (o == current) KiroBlue else Color.White, fontFamily = CrBody, fontSize = sp, maxLines = 1)
                }
            }
        }
    }
}
