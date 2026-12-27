package com.wspod.player

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

data class IpodColors(
    val screenTop: Color,
    val screenBottom: Color,
    val headerTop: Color,
    val headerBottom: Color,
    val headerLine: Color,
    val headerText: Color,
    val text: Color,
    val subText: Color,
    val mutedText: Color,
    val rowLine: Color,
    val chevron: Color,
    val check: Color,
    val selection: List<Color>,
    val wheelTop: Color,
    val wheelMid: Color,
    val wheelBottom: Color,
    val wheelEdge: Color,
    val centerTop: Color,
    val centerMid: Color,
    val centerBottom: Color,
    val wheelLabel: Color,
    val wheelLabelActive: Color,
    val wheelPress: Color,
    val frontTop: Color,
    val frontMid: Color,
    val frontBottom: Color,
    val deskCenter: Color,
    val deskEdge: Color,
    val deviceBorder: Color,
    val statusText: Color,
    val progressTrack: Color,
    val progressFill: List<Color>,
    val popupBg: Color,
    val popupText: Color
)

private fun palette(
    dark: Boolean,
    frontTop: Color,
    frontMid: Color,
    frontBottom: Color,
    border: Color,
    deskCenter: Color,
    deskEdge: Color,
    screenTop: Color,
    screenBottom: Color,
    headerTop: Color,
    headerBottom: Color,
    headerText: Color,
    textColor: Color,
    subTextColor: Color,
    mutedTextColor: Color,
    wheelTop: Color,
    wheelBottom: Color,
    wheelEdge: Color,
    centerTop: Color,
    centerMid: Color,
    centerBottom: Color,
    wheelLabel: Color,
    wheelLabelActive: Color,
    accent: Color
): IpodColors {
    val selectionTop = lerp(accent, Color.White, 0.34f)
    val selectionBottom = lerp(accent, Color.Black, 0.16f)
    val progressTop = lerp(accent, Color.White, 0.40f)
    val wheelMid = lerp(wheelTop, wheelBottom, 0.42f)
    val wheelPress = if (dark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.07f)
    val headerLine = if (dark) Color.Black.copy(alpha = 0.55f) else Color.Black.copy(alpha = 0.30f)
    val rowLine = border.copy(alpha = 0.30f)
    val progressTrack = wheelEdge.copy(alpha = 0.45f)
    return IpodColors(
        screenTop = screenTop,
        screenBottom = screenBottom,
        headerTop = headerTop,
        headerBottom = headerBottom,
        headerLine = headerLine,
        headerText = headerText,
        text = textColor,
        subText = subTextColor,
        mutedText = mutedTextColor,
        rowLine = rowLine,
        chevron = mutedTextColor,
        check = accent,
        selection = listOf(selectionTop, selectionBottom),
        wheelTop = wheelTop,
        wheelMid = wheelMid,
        wheelBottom = wheelBottom,
        wheelEdge = wheelEdge,
        centerTop = centerTop,
        centerMid = centerMid,
        centerBottom = centerBottom,
        wheelLabel = wheelLabel,
        wheelLabelActive = wheelLabelActive,
        wheelPress = wheelPress,
        frontTop = frontTop,
        frontMid = frontMid,
        frontBottom = frontBottom,
        deskCenter = deskCenter,
        deskEdge = deskEdge,
        deviceBorder = border,
        statusText = textColor,
        progressTrack = progressTrack,
        progressFill = listOf(progressTop, accent),
        popupBg = Color(0xCC1C1C1E),
        popupText = Color(0xFFF5F5F7)
    )
}

private val WhitePalette = palette(
    dark = false,
    frontTop = Color(0xFFFFFFFF), frontMid = Color(0xFFF2F2EF), frontBottom = Color(0xFFCECEC9),
    border = Color(0xFF75777C),
    deskCenter = Color(0xFFF3F4F6), deskEdge = Color(0xFFCBD0D6),
    screenTop = Color(0xFFFFFFFF), screenBottom = Color(0xFFE8E8E3),
    headerTop = Color(0xFFAFC0D3), headerBottom = Color(0xFF647892), headerText = Color.White,
    textColor = Color(0xFF1C1C1E), subTextColor = Color(0xFF5C5C61), mutedTextColor = Color(0xFF8A8A8E),
    wheelTop = Color(0xFFFFFFFF), wheelBottom = Color(0xFFC2C4CA), wheelEdge = Color(0xFF8B8D93),
    centerTop = Color(0xFFFFFFFF), centerMid = Color(0xFFECEDEF), centerBottom = Color(0xFFC4C6CB),
    wheelLabel = Color(0xFF64666B), wheelLabelActive = Color(0xFF1C1C1E),
    accent = Color(0xFF2F7FE8)
)

private val BlackPalette = palette(
    dark = true,
    frontTop = Color(0xFF47484D), frontMid = Color(0xFF26272A), frontBottom = Color(0xFF0C0C0E),
    border = Color(0xFF595A5F),
    deskCenter = Color(0xFF232427), deskEdge = Color(0xFF050506),
    screenTop = Color(0xFF242528), screenBottom = Color(0xFF0F0F11),
    headerTop = Color(0xFF48525F), headerBottom = Color(0xFF262E38), headerText = Color.White,
    textColor = Color(0xFFF2F2F7), subTextColor = Color(0xFFB8B8BE), mutedTextColor = Color(0xFF8E8E93),
    wheelTop = Color(0xFF7C7D83), wheelBottom = Color(0xFF242427), wheelEdge = Color(0xFF98999F),
    centerTop = Color(0xFF6A6B70), centerMid = Color(0xFF3F4044), centerBottom = Color(0xFF1D1E21),
    wheelLabel = Color(0xFFD8D8DC), wheelLabelActive = Color.White,
    accent = Color(0xFF4AA0FF)
)

private val MiniSilverPalette = palette(
    dark = false,
    frontTop = Color(0xFFF2F3F5), frontMid = Color(0xFFD3D5D9), frontBottom = Color(0xFFB0B3B8),
    border = Color(0xFF777A80),
    deskCenter = Color(0xFFEFF1F3), deskEdge = Color(0xFFCFD2D7),
    screenTop = Color(0xFFFAFBFC), screenBottom = Color(0xFFE2E4E7),
    headerTop = Color(0xFFADB5BF), headerBottom = Color(0xFF727C88), headerText = Color.White,
    textColor = Color(0xFF1C1C1E), subTextColor = Color(0xFF5C5F64), mutedTextColor = Color(0xFF8A8D92),
    wheelTop = Color(0xFFFFFFFF), wheelBottom = Color(0xFFBEC1C6), wheelEdge = Color(0xFF85888E),
    centerTop = Color(0xFFFFFFFF), centerMid = Color(0xFFE9EAEC), centerBottom = Color(0xFFBFC1C6),
    wheelLabel = Color(0xFF6C7075), wheelLabelActive = Color(0xFF1C1C1E),
    accent = Color(0xFF3F86FF)
)

private val MiniPinkPalette = palette(
    dark = false,
    frontTop = Color(0xFFFBC9DC), frontMid = Color(0xFFE79CB8), frontBottom = Color(0xFFC66C92),
    border = Color(0xFFA87086),
    deskCenter = Color(0xFFF9E7EF), deskEdge = Color(0xFFE6C3D3),
    screenTop = Color(0xFFFFF7FB), screenBottom = Color(0xFFF1DEE8),
    headerTop = Color(0xFFCE7A9B), headerBottom = Color(0xFF9B4D6E), headerText = Color.White,
    textColor = Color(0xFF231A1F), subTextColor = Color(0xFF5E4A54), mutedTextColor = Color(0xFF8C7681),
    wheelTop = Color(0xFFFFF8FC), wheelBottom = Color(0xFFDFB3C8), wheelEdge = Color(0xFFBD839D),
    centerTop = Color(0xFFFFFFFF), centerMid = Color(0xFFF6E3EC), centerBottom = Color(0xFFD9B2C4),
    wheelLabel = Color(0xFF85586C), wheelLabelActive = Color(0xFF2A1A21),
    accent = Color(0xFFD64B7D)
)

private val MiniBluePalette = palette(
    dark = false,
    frontTop = Color(0xFFBFE2FC), frontMid = Color(0xFF8BC1EE), frontBottom = Color(0xFF5E97C6),
    border = Color(0xFF6B8FAB),
    deskCenter = Color(0xFFE7F3FC), deskEdge = Color(0xFFC2D9ED),
    screenTop = Color(0xFFF8FCFF), screenBottom = Color(0xFFE0EEFA),
    headerTop = Color(0xFF78ADD8), headerBottom = Color(0xFF45759F), headerText = Color.White,
    textColor = Color(0xFF141C22), subTextColor = Color(0xFF445866), mutedTextColor = Color(0xFF738895),
    wheelTop = Color(0xFFFFFFFF), wheelBottom = Color(0xFFB5D3EA), wheelEdge = Color(0xFF759BB9),
    centerTop = Color(0xFFFFFFFF), centerMid = Color(0xFFE5F1FA), centerBottom = Color(0xFFBAD5E9),
    wheelLabel = Color(0xFF51708A), wheelLabelActive = Color(0xFF122230),
    accent = Color(0xFF2F80ED)
)

private val MiniGreenPalette = palette(
    dark = false,
    frontTop = Color(0xFFCCEBC2), frontMid = Color(0xFFA0D194), frontBottom = Color(0xFF77AA6D),
    border = Color(0xFF759772),
    deskCenter = Color(0xFFEAF5E5), deskEdge = Color(0xFFC6DDC0),
    screenTop = Color(0xFFF8FCF6), screenBottom = Color(0xFFE2EFDD),
    headerTop = Color(0xFF8AB981), headerBottom = Color(0xFF56844F), headerText = Color.White,
    textColor = Color(0xFF172015), subTextColor = Color(0xFF485C44), mutedTextColor = Color(0xFF788B74),
    wheelTop = Color(0xFFFFFFFF), wheelBottom = Color(0xFFB7D5AF), wheelEdge = Color(0xFF83A67C),
    centerTop = Color(0xFFFFFFFF), centerMid = Color(0xFFE7F3E3), centerBottom = Color(0xFFBED8B8),
    wheelLabel = Color(0xFF587553), wheelLabelActive = Color(0xFF172213),
    accent = Color(0xFF2F9E4F)
)

private val MiniGoldPalette = palette(
    dark = false,
    frontTop = Color(0xFFF7E8C0), frontMid = Color(0xFFDDC890), frontBottom = Color(0xFFB9A066),
    border = Color(0xFF9F8A5E),
    deskCenter = Color(0xFFF8F1E0), deskEdge = Color(0xFFDFCFA9),
    screenTop = Color(0xFFFFFCF3), screenBottom = Color(0xFFF0E4C5),
    headerTop = Color(0xFFC9B073), headerBottom = Color(0xFF927A42), headerText = Color.White,
    textColor = Color(0xFF221C10), subTextColor = Color(0xFF5C5140), mutedTextColor = Color(0xFF8C816A),
    wheelTop = Color(0xFFFFFEF8), wheelBottom = Color(0xFFD3C08F), wheelEdge = Color(0xFFAB9665),
    centerTop = Color(0xFFFFFFFF), centerMid = Color(0xFFF3EBD7), centerBottom = Color(0xFFD4C296),
    wheelLabel = Color(0xFF7C6B47), wheelLabelActive = Color(0xFF241C0D),
    accent = Color(0xFFB8912A)
)

private val NanoPurplePalette = palette(
    dark = false,
    frontTop = Color(0xFFD6BCF0), frontMid = Color(0xFFAF90D2), frontBottom = Color(0xFF8768AB),
    border = Color(0xFF836897),
    deskCenter = Color(0xFFF1E9F9), deskEdge = Color(0xFFD8C4E7),
    screenTop = Color(0xFFFBF8FF), screenBottom = Color(0xFFEDE1F8),
    headerTop = Color(0xFFA283C5), headerBottom = Color(0xFF6C4F90), headerText = Color.White,
    textColor = Color(0xFF1B1523), subTextColor = Color(0xFF514663), mutedTextColor = Color(0xFF83778F),
    wheelTop = Color(0xFFFFFFFF), wheelBottom = Color(0xFFC2ABD9), wheelEdge = Color(0xFF9277AB),
    centerTop = Color(0xFFFFFFFF), centerMid = Color(0xFFEEE5F8), centerBottom = Color(0xFFC6B0DA),
    wheelLabel = Color(0xFF6C557F), wheelLabelActive = Color(0xFF1E1528),
    accent = Color(0xFF8E5BD9)
)

private val NanoRedPalette = palette(
    dark = false,
    frontTop = Color(0xFFF7A0A0), frontMid = Color(0xFFDA6767), frontBottom = Color(0xFFB44444),
    border = Color(0xFFA16262),
    deskCenter = Color(0xFFFAE8E8), deskEdge = Color(0xFFE9C3C3),
    screenTop = Color(0xFFFFF7F7), screenBottom = Color(0xFFF3DEDE),
    headerTop = Color(0xFFD56666), headerBottom = Color(0xFF993C3C), headerText = Color.White,
    textColor = Color(0xFF251313), subTextColor = Color(0xFF5E4242), mutedTextColor = Color(0xFF8E7070),
    wheelTop = Color(0xFFFFFFFF), wheelBottom = Color(0xFFDBADAD), wheelEdge = Color(0xFFB66F6F),
    centerTop = Color(0xFFFFFFFF), centerMid = Color(0xFFF7E5E5), centerBottom = Color(0xFFD7B0B0),
    wheelLabel = Color(0xFF7D5353), wheelLabelActive = Color(0xFF291313),
    accent = Color(0xFFE53935)
)

private val ClassicClearPalette = palette(
    dark = false,
    frontTop = Color(0xFFFFFFFF), frontMid = Color(0xFFE6EBEF), frontBottom = Color(0xFFBCC4CB),
    border = Color(0xFF6E7781),
    deskCenter = Color(0xFFEDF0F3), deskEdge = Color(0xFFBFC8D0),
    screenTop = Color(0xFFFFFFFF), screenBottom = Color(0xFFE8E6DF),
    headerTop = Color(0xFF94A9BF), headerBottom = Color(0xFF5F7389), headerText = Color.White,
    textColor = Color(0xFF1C1C1E), subTextColor = Color(0xFF5C5C61), mutedTextColor = Color(0xFF8A8A8E),
    wheelTop = Color(0xFFFFFFFF), wheelBottom = Color(0xFFB9BEC4), wheelEdge = Color(0xFF7E858D),
    centerTop = Color(0xFFFFFFFF), centerMid = Color(0xFFEDF0F2), centerBottom = Color(0xFFC0C5CA),
    wheelLabel = Color(0xFF5F6368), wheelLabelActive = Color(0xFF1C1C1E),
    accent = Color(0xFF1E6FD9)
)

val LocalIpodColors = staticCompositionLocalOf { WhitePalette }

@Composable
fun IpodTheme(themeMode: ThemeMode, content: @Composable () -> Unit) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.BLACK -> true
        else -> false
    }
    val colors = when (themeMode) {
        ThemeMode.SYSTEM -> if (systemDark) BlackPalette else WhitePalette
        ThemeMode.WHITE -> WhitePalette
        ThemeMode.BLACK -> BlackPalette
        ThemeMode.MINI_SILVER -> MiniSilverPalette
        ThemeMode.MINI_PINK -> MiniPinkPalette
        ThemeMode.MINI_BLUE -> MiniBluePalette
        ThemeMode.MINI_GREEN -> MiniGreenPalette
        ThemeMode.MINI_GOLD -> MiniGoldPalette
        ThemeMode.NANO_PURPLE -> NanoPurplePalette
        ThemeMode.NANO_RED -> NanoRedPalette
        ThemeMode.CLASSIC_CLEAR -> ClassicClearPalette
    }
    CompositionLocalProvider(LocalIpodColors provides colors) {
        MaterialTheme(
            colorScheme = if (dark) darkColorScheme(primary = Color(0xFF5BA8FF)) else lightColorScheme(primary = Color(0xFF3478F6)),
            content = content
        )
    }
}