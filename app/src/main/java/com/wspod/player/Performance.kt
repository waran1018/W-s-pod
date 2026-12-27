package com.wspod.player

import android.app.Activity
import androidx.compose.runtime.staticCompositionLocalOf

/** 界面渲染策略：只影响视觉效果与刷新节奏，不改变播放、歌词、搜索、歌单等功能。 */
data class RenderPolicy(
    val lowPerformance: Boolean = false,
    val foreground: Boolean = true,
    val frameRateCap: Int = 0
) {
    /** 低性能、后台或 60fps 以下的明确限帧：停掉跑马灯/过渡等装饰性连续动画。 */
    val allowDecorativeMotion: Boolean
        get() = foreground && !lowPerformance && (frameRateCap <= 0 || frameRateCap >= 60)
}

val LocalRenderPolicy = staticCompositionLocalOf { RenderPolicy() }

fun effectiveFrameRateCap(app: AppState): Int = when {
    app.frameRateCap > 0 -> app.frameRateCap
    app.lowPerformance -> 60
    else -> 0
}

fun applyWindowFrameRate(activity: Activity, cap: Int) {
    try {
        val attrs = activity.window.attributes
        if (cap <= 0) {
            attrs.preferredRefreshRate = 0f
            attrs.preferredDisplayModeId = 0
        } else {
            @Suppress("DEPRECATION")
            val modes = activity.windowManager.defaultDisplay.supportedModes
            val chosen = modes.filter { it.refreshRate <= cap + 0.5f }.maxByOrNull { it.refreshRate }
                ?: modes.minByOrNull { it.refreshRate }
            if (chosen != null) {
                attrs.preferredDisplayModeId = chosen.modeId
                attrs.preferredRefreshRate = chosen.refreshRate
            } else {
                attrs.preferredDisplayModeId = 0
                attrs.preferredRefreshRate = cap.toFloat()
            }
        }
        activity.window.attributes = attrs
    } catch (_: Exception) { }
}
