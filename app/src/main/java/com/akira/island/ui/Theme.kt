package com.akira.island.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Liquid-glass тема: глубокий индиго-фон, полупрозрачные стеклянные капсулы, белый текст. */
object Ui {
    val Bg = Color(0xFF14102E)
    val Card = Color(0x24FFFFFF)
    val IconBg = Color(0x2EFFFFFF)
    val Primary = Color(0xFFF9A8D4)
    val OnPrimary = Color(0xFF4A044E)
    val Text = Color.White
    val Sub = Color(0xBFFFFFFF)
    val Divider = Color(0x2EFFFFFF)
    val Nav = Color(0x24FFFFFF)
    val Pink = Color(0xFFFBDDF4)
    val Outline = Color(0x66FFFFFF)
    val GlassBorder = Color(0x59FFFFFF)
    val Dialog = Color(0xFF2B2358)
}

/** Цвета значков у пунктов настроек — как в «Настройках» iPhone: у каждой категории свой. */
object Tile {
    val Blue = Color(0xFF0A84FF)
    val Green = Color(0xFF34C759)
    val Orange = Color(0xFFFF9F0A)
    val Red = Color(0xFFFF453A)
    val Purple = Color(0xFFBF5AF2)
    val Pink = Color(0xFFFF2D78)
    val Teal = Color(0xFF30B0C7)
    val Indigo = Color(0xFF5E5CE6)
    val Yellow = Color(0xFFFFB800)
    val Gray = Color(0xFF8E8E93)
}

@Composable
fun IslandTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Color(0xFFEC4899),
            onPrimary = Color.White,
            secondary = Ui.Primary,
            background = Ui.Bg,
            onBackground = Color.White,
            surface = Ui.Dialog,
            onSurface = Color.White,
            surfaceVariant = Color(0xFF3A3170),
            onSurfaceVariant = Ui.Sub,
            surfaceContainerHigh = Ui.Dialog,
            outline = Color(0xFF8B84B8),
        ),
        typography = InterTypography,
        content = content,
    )
}
