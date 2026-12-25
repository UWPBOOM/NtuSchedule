package com.example.ntuschedule.ui.theme

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import com.example.ntuschedule.ViewOptions
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.SideEffect
import androidx.core.view.WindowCompat
import androidx.activity.compose.LocalActivity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext

val LocalNight = staticCompositionLocalOf { false }

@Composable
fun NtuScheduleTheme(accent: Int, options: ViewOptions = ViewOptions(), content: @Composable () -> Unit) {
    val dark = when (options.night) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
    val view = LocalView.current
    val activity = LocalActivity.current
    SideEffect {
        activity?.window?.let { window ->
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    val seed = accents.getOrElse(accent) { accents.first() }
    val motion = if (options.reduceMotion) MotionScheme.standard() else MotionScheme.expressive()
    val scheme = if (Build.VERSION.SDK_INT >= 31 && accent == accents.size) {
        if (dark) dynamicDarkColorScheme(LocalContext.current) else dynamicLightColorScheme(LocalContext.current)
    } else if (dark) {
        fun tone(weight: Float) = lerp(Color(0xFF111114), seed.night, weight)
        darkColorScheme(
            primary = seed.night, onPrimary = lerp(seed.day, Color.Black, .55f),
            primaryContainer = lerp(seed.day, Color.Black, .29f), onPrimaryContainer = lerp(seed.night, Color.White, .45f),
            secondary = tone(.92f), secondaryContainer = tone(.25f), onSecondaryContainer = tone(1f),
            background = tone(.018f), surface = tone(.018f), surfaceDim = tone(.018f),
            surfaceContainerLowest = tone(0f), surfaceContainerLow = tone(.06f), surfaceContainer = tone(.09f),
            surfaceContainerHigh = tone(.13f), surfaceContainerHighest = tone(.18f),
            onSurface = Color(0xFFF0EFF7), onSurfaceVariant = Color(0xFFC5C4D0), outlineVariant = tone(.31f)
        )
    } else {
        fun tone(weight: Float) = lerp(Color.White, seed.day, weight)
        lightColorScheme(
            primary = seed.day, onPrimary = Color.White, primaryContainer = tone(.18f),
            onPrimaryContainer = lerp(seed.day, Color.Black, .41f), secondary = lerp(seed.day, Color(0xFF42424D), .48f),
            secondaryContainer = tone(.13f), onSecondaryContainer = lerp(seed.day, Color.Black, .28f),
            background = tone(.034f), surface = tone(.034f), surfaceBright = Color.White,
            surfaceContainerLowest = Color.White, surfaceContainerLow = tone(.053f), surfaceContainer = tone(.079f),
            surfaceContainerHigh = tone(.105f), surfaceContainerHighest = tone(.135f),
            onSurface = Color(0xFF1B1B25), onSurfaceVariant = Color(0xFF5C5C6C), outlineVariant = tone(.23f)
        )
    }
    @Composable fun changing(color: Color) = animateColorAsState(color, motion.defaultEffectsSpec()).value
    MaterialExpressiveTheme(
        colorScheme = scheme.copy(
            primary = changing(scheme.primary), primaryContainer = changing(scheme.primaryContainer),
            onPrimaryContainer = changing(scheme.onPrimaryContainer), surface = changing(scheme.surface),
            background = changing(scheme.background), secondaryContainer = changing(scheme.secondaryContainer),
            surfaceTint = changing(scheme.primary)
        ),
        motionScheme = motion
    ) { CompositionLocalProvider(LocalNight provides dark, content = content) }
}
