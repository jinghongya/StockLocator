package com.cw.stocklocator.ui.importsheet

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cw.stocklocator.data.repo.ImportClearMode
import com.cw.stocklocator.importexport.ColumnField
import com.cw.stocklocator.importexport.HeaderMapper
import com.cw.stocklocator.ui.AppViewModel
import com.cw.stocklocator.ui.ImportStage
import com.cw.stocklocator.ui.components.Chip
import com.cw.stocklocator.ui.components.PillButton
import com.cw.stocklocator.ui.theme.AppColor

/** 导入流程：表头确认 → 清空模式 → 进度 → 结果摘要（PRD M4）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportSheet(vm: AppViewModel) {
    val state = vm.importState
    ModalBottomSheet(onDismissRequest = vm::closeImport) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 620.dp)
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp)
        ) {
            Text(
                text = when (state.stage) {
                    ImportStage.DONE -> "导入完成"
                    ImportStage.RUNNING -> "正在导入…"
                    else -> "导入 Excel / CSV"
                },
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = AppColor.TextPrimary
            )
            if (state.fileName.isNotEmpty()) {
                Spacer(Modifier.height(3.dp))
                Text(state.fileName, fontSize = 12.sp, color = AppColor.TextSecondary)
            }
            Spacer(Modifier.height(14.dp))

            when (state.stage) {
                ImportStage.DONE -> DoneBlock(vm)
                ImportStage.RUNNING -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.size(10.dp))
                        Text("正在写入并重建检索索引…", fontSize = 13.sp, color = AppColor.TextSecondary)
                    }
                }
                else -> ReadyBlock(vm)
            }

            if (state.error != null) {
                Spacer(Modifier.height(10.dp))
                Text(state.error, fontSize = 13.sp, color = AppColor.DangerRed)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReadyBlock(vm: AppViewModel) {
    val state = vm.importState
    val table = state.table
    if (table == null) {
        Text("文件解析中…", fontSize = 13.sp, color = AppColor.TextSecondary)
        return
    }
    Text(
        text = "共 ${table.rowCount} 行 · ${table.columnCount()} 列",
        fontSize = 12.sp,
        color = AppColor.TextSecondary
    )
    Spacer(Modifier.height(10.dp))
    Text("列映射", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = AppColor.TextPrimary)
    Spacer(Modifier.height(4.dp))
    Text(
        text = HeaderMapper.describe(state.mapping, state.headers),
        fontSize = 12.sp,
        color = AppColor.TextSecondary
    )

    if (state.manualMapping) {
        Spacer(Modifier.height(8.dp))
        Text(
            text = "未能自动识别必填列（仅「编码」），请手动指定：",
            fontSize = 12.sp,
            color = AppColor.DangerRed
        )
        // 必填列由 ColumnField.required 驱动：现在只有「编码」，名称/储位等都可缺列
        for (field in ColumnField.required) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = field.label + if (state.mapping[field] == null) "（必填，未选择）" else "",
                fontSize = 12.sp,
                color = AppColor.TextPrimary
            )
            Spacer(Modifier.height(4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip(
                    text = "未选择",
                    selected = state.mapping[field] == null,
                    onClick = { vm.setMapping(field, -1) }
                )
                state.headers.take(10).forEachIndexed { index, header ->
                    val label = header.ifBlank { "第${index + 1}列" }
                    Chip(
                        text = label,
                        selected = state.mapping[field] == index,
                        onClick = { vm.setMapping(field, index) }
                    )
                }
            }
        }
    }

    Spacer(Modifier.height(16.dp))
    Text("导入模式", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = AppColor.TextPrimary)
    Spacer(Modifier.height(6.dp))
    ClearModeRow(
        selected = state.clearMode == ImportClearMode.KEEP_SELF_BUILT,
        title = "A 保留自建（推荐）",
        desc = "只替换 Excel 数据；同编码的自建物料升级为正式数据（去掉「自建」标）",
        onClick = { vm.setClearMode(ImportClearMode.KEEP_SELF_BUILT) }
    )
    Spacer(Modifier.height(6.dp))
    ClearModeRow(
        selected = state.clearMode == ImportClearMode.CLEAR_ALL,
        title = "B 全量清空重导",
        desc = "清空库内全部物料（含自建）后重新导入",
        onClick = { vm.setClearMode(ImportClearMode.CLEAR_ALL) }
    )

    Spacer(Modifier.height(18.dp))
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PillButton(
            text = "取消",
            onClick = vm::closeImport,
            filled = false,
            modifier = Modifier.weight(1f)
        )
        PillButton(
            text = "开始导入",
            onClick = vm::runImport,
            enabled = HeaderMapper.missingRequired(state.mapping).isEmpty(),
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun ClearModeRow(selected: Boolean, title: String, desc: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) AppColor.Ink.copy(alpha = 0.08f) else AppColor.SearchFieldBg.copy(alpha = 0.4f))
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(16.dp)
                .clip(CircleShape)
                .background(if (selected) AppColor.Ink else AppColor.Card),
            contentAlignment = Alignment.Center
        ) {
            if (selected) Text("✓", fontSize = 10.sp, color = AppColor.Card)
        }
        Spacer(Modifier.size(8.dp))
        Column {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = AppColor.TextPrimary)
            Text(desc, fontSize = 11.sp, color = AppColor.TextSecondary)
        }
    }
}

@Composable
private fun DoneBlock(vm: AppViewModel) {
    val summary = vm.importState.summary
    if (summary == null) {
        Text("已完成", fontSize = 13.sp)
        return
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(AppColor.SuccessGreen.copy(alpha = 0.10f))
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("✅", fontSize = 16.sp)
            Spacer(Modifier.size(8.dp))
            Text(
                text = "写入 ${summary.inserted} 条" +
                    if (summary.upgraded > 0) " · 自建升级 ${summary.upgraded} 条" else "",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = AppColor.TextPrimary
            )
        }
        Spacer(Modifier.height(6.dp))
        Text("文件行数 ${summary.totalRows}", fontSize = 12.sp, color = AppColor.TextSecondary)
        if (summary.skippedEmptyCode > 0) {
            Text("跳过空编码 ${summary.skippedEmptyCode} 行", fontSize = 12.sp, color = AppColor.DangerRed)
        }
        if (summary.duplicatesInFile > 0) {
            Text("文件内重复编码 ${summary.duplicatesInFile} 行（保留最后一条）", fontSize = 12.sp, color = AppColor.LocationAmber)
        }
        Text("耗时 ${summary.elapsedMs} ms", fontSize = 12.sp, color = AppColor.TextSecondary)
    }
    Spacer(Modifier.height(16.dp))
    PillButton(text = "完成", onClick = vm::closeImport, modifier = Modifier.fillMaxWidth())
}
