package com.cw.stocklocator.ui.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cw.stocklocator.data.db.MaterialEntity
import com.cw.stocklocator.ui.theme.AppColor
import com.cw.stocklocator.util.Highlight
import com.cw.stocklocator.util.StockParser
import kotlin.math.roundToInt

/** 命中的 token 套荧光黄底；未命中则原样返回。 */
fun highlighted(text: String, tokens: List<String>): AnnotatedString {
    val ranges = Highlight.ranges(text, tokens)
    if (ranges.isEmpty()) return AnnotatedString(text)
    return buildAnnotatedString {
        append(text)
        for (r in ranges) {
            addStyle(SpanStyle(background = AppColor.HighlightYellow), r.first, r.last + 1)
        }
    }
}

/** 卡片圆角；右侧角弧按此半径贴着圆角描。 */
private val CardCorner = 16.dp

/** 卡片高度 98dp；与列表 18dp 间距合成 116dp 节距。 */
private val CardHeight = 98.dp

/**
 * 物料卡片（3 行 / 98dp）：
 * 1. 编码 ←→ 「自建」+ 库存徽章
 * 2. 名称 · 规格（单行省略）
 * 3. 储位胶囊（灰=有储位，红=未上架）←→ 编辑 / 删除
 *
 * 点卡片直接进「编辑物料」页；长按复制编码；长按储位胶囊复制储位。
 * 右侧两角露 #FF3B30 角弧（只在圆角处出现，模仿背衬微露的描边）。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MaterialCard(
    item: MaterialEntity,
    tokens: List<String>,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onCopyCode: () -> Unit,
    onCopyLocation: () -> Unit,
    modifier: Modifier = Modifier
) {
    val zero = StockParser.isZero(item.stock, item.stockQty)
    val hasLocation = item.location.isNotBlank()

    val title = remember(item.name, item.spec, tokens) {
        buildAnnotatedString {
            append(highlighted(item.name, tokens))
            if (item.spec.isNotBlank()) {
                withStyle(SpanStyle(color = AppColor.TextSecondary)) {
                    if (item.name.isNotBlank()) append(" · ")
                    append(highlighted(item.spec, tokens))
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(CardHeight)
            .drawBehind { drawCornerAccents() }
            .clip(RoundedCornerShape(CardCorner))
            .background(AppColor.Card)
            .combinedClickable(onClick = onOpen, onLongClick = onCopyCode)
            .padding(start = 16.dp, end = 16.dp, top = 11.dp, bottom = 11.dp)
    ) {
        // 第 1 行：编码 ←→ 自建 / 库存徽章
        Row(
            modifier = Modifier.fillMaxWidth().height(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = highlighted(item.code, tokens),
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = AppColor.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (item.isSelfBuilt) {
                MiniPill("自建", AppColor.SelfBuiltBlueBg, AppColor.SelfBuiltBlue)
            }
            if (item.stock.isNotBlank()) {
                if (item.isSelfBuilt) Spacer(Modifier.width(5.dp))
                MiniPill(
                    text = item.stock,
                    bg = if (zero) AppColor.DangerRed.copy(alpha = 0.12f) else AppColor.SearchFieldBg,
                    fg = if (zero) AppColor.DangerRed else AppColor.TextPrimary
                )
            }
        }

        Spacer(Modifier.height(5.dp))

        // 第 2 行：名称 · 规格
        Text(
            text = title,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = AppColor.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().height(19.dp)
        )

        Spacer(Modifier.height(8.dp))

        // 第 3 行：储位胶囊 ←→ 编辑 / 删除
        Row(
            modifier = Modifier.fillMaxWidth().height(24.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .height(24.dp)
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (hasLocation) AppColor.LocationNeutralBg else AppColor.LocationAlertBg
                    )
                    // 点胶囊不进编辑页（与整卡点击区分），长按复制储位
                    .combinedClickable(onClick = {}, onLongClick = onCopyLocation)
                    .padding(horizontal = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("📍", fontSize = 11.sp, lineHeight = 12.sp)
                    Spacer(Modifier.width(3.dp))
                    Text(
                        text = item.location.ifBlank { "未上架" },
                        style = PillTextStyle.copy(
                            color = if (hasLocation) AppColor.LocationNeutralText else AppColor.LocationAlertText
                        ),
                        maxLines = 1,
                        softWrap = false,
                        // 多储位（A01L 2-1,B13 6-4）会很长：宽度封顶后省略，不再挤压右侧「编辑/删除」
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 168.dp)
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            CardTextAction("编辑", AppColor.TextSecondary, onEdit)
            Spacer(Modifier.width(12.dp))
            CardTextAction("删除", AppColor.DangerRed, onDelete)
        }
    }
}

/** 右上、右下两角的红色角弧：描边外沿贴住卡片圆角，只露出约 2dp。 */
private fun DrawScope.drawCornerAccents() {
    val stroke = 2.dp.toPx()
    val radius = CardCorner.toPx()
    val pathRadius = radius + stroke / 2f
    val diameter = pathRadius * 2f
    drawArc(
        color = AppColor.CornerAccent,
        startAngle = 270f,
        sweepAngle = 90f,
        useCenter = false,
        topLeft = Offset(size.width - radius - pathRadius, radius - pathRadius),
        size = Size(diameter, diameter),
        style = Stroke(width = stroke, cap = StrokeCap.Round)
    )
    drawArc(
        color = AppColor.CornerAccent,
        startAngle = 0f,
        sweepAngle = 90f,
        useCenter = false,
        topLeft = Offset(size.width - radius - pathRadius, size.height - radius - pathRadius),
        size = Size(diameter, diameter),
        style = Stroke(width = stroke, cap = StrokeCap.Round)
    )
}

/** 胶囊内文字统一风格：行高与字号贴合、关掉字体附加行距，内容才会在胶囊里真正居中。 */
private val PillTextStyle = TextStyle(
    fontSize = 12.sp,
    lineHeight = 14.sp,
    fontWeight = FontWeight.SemiBold,
    platformStyle = PlatformTextStyle(includeFontPadding = false)
)

/** 小胶囊（自建 / 库存）：定高 20dp，内容双向居中。 */
@Composable
private fun MiniPill(text: String, bg: Color, fg: Color) {
    Box(
        modifier = Modifier
            .height(20.dp)
            .clip(RoundedCornerShape(50))
            .background(bg)
            .padding(horizontal = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = PillTextStyle.copy(color = fg),
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun CardTextAction(text: String, color: Color, onClick: () -> Unit) {
    Text(
        text = text,
        style = TextStyle(
            fontSize = 13.sp,
            lineHeight = 15.sp,
            fontWeight = FontWeight.Medium,
            color = color,
            platformStyle = PlatformTextStyle(includeFontPadding = false)
        ),
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}

/**
 * 左滑露出「编辑 / 删除」（自研水平拖拽，避免依赖实验性 anchoredDraggable）。
 */
@Composable
fun SwipeActionsBox(
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    resetKey: Any? = Unit,
    content: @Composable () -> Unit
) {
    val actionWidth = 144.dp
    val actionPx = with(androidx.compose.ui.platform.LocalDensity.current) { actionWidth.toPx() }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var open by remember { mutableStateOf(false) }
    // 滑出状态是卡片自己的局部 UI 状态：进「编辑物料」页时首页列表仍在组合里（编辑页是覆盖层），
    // LazyColumn 又按 item.id 复用同一份组合，所以返回后 open 还留着。这里用 resetKey 显式复位。
    LaunchedEffect(resetKey) {
        open = false
        offsetX = 0f
    }
    val animated by animateFloatAsState(targetValue = if (open) -actionPx else offsetX, label = "swipe")

    Box(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .matchParentSize()
                .padding(start = 0.dp),
            horizontalArrangement = Arrangement.End
        ) {
            SwipeAction(Icons.Filled.Edit, "编辑", AppColor.TextSecondary, Modifier.width(72.dp).fillMaxHeight(), onEdit)
            SwipeAction(Icons.Filled.Delete, "删除", AppColor.DangerRed, Modifier.width(72.dp).fillMaxHeight()) {
                open = false
                offsetX = 0f
                onDelete()
            }
        }
        Box(
            modifier = Modifier
                .offset { IntOffset(animated.roundToInt(), 0) }
                .pointerInput(actionPx) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            open = offsetX < -actionPx / 2f
                            if (!open) offsetX = 0f
                        },
                        onDragCancel = {
                            open = offsetX < -actionPx / 2f
                            if (!open) offsetX = 0f
                        }
                    ) { change, drag ->
                        change.consume()
                        offsetX = (offsetX + drag).coerceIn(-actionPx, 0f)
                    }
                }
        ) {
            content()
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SwipeAction(
    icon: ImageVector,
    label: String,
    color: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .padding(vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(color)
            .combinedClickable(onClick = onClick, onLongClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(17.dp))
        Spacer(Modifier.height(3.dp))
        Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}
