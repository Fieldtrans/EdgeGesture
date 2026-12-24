package com.example.edgegesture.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * EdgeGesture Material 3 Expressive theme.
 * Uses Android 12+ dynamic wallpaper colors when available, with a harmonized sage/teal fallback.
 */
private val LightColorScheme =
    lightColorScheme(
        primary = Color(0xFF146C43),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFB5F0CE),
        onPrimaryContainer = Color(0xFF002112),
        secondary = Color(0xFF4A635D),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFCBE8E0),
        onSecondaryContainer = Color(0xFF06201B),
        tertiary = Color(0xFF3E6374),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFC2E8FC),
        onTertiaryContainer = Color(0xFF001F2A),
        error = Color(0xFFBA1A1A),
        onError = Color.White,
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        background = Color(0xFFF6FBF6),
        onBackground = Color(0xFF171D19),
        surface = Color(0xFFF6FBF6),
        onSurface = Color(0xFF171D19),
        surfaceVariant = Color(0xFFDCE5DD),
        onSurfaceVariant = Color(0xFF404943),
        outline = Color(0xFF707972),
        outlineVariant = Color(0xFFC0C9C1),
        inverseSurface = Color(0xFF2C322E),
        inverseOnSurface = Color(0xFFEDF2EC),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF0F5F0),
        surfaceContainer = Color(0xFFEAEFEA),
        surfaceContainerHigh = Color(0xFFE4E9E4),
        surfaceContainerHighest = Color(0xFFDFE4DF),
    )

private val DarkColorScheme =
    darkColorScheme(
        primary = Color(0xFF7DD8A4),
        onPrimary = Color(0xFF003921),
        primaryContainer = Color(0xFF005232),
        onPrimaryContainer = Color(0xFF99F5BF),
        secondary = Color(0xFFB0CCC4),
        onSecondary = Color(0xFF1B352F),
        secondaryContainer = Color(0xFF334B45),
        onSecondaryContainer = Color(0xFFCBE8E0),
        tertiary = Color(0xFFA6CCDF),
        onTertiary = Color(0xFF093544),
        tertiaryContainer = Color(0xFF254B5B),
        onTertiaryContainer = Color(0xFFC2E8FC),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        background = Color(0xFF0F1511),
        onBackground = Color(0xFFDFE4DF),
        surface = Color(0xFF0F1511),
        onSurface = Color(0xFFDFE4DF),
        surfaceVariant = Color(0xFF404943),
        onSurfaceVariant = Color(0xFFC0C9C1),
        outline = Color(0xFF8A938C),
        outlineVariant = Color(0xFF404943),
        inverseSurface = Color(0xFFDFE4DF),
        inverseOnSurface = Color(0xFF2C322E),
        surfaceContainerLowest = Color(0xFF0A0F0C),
        surfaceContainerLow = Color(0xFF171D19),
        surfaceContainer = Color(0xFF1B211D),
        surfaceContainerHigh = Color(0xFF262B27),
        surfaceContainerHighest = Color(0xFF313632),
    )

private val AppTypography =
    Typography(
        displayLarge =
            TextStyle(
                fontWeight = FontWeight.Normal,
                fontSize = 57.sp,
                lineHeight = 64.sp,
                letterSpacing = (-0.25).sp,
            ),
        headlineLarge =
            TextStyle(
                fontWeight = FontWeight.SemiBold,
                fontSize = 32.sp,
                lineHeight = 40.sp,
                letterSpacing = (-0.25).sp,
            ),
        headlineMedium =
            TextStyle(
                fontWeight = FontWeight.SemiBold,
                fontSize = 28.sp,
                lineHeight = 36.sp,
                letterSpacing = (-0.2).sp,
            ),
        headlineSmall =
            TextStyle(
                fontWeight = FontWeight.SemiBold,
                fontSize = 24.sp,
                lineHeight = 32.sp,
            ),
        titleLarge =
            TextStyle(
                fontWeight = FontWeight.SemiBold,
                fontSize = 22.sp,
                lineHeight = 28.sp,
            ),
        titleMedium =
            TextStyle(
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                letterSpacing = 0.1.sp,
            ),
        titleSmall =
            TextStyle(
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                letterSpacing = 0.1.sp,
            ),
        bodyLarge =
            TextStyle(
                fontWeight = FontWeight.Normal,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                letterSpacing = 0.15.sp,
            ),
        bodyMedium =
            TextStyle(
                fontWeight = FontWeight.Normal,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                letterSpacing = 0.2.sp,
            ),
        bodySmall =
            TextStyle(
                fontWeight = FontWeight.Normal,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                letterSpacing = 0.3.sp,
            ),
        labelLarge =
            TextStyle(
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                letterSpacing = 0.1.sp,
            ),
        labelMedium =
            TextStyle(
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                letterSpacing = 0.4.sp,
            ),
        labelSmall =
            TextStyle(
                fontWeight = FontWeight.Medium,
                fontSize = 11.sp,
                lineHeight = 16.sp,
                letterSpacing = 0.4.sp,
            ),
    )

private val AppShapes =
    Shapes(
        extraSmall = RoundedCornerShape(4.dp),
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(20.dp),
        large = RoundedCornerShape(24.dp),
        extraLarge = RoundedCornerShape(28.dp),
    )

enum class AppColorScheme {
    Dynamic,
    FixedLight,
    FixedDark,
}

fun selectAppColorScheme(
    darkTheme: Boolean,
    dynamicColor: Boolean,
    sdkInt: Int,
): AppColorScheme {
    return when {
        dynamicColor && sdkInt >= Build.VERSION_CODES.S -> AppColorScheme.Dynamic
        darkTheme -> AppColorScheme.FixedDark
        else -> AppColorScheme.FixedLight
    }
}

@Composable
fun EdgeGestureTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme =
        when (selectAppColorScheme(darkTheme, dynamicColor, Build.VERSION.SDK_INT)) {
            AppColorScheme.Dynamic ->
                if (darkTheme) {
                    dynamicDarkColorScheme(context)
                } else {
                    dynamicLightColorScheme(context)
                }
            AppColorScheme.FixedDark -> DarkColorScheme
            AppColorScheme.FixedLight -> LightColorScheme
        }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content,
    )
}
