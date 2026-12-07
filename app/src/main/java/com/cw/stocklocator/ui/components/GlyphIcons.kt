package com.cw.stocklocator.ui.components

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import com.cw.stocklocator.ui.theme.AppColor

/**
 * 顶栏线性图标：material-icons-core 里没有「导入 / 导出」，
 * 这里用 24×24 视口的描边路径自绘（描边色会被 Icon 的 tint 覆盖，只借用其 alpha 蒙版）。
 */
private fun trayIcon(name: String, arrow: (androidx.compose.ui.graphics.vector.PathBuilder) -> Unit): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            // 托盘：开口朝上的方槽
            moveTo(4.5f, 14.5f)
            lineTo(4.5f, 19.5f)
            lineTo(19.5f, 19.5f)
            lineTo(19.5f, 14.5f)
            arrow(this)
        }
    }.build()

/** 导入：箭头向下落入托盘。 */
val ImportIcon: ImageVector by lazy {
    trayIcon("Import") { p ->
        p.moveTo(12f, 3.5f)
        p.lineTo(12f, 14f)
        p.moveTo(8.2f, 10.2f)
        p.lineTo(12f, 14f)
        p.lineTo(15.8f, 10.2f)
    }
}

/** 导出：箭头向上离开托盘。 */
val ExportIcon: ImageVector by lazy {
    trayIcon("Export") { p ->
        p.moveTo(12f, 14.5f)
        p.lineTo(12f, 3.5f)
        p.moveTo(8.2f, 7.3f)
        p.lineTo(12f, 3.5f)
        p.lineTo(15.8f, 7.3f)
    }
}

/** 顶栏图标按钮：无底色，20dp 线条图标 + 34dp 触摸区。 */
@Composable
fun TopIconButton(
    icon: ImageVector,
    description: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    IconButton(onClick = onClick, modifier = modifier.size(34.dp)) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = AppColor.TextSecondary,
            modifier = Modifier.size(20.dp)
        )
    }
}
