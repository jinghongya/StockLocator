package com.cw.stocklocator.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cw.stocklocator.data.prefs.AppSettings
import com.cw.stocklocator.data.prefs.OcrMode
import com.cw.stocklocator.ui.AppViewModel
import com.cw.stocklocator.ui.components.BarTextAction
import com.cw.stocklocator.ui.components.Chip
import com.cw.stocklocator.ui.components.PillButton
import com.cw.stocklocator.ui.theme.AppColor

/**
 * 设置页（PRD M5）：识标模式 / 云端 DeepSeek / 交互偏好 / 导入导出 / 关于。
 *
 * 布局口径：iOS 分组卡 —— 小字段名 + 白色圆角卡（卡内 0.5dp 细分隔线），
 * 行高收到 44~46dp、段间距收到 14dp，保证 360×802dp 下整页一屏放完（不依赖滚动）。
 * 外层仍保留 verticalScroll 仅作矮屏兜底，本机 802dp 高度下不会真的滚动。
 */
@Composable
fun SettingsScreen(
    vm: AppViewModel,
    settings: AppSettings,
    totalMaterials: Int,
    onImport: () -> Unit,
    onExport: () -> Unit,
    onExportAll: () -> Unit,
    onClose: () -> Unit
) {
    var key by remember { mutableStateOf(settings.geminiKey) }
    var baseUrl by remember { mutableStateOf(settings.geminiBaseUrl) }
    BackHandler(enabled = true, onBack = onClose)

    val context = LocalContext.current
    val versionName = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty()
    }

    Surface(modifier = Modifier.fillMaxSize(), color = AppColor.Background) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
            // 顶部操作栏：返回 / 标题
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(AppColor.Background)
                    .padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BarTextAction(text = "返回", onClick = onClose, color = AppColor.TextSecondary)
                Spacer(Modifier.weight(1f))
                Text(
                    text = "设置",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppColor.TextPrimary
                )
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.width(56.dp))
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 10.dp)
            ) {
                // ── 识标模式 ──
                SectionLabel("识标模式")
                SettingsCard {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(5.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(AppColor.Background)
                            .padding(horizontal = 6.dp, vertical = 5.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Chip(
                                text = "端侧离线 OCR",
                                selected = settings.ocrMode == OcrMode.MLKIT,
                                onClick = { vm.setOcrMode(OcrMode.MLKIT) }
                            )
                            Chip(
                                text = "✨ 云端 DeepSeek",
                                selected = settings.ocrMode == OcrMode.GEMINI,
                                onClick = { vm.setOcrMode(OcrMode.GEMINI) }
                            )
                        }
                    }
                }

                // ── 云端 DeepSeek（OpenAI 兼容）──
                SectionLabel("云端 DeepSeek 识别")
                SettingsCard {
                    FieldRow(
                        label = "API Key",
                        value = key,
                        onValueChange = { key = it },
                        placeholder = "sk-…",
                        password = true
                    )
                    Hairline()
                    FieldRow(
                        label = "Base URL",
                        value = baseUrl,
                        onValueChange = { baseUrl = it },
                        placeholder = "https://…"
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PillButton(
                        text = "保存",
                        onClick = {
                            vm.setGeminiKey(key.trim())
                            vm.setGeminiBaseUrl(baseUrl.trim())
                            vm.showToast("已保存")
                        }
                    )
                    PillButton(
                        text = "测试连通性",
                        onClick = {
                            vm.setGeminiKey(key.trim())
                            vm.setGeminiBaseUrl(baseUrl.trim())
                            vm.testGemini(key.trim(), baseUrl.trim())
                        },
                        filled = false,
                        enabled = key.isNotBlank()
                    )
                }
                HintText("Key 留空 = 只用本地离线识别（选了云端也会自动回落到本地）；填入的 Key 以 Android Keystore 加密落盘，调用失败同样自动降级。")

                // ── 交互 ──
                SectionLabel("交互")
                SettingsCard {
                    ToggleRow(
                        title = "启动自动聚焦搜索框",
                        desc = "打开 App 即弹键盘，减少一次点击",
                        checked = settings.autoFocusKeyboard,
                        onCheckedChange = { vm.setAutoFocusKeyboard(it) }
                    )
                    Hairline()
                    ToggleRow(
                        title = "触觉反馈",
                        desc = "长按复制、删除确认时轻微震动",
                        checked = settings.haptics,
                        onCheckedChange = { vm.setHaptics(it) }
                    )
                }

                // ── 数据 ──
                SectionLabel("数据")
                SettingsCard {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PillButton(
                            text = "导入 Excel / CSV",
                            onClick = onImport,
                            modifier = Modifier.fillMaxWidth()
                        )
                        PillButton(
                            text = "导出全部物料",
                            onClick = onExportAll,
                            modifier = Modifier.fillMaxWidth(),
                            filled = false
                        )
                        PillButton(
                            text = "导出自建物料",
                            onClick = onExport,
                            modifier = Modifier.fillMaxWidth(),
                            filled = false
                        )
                    }
                }
                HintText("导出为 .xlsx（编码 / 名称 / 规格 / 储位 / 库存 / 备注 / 来源 / 更新时间），含自建物料，可直接在 Excel、WPS 编辑。")
                HintText("支持微信「用其他应用打开 → 仓位速查」直接进入导入流程。")

                // ── 关于 ──
                SectionLabel("关于")
                Text(
                    text = "仓位速查 $versionName · 离线优先 · 数据仅存本机数据库",
                    fontSize = 12.sp,
                    color = AppColor.TextSecondary
                )
            }
        }
    }
}

/** 分组小标题：11sp 次要色，上间距 10dp、下间距 6dp。 */
@Composable
private fun SectionLabel(text: String) {
    Spacer(Modifier.height(10.dp))
    Text(
        text = text,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        color = AppColor.TextSecondary
    )
    Spacer(Modifier.height(6.dp))
}

/** 白色圆角分组卡：卡内各行自带左右 16dp 内边距，行间用 [Hairline] 分隔。 */
@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(AppColor.Card),
        content = content
    )
}

/** 0.5dp 细分隔线，左侧留 16dp 与行首文字对齐。 */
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

/** 单行「标签 + 输入」：行高 46dp，标签固定 88dp 让两个输入框左对齐。 */
@Composable
private fun FieldRow(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    password: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 46.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = AppColor.TextSecondary,
            modifier = Modifier.width(88.dp)
        )
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(fontSize = 13.sp, color = AppColor.TextPrimary),
            cursorBrush = SolidColor(AppColor.Ink),
            visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        Text(placeholder, fontSize = 13.sp, color = AppColor.TextTertiary)
                    }
                    inner()
                }
            }
        )
    }
}

/** 单行开关：标题 + 说明 + 右侧 Switch，垂直内边距 8dp。 */
@Composable
private fun ToggleRow(
    title: String,
    desc: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 13.sp, color = AppColor.TextPrimary)
            Text(desc, fontSize = 11.sp, color = AppColor.TextSecondary)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/** 分组下的补充说明：11sp 三级色，段后留 2dp。 */
@Composable
private fun HintText(text: String) {
    Text(
        text = text,
        fontSize = 11.sp,
        color = AppColor.TextTertiary,
        modifier = Modifier.padding(top = 4.dp)
    )
}
