package com.cw.stocklocator.ui.edit

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cw.stocklocator.data.repo.ConflictMode
import com.cw.stocklocator.ui.AppViewModel
import com.cw.stocklocator.ui.MaterialForm
import com.cw.stocklocator.ui.components.Chip
import com.cw.stocklocator.ui.theme.AppColor
import com.cw.stocklocator.util.LocationFilter
import com.cw.stocklocator.util.LocationOption
import com.cw.stocklocator.util.Locations

/**
 * 新增 / 编辑物料：整页表单。
 *
 * 视觉：iOS 分组列表（白色分组卡 + 无边框输入行 + 细分隔线），主操作收敛到底部胶囊
 * （取消 / 保存），键盘弹起时随 `imePadding` 上移。
 *
 * 储位：行内**可直接输入**，并支持一格填多个储位（半角逗号分隔，如 `A01L 2-1,B13 6-4`，
 * 货架放不下时溢到别的库位）；点「选择」另开**独立子弹窗**（in-tree 浮层，非 Dialog）
 * 从已有储位里勾选，勾选是追加/取消的切换且**不关闭弹窗**，可连续选多个；弹窗不含搜索框。
 *
 * 字段唯一性：**编码唯一**（`MaterialEntity.code` unique 索引，重复时 `repo.save`
 * 返回 `conflictCode` → 弹「覆盖 / 合并 / 取消」），**名称可留空、可重复**。
 */
@Composable
fun MaterialEditScreen(
    vm: AppViewModel,
    suggestions: List<LocationOption>,
    onDismiss: () -> Unit
) {
    var form by remember { mutableStateOf(vm.editForm) }
    val editing = vm.editBase != null
    var pickerOpen by remember { mutableStateOf(false) }
    var locationRowBottomPx by remember { mutableStateOf(0) }
    BackHandler(enabled = true, onBack = { if (pickerOpen) pickerOpen = false else onDismiss() })

    Surface(modifier = Modifier.fillMaxSize(), color = AppColor.Background) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
                // 标题字号与底部「保存」按钮一致（16sp），主操作已下沉到底部胶囊
                Column(modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp)) {
                    Text(
                        text = if (editing) "编辑物料" else "新增物料",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = AppColor.TextPrimary
                    )
                    Text(
                        text = if (editing) "编码唯一，名称可留空" else "自动保存到本地库，不联网",
                        fontSize = 12.sp,
                        color = AppColor.TextTertiary,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp)
                ) {
                    if (vm.editPrefill != null) {
                        Text(
                            text = "已按识标结果预填，请核对后保存",
                            fontSize = 12.sp,
                            color = AppColor.SelfBuiltBlue,
                            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
                        )
                    }

                    GroupCard {
                        FieldRow(
                            label = "编码",
                            value = form.code,
                            onValueChange = { form = form.copy(code = it) },
                            placeholder = "如 P-2024-001",
                            required = true,
                            hint = "唯一项：重复会提示覆盖或合并"
                        )
                        Hairline()
                        FieldRow(
                            label = "名称",
                            value = form.name,
                            onValueChange = { form = form.copy(name = it) },
                            placeholder = "如 内六角螺栓",
                            required = false,
                            hint = "选填：可留空，也可与别的物料同名"
                        )
                        Hairline()
                        FieldRow(
                            label = "规格",
                            value = form.spec,
                            onValueChange = { form = form.copy(spec = it) },
                            placeholder = "如 M8×40"
                        )
                    }

                    Spacer(Modifier.height(12.dp))

                    GroupCard {
                        // 储位行：行内可直接输入（支持逗号分隔多个），只有「选择」才开子弹窗。
                        // 整行不再 clickable——否则会抢走输入框焦点。
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .onGloballyPositioned { locationRowBottomPx = it.boundsInRoot().bottom.toInt() }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("储位", fontSize = 15.sp, color = AppColor.TextSecondary, modifier = Modifier.width(72.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                BasicTextField(
                                    value = form.location,
                                    onValueChange = { form = form.copy(location = it) },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        fontSize = 16.sp,
                                        color = if (form.location.isBlank()) AppColor.TextTertiary else AppColor.LocationAmber
                                    ),
                                    cursorBrush = SolidColor(AppColor.Ink),
                                    modifier = Modifier.fillMaxWidth(),
                                    decorationBox = { inner ->
                                        Box(contentAlignment = Alignment.CenterStart) {
                                            if (form.location.isEmpty()) {
                                                Text("未设置", fontSize = 16.sp, color = AppColor.TextTertiary)
                                            }
                                            inner()
                                        }
                                    }
                                )
                                Text(
                                    text = "可填多个，用逗号分隔：A01L 2-1,B13 6-4",
                                    fontSize = 11.sp,
                                    color = AppColor.TextTertiary,
                                    modifier = Modifier.padding(top = 3.dp)
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "选择",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = AppColor.Ink,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable { pickerOpen = true }
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    GroupCard {
                        FieldRow(
                            label = "库存",
                            value = form.stock,
                            onValueChange = { form = form.copy(stock = it) },
                            placeholder = "如 450 个",
                            keyboardType = KeyboardType.Text
                        )
                        Hairline()
                        FieldRow(
                            label = "备注",
                            value = form.remark,
                            onValueChange = { form = form.copy(remark = it) },
                            placeholder = "选填",
                            singleLine = false
                        )
                    }

                    Text(
                        text = "带 * 为必填项；仅编码必填且唯一，名称可留空；储位可填多个（逗号分隔）。",
                        fontSize = 11.sp,
                        color = AppColor.TextTertiary,
                        modifier = Modifier.padding(start = 4.dp, top = 12.dp)
                    )
                }

                BottomCapsule(
                    onCancel = onDismiss,
                    onSave = {
                        vm.updateForm(form)
                        vm.submitForm()
                    }
                )
            }

            if (pickerOpen) {
                LocationPopup(
                    locations = suggestions,
                    anchorBottomPx = locationRowBottomPx,
                    selected = form.location,
                    onPick = { form = form.copy(location = it) },
                    onDismiss = { pickerOpen = false }
                )
            }
        }
    }
}

/**
 * 储位子弹窗：锚定在储位行下沿的 in-tree 浮层。
 *
 * 结构：标题栏 + 区段胶囊（全部 / A / B / …）+ 候选列表（44dp/行，超过上限内部滚动）
 * + 底栏（手动输入新储位 → 输入框 + 确定）。**不含搜索框**。
 * 高度按可用空间算整行数，面板顶边向下不超过锚点、必要时整体上移，保证不出屏。
 */
@Composable
private fun LocationPopup(
    locations: List<LocationOption>,
    anchorBottomPx: Int,
    selected: String,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var zone by remember { mutableStateOf(LocationFilter.ALL) }
    var manual by remember { mutableStateOf(false) }
    var manualText by remember { mutableStateOf("") }
    // 已选储位集合：弹窗保持打开，勾选后由外部的 form.location 回流重算
    val picked = Locations.split(selected).toSet()
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(manual) { if (manual) focusRequester.requestFocus() }
    val density = LocalDensity.current
    val rowHeight = 44.dp
    val fixedHeight = 158.dp // 上下内边距 20 + 标题 40 + 胶囊 44 + 底栏 52 ≈ 156~160

    // 区段派生与候选过滤都走 LocationFilter（与识标页同一口径：以库里持久化的 zone 为准），
    // 两处都不设条数上限——候选必须能全部滚动到。
    val zones = remember(locations) { LocationFilter.zones(locations) }
    val filtered = remember(locations, zone) { LocationFilter.filter(locations, zone) }

    // 注意顺序：imePadding 在外层，BoxWithConstraints 才能拿到键盘以上的真实可用高度
    BoxWithConstraints(modifier = Modifier.imePadding().fillMaxSize()) {
        val maxHeightPx = with(density) { maxHeight.toPx() }
        val fixedPx = with(density) { fixedHeight.toPx() }
        val rowPx = with(density) { rowHeight.toPx() }
        val gapPx = with(density) { 6.dp.toPx() }
        val edgePx = with(density) { 8.dp.toPx() }

        val spaceForList = (maxHeightPx - anchorBottomPx - edgePx - fixedPx).coerceAtLeast(rowPx)
        // 键盘弹起后可用高度会收缩：再按总高度夹一次行数，保证面板整体落在可点击区域内
        val budgetRows = ((maxHeightPx - fixedPx - 2 * edgePx) / rowPx).toInt()
        val maxRows = minOf((spaceForList / rowPx).toInt(), budgetRows).coerceIn(1, 4)
        val panelHeightPx = fixedPx + maxRows * rowPx
        val topPx = minOf(anchorBottomPx + gapPx, maxHeightPx - panelHeightPx - edgePx)
            .coerceAtLeast(edgePx)

        // 外部点击关闭；面板自身吞掉点击，避免误关
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
        ) {
            Column(
                modifier = Modifier
                    .offset { IntOffset(0, topPx.toInt()) }
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp)
                    .shadow(
                        elevation = 18.dp,
                        shape = RoundedCornerShape(18.dp),
                        ambientColor = AppColor.Ink.copy(alpha = 0.12f),
                        spotColor = AppColor.Ink.copy(alpha = 0.22f)
                    )
                    .clip(RoundedCornerShape(18.dp))
                    .background(AppColor.Card)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .padding(vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .padding(start = 14.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("选择储位（可多选）", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = AppColor.TextPrimary)
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "关闭",
                        fontSize = 12.sp,
                        color = AppColor.TextTertiary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(onClick = onDismiss)
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(start = 14.dp, end = 14.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    zones.forEach { z ->
                        Chip(text = z, selected = zone == z, onClick = { zone = z })
                    }
                }

                // 行数自适应：候选少时不留空行；候选多时内部滚动，且不做任何条数截断
                val visibleRows = filtered.size.coerceIn(1, maxRows)
                if (filtered.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(rowHeight),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text(
                            text = "该区段暂无储位，可手动输入",
                            fontSize = 12.sp,
                            color = AppColor.TextTertiary,
                            modifier = Modifier.padding(horizontal = 14.dp)
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(rowHeight * visibleRows)
                    ) {
                        items(filtered, key = { it.code }) { loc ->
                            val on = loc.code in picked
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(rowHeight)
                                    .clickable {
                                        // 切换：已选则移除，未选则追加（弹窗保持打开，可连续选多个）
                                        onPick(
                                            if (on) Locations.remove(selected, loc.code)
                                            else Locations.append(selected, loc.code)
                                        )
                                    }
                                    .padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(modifier = Modifier.width(14.dp)) {
                                    if (on) Text("✓", fontSize = 11.sp, color = AppColor.Ink)
                                }
                                Text("📍", fontSize = 11.sp)
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = loc.code,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AppColor.LocationAmber,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "已存 ${loc.itemCount} 种物料",
                                    fontSize = 11.sp,
                                    color = AppColor.TextTertiary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (!manual) {
                        Text(
                            text = "＋ 手动输入新储位",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = AppColor.Ink,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable { manual = true }
                                .padding(horizontal = 2.dp, vertical = 8.dp)
                        )
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(50))
                                    .background(AppColor.SearchFieldBg)
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                BasicTextField(
                                    value = manualText,
                                    onValueChange = { manualText = it },
                                    singleLine = true,
                                    textStyle = TextStyle(fontSize = 13.sp, color = AppColor.TextPrimary),
                                    cursorBrush = SolidColor(AppColor.Ink),
                                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                                    decorationBox = { inner ->
                                        Box(contentAlignment = Alignment.CenterStart) {
                                            if (manualText.isEmpty()) {
                                                Text("输入新储位", fontSize = 13.sp, color = AppColor.TextTertiary)
                                            }
                                            inner()
                                        }
                                    }
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "确定",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AppColor.OnInk,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(AppColor.Ink)
                                    .clickable { if (manualText.isNotBlank()) { keyboard?.hide(); onPick(Locations.append(selected, manualText)); manualText = "" } }
                                    .padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 底部胶囊操作区：一枚白色胶囊内并排「取消 / 保存」。 */
@Composable
private fun BottomCapsule(onCancel: () -> Unit, onSave: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .imePadding()
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(
                    elevation = 14.dp,
                    shape = RoundedCornerShape(30.dp),
                    ambientColor = AppColor.Ink.copy(alpha = 0.12f),
                    spotColor = AppColor.Ink.copy(alpha = 0.18f)
                )
                .clip(RoundedCornerShape(30.dp))
                .background(AppColor.Card)
                .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .clickable(onClick = onCancel),
                contentAlignment = Alignment.Center
            ) {
                Text("取消", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = AppColor.TextSecondary)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(AppColor.Ink)
                    .clickable(onClick = onSave),
                contentAlignment = Alignment.Center
            ) {
                Text("保存", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = AppColor.OnInk)
            }
        }
    }
}

/** 白色分组卡（iOS inset grouped 观感，无描边、靠圆角与浅底分层）。 */
@Composable
private fun GroupCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(AppColor.Card)
            .padding(vertical = 4.dp),
        content = content
    )
}

/** 0.5dp 细分隔线，左侧留出标签宽度。 */
@Composable
private fun Hairline() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp)
            .height(0.5.dp)
            .background(AppColor.Separator)
    )
}

/**
 * 一行输入：左标签（固定宽度，保证各行输入起点对齐）+ 无边框输入区 + 可选提示。
 * 未输入时显示 placeholder，输入后 placeholder 消失（等价 Material 的 placeholder 行为）。
 */
@Composable
private fun FieldRow(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String = "",
    required: Boolean = false,
    hint: String? = null,
    singleLine: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
    minHeight: Dp = 52.dp
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = minHeight)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(modifier = Modifier.width(72.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, fontSize = 15.sp, color = AppColor.TextSecondary)
            if (required) {
                Text(" *", fontSize = 15.sp, color = AppColor.GlowRed)
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = singleLine,
                minLines = if (singleLine) 1 else 2,
                textStyle = TextStyle(fontSize = 16.sp, color = AppColor.TextPrimary),
                cursorBrush = SolidColor(AppColor.Ink),
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                modifier = Modifier.fillMaxWidth(),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty() && placeholder.isNotEmpty()) {
                            Text(placeholder, fontSize = 16.sp, color = AppColor.TextTertiary)
                        }
                        inner()
                    }
                }
            )
            if (hint != null) {
                Text(
                    text = hint,
                    fontSize = 11.sp,
                    color = AppColor.TextTertiary,
                    modifier = Modifier.padding(top = 3.dp)
                )
            }
        }
    }
}

/** 同编码冲突：覆盖 / 合并 / 取消。 */
@Composable
fun DuplicateDialog(vm: AppViewModel) {
    val code = vm.conflictCode ?: return
    AlertDialog(
        onDismissRequest = vm::dismissConflict,
        title = { Text("编码重复：$code") },
        text = {
            Text(
                "覆盖更新：整条用新值替换（含空值）。\n" +
                    "合并：仅用非空新值填充空字段，储位冲突以新储位为准。\n" +
                    "（仅编码判重，名称重复不算冲突）",
                fontSize = 13.sp
            )
        },
        confirmButton = {
            TextButton(onClick = { vm.submitForm(ConflictMode.OVERWRITE) }) { Text("覆盖更新") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { vm.submitForm(ConflictMode.MERGE) }) { Text("合并") }
                Spacer(Modifier.width(4.dp))
                TextButton(onClick = vm::dismissConflict) { Text("取消") }
            }
        }
    )
}
