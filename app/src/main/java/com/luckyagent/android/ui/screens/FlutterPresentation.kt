package com.luckyagent.android.ui.screens

import androidx.compose.runtime.staticCompositionLocalOf
import com.luckyagent.android.data.settings.ClientSettings

internal data class FlutterPresentation(
    val fontScale: Float,
    val fontFamily: String,
    val chromeOpacity: Int,
    val drawerOpacity: Int,
    val cardOpacity: Int,
    val wallpaper: Boolean,
) {
    fun snapshot(): Map<String, Any> = mapOf(
        "fontScale" to fontScale.toDouble(),
        "fontFamily" to fontFamily,
        "chromeOpacity" to chromeOpacity,
        "drawerOpacity" to drawerOpacity,
        "cardOpacity" to cardOpacity,
        "wallpaper" to wallpaper,
    )
}

internal val LocalFlutterPresentation = staticCompositionLocalOf<FlutterPresentation?> { null }

internal fun ClientSettings.flutterPresentation(hasWallpaper: Boolean) = FlutterPresentation(
    fontScale = fontScale,
    fontFamily = fontFamily,
    chromeOpacity = chromeOpacity,
    drawerOpacity = drawerOpacity,
    cardOpacity = cardOpacity,
    wallpaper = hasWallpaper,
)
