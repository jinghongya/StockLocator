package com.cw.stocklocator.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val LightColors = lightColorScheme(
    primary = AppColor.Ink,
    onPrimary = AppColor.OnInk,
    secondary = AppColor.LocationAmber,
    onSecondary = AppColor.Card,
    background = AppColor.Background,
    onBackground = AppColor.TextPrimary,
    surface = AppColor.Card,
    onSurface = AppColor.TextPrimary,
    surfaceVariant = AppColor.SearchFieldBg,
    onSurfaceVariant = AppColor.TextSecondary,
    error = AppColor.DangerRed,
    onError = AppColor.Card,
    outline = AppColor.Separator
)

/** 仅 Light 主题：不跟随系统深色（PRD：只保留 Light 色板）。 */
@Composable
fun StockLocatorTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColors,
        typography = AppTypography,
        content = content
    )
}
