package io.github.ra1nify.luckyfuse.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Static typography shared by every theme instance; built once. */
private val typeWeight = FontWeight.Medium
private val typeTracking = 0.sp
private val typeBodyWeight = FontWeight.Normal
val AppTypography: Typography = Typography(
        headlineLarge = TextStyle(
            fontFamily    = FontFamily.Default,
            fontWeight    = typeWeight,
            fontSize      = 32.sp,
            lineHeight    = 40.sp,
            letterSpacing = typeTracking
        ),
        headlineSmall = TextStyle(
            fontFamily    = FontFamily.Default,
            fontWeight    = typeWeight,
            fontSize      = 24.sp,
            lineHeight    = 32.sp,
            letterSpacing = typeTracking
        ),
        titleLarge = TextStyle(
            fontFamily    = FontFamily.Default,
            fontWeight    = typeWeight,
            fontSize      = 22.sp,
            lineHeight    = 28.sp,
            letterSpacing = typeTracking
        ),
        titleMedium = TextStyle(
            fontFamily    = FontFamily.Default,
            fontWeight    = typeWeight,
            fontSize      = 16.sp,
            lineHeight    = 24.sp,
            letterSpacing = typeTracking
        ),
        bodyLarge = TextStyle(
            fontFamily    = FontFamily.Default,
            fontWeight    = typeBodyWeight,
            fontSize      = 16.sp,
            lineHeight    = 24.sp,
            letterSpacing = 0.5.sp
        ),
        labelMedium = TextStyle(
            fontFamily    = FontFamily.Default,
            fontWeight    = typeWeight,
            fontSize      = 12.sp,
            lineHeight    = 16.sp,
            letterSpacing = 0.5.sp
        )
    )
