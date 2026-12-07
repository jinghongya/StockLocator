package com.cw.stocklocator.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cw.stocklocator.data.db.MaterialEntity
import com.cw.stocklocator.data.repo.RepoState
import com.cw.stocklocator.ui.AppViewModel
import com.cw.stocklocator.ui.components.Chip
import com.cw.stocklocator.ui.components.ExportIcon
import com.cw.stocklocator.ui.components.ImportIcon
import com.cw.stocklocator.ui.components.PillButton
import com.cw.stocklocator.ui.components.TopIconButton
import com.cw.stocklocator.ui.components.TopNavBar
import com.cw.stocklocator.ui.theme.AppColor
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun updatedLabel(updatedAt: Long): String =
    if (updatedAt <= 0L) "尚未导入数据"
    else SimpleDateFormat("MM/dd HH:mm", Locale.CHINA).format(Date(updatedAt)) + " 更新"

/** 逗号/空格切分的检索 token，供高亮使用。 */
fun queryTokens(query: String): List<String> =
    query.split(' ', '　', ',', '，').map { it.trim() }.filter { it.isNotEmpty() }

@Composable
fun HomeScreen(
    vm: AppViewModel,
    repoState: RepoState,
    settingsAutoFocus: Boolean,
    haptics: Boolean,
    onOpenSettings: () -> Unit,
    onPickFile: () -> Unit,
    onExport: () -> Unit,
    onRequestDelete: (MaterialEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    val focusRequester = remember { FocusRequester() }
    val tokens = remember(vm.query) { queryTokens(vm.query) }

    var filter by remember { mutableStateOf(HomeFilter.All) }
    // 筛选后的可见列表
    val visible = remember(vm.results, filter) {
        when (filter) {
            HomeFilter.All -> vm.results
            HomeFilter.HasLocation -> vm.results.filter { it.location.isNotBlank() }
            HomeFilter.NoLocation -> vm.results.filter { it.location.isBlank() }
            HomeFilter.RecentlyEdited -> vm.results.sortedByDescending { it.updatedAt }
        }
    }
    val hasLocationCount = remember(vm.results) { vm.results.count { it.location.isNotBlank() } }
    val noLocationCount = vm.results.size - hasLocationCount
    // 条数跟着可见列表走（切换筛选/检索时同步变化）
    val countLabel = when {
        vm.searching -> "检索中…"
        vm.query.isBlank() -> "共 ${visible.size} 条物料"
        else -> "共找到 ${visible.size} 条相关物料"
    }

    val listState = rememberLazyListState()
    var lastQuery by remember { mutableStateOf(vm.query) }
    var lastFilter by remember { mutableStateOf(HomeFilter.All) }
    // 换关键词/清空搜索/切换筛选后必须回到顶部：LazyColumn 内部默认的 LazyListState 会保留旧的
    // firstVisibleItemIndex 与像素偏移，结果集变小后索引被截断、偏移仍生效，首条卡片就只剩半截。
    LaunchedEffect(vm.query, filter, visible.size) {
        val queryChanged = vm.query != lastQuery
        val filterChanged = filter != lastFilter
        lastQuery = vm.query
        lastFilter = filter
        if (queryChanged || filterChanged ||
            listState.firstVisibleItemIndex > visible.lastIndex.coerceAtLeast(0)
        ) {
            listState.scrollToItem(0)
        }
    }

    LaunchedEffect(Unit) {
        if (settingsAutoFocus) {
            delay(260)
            runCatching { focusRequester.requestFocus() }
        }
    }

    Column(modifier = modifier.fillMaxSize().background(AppColor.Background)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(AppColor.Background)
                .statusBarsPadding()
        ) {
            TopNavBar(
                title = "仓位速查",
                subtitle = buildString {
                    append(updatedLabel(repoState.updatedAt))
                    append(" · ")
                    append(countLabel)
                    if (vm.query.isNotBlank()) append(" · 长按复制编码")
                }
            ) {
                TopIconButton(Icons.Filled.Add, "新增") { vm.openNew(vm.query.trim()) }
                TopIconButton(ImportIcon, "导入 Excel") { onPickFile() }
                TopIconButton(ExportIcon, "导出自建物料") { onExport() }
                TopIconButton(Icons.Filled.Settings, "设置") { onOpenSettings() }
            }

            // 吸顶胶囊搜索框（白色填充）
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 10.dp)
                    .shadow(
                        elevation = 2.dp,
                        shape = RoundedCornerShape(50),
                        ambientColor = Color(0x0F000000),
                        spotColor = Color(0x1A000000)
                    )
                    .clip(RoundedCornerShape(50))
                    .background(AppColor.Card)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Filled.Search,
                    contentDescription = null,
                    tint = AppColor.TextTertiary,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(Modifier.width(7.dp))
                Box(Modifier.weight(1f)) {
                    if (vm.query.isEmpty()) {
                        Text("搜索编码 / 名称 / 规格 / 储位", fontSize = 15.sp, color = AppColor.TextTertiary)
                    }
                    BasicTextField(
                        value = vm.query,
                        onValueChange = vm::onQueryChange,
                        singleLine = true,
                        textStyle = TextStyle(fontSize = 15.sp, color = AppColor.TextPrimary),
                        cursorBrush = SolidColor(AppColor.Ink),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { vm.refreshResults() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                    )
                }
                if (vm.query.isNotEmpty()) {
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(AppColor.TextTertiary.copy(alpha = 0.35f))
                            .clickable { vm.onQueryChange("") },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "✕",
                            fontSize = 11.sp,
                            color = AppColor.Card,
                            modifier = Modifier.padding(bottom = 1.dp)
                        )
                    }
                }
            }

            // 筛选胶囊：定高 24dp，单行；横向溢出可滑
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Chip(
                    text = "全部",
                    selected = filter == HomeFilter.All,
                    onClick = { filter = HomeFilter.All },
                    count = vm.results.size
                )
                Chip(
                    text = "有储位",
                    selected = filter == HomeFilter.HasLocation,
                    onClick = { filter = HomeFilter.HasLocation },
                    count = hasLocationCount
                )
                Chip(
                    text = "无储位",
                    selected = filter == HomeFilter.NoLocation,
                    onClick = { filter = HomeFilter.NoLocation },
                    count = noLocationCount
                )
                Chip(
                    text = "最近修改",
                    selected = filter == HomeFilter.RecentlyEdited,
                    onClick = { filter = HomeFilter.RecentlyEdited }
                )
            }
            Spacer(Modifier.height(10.dp))
        }

        Box(modifier = Modifier.fillMaxSize()) {
            if (visible.isEmpty()) {
                if (vm.results.isEmpty()) {
                    EmptyState(
                        query = vm.query,
                        loaded = repoState.materials.isNotEmpty(),
                        onImport = onPickFile,
                        onAdd = { vm.openNew(vm.query.trim()) }
                    )
                } else {
                    // 有检索结果但被筛掉：给一条回到「全部」的路
                    FilterEmptyState(onReset = { filter = HomeFilter.All })
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = 16.dp, end = 16.dp, top = 6.dp, bottom = 108.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    items(items = visible, key = { it.id }) { item ->
                        SwipeActionsBox(
                            onEdit = { vm.openEdit(item) },
                            onDelete = { onRequestDelete(item) },
                            // 进出「编辑物料」页都复位：返回首页后不再停留在此前的滑出态
                            resetKey = vm.editOpen
                        ) {
                            MaterialCard(
                                item = item,
                                tokens = tokens,
                                onOpen = { vm.openEdit(item) },
                                onEdit = { vm.openEdit(item) },
                                onDelete = { onRequestDelete(item) },
                                onCopyCode = {
                                    if (haptics) haptic.performHapticFeedback(
                                        androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress
                                    )
                                    clipboard.setText(AnnotatedString(item.code))
                                    vm.showToast("已复制编码 ${item.code}")
                                },
                                onCopyLocation = {
                                    if (item.location.isBlank()) {
                                        vm.showToast("该物料暂无储位")
                                    } else {
                                        if (haptics) haptic.performHapticFeedback(
                                            androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress
                                        )
                                        clipboard.setText(AnnotatedString(item.location))
                                        vm.showToast("已复制储位 ${item.location}")
                                    }
                                }
                            )
                        }
                    }
                }
            }

            // 识标入口
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 18.dp, bottom = 24.dp)
            ) {
                PillButton(
                    text = "📷 识标",
                    onClick = { vm.openCamera() },
                    modifier = Modifier
                        .height(44.dp)
                        .padding(0.dp)
                )
            }
        }
    }
}

@Composable
private fun EmptyState(
    query: String,
    loaded: Boolean,
    onImport: () -> Unit,
    onAdd: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (query.isBlank()) {
            Text("📦", fontSize = 44.sp)
            Spacer(Modifier.height(12.dp))
            Text(
                text = if (loaded) "暂无物料数据" else "还没有导入物料",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = AppColor.TextPrimary
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "从 Excel / CSV 导入仓管台账，或手动新增一条",
                fontSize = 13.sp,
                color = AppColor.TextSecondary
            )
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton(text = "导入 Excel", onClick = onImport)
                PillButton(text = "手动新增", onClick = onAdd, filled = false)
            }
        } else {
            Text("🔍", fontSize = 40.sp)
            Spacer(Modifier.height(10.dp))
            Text("没有找到「$query」", fontSize = 15.sp, color = AppColor.TextSecondary)
            Spacer(Modifier.height(18.dp))
            PillButton(text = "未找到该物料？立即新增", onClick = onAdd)
        }
    }
}

/** 首页筛选模式：全部 / 有储位 / 无储位 / 最近修改（按更新时间倒序）。 */
private enum class HomeFilter { All, HasLocation, NoLocation, RecentlyEdited }

/** 当前筛选下没有命中时的空态（区别于「库里根本没有数据」）。 */
@Composable
private fun FilterEmptyState(onReset: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("🔎", fontSize = 40.sp)
        Spacer(Modifier.height(10.dp))
        Text("当前筛选下没有物料", fontSize = 15.sp, color = AppColor.TextSecondary)
        Spacer(Modifier.height(18.dp))
        PillButton(text = "查看全部", onClick = onReset)
    }
}
