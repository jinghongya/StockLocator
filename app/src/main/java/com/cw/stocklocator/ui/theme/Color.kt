package com.cw.stocklocator.ui.theme

import androidx.compose.ui.graphics.Color

/** PRD §3 色板（Light Mode 唯一色板） */
object AppColor {
    val Background = Color(0xFFF2F2F7)
    val Card = Color(0xFFFFFFFF)
    val PrimaryBlue = Color(0xFF007AFF)
    val Ink = Color(0xFF000000)              // 品牌交互主色：黑（主按钮 / 光标 / 确认操作）
    val OnInk = Color(0xFFFFFFFF)            // 黑底上的白字
    val GlowRed = Color(0xFFFF3B30)          // 卡片描边 / 背面透红光
    val LocationAmber = Color(0xFFFF9500)
    val LocationAmberBg = Color(0x1FFF9500)   // 12% 透明底
    // 首页卡片右下储位胶囊：有储位=中性灰，未上架=红（首页唯一用红的业务状态）
    val LocationNeutralBg = Color(0xFFEFEFF4)
    val LocationNeutralText = Color(0xFF3A3A3C)
    val LocationAlertBg = Color(0xFFFFE9E9)
    val LocationAlertText = Color(0xFFD93A3A)
    // 卡片右侧两角露出的红色角弧
    val CornerAccent = Color(0xFFFF3B30)
    // 首页筛选胶囊：选中态 = #1C1C1E 底 + 白字；未选中 = 白底 + 细边框
    val ChipSelectedBg = Color(0xFF1C1C1E)
    val ChipBorder = Color(0x1A000000)
    val HighlightYellow = Color(0xFFFEF08A)
    val SuccessGreen = Color(0xFF34C759)
    val DangerRed = Color(0xFFFF3B30)
    val SelfBuiltBlue = Color(0xFF32ADE6)
    val SelfBuiltBlueBg = Color(0x1F32ADE6)

    val TextPrimary = Color(0xFF1C1C1E)
    val TextSecondary = Color(0xFF8E8E93)
    val TextTertiary = Color(0xFFAEAEB2)
    val SearchFieldBg = Color(0xFFE5E5EA)
    val Separator = Color(0x14000000)
    val Backdrop = Color(0x66000000)
}
