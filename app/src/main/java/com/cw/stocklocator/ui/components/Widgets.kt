package com.cw.stocklocator.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cw.stocklocator.ui.theme.AppColor

/**
 * 顶部导航栏：标题行（标题 + 右侧动作图标）在其上，副标题独占一行占满宽度
 * （副标题要承载「MM/dd HH:mm 更新 · 共 N 条物料」，与图标同行会被挤成省略号）。
 */
@Composable
fun TopNavBar(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = AppColor.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = actions
            )
        }
        Text(
            text = subtitle,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            color = AppColor.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 1.dp, end = 8.dp)
        )
    }
}

/**
 * 顶栏文字按钮：不加胶囊包裹，仅文字 + 点击涟漪（触摸区靠 padding 撑到 38dp）。
 */
@Composable
fun BarTextAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = AppColor.Ink
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = color,
            maxLines = 1
        )
    }
}

/** 胶囊按钮（顶栏与空态复用）。 */
@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    filled: Boolean = true,
    enabled: Boolean = true,
    tint: Color = AppColor.Ink
) {
    val bg by animateColorAsState(
        targetValue = when {
            !enabled -> AppColor.Separator
            filled -> tint
            else -> tint.copy(alpha = 0.10f)
        },
        label = "pillBg"
    )
    val fg = when {
        !enabled -> AppColor.TextTertiary
        filled -> AppColor.OnInk
        else -> tint
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = fg, maxLines = 1)
    }
}

/**
 * 首页筛选胶囊：定高 24dp。
 * - 选中：`#1C1C1E` 实底 + 白字；未选中：白底 + 1dp 细边框 + 灰字。
 * - [count] 非空时追加计数，用更浅的字重与颜色（选中时白字降透明度）。
 */
@Composable
fun Chip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    count: Int? = null
) {
    val bg = if (selected) AppColor.ChipSelectedBg else AppColor.Card
    val borderColor = if (selected) AppColor.ChipSelectedBg else AppColor.ChipBorder
    val fg = if (selected) AppColor.OnInk else AppColor.TextSecondary
    Box(
        modifier = modifier
            .height(24.dp)
            .clip(RoundedCornerShape(50))
            .background(bg)
            .border(width = 1.dp, color = borderColor, shape = RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = buildAnnotatedString {
                append(text)
                if (count != null) {
                    withStyle(
                        SpanStyle(
                            fontWeight = FontWeight.Normal,
                            color = if (selected) AppColor.OnInk.copy(alpha = 0.7f) else AppColor.TextTertiary
                        )
                    ) {
                        append("  ")
                        append(count.toString())
                    }
                }
            },
            fontSize = 12.sp,
            lineHeight = 12.sp,
            fontWeight = FontWeight.Medium,
            color = fg,
            maxLines = 1,
            softWrap = false,
            style = androidx.compose.ui.text.TextStyle(
                platformStyle = PlatformTextStyle(includeFontPadding = false)
            )
        )
    }
}
