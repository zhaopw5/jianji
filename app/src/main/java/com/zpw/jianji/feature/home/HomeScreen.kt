package com.zpw.jianji.feature.home

import android.app.DatePickerDialog
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.Canvas
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import com.zpw.jianji.R
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zpw.jianji.prototype.*
import com.zpw.jianji.feature.editor.RecordState
import com.zpw.jianji.feature.checklist.ChecklistCardSummary
import com.zpw.jianji.core.search.LocalSearch
import com.zpw.jianji.core.search.LocalSearchHit
import com.zpw.jianji.core.search.SearchRecordType
import com.zpw.jianji.ui.*
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import java.time.Instant
import java.time.ZoneId
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun HomeScreen(state: RecordState) {
    val pager = rememberPagerState(initialPage = if (state.section == Section.DIARY) 1 else 0) { 2 }
    val diary = pager.currentPage == 1
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<LocalSearchHit>>(emptyList()) }
    val searchFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    fun closeSearch() {
        searchOpen = false
        query = ""
        results = emptyList()
        focusManager.clearFocus()
        keyboard?.hide()
    }
    BackHandler(enabled = searchOpen) { closeSearch() }
    LaunchedEffect(searchOpen) {
        if (searchOpen) {
            searchFocus.requestFocus()
            keyboard?.show()
        }
    }
    LaunchedEffect(pager) {
        snapshotFlow { pager.currentPage }.collect { page ->
            state.section = if (page == 0) Section.QUICKNOTE else Section.DIARY
        }
    }
    LaunchedEffect(Unit) {
        snapshotFlow { query to state.entries.toList() }
            .debounce(250)
            .collectLatest { (currentQuery, entries) ->
                results = if (currentQuery.isBlank()) emptyList() else LocalSearch.search(entries, currentQuery)
            }
    }
    LaunchedEffect(Unit) {
        // Content changes (including a newly locked record) invalidate old hits immediately,
        // without waiting for the query debounce.
        snapshotFlow { state.entries.toList() }.collectLatest { entries ->
            if (query.isNotBlank()) results = LocalSearch.search(entries, query)
        }
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 8.dp, top = 12.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("简记", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = { searchOpen = true }, enabled = !searchOpen, modifier = Modifier.testTag("home-search-toggle")) {
                    Icon(painterResource(R.drawable.ic_search), contentDescription = "搜索", tint = Pine)
                }
                TextButton(onClick = { state.page = Page.AI }) { Text("AI 助手") }
                IconButton(onClick = { state.page = Page.SETTINGS }) {
                    Icon(painterResource(R.drawable.ic_settings), contentDescription = "设置", tint = Pine)
                }
            }
            if (searchOpen) SearchBar(query, { query = it }, onClose = ::closeSearch, focusRequester = searchFocus)
            TabRow(selectedTabIndex = if (diary) 1 else 0, containerColor = Paper, divider = { HorizontalDivider(color = Line) },
                indicator = { positions ->
                    // Follow the same drag/animation as the pages; never animate a second time.
                    val progress = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, 1f)
                    val left = positions[0].left + (positions[1].left - positions[0].left) * progress
                    Box(Modifier.fillMaxWidth().wrapContentSize(Alignment.BottomStart)
                        .offset(x = left).width(positions[0].width).height(3.dp)
                        .background(Pine).testTag("tab-indicator"))
                }) {
                Tab(selected = !diary, onClick = { scope.launch { pager.animateScrollToPage(0) } }, text = { Text("随手记", style = MaterialTheme.typography.titleMedium) })
                Tab(selected = diary, onClick = { scope.launch { pager.animateScrollToPage(1) } }, text = { Text("日记", style = MaterialTheme.typography.titleMedium) })
            }
            if (query.isNotBlank()) {
                SearchResults(state, results, query, Modifier.weight(1f))
            } else {
                HorizontalPager(state = pager, modifier = Modifier.weight(1f).testTag("home-pager")) { page ->
                    EntryList(state, diary = page == 1, activePage = pager.currentPage == page)
                }
            }
        }
        FloatingActionButton(onClick = {
            state.section = if (diary) Section.DIARY else Section.QUICKNOTE
            state.newEntry()
        }, containerColor = Pine, contentColor = Color.White,
            shape = RoundedCornerShape(20.dp), modifier = Modifier.align(Alignment.BottomEnd).padding(24.dp).semantics { contentDescription = if (diary) "写今天的日记" else "新建随手记" }) {
            Text("＋", fontSize = 28.sp)
        }
    }
}

@Composable
private fun SearchBar(query: String, onChange: (String) -> Unit, onClose: () -> Unit, focusRequester: FocusRequester) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = query,
            onValueChange = onChange,
            singleLine = true,
            modifier = Modifier.weight(1f).focusRequester(focusRequester).testTag("home-search"),
            placeholder = { Text("搜索日记、随手记和待办……", color = Muted, style = MaterialTheme.typography.bodyMedium) },
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = Ink),
            shape = RoundedCornerShape(14.dp)
        )
        IconButton(onClick = onClose, modifier = Modifier.testTag("home-search-close")) {
            Icon(painterResource(R.drawable.ic_close), contentDescription = "关闭搜索", tint = Muted)
        }
    }
}

@Composable
private fun SearchResults(state: RecordState, hits: List<LocalSearchHit>, query: String, modifier: Modifier = Modifier) {
    LazyColumn(modifier = modifier.fillMaxWidth().testTag("home-search-results"), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text("搜索结果 · ${hits.size}", style = MaterialTheme.typography.titleSmall) }
        if (hits.isEmpty()) {
            item { Text("没有找到与“$query”相关的记录", color = Muted, modifier = Modifier.padding(vertical = 32.dp)) }
        }
        items(hits, key = { it.entryId }) { hit ->
            val entry = state.entries.firstOrNull { it.id == hit.entryId && !it.locked } ?: return@items
            Card(onClick = { state.open(entry) }, colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            when (hit.type) {
                                SearchRecordType.DIARY -> "日记"
                                SearchRecordType.QUICK_NOTE -> "随手记"
                                SearchRecordType.CHECKLIST -> "待办清单"
                            },
                            style = MaterialTheme.typography.labelMedium, color = Pine, modifier = Modifier.weight(1f)
                        )
                        Text(
                            Instant.ofEpochMilli(hit.updatedAt).atZone(ZoneId.systemDefault())
                                .format(DateTimeFormatter.ofPattern("yyyy年M月d日 HH:mm")),
                            style = MaterialTheme.typography.bodySmall, color = Muted
                        )
                    }
                    if (entry.title.isNotBlank()) Text(entry.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(hit.snippet, style = MaterialTheme.typography.bodyMedium, color = Muted, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun EntryList(state: RecordState, diary: Boolean, activePage: Boolean) {
    val context = LocalContext.current
    val visible = if (diary) state.entries.filter { it.date != null && it.trashedAt == null && YearMonth.from(it.date) == state.month }
            .sortedWith(compareByDescending<PreviewEntry> { it.isPinned }.thenByDescending { it.date })
        else state.entries.filter { it.date == null && it.trashedAt == null }
            .sortedWith(compareByDescending<PreviewEntry> { it.isPinned }.thenByDescending { it.createdAt })
    LazyColumn(modifier = Modifier.fillMaxSize().testTag(if (activePage) "entry-list" else "inactive-entry-list"), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 100.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item { if (!state.ready) InfoNote("正在读取本地记录…")
                    state.lastError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    if (!state.ready && !state.busy) TextButton(onClick = state::load) { Text("重新读取") } }
                item {
                    if (diary) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(state.month.format(DateTimeFormatter.ofPattern("yyyy年 M月")), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            TextButton(onClick = { state.month = state.month.minusMonths(1) }, modifier = Modifier.semantics { contentDescription = "上个月" }) { Text("‹", fontSize = 24.sp) }
                            TextButton(onClick = { state.month = state.month.plusMonths(1) }, enabled = state.month < YearMonth.from(state.today), modifier = Modifier.semantics { contentDescription = "下个月" }) { Text("›", fontSize = 24.sp) }
                        }
                    } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("留住一闪而过的念头", style = MaterialTheme.typography.bodyMedium, color = Muted, modifier = Modifier.weight(1f).padding(vertical = 4.dp))
                        TextButton(onClick = state::newChecklist) { Text("＋ 待办清单") }
                    }
                }
                if (visible.isEmpty()) item {
                    Column(Modifier.fillMaxWidth().padding(vertical = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (diary) "这一页，留给生活" else "把念头留在这里", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(12.dp))
                        Text(if (diary) "这个月还没有记录" else "想到什么，就写下来吧", color = Muted)
                    }
                }
                items(visible, key = { it.id }) { entry -> EntryCard(entry, state.today, onOpen = { state.open(entry) }, onTogglePin = { state.togglePin(entry) }, onTrash = { state.trashEntry(entry) }, onPermanentDelete = { state.permanentlyDeleteFromTrash(entry) }) }
                if (diary) item {
                    TextButton(onClick = {
                        val initial = if (state.month == YearMonth.from(state.today)) state.today else state.month.atDay(1)
                        DatePickerDialog(context, { _, y, m, d -> state.newEntry(LocalDate.of(y, m + 1, d)) }, initial.year, initial.monthValue - 1, initial.dayOfMonth).apply {
                            datePicker.maxDate = System.currentTimeMillis()
                        }.show()
                    }, modifier = Modifier.fillMaxWidth()) { Text("选择日期 · 补写日记") }
                }
                item { Text("不必写得完整，记下一点就好。", style = MaterialTheme.typography.bodySmall, color = Muted, modifier = Modifier.padding(top = 12.dp)) }
            }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EntryCard(entry: PreviewEntry, today: LocalDate, onOpen: () -> Unit, onTogglePin: () -> Unit, onTrash: () -> Unit, onPermanentDelete: () -> Unit) {
    var pinMenu by remember { mutableStateOf(false) }
    var confirmPermanentDelete by remember { mutableStateOf(false) }
    Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().combinedClickable(onClick = onOpen, onLongClick = { pinMenu = true })) {
        Box(Modifier.fillMaxWidth()) {
            Column(
                Modifier.padding(start = 14.dp, top = 10.dp, end = 44.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (entry.title.isNotBlank()) {
                    Text(entry.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (entry.locked) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LockMark(Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (entry.date != null) "这篇日记已加密" else "这条随手记已加密", color = Muted, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                    }
                } else {
                    val checklist = entry.document().filterIsInstance<DocumentBlock.Checklist>().firstOrNull()
                    if (checklist != null) {
                        ChecklistCardSummary(checklist)
                    } else {
                        Text(
                            entry.body.ifBlank { if (entry.document().pictureCount() > 0) "图片记录" else "暂无正文" },
                            style = MaterialTheme.typography.bodyMedium,
                            color = Muted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Text(
                    cardTimestamp(entry, today),
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 2.dp)) {
                IconButton(onClick = { pinMenu = true }, modifier = Modifier.size(36.dp).testTag("entry-pin-menu-${entry.id}")) {
                    Text("⋮", color = Muted)
                }
                DropdownMenu(expanded = pinMenu, onDismissRequest = { pinMenu = false }) {
                    DropdownMenuItem(text = { Text(if (entry.isPinned) "取消置顶" else "置顶") }, onClick = { pinMenu = false; onTogglePin() })
                    DropdownMenuItem(text = { Text("放入回收站") }, onClick = { pinMenu = false; onTrash() })
                    DropdownMenuItem(
                        text = { Text("删除", color = MaterialTheme.colorScheme.error) },
                        onClick = { pinMenu = false; confirmPermanentDelete = true }
                    )
                }
            }
        }
    }
    if (confirmPermanentDelete) AlertDialog(
        onDismissRequest = { confirmPermanentDelete = false },
        title = { Text("永久删除这条记录？") },
        text = { Text("永久删除后无法恢复，图片和密文也会按规则清理。只想暂时移除请选“放入回收站”。") },
        confirmButton = {
            TextButton(onClick = { confirmPermanentDelete = false; onPermanentDelete() }) {
                Text("确认永久删除", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { confirmPermanentDelete = false }) { Text("取消") }
                TextButton(onClick = { confirmPermanentDelete = false; onTrash() }) { Text("放入回收站") }
            }
        }
    )
}

private fun cardTimestamp(entry: PreviewEntry, today: LocalDate): String {
    val instant = Instant.ofEpochMilli(entry.updatedAt).atZone(ZoneId.systemDefault())
    val day = entry.date ?: instant.toLocalDate()
    val prefix = when {
        entry.isPinned -> "已置顶 · "
        day == today -> "今天 · "
        else -> ""
    }
    return prefix + day.format(DateTimeFormatter.ofPattern("MM月dd日", Locale.CHINA)) +
        " " + instant.format(DateTimeFormatter.ofPattern("HH:mm", Locale.CHINA))
}

@Composable
fun LockMark(modifier: Modifier = Modifier) {
    Canvas(modifier.size(20.dp)) {
        val stroke = Stroke(1.5.dp.toPx())
        drawRoundRect(Muted, Offset(size.width * .2f, size.height * .45f), Size(size.width * .6f, size.height * .45f), style = stroke)
        drawArc(Muted, 180f, 180f, false, Offset(size.width * .3f, size.height * .12f), Size(size.width * .4f, size.height * .6f), style = stroke)
    }
}
